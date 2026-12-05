package kr.expositions.suivi.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.expositions.suivi.data.Event
import kr.expositions.suivi.data.EventCategory
import kr.expositions.suivi.data.EventRepository
import kr.expositions.suivi.data.EventSort
import kr.expositions.suivi.data.EventState
import kr.expositions.suivi.data.RegistrationStatus
import kr.expositions.suivi.data.SyncStatus
import kr.expositions.suivi.data.koreaToday

private enum class Destination(val label: String, val icon: IconShape) {
    Explore("탐색", IconShape.Browse),
    Favorites("즐겨찾기", IconShape.Heart),
    Settings("설정", IconShape.Settings),
}

@Composable
internal fun SuiviApp(
    repository: EventRepository,
    state: EventState,
    notificationsAllowed: Boolean,
    exactAlarmAllowed: Boolean,
    onRequestNotifications: () -> Unit,
    onRequestExactAlarm: () -> Unit,
    notificationEvent: String?,
    onEventRequestHandled: () -> Unit,
) {
    var destination by rememberSaveable { mutableStateOf(Destination.Explore) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<EventCategory?>(null) }
    var status by rememberSaveable { mutableStateOf<RegistrationStatus?>(null) }
    var sort by rememberSaveable { mutableStateOf(EventSort.RECOMMENDED) }
    val detail = remember(selectedId, state.events) { state.events.firstOrNull { it.id == selectedId } }
    val today by produceState(initialValue = koreaToday()) {
        while (true) {
            delay(30_000L)
            value = koreaToday()
        }
    }
    val savedScreens = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val onEvent: (Event) -> Unit = { selectedId = it.id }
    val refresh: () -> Unit = { scope.launch { repository.refresh() } }

    LaunchedEffect(notificationEvent, state.loaded) {
        if (notificationEvent != null && state.loaded) {
            destination = Destination.Explore
            selectedId = state.events.firstOrNull { it.id == notificationEvent }?.id
            onEventRequestHandled()
            if (notificationEvent.isBlank()) {
                query = ""
                category = null
                status = null
            } else if (selectedId == null) {
                snackbar.showSnackbar("현재 데이터에 해당 행사가 없습니다.")
            }
        }
    }
    LaunchedEffect(selectedId, detail, state.loaded) {
        if (state.loaded && selectedId != null && detail == null) selectedId = null
    }
    BackHandler(enabled = selectedId != null || destination != Destination.Explore) {
        if (selectedId != null) selectedId = null else destination = Destination.Explore
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (detail != null) {
                AppDetailBar(
                    favorite = detail.id in state.favorites,
                    onBack = { selectedId = null },
                    onFavorite = { repository.toggleFavorite(detail.id) },
                )
            } else {
                AppHeader(
                    refreshing = state.syncStatus == SyncStatus.REFRESHING,
                    onRefresh = {
                        if (state.feedUrl.isBlank()) destination = Destination.Settings else refresh()
                    },
                )
            }
        },
        bottomBar = {
            if (detail == null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    Destination.entries.forEach { screen ->
                        NavigationBarItem(
                            selected = destination == screen,
                            onClick = { destination = screen },
                            icon = { SuiviIcon(screen.icon) },
                            label = { Text(screen.label) },
                        )
                    }
                }
            }
        },
    ) { insets ->
        Box(
            Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                if (detail != null) {
                    EventDetails(detail, today) { link ->
                        val uri = Uri.parse(link).normalizeScheme()
                        if (uri.scheme in listOf("https", "http") && !uri.host.isNullOrBlank()) {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
                            } catch (_: ActivityNotFoundException) {
                                scope.launch { snackbar.showSnackbar("웹페이지를 열 수 있는 브라우저가 없습니다.") }
                            } catch (_: SecurityException) {
                                scope.launch { snackbar.showSnackbar("이 링크를 열 수 없습니다.") }
                            }
                        } else {
                            scope.launch { snackbar.showSnackbar("이 링크를 열 수 없습니다.") }
                        }
                    }
                } else {
                    savedScreens.SaveableStateProvider(destination.name) {
                        when (destination) {
                            Destination.Explore -> EventExplorer(
                                state = state,
                                today = today,
                                filters = SearchOptions(query, category, status, sort),
                                onFiltersChange = { filters ->
                                    query = filters.query
                                    category = filters.category
                                    status = filters.status
                                    sort = filters.sort
                                },
                                onOpen = onEvent,
                                onFavorite = repository::toggleFavorite,
                                onConfigure = { destination = Destination.Settings },
                            )
                            Destination.Favorites -> FavoriteEvents(
                                state, today, onEvent, repository::toggleFavorite,
                                onBrowse = { destination = Destination.Explore },
                            )
                            Destination.Settings -> SettingsScreen(
                                repository, state, notificationsAllowed, exactAlarmAllowed,
                                onRequestNotifications, onRequestExactAlarm, refresh,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppHeader(refreshing: Boolean, onRefresh: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface, contentColor = colors.onSurface) {
        Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = 16.dp, end = 11.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.primary,
                    contentColor = colors.onPrimary,
                ) {
                    Box(contentAlignment = Alignment.Center) { SuiviIcon(IconShape.Brand) }
                }
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "ATELIER DES RÊVES",
                        color = colors.primary,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        letterSpacing = 0.9.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text("le suivi d'exposition", style = Wordmark, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("창작자를 위한 행사 탐색기", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                IconButton(onClick = onRefresh, enabled = !refreshing) {
                    if (refreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        SuiviIcon(IconShape.Refresh, "행사 데이터 갱신", color = colors.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppDetailBar(favorite: Boolean, onBack: () -> Unit, onFavorite: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface, contentColor = colors.onSurface) {
        Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(min = 57.dp).padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onBack) { SuiviIcon(IconShape.Back, "뒤로 가기") }
                Text("행사 상세", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                FavoriteButton(favorite, onFavorite)
            }
        }
    }
}
