package kr.expositions.suivi.data

import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Locale

internal fun parseFeed(raw: String): EventFeed {
    val root = JSONObject(raw)
    require(root.opt("schemaVersion") == 1) { "지원하지 않는 데이터 형식입니다." }
    val generatedAt = OffsetDateTime.parse(root.getString("generatedAt")).toInstant()
    val events = root.getJSONArray("events")
    require(events.length() <= 10_000) { "행사 데이터가 너무 큽니다." }
    val parsed = List(events.length()) { index -> events.getJSONObject(index).toEvent() }
    require(parsed.map(Event::id).toSet().size == parsed.size) { "행사 ID가 중복되었습니다." }
    return EventFeed(generatedAt, parsed)
}

private fun JSONObject.toEvent(): Event {
    val id = requireNotNull(text("id")) { "행사 ID가 없습니다." }
    val title = requireNotNull(text("title")) { "행사명이 없습니다." }
    val categoryKeys = optJSONArray("categories")?.let { items ->
        List(items.length()) { items.optString(it) }.toSet()
    }.orEmpty()
    val sources = optJSONArray("sources")?.let { items ->
        List(items.length()) { items.optJSONObject(it) }.mapNotNull { item ->
            val name = item?.text("name") ?: return@mapNotNull null
            val url = item.webUrl("url") ?: return@mapNotNull null
            EventSource(name, url)
        }.distinctBy(EventSource::url)
    }.orEmpty()
    require(sources.isNotEmpty()) { "행사의 출처가 없습니다." }

    val startDate = date("startDate")
    val endDate = date("endDate")
    val applicationStart = date("applicationStart")
    val applicationEnd = date("applicationEnd")
    require(startDate == null || endDate == null || startDate <= endDate) { "개최 기간이 올바르지 않습니다." }
    require(applicationStart == null || applicationEnd == null || applicationStart <= applicationEnd) {
        "접수 기간이 올바르지 않습니다."
    }

    return Event(
        id = id,
        title = title,
        description = text("description"),
        categories = EventCategory.entries.filter { it.key in categoryKeys },
        officialSiteName = text("officialSiteName"),
        officialUrl = webUrl("officialUrl"),
        venue = text("venue"),
        region = text("region"),
        latitude = coordinate("latitude", -90.0..90.0),
        longitude = coordinate("longitude", -180.0..180.0),
        startDate = startDate,
        endDate = endDate,
        applicationStart = applicationStart,
        applicationEnd = applicationEnd,
        fee = text("fee"),
        eligibility = text("eligibility"),
        teamSize = text("teamSize"),
        challenge = text("challenge"),
        constraints = text("constraints"),
        judging = text("judging"),
        awards = text("awards"),
        reputation = text("reputation"),
        controversies = text("controversies"),
        organizers = text("organizers"),
        funding = text("funding"),
        booth = text("booth"),
        sources = sources,
        highSchoolEligible = opt("highSchoolEligible") as? Boolean,
        clubEligible = opt("clubEligible") as? Boolean,
        applicationState = when (text("applicationState")?.lowercase(Locale.ROOT)) {
            "open" -> RegistrationStatus.OPEN
            "upcoming" -> RegistrationStatus.UPCOMING
            "closed" -> RegistrationStatus.CLOSED
            else -> null
        },
        applicationStateAsOf = text("applicationStateAsOf")?.let { value ->
            parseDate(value) ?: parseInstant(value)?.atZone(koreaZone)?.toLocalDate()
        },
        firstSeenAt = parseInstant(text("firstSeenAt")),
    )
}

internal fun parseWebUri(value: String, allowHttp: Boolean): URI? {
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    return uri.takeIf {
        (scheme == "https" || (allowHttp && scheme == "http")) &&
            !it.host.isNullOrBlank() && it.userInfo == null
    }
}

internal fun parseInstant(value: String?): Instant? = value?.let {
    try {
        OffsetDateTime.parse(it).toInstant()
    } catch (_: DateTimeParseException) {
        null
    }
}

private fun parseDate(value: String): LocalDate? = try {
    LocalDate.parse(value)
} catch (_: DateTimeParseException) {
    null
}

private fun JSONObject.text(key: String): String? = (opt(key) as? String)?.trim()?.takeIf(String::isNotEmpty)
private fun JSONObject.webUrl(key: String): String? = text(key)?.takeIf { parseWebUri(it, allowHttp = true) != null }
private fun JSONObject.date(key: String): LocalDate? = text(key)?.let(::parseDate)
private fun JSONObject.coordinate(key: String, bounds: ClosedFloatingPointRange<Double>): Double? =
    (opt(key) as? Number)?.toDouble()?.takeIf { it in bounds }
