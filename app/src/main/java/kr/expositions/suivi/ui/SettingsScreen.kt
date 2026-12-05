package kr.expositions.suivi.ui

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import kr.expositions.suivi.data.EventRepository
import kr.expositions.suivi.data.EventState
import kr.expositions.suivi.data.SyncStatus
import kr.expositions.suivi.data.ThemePreference

private val koreaTime = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm 'KST'", Locale.KOREA)
    .withZone(ZoneId.of("Asia/Seoul"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(
    repository: EventRepository,
    state: EventState,
    notificationsAllowed: Boolean,
    exactAlarmAllowed: Boolean,
    onRequestNotifications: () -> Unit,
    onRequestExactAlarm: () -> Unit,
    onRefresh: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var feedAddress by rememberSaveable(state.feedUrl) { mutableStateOf(state.feedUrl) }
    var feedError by rememberSaveable { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeading("설정")
        InfoPanel("알림") {
            SettingSwitch("매일 알림", "오후 5시 · 접수 및 신청 마감", state.dailyNotifications) { enabled ->
                repository.setDailyNotifications(enabled)
                if (enabled && !notificationsAllowed) onRequestNotifications()
            }
            SettingSwitch("토요일 주간 요약", "오후 5시 · 다가오는 행사와 마감", state.weeklyNotifications) { enabled ->
                repository.setWeeklyNotifications(enabled)
                if (enabled && !notificationsAllowed) onRequestNotifications()
            }
            if (state.dailyNotifications || state.weeklyNotifications) {
                if (!notificationsAllowed) {
                    Button(onClick = onRequestNotifications) {
                        SuiviIcon(IconShape.Bell, size = 18.dp)
                        Spacer(Modifier.width(7.dp))
                        Text("Android 알림 허용")
                    }
                }
                if (!exactAlarmAllowed) {
                    OutlinedButton(onClick = onRequestExactAlarm) { Text("정확한 오후 5시 알림 허용") }
                    Text(
                        "허용하지 않으면 기기 상태에 따라 알림이 늦어질 수 있습니다.",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        InfoPanel("화면 모드") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemePreference.entries.forEach { preference ->
                    FilterChip(
                        selected = state.theme == preference,
                        onClick = { repository.setTheme(preference) },
                        label = {
                            Text(when (preference) {
                                ThemePreference.SYSTEM -> "시스템"
                                ThemePreference.LIGHT -> "라이트"
                                ThemePreference.DARK -> "다크"
                            })
                        },
                    )
                }
            }
        }
        InfoPanel("행사 데이터") {
            InfoRow("갱신 상태", syncLabel(state.syncStatus))
            state.generatedAt?.let { InfoRow("데이터 생성 시각", koreaTime.format(it)) }
            state.lastSyncedAt?.let { InfoRow("최근 동기화", koreaTime.format(it)) }
            if (state.syncStatus == SyncStatus.ERROR || state.syncStatus == SyncStatus.OFFLINE) {
                state.error?.takeIf(String::isNotBlank)?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            OutlinedTextField(
                value = feedAddress,
                onValueChange = { feedAddress = it; feedError = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("데이터 주소") },
                singleLine = true,
                isError = feedError != null,
                supportingText = { Text(feedError ?: "GitHub Pages의 events.json HTTPS 주소") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = state.loaded && feedAddress.trim() != state.feedUrl,
                    onClick = {
                        focusManager.clearFocus()
                        scope.launch {
                            feedError = repository.setFeedUrl(feedAddress)
                            if (feedError == null) onRefresh()
                        }
                    },
                ) { Text("주소 저장") }
                OutlinedButton(
                    enabled = state.loaded && state.feedUrl.isNotBlank() && state.syncStatus != SyncStatus.REFRESHING,
                    onClick = onRefresh,
                ) { Text("지금 갱신") }
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = title })
    }
}

private fun syncLabel(status: SyncStatus): String = when (status) {
    SyncStatus.ERROR -> "갱신 실패"
    SyncStatus.IDLE -> "갱신 대기 중"
    SyncStatus.OFFLINE -> "오프라인"
    SyncStatus.REFRESHING -> "갱신 중"
    SyncStatus.SUCCESS -> "최신 데이터 확인됨"
    SyncStatus.UNCONFIGURED -> "자동 갱신 주소 미설정"
}
