package kr.expositions.suivi.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class EventRulesTest {
    private val saturday = LocalDate.parse("2026-12-05")

    @Test
    fun applicationBoundariesAndDeadlineAreInclusive() {
        val event = Event("contest", "전국 로봇 대회", applicationStart = saturday, applicationEnd = saturday.plusDays(2))
        assertEquals(RegistrationStatus.UPCOMING, event.registrationStatus(saturday.minusDays(1)))
        assertEquals(RegistrationStatus.OPEN, event.registrationStatus(saturday))
        assertEquals(RegistrationStatus.OPEN, event.registrationStatus(saturday.plusDays(2)))
        assertEquals(0L, event.deadlineDays(saturday.plusDays(2)))
        assertEquals(RegistrationStatus.CLOSED, event.registrationStatus(saturday.plusDays(3)))
    }

    @Test
    fun publishedOpenStateAndExplicitDeadlineCanCoverMissingStartDate() {
        val event = Event("contest", "로봇 대회", applicationEnd = saturday.plusDays(2), applicationState = RegistrationStatus.OPEN,
            applicationStateAsOf = saturday)
        assertEquals(RegistrationStatus.OPEN, event.registrationStatus(saturday.plusDays(1)))
        assertEquals(RegistrationStatus.CLOSED, event.registrationStatus(saturday.plusDays(3)))
        assertEquals(RegistrationStatus.UNKNOWN, event.copy(applicationStateAsOf = null).registrationStatus(saturday))
        assertEquals(RegistrationStatus.UNKNOWN, event.copy(applicationEnd = null).registrationStatus(saturday.plusDays(1)))
    }

    @Test
    fun unknownDatesStayUnknownAndCompletedShowsClose() {
        val unknown = Event("pending", "로봇 엑스포")
        assertEquals(RegistrationStatus.UNKNOWN, unknown.registrationStatus(saturday))
        assertNull(unknown.deadlineDays(saturday))
        assertEquals(RegistrationStatus.CLOSED, unknown.copy(endDate = saturday.minusDays(1)).registrationStatus(saturday))
    }

    @Test
    fun searchUsesKoreanMetadataCategoriesAndFavoritesTogether() {
        val item = Event("maker", "한국 창작 행사", region = "경기도", categories = listOf(EventCategory.PRINTING_3D), clubEligible = true)
        val other = item.copy(id = "cosplay", categories = listOf(EventCategory.COSPLAY))
        assertEquals(listOf(item), selectEvents(listOf(other, item), query = "３Ｄ 프린팅 동아리", category = EventCategory.PRINTING_3D,
            favoriteIds = setOf("maker")))
        assertTrue(selectEvents(listOf(item), status = RegistrationStatus.OPEN, today = saturday).isEmpty())
    }

    @Test
    fun distanceOrdersNationwideAndLeavesMissingLocationLast() {
        val local = Event("local", "가까운 대회", region = "경기도", latitude = SUWON_LATITUDE, longitude = SUWON_LONGITUDE)
        val busan = Event("busan", "부산 전시", region = "부산", latitude = 35.1796, longitude = 129.0756)
        val unknown = Event("unknown", "경기도 대회", region = "경기도")
        assertEquals(0.0, local.distanceKm!!, 0.0001)
        assertTrue(busan.distanceKm!! in 285.0..310.0)
        assertNull(unknown.distanceKm)
        assertEquals(listOf(local, busan, unknown), selectEvents(listOf(unknown, busan, local), sort = EventSort.DISTANCE))
    }

    @Test
    fun recommendationPrefersGyeonggiAndConfirmedYouthClubParticipation() {
        val base = Event("base", "기본 행사", region = "경기도")
        val selected = base.copy(id = "school", title = "학생 행사", highSchoolEligible = true, clubEligible = true)
        val seoul = selected.copy(id = "seoul", region = "서울")
        val busan = selected.copy(id = "busan", region = "부산")
        assertEquals(listOf(selected, base, seoul, busan), selectEvents(listOf(busan, seoul, base, selected)))
    }

    @Test
    fun koreaScheduleUsesSeventeenLocalAndDailyDeliveryExpiresAtMidnight() {
        val justBefore = Instant.parse("2026-12-05T07:59:59Z")
        val scheduled = Instant.parse("2026-12-05T08:00:00Z")
        val midnight = Instant.parse("2026-12-05T15:00:00Z")
        assertEquals(scheduled, digestAt(saturday))
        assertEquals(Instant.parse("2026-12-05T07:30:00Z"), refreshAt(saturday))
        assertEquals(saturday, nextExactDigest(justBefore))
        assertEquals(saturday.plusDays(1), nextExactDigest(scheduled))
        assertFalse(isDigestWindow(saturday, justBefore))
        assertTrue(isDigestWindow(saturday, scheduled))
        assertTrue(isDigestWindow(saturday, midnight.minusSeconds(1)))
        assertFalse(isDigestWindow(saturday, midnight))
    }

    @Test
    fun dailyCountsVerifiedFirstSeenAndImminentDeadlineOnceInHighlights() {
        val current = Event("maker", "신규 메이커 대회", firstSeenAt = Instant.parse("2026-12-04T15:00:00Z"),
            applicationStart = saturday.minusDays(2), applicationEnd = saturday.plusDays(1))
        val archived = current.copy(id = "old", title = "지난 대회", endDate = saturday.minusDays(1))
        val digest = dailyDigest(listOf(current, archived), saturday, cached = true)
        assertEquals("신규 1건 · 7일 안에 마감 1건 · 모집 중 1건", digest.summary)
        assertEquals("maker", digest.eventId)
        assertTrue(digest.body.contains("저장된 행사 정보 기준"))
        assertTrue(digest.body.contains("D-1 · 신규 메이커 대회"))
        assertFalse(digest.body.contains(archived.title))
        assertFalse(current.isRecent(saturday.plusDays(7)))
    }

    @Test
    fun saturdaySummaryIncludesNextSundayThroughSaturdayAndSpanningEvents() {
        val opening = Event("opening", "접수 열림", applicationStart = saturday.plusDays(1), applicationEnd = saturday.plusDays(7))
        val event = Event("long-expo", "진행 중 전시", startDate = saturday.minusDays(2), endDate = saturday.plusDays(1))
        val outside = Event("later", "다다음 일정", startDate = saturday.plusDays(8))
        val events = listOf(outside, event, opening)
        assertNull(weeklyDigest(events, saturday.plusDays(1), cached = false))
        val digest = requireNotNull(weeklyDigest(events, saturday, cached = false))
        assertEquals("개최 1건 · 접수 시작 1건 · 마감 1건", digest.summary)
        assertTrue(digest.body.contains("12월 6일 – 12월 12일"))
        assertTrue(digest.body.contains(event.title))
        assertFalse(digest.body.contains(outside.title))
    }
}
