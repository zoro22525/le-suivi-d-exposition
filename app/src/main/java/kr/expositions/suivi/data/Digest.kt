package kr.expositions.suivi.data

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val digestTime = LocalTime.of(17, 0)
private val dateFormat = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREA)

internal fun digestAt(day: LocalDate): Instant = day.atTime(digestTime).atZone(koreaZone).toInstant()

internal fun refreshAt(day: LocalDate): Instant = digestAt(day).minus(Duration.ofMinutes(30))

internal fun nextExactDigest(now: Instant): LocalDate {
    val today = now.atZone(koreaZone).toLocalDate()
    return if (now < digestAt(today)) today else today.plusDays(1)
}

internal fun isDigestWindow(day: LocalDate, now: Instant): Boolean =
    now >= digestAt(day) && now < day.plusDays(1).atStartOfDay(koreaZone).toInstant()

internal data class Digest(val title: String, val summary: String, val body: String, val eventId: String? = null)

internal fun dailyDigest(events: List<Event>, today: LocalDate, cached: Boolean): Digest {
    val recent = events.filter { event ->
        event.firstSeenAt?.atZone(koreaZone)?.toLocalDate() == today && event.isRecent(today)
    }
    val deadlines = events.filter { event ->
        val status = event.registrationStatus(today)
        status != RegistrationStatus.CLOSED && status != RegistrationStatus.UPCOMING &&
            event.deadlineDays(today)?.let { it in 0..7 } == true
    }.sortedWith(compareBy<Event> { it.applicationEnd }.thenBy { it.regionPriority }.thenBy { it.distanceKm })
    val openCount = events.count { it.registrationStatus(today) == RegistrationStatus.OPEN }
    val summary = "신규 ${recent.size}건 · 7일 안에 마감 ${deadlines.size}건 · 모집 중 ${openCount}건"
    val highlights = (deadlines + recent).distinctBy(Event::id)
    val body = buildString {
        append(summary)
        if (cached) append("\n저장된 행사 정보 기준")
        highlights.take(4).forEach { event ->
            val deadline = event.deadlineDays(today)
            val label = if (event in deadlines && deadline != null) {
                if (deadline == 0L) "오늘 마감" else "D-$deadline"
            } else {
                "신규"
            }
            append("\n$label · ${event.title.asNotificationText()}")
        }
        if (highlights.size > 4) append("\n외 ${highlights.size - 4}건")
    }
    return Digest("오늘의 행사 알림", summary, body, highlights.singleOrNull()?.id)
}

internal fun weeklyDigest(events: List<Event>, saturday: LocalDate, cached: Boolean): Digest? {
    if (saturday.dayOfWeek != DayOfWeek.SATURDAY) return null
    val from = saturday.plusDays(1)
    val through = saturday.plusDays(7)
    val range = from..through
    val exhibitions = events.filter { event ->
        val first = event.startDate ?: event.endDate
        val last = event.endDate ?: event.startDate
        first != null && last != null && first <= through && last >= from
    }
    val openings = events.filter { it.applicationStart?.let { day -> day in range } == true }
    val deadlines = events.filter { it.applicationEnd?.let { day -> day in range } == true }
    val summary = "개최 ${exhibitions.size}건 · 접수 시작 ${openings.size}건 · 마감 ${deadlines.size}건"
    val highlights = (deadlines.sortedBy(Event::applicationEnd) + openings.sortedBy(Event::applicationStart) +
        exhibitions.sortedBy(Event::startDate)).distinctBy(Event::id)
    val body = buildString {
        append("${from.format(dateFormat)} – ${through.format(dateFormat)}\n$summary")
        if (cached) append("\n저장된 행사 정보 기준")
        highlights.take(5).forEach { event ->
            val label = when (event) {
                in deadlines -> "마감 ${event.applicationEnd?.format(dateFormat)}"
                in openings -> "접수 ${event.applicationStart?.format(dateFormat)}"
                else -> "개최"
            }
            append("\n$label · ${event.title.asNotificationText()}")
        }
        if (highlights.size > 5) append("\n외 ${highlights.size - 5}건")
    }
    return Digest("토요일 주간 행사 요약", summary, body)
}

private fun String.asNotificationText(): String = replace(Regex("\\s+"), " ").take(75)
