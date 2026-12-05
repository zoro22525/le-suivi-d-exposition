package kr.expositions.suivi.data

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal val koreaZone = ZoneId.of("Asia/Seoul")

fun koreaToday(): LocalDate = LocalDate.now(koreaZone)

enum class EventCategory(val key: String, val label: String) {
    ROBOTICS("robotics", "로봇"),
    CREATIVE("creative", "자유 창작"),
    INVENTION("invention", "발명"),
    ENGINEERING("engineering", "공학"),
    MAKER("maker", "메이커"),
    PRINTING_3D("printing3d", "3D 프린팅"),
    COSPLAY("cosplay", "코스프레"),
    ANIMATION("animation", "애니메이션"),
}

enum class RegistrationStatus(val label: String, internal val priority: Int) {
    OPEN("모집 중", 0),
    UPCOMING("모집 예정", 1),
    CLOSED("종료", 3),
    UNKNOWN("모집 미확인", 2),
}

enum class EventSort(val label: String) {
    RECOMMENDED("추천순"),
    DISTANCE("거리순"),
    DEADLINE("마감 임박순"),
}

data class EventSource(val name: String, val url: String)

data class Event(
    val id: String,
    val title: String,
    val description: String? = null,
    val categories: List<EventCategory> = emptyList(),
    val officialSiteName: String? = null,
    val officialUrl: String? = null,
    val venue: String? = null,
    val region: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val applicationStart: LocalDate? = null,
    val applicationEnd: LocalDate? = null,
    val fee: String? = null,
    val eligibility: String? = null,
    val teamSize: String? = null,
    val challenge: String? = null,
    val constraints: String? = null,
    val judging: String? = null,
    val awards: String? = null,
    val reputation: String? = null,
    val controversies: String? = null,
    val organizers: String? = null,
    val funding: String? = null,
    val booth: String? = null,
    val sources: List<EventSource> = emptyList(),
    val highSchoolEligible: Boolean? = null,
    val clubEligible: Boolean? = null,
    val applicationState: RegistrationStatus? = null,
    val applicationStateAsOf: LocalDate? = null,
    val firstSeenAt: Instant? = null,
) {
    val distanceKm: Double? = distanceFromSuwon(latitude, longitude)

    val regionPriority: Int
        get() {
            val area = region?.trim().orEmpty()
            return when {
                area.startsWith("경기") -> 0
                area.startsWith("서울") || area.startsWith("인천") || area == "수도권" -> 1
                area.isNotEmpty() -> 2
                else -> 3
            }
        }

    fun registrationStatus(today: LocalDate = koreaToday()): RegistrationStatus {
        if (applicationEnd != null && today > applicationEnd) return RegistrationStatus.CLOSED
        val lastEventDay = endDate ?: startDate
        if (lastEventDay != null && today > lastEventDay) return RegistrationStatus.CLOSED
        if (applicationStateAsOf == today && applicationState != null) return applicationState
        if (applicationState == RegistrationStatus.OPEN && applicationStateAsOf != null && applicationEnd != null &&
            today in applicationStateAsOf..applicationEnd
        ) {
            return RegistrationStatus.OPEN
        }
        if (applicationStart != null && today < applicationStart) return RegistrationStatus.UPCOMING
        if (applicationStart != null && applicationEnd != null) return RegistrationStatus.OPEN
        return RegistrationStatus.UNKNOWN
    }

    fun deadlineDays(today: LocalDate = koreaToday()): Long? =
        applicationEnd?.let { ChronoUnit.DAYS.between(today, it) }

    fun participationPriority(): Int = when {
        highSchoolEligible == true && clubEligible == true -> 0
        highSchoolEligible == true || clubEligible == true -> 1
        highSchoolEligible == false || clubEligible == false -> 3
        else -> 2
    }

    fun isRecent(today: LocalDate = koreaToday()): Boolean {
        val firstDay = firstSeenAt?.atZone(koreaZone)?.toLocalDate() ?: return false
        val lastDay = endDate ?: startDate
        return firstDay in today.minusDays(6)..today && (lastDay == null || lastDay >= today)
    }

    internal val searchIndex: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildList {
            addAll(listOfNotNull(title, description, region, venue, officialSiteName, organizers, eligibility, challenge))
            categories.forEach { add(it.label) }
            if (highSchoolEligible == true) add("고등학생 고등학교 청소년")
            if (clubEligible == true) add("동아리")
        }.joinToString(" ").asSearchTerm()
    }
}

internal data class EventFeed(val generatedAt: Instant, val events: List<Event>)

fun selectEvents(
    events: List<Event>,
    query: String = "",
    category: EventCategory? = null,
    status: RegistrationStatus? = null,
    sort: EventSort = EventSort.RECOMMENDED,
    favoriteIds: Set<String>? = null,
    today: LocalDate = koreaToday(),
): List<Event> {
    val terms = Normalizer.normalize(query, Normalizer.Form.NFKC)
        .trim().split(Regex("\\s+")).map(String::asSearchTerm).filter(String::isNotEmpty)
    val closest = compareBy<Event> { it.distanceKm ?: Double.POSITIVE_INFINITY }
    val byRegistration = compareBy<Event> { it.registrationStatus(today).priority }
    val byRecommendation = compareBy(Event::regionPriority)
        .thenComparing(byRegistration)
        .thenBy(Event::participationPriority)
        .thenComparing(closest)
    val ordering = when (sort) {
        EventSort.RECOMMENDED -> byRecommendation
        EventSort.DISTANCE -> closest.thenComparing(byRecommendation)
        EventSort.DEADLINE -> compareBy<Event> { event ->
            if (event.registrationStatus(today) == RegistrationStatus.CLOSED) {
                Long.MAX_VALUE
            } else {
                event.deadlineDays(today)?.takeIf { it >= 0 } ?: Long.MAX_VALUE
            }
        }.thenComparing(byRecommendation)
    }.thenBy { it.startDate ?: LocalDate.MAX }.thenBy { it.title }.thenBy { it.id }

    return events.asSequence()
        .filter { favoriteIds == null || it.id in favoriteIds }
        .filter { category == null || category in it.categories }
        .filter { status == null || it.registrationStatus(today) == status }
        .filter { event -> terms.all { it in event.searchIndex } }
        .sortedWith(ordering)
        .toList()
}

private fun String.asSearchTerm(): String = Normalizer.normalize(this, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT)
    .filter { it.isLetterOrDigit() }

internal const val SUWON_LATITUDE = 37.26342
internal const val SUWON_LONGITUDE = 127.02876

internal fun distanceFromSuwon(latitude: Double?, longitude: Double?): Double? {
    if (latitude == null || longitude == null || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
        return null
    }
    val deltaLatitude = Math.toRadians(latitude - SUWON_LATITUDE)
    val deltaLongitude = Math.toRadians(longitude - SUWON_LONGITUDE)
    val haversine = sin(deltaLatitude / 2) * sin(deltaLatitude / 2) +
        cos(Math.toRadians(latitude)) * cos(Math.toRadians(SUWON_LATITUDE)) *
        sin(deltaLongitude / 2) * sin(deltaLongitude / 2)
    return 12_742.0176 * asin(sqrt(haversine.coerceIn(0.0, 1.0)))
}
