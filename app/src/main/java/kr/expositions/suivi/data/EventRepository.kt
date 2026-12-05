package kr.expositions.suivi.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.AtomicFile
import kr.expositions.suivi.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant

enum class SyncStatus { IDLE, UNCONFIGURED, OFFLINE, REFRESHING, SUCCESS, ERROR }

enum class ThemePreference { SYSTEM, LIGHT, DARK }

data class EventState(
    val events: List<Event> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val feedUrl: String = "",
    val generatedAt: Instant? = null,
    val lastSyncedAt: Instant? = null,
    val syncStatus: SyncStatus = SyncStatus.IDLE,
    val error: String? = null,
    val dailyNotifications: Boolean = true,
    val weeklyNotifications: Boolean = true,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val loaded: Boolean = false,
)

class EventRepository(context: Context) {
    private val store = synchronized(this::class.java) {
        sharedStore ?: RepositoryStore(context.applicationContext).also { sharedStore = it }
    }
    val state: StateFlow<EventState> = store.state.asStateFlow()

    suspend fun load() {
        if (state.value.loaded) return
        withContext(Dispatchers.IO) {
            store.lock.withLock {
                if (!state.value.loaded) store.load()
            }
        }
    }

    suspend fun refresh() = store.refreshIfOlderThan(Duration.ZERO)

    suspend fun refreshIfStale() = store.refreshIfOlderThan(Duration.ofHours(4))

    suspend fun setFeedUrl(candidate: String): String? {
        val value = candidate.trim()
        if (value.isNotEmpty() && parseWebUri(value, allowHttp = false)?.let { it.fragment == null } != true) {
            return "https://로 시작하는 행사 JSON 주소를 입력해 주세요."
        }
        return withContext(Dispatchers.IO) {
            store.lock.withLock { store.setFeedUrl(value) }
            null
        }
    }

    fun toggleFavorite(eventId: String) = store.toggleFavorite(eventId)

    fun setDailyNotifications(enabled: Boolean) = store.setDailyNotifications(enabled)

    fun setWeeklyNotifications(enabled: Boolean) = store.setWeeklyNotifications(enabled)

    fun setTheme(theme: ThemePreference) = store.setTheme(theme)

    internal suspend fun refreshIfOlderThan(duration: Duration) = store.refreshIfOlderThan(duration)

    private companion object {
        var sharedStore: RepositoryStore? = null
    }
}

private class RepositoryStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("events-settings", Context.MODE_PRIVATE)
    private val cacheFile = AtomicFile(File(context.filesDir, "events-cache.json"))
    private var cache: CachedFeed? = null
    private val preferenceLock = Any()
    val lock = Mutex()
    val state = MutableStateFlow(
        EventState(
            favorites = prefs.getStringSet("favorites", emptySet()).orEmpty().toSet(),
            feedUrl = prefs.getString("feed-url", null) ?: DEFAULT_FEED,
            dailyNotifications = prefs.getBoolean("daily-notifications", true),
            weeklyNotifications = prefs.getBoolean("weekly-notifications", true),
            theme = ThemePreference.entries.find { it.name == prefs.getString("theme", null) }
                ?: ThemePreference.SYSTEM,
        ),
    )

    fun load() {
        cache = readCache()
        val bundled = runCatching {
            context.assets.open("events.json").use { parseFeed(it.readFeed()) }
        }.getOrNull()
        val cached = cache
        val chosenFeed = cached?.feed ?: bundled
        state.update { current ->
            current.copy(
                events = chosenFeed?.events.orEmpty(),
                generatedAt = chosenFeed?.generatedAt,
                lastSyncedAt = cached?.takeIf { it.feed == chosenFeed && it.sourceUrl == current.feedUrl }?.syncedAt,
                syncStatus = statusFor(current.feedUrl),
                loaded = true,
            )
        }
    }

    fun setFeedUrl(value: String) {
        val url = value.ifEmpty { DEFAULT_FEED }
        if (value.isEmpty()) prefs.edit().remove("feed-url").apply()
        else prefs.edit().putString("feed-url", value).apply()
        state.update {
            it.copy(
                feedUrl = url,
                lastSyncedAt = cache?.takeIf { item -> item.sourceUrl == url }?.syncedAt,
                syncStatus = statusFor(url),
                error = null,
            )
        }
    }

    fun toggleFavorite(id: String) = synchronized(preferenceLock) {
        val current = state.value.favorites
        val updated = if (id in current) current - id else current + id
        prefs.edit().putStringSet("favorites", updated).apply()
        state.update { it.copy(favorites = updated) }
    }

    fun setDailyNotifications(enabled: Boolean) = synchronized(preferenceLock) {
        prefs.edit().putBoolean("daily-notifications", enabled).apply()
        state.update { it.copy(dailyNotifications = enabled) }
    }

    fun setWeeklyNotifications(enabled: Boolean) = synchronized(preferenceLock) {
        prefs.edit().putBoolean("weekly-notifications", enabled).apply()
        state.update { it.copy(weeklyNotifications = enabled) }
    }

    fun setTheme(theme: ThemePreference) = synchronized(preferenceLock) {
        prefs.edit().putString("theme", theme.name).apply()
        state.update { it.copy(theme = theme) }
    }

    suspend fun refreshIfOlderThan(threshold: Duration): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!state.value.loaded) load()
            val snapshot = state.value
            val url = snapshot.feedUrl
            val initialStatus = statusFor(url)
            if (initialStatus != SyncStatus.IDLE) {
                state.update { it.copy(syncStatus = initialStatus, error = null) }
                return@withLock
            }
            val now = Instant.now()
            val age = snapshot.lastSyncedAt?.let { Duration.between(it, now) }
            if (age != null && !age.isNegative && age < threshold) return@withLock

            state.update { it.copy(syncStatus = SyncStatus.REFRESHING, error = null) }
            try {
                val uri = parseWebUri(url, allowHttp = false) ?: throw IllegalArgumentException("feed endpoint")
                val previous = cache?.takeIf {
                    it.sourceUrl == url && (snapshot.generatedAt == null || it.feed.generatedAt >= snapshot.generatedAt)
                }
                val replacement = downloadFeed(uri, previous)
                writeCache(replacement)
                cache = replacement
                state.update {
                    it.copy(
                        events = replacement.feed.events,
                        generatedAt = replacement.feed.generatedAt,
                        lastSyncedAt = replacement.syncedAt,
                        syncStatus = SyncStatus.SUCCESS,
                        error = null,
                    )
                }
            } catch (_: IOException) {
                if (hasNetwork()) setError("행사 데이터를 가져오지 못했습니다. 인터넷 연결과 JSON 주소를 확인해 주세요.")
                else state.update { it.copy(syncStatus = SyncStatus.OFFLINE, error = null) }
            } catch (_: JSONException) {
                setError("받은 행사 데이터의 JSON 형식을 확인해 주세요.")
            } catch (_: DateTimeException) {
                setError("받은 행사 데이터의 갱신 날짜를 확인해 주세요.")
            } catch (_: IllegalArgumentException) {
                setError("받은 행사 데이터의 형식을 확인해 주세요.")
            } finally {
                state.update { if (it.syncStatus == SyncStatus.REFRESHING) it.copy(syncStatus = SyncStatus.IDLE) else it }
            }
        }
    }

    private fun setError(message: String) = state.update { it.copy(syncStatus = SyncStatus.ERROR, error = message) }

    private fun statusFor(url: String): SyncStatus = when {
        url.isEmpty() -> SyncStatus.UNCONFIGURED
        !hasNetwork() -> SyncStatus.OFFLINE
        else -> SyncStatus.IDLE
    }

    private fun hasNetwork(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(active) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun readCache(): CachedFeed? = runCatching {
        val document = JSONObject(cacheFile.readFully().toString(Charsets.UTF_8))
        val raw = document.getString("feed")
        CachedFeed(
            feed = parseFeed(raw),
            raw = raw,
            sourceUrl = document.getString("url"),
            syncedAt = Instant.parse(document.getString("syncedAt")),
            etag = document.opt("etag") as? String,
            lastModified = document.opt("lastModified") as? String,
        )
    }.getOrNull()

    private fun writeCache(cache: CachedFeed) {
        val encoded = JSONObject()
            .put("feed", cache.raw)
            .put("url", cache.sourceUrl)
            .put("syncedAt", cache.syncedAt.toString())
            .put("etag", cache.etag)
            .put("lastModified", cache.lastModified)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val file = cacheFile.startWrite()
        try {
            file.write(encoded)
            cacheFile.finishWrite(file)
        } catch (error: IOException) {
            cacheFile.failWrite(file)
            throw error
        }
    }
}

private data class CachedFeed(
    val feed: EventFeed,
    val raw: String,
    val sourceUrl: String,
    val syncedAt: Instant,
    val etag: String?,
    val lastModified: String?,
)

private val DEFAULT_FEED = BuildConfig.DEFAULT_FEED_URL.trim().takeIf { parseWebUri(it, allowHttp = false) != null }
    .orEmpty()
private const val MAX_FEED_BYTES = 8 * 1024 * 1024

private fun downloadFeed(uri: URI, previous: CachedFeed?): CachedFeed {
    var current = uri
    repeat(5) {
        val connection = current.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 6_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Accept", "application/json")
            if (current == uri) {
                previous?.etag?.let { connection.setRequestProperty("If-None-Match", it) }
                previous?.lastModified?.let { connection.setRequestProperty("If-Modified-Since", it) }
            }
            when (val status = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    if (connection.contentLengthLong > MAX_FEED_BYTES) throw IOException("feed length")
                    val raw = connection.inputStream.use { it.readFeed() }
                    val feed = parseFeed(raw)
                    if (previous != null && feed.generatedAt < previous.feed.generatedAt) {
                        throw IOException("feed timestamp regressed")
                    }
                    return CachedFeed(
                        feed = feed,
                        raw = raw,
                        sourceUrl = uri.toString(),
                        syncedAt = Instant.now(),
                        etag = connection.getHeaderField("ETag"),
                        lastModified = connection.getHeaderField("Last-Modified"),
                    )
                }
                HttpURLConnection.HTTP_NOT_MODIFIED -> return previous?.copy(syncedAt = Instant.now())
                    ?: throw IOException("missing local feed")
                301, 302, 303, 307, 308 -> {
                    val location = connection.getHeaderField("Location") ?: throw IOException("missing redirect")
                    current = parseWebUri(current.resolve(location).toString(), allowHttp = false)
                        ?: throw IOException("invalid redirect")
                }
                else -> throw IOException("feed HTTP $status")
            }
        } finally {
            connection.disconnect()
        }
    }
    throw IOException("too many feed redirects")
}

private fun InputStream.readFeed(): String {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (output.size() + count > MAX_FEED_BYTES) throw IOException("feed length")
        output.write(buffer, 0, count)
    }
    return output.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF")
}
