package kr.expositions.suivi.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kr.expositions.suivi.data.Event

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EventDetails(event: Event, today: LocalDate, onLink: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusBadge(event.registrationStatus(today))
            event.deadlineDays(today)?.let { days ->
                LabelBadge(deadlineLabel(days), colors.tertiaryContainer, colors.onTertiaryContainer)
            }
            if (event.isRecent(today)) LabelBadge("신규 등록", colors.secondaryContainer, colors.onSecondaryContainer)
        }
        Text(event.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        if (event.categories.isNotEmpty()) {
            Text(
                event.categories.joinToString("  ·  ") { it.label },
                color = colors.primary,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        InfoPanel("소개") {
            Text(
                event.description ?: "미확인",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        InfoPanel("공식 홈페이지") {
            if (event.officialUrl.isNullOrBlank()) {
                InfoRow("이름", event.officialSiteName)
                InfoRow("링크", null)
            } else {
                event.officialSiteName?.takeIf(String::isNotBlank)?.let { site -> InfoRow("이름", site) }
                Button(onClick = { onLink(event.officialUrl) }, modifier = Modifier.fillMaxWidth()) {
                    Text("공식 홈페이지 열기", modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    SuiviIcon(IconShape.ArrowOut, size = 18.dp)
                }
            }
        }

        InfoPanel("일정과 장소") {
            InfoRow("개최 기간", dateRange(event.startDate, event.endDate))
            InfoRow("접수 기간", dateRange(event.applicationStart, event.applicationEnd))
            InfoRow("개최 지역", event.region)
            InfoRow("개최 장소", event.venue)
            InfoRow("수원시청 기준 직선거리", event.distanceKm?.let(::distanceLabel))
        }

        InfoPanel("참가 안내") {
            InfoRow("참가비", event.fee)
            InfoRow("참가 조건", event.eligibility)
            InfoRow("고등학생 참가", when (event.highSchoolEligible) { true -> "가능"; false -> "불가"; null -> null })
            InfoRow("동아리 참가", when (event.clubEligible) { true -> "가능"; false -> "불가"; null -> null })
            InfoRow("팀 인원", event.teamSize)
            InfoRow("지원금", event.funding)
            InfoRow("전시 부스 조건", event.booth)
        }

        InfoPanel("대회와 시상") {
            InfoRow("대회 과제", event.challenge)
            InfoRow("제작 제한", event.constraints)
            InfoRow("심사 기준", event.judging)
            InfoRow("시상", event.awards)
        }

        InfoPanel("기관과 이력") {
            InfoRow("주최·주관·후원·협력 기관", event.organizers)
            InfoRow("명성", event.reputation)
            InfoRow("확인된 논란", event.controversies)
        }

        InfoPanel("정보 출처") {
            if (event.sources.isEmpty()) Text("미확인", style = MaterialTheme.typography.bodyMedium)
            event.sources.forEachIndexed { index, source ->
                if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                TextButton(onClick = { onLink(source.url) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(source.name, style = MaterialTheme.typography.labelLarge)
                        Text(source.url, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.width(8.dp))
                    SuiviIcon(IconShape.ArrowOut, size = 18.dp)
                }
            }
        }
    }
}

@Composable
internal fun InfoPanel(title: String, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
internal fun InfoRow(label: String, value: String?) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(0.38f))
        Text(
            value?.takeIf(String::isNotBlank) ?: "미확인",
            style = MaterialTheme.typography.bodyMedium,
            color = if (value.isNullOrBlank()) colors.onSurfaceVariant else colors.onSurface,
            modifier = Modifier.weight(0.62f),
        )
    }
}
