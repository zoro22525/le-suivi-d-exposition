package kr.expositions.suivi.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kr.expositions.suivi.data.Event
import kr.expositions.suivi.data.EventCategory
import kr.expositions.suivi.data.EventSort
import kr.expositions.suivi.data.EventState
import kr.expositions.suivi.data.RegistrationStatus
import kr.expositions.suivi.data.SyncStatus
import kr.expositions.suivi.data.selectEvents

internal data class SearchOptions(
    val query: String,
    val category: EventCategory?,
    val status: RegistrationStatus?,
    val sort: EventSort,
)

@Composable
internal fun EventExplorer(
    state: EventState,
    today: LocalDate,
    filters: SearchOptions,
    onFiltersChange: (SearchOptions) -> Unit,
    onOpen: (Event) -> Unit,
    onFavorite: (String) -> Unit,
    onConfigure: () -> Unit,
) {
    val events = remember(state.events, filters, today) {
        selectEvents(state.events, filters.query, filters.category, filters.status, filters.sort, today = today)
    }
    val openCount = remember(state.events, today) {
        state.events.count { it.registrationStatus(today) == RegistrationStatus.OPEN }
    }
    val upcomingCount = remember(state.events, today) {
        state.events.count { it.registrationStatus(today) == RegistrationStatus.UPCOMING }
    }
    val list = rememberLazyListState()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("overview") {
            Overview(
                openCount = openCount,
                upcomingCount = upcomingCount,
                loaded = state.loaded,
                status = filters.status,
                onSelect = { status -> onFiltersChange(filters.copy(status = status)) },
            )
        }
        if (state.syncStatus in listOf(SyncStatus.OFFLINE, SyncStatus.ERROR, SyncStatus.UNCONFIGURED)) {
            item("sync") { SyncNotice(state.syncStatus, onConfigure) }
        }
        item("search") { EventSearch(filters.query) { onFiltersChange(filters.copy(query = it)) } }
        item("filters") { FilterRows(filters, onFiltersChange) }
        item("results") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "검색 결과 ${events.size}개",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                val hasFilters = filters.query.isNotBlank() || filters.category != null || filters.status != null
                if (hasFilters) {
                    TextButton(onClick = { onFiltersChange(filters.copy(query = "", category = null, status = null)) }) {
                        Text("필터 초기화")
                    }
                }
            }
        }
        if (!state.loaded) {
            item("loading") {
                Box(Modifier.fillMaxWidth().padding(22.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (events.isEmpty()) {
            item("empty") {
                if (state.events.isEmpty()) {
                    EmptyState(IconShape.Calendar, "저장된 행사가 없습니다", "데이터 주소와 갱신 상태를 확인해 주세요.")
                } else {
                    EmptyState(IconShape.Search, "조건에 맞는 행사가 없습니다", "검색어나 선택한 필터를 바꿔 보세요.")
                }
            }
        }
        items(events, key = { "event:${it.id}" }) { event ->
            EventCard(event, event.id in state.favorites, today, { onOpen(event) }, { onFavorite(event.id) })
        }
    }
}

@Composable
internal fun FavoriteEvents(
    state: EventState,
    today: LocalDate,
    onOpen: (Event) -> Unit,
    onFavorite: (String) -> Unit,
    onBrowse: () -> Unit,
) {
    val events = remember(state.events, state.favorites, today) {
        selectEvents(state.events, favoriteIds = state.favorites, today = today)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("header") {
            ScreenHeading("즐겨찾기", "저장한 행사 ${events.size}개")
        }
        if (events.isEmpty()) item("empty") {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                EmptyState(IconShape.Heart, "저장한 행사가 없습니다", "관심 있는 행사에서 하트를 눌러 저장하세요.")
                TextButton(onClick = onBrowse) { Text("행사 탐색") }
            }
        }
        items(events, key = { "event:${it.id}" }) { event ->
            EventCard(event, true, today, { onOpen(event) }, { onFavorite(event.id) })
        }
    }
}

@Composable
private fun Overview(
    openCount: Int,
    upcomingCount: Int,
    loaded: Boolean,
    status: RegistrationStatus?,
    onSelect: (RegistrationStatus?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val panel = colors.inverseSurface
    val title = colors.inverseOnSurface
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = panel,
        contentColor = title,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text("행사 탐색", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(3.dp))
            Text("전국 행사 · 수원시청 거리 기준", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(13.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverviewButton(
                    label = "모집 중",
                    count = if (loaded) openCount.toString() else "–",
                    selected = status == RegistrationStatus.OPEN,
                    onClick = { onSelect(if (status == RegistrationStatus.OPEN) null else RegistrationStatus.OPEN) },
                    modifier = Modifier.weight(1f),
                )
                OverviewButton(
                    label = "모집 예정",
                    count = if (loaded) upcomingCount.toString() else "–",
                    selected = status == RegistrationStatus.UPCOMING,
                    onClick = { onSelect(if (status == RegistrationStatus.UPCOMING) null else RegistrationStatus.UPCOMING) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun OverviewButton(label: String, count: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        color = if (selected) colors.primaryContainer else colors.inverseOnSurface.copy(alpha = 0.10f),
        contentColor = if (selected) colors.onPrimaryContainer else colors.inverseOnSurface,
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(count, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun EventSearch(query: String, onQueryChange: (String) -> Unit) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        modifier = Modifier.fillMaxWidth(),
        value = query,
        onValueChange = onQueryChange,
        label = { Text("행사명·지역·분야 검색") },
        leadingIcon = { SuiviIcon(IconShape.Search) },
        trailingIcon = if (query.isEmpty()) null else {
            { IconButton(onClick = { onQueryChange("") }) { SuiviIcon(IconShape.Close, "검색어 지우기") } }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
    )
}

@Composable
private fun FilterRows(filters: SearchOptions, onChange: (SearchOptions) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterRow("분야") {
            FilterChip(filters.category == null, { onChange(filters.copy(category = null)) }, { Text("전체") })
            EventCategory.entries.forEach { category ->
                FilterChip(filters.category == category, { onChange(filters.copy(category = category)) }, { Text(category.label) })
            }
        }
        FilterRow("접수 상태") {
            FilterChip(filters.status == null, { onChange(filters.copy(status = null)) }, { Text("전체") })
            RegistrationStatus.entries.forEach { status ->
                FilterChip(filters.status == status, { onChange(filters.copy(status = status)) }, { Text(status.label) })
            }
        }
        FilterRow("정렬") {
            EventSort.entries.forEach { sort ->
                val label = if (sort == EventSort.RECOMMENDED) "경기·수도권 우선" else sort.label
                FilterChip(filters.sort == sort, { onChange(filters.copy(sort = sort)) }, { Text(label) })
            }
        }
    }
}

@Composable
private fun FilterRow(label: String, content: @Composable () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) { content() }
    }
}

@Composable
internal fun SyncNotice(status: SyncStatus, onConfigure: () -> Unit) {
    val text = when (status) {
        SyncStatus.OFFLINE -> "오프라인 · 저장된 행사"
        SyncStatus.ERROR -> "갱신 실패 · 저장된 행사"
        SyncStatus.UNCONFIGURED -> "기본 데이터 · 자동 갱신 주소 미설정"
        else -> return
    }
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceVariant, contentColor = colors.onSurfaceVariant, shape = RoundedCornerShape(12.dp)) {
        if (status == SyncStatus.UNCONFIGURED) {
            TextButton(
                onClick = onConfigure,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant),
            ) {
                SuiviIcon(IconShape.Offline, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                SuiviIcon(IconShape.Chevron, size = 17.dp)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SuiviIcon(IconShape.Offline, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(text, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventCard(event: Event, favorite: Boolean, today: LocalDate, onOpen: () -> Unit, onFavorite: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(start = 15.dp, top = 8.dp, end = 9.dp, bottom = 15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusBadge(event.registrationStatus(today))
                    event.deadlineDays(today)?.takeIf { it >= 0 }?.let { days ->
                        LabelBadge(deadlineLabel(days), colors.tertiaryContainer, colors.onTertiaryContainer)
                    }
                    if (event.isRecent(today)) LabelBadge("신규 등록", colors.secondaryContainer, colors.onSecondaryContainer)
                }
                FavoriteButton(favorite, onFavorite)
            }
            Text(
                event.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(end = 6.dp),
            )
            val locality = listOfNotNull(event.region, event.venue).filter { it.isNotBlank() }.distinct().joinToString(" · ")
            val distance = event.distanceKm?.let(::distanceLabel)
            val place = listOfNotNull(locality.takeIf { it.isNotBlank() }, distance).joinToString(" · ")
            if (place.isNotEmpty()) {
                Spacer(Modifier.height(7.dp))
                EventMetadata(IconShape.Place, place)
            }
            dateRange(event.startDate, event.endDate)?.let { dates ->
                Spacer(Modifier.height(3.dp))
                EventMetadata(IconShape.Calendar, dates)
            }
            if (event.categories.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    event.categories.joinToString("  ·  ") { it.label },
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
            }
            val participation = buildList {
                if (event.highSchoolEligible == true) add("고등학생 참가 가능")
                if (event.clubEligible == true) add("동아리 참가 가능")
            }
            if (participation.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    participation.joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EventMetadata(icon: IconShape, text: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SuiviIcon(icon, color = color, size = 17.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
internal fun FavoriteButton(saved: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        SuiviIcon(
            shape = if (saved) IconShape.HeartFilled else IconShape.Heart,
            description = if (saved) "즐겨찾기에서 삭제" else "즐겨찾기에 추가",
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
internal fun StatusBadge(status: RegistrationStatus) {
    val colors = MaterialTheme.colorScheme
    when (status) {
        RegistrationStatus.OPEN -> LabelBadge(status.label, colors.primaryContainer, colors.onPrimaryContainer)
        RegistrationStatus.UPCOMING -> LabelBadge(status.label, colors.tertiaryContainer, colors.onTertiaryContainer)
        else -> LabelBadge(status.label, colors.surfaceVariant, colors.onSurfaceVariant)
    }
}

@Composable
internal fun LabelBadge(text: String, background: Color, foreground: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = background, contentColor = foreground) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun ScreenHeading(title: String, description: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        description?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun EmptyState(icon: IconShape, title: String, message: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            SuiviIcon(icon, color = MaterialTheme.colorScheme.primary, size = 25.dp)
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun deadlineLabel(days: Long): String = when {
    days == 0L -> "D-DAY"
    days > 0L -> "D-$days"
    else -> "D+${-days}"
}

internal fun distanceLabel(distance: Double): String = String.format(Locale.KOREA, "%,.1f km", distance)

private val shortDate = DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.KOREA)

internal fun dateRange(start: LocalDate?, end: LocalDate?): String? = when {
    start == null && end == null -> null
    start == null -> "${end?.format(shortDate)}까지"
    end == null -> "${start.format(shortDate)}부터"
    start == end -> start.format(shortDate)
    else -> "${start.format(shortDate)} – ${end.format(shortDate)}"
}
