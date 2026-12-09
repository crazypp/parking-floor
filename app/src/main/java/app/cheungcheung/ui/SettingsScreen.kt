package app.cheungcheung.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings as SysSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.cheungcheung.BuildConfig
import app.cheungcheung.data.AppDb
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.Events
import app.cheungcheung.data.Holidays
import app.cheungcheung.data.Settings
import app.cheungcheung.export.CsvExport
import app.cheungcheung.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)

fun daysLabel(mask: Int): String {
    val names = listOf("월", "화", "수", "목", "금", "토", "일")
    return when (mask) {
        0b0011111 -> "평일"
        0b1111111 -> "매일"
        0 -> "없음"
        else -> names.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString("")
    }
}

@Composable
fun SettingsScreen(go: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val fonts = LocalFonts.current
    val scope = rememberCoroutineScope()
    val s by Settings.flow(ctx).collectAsState(initial = AppSettings())
    val health = rememberHealth()
    var carOpen by remember { mutableStateOf(false) }
    var companyOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val n = withContext(Dispatchers.IO) { CsvExport.write(ctx, uri) }
            toast = "${n}건을 내보냈어요"
            Events.log(ctx, "기록 ${n}건 CSV 내보내기")
        }
    }

    fun refreshWidget() = scope.launch { Widgets.refresh(ctx) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TopBar("설정") { go(Screen.Home) }
        toast?.let { Text(it, color = C.Green, fontSize = 13.sp, fontWeight = FontWeight.Bold) }

        Section("01", "회사") {
            LinkRow("위치", if (s.hasCompany) "등록됨 · ${s.companyRadius}m" else "등록 안 됨", dot = !s.hasCompany) { companyOpen = true }
        }
        Section("02", "내 차") {
            LinkRow("블루투스 기기", s.carName ?: "고르기", dot = s.carAddress == null) { carOpen = true }
        }
        Section("03", "출근") {
            LinkRow("시간대 · 요일 · 쉬는 날", "${hm(s.windowStart)}~${hm(s.windowEnd)} · ${daysLabel(s.days)}") { go(Screen.Commute) }
            SwitchRow("한국 공휴일 제외", "${LocalDate.now().year}~${Holidays.lastYear} 공휴일 · 직접 추가 ${s.customHolidays.size}일", s.excludeHolidays) {
                scope.launch { Settings.setExcludeHolidays(ctx, it) }
            }
        }
        Section("04", "주차장 층") {
            val spec = s.floors
            LinkRow("층 수 · 이름 · 색", if (spec.count == 1) spec.name(1) else "${spec.name(1)} ~ ${spec.name(spec.count)}") { go(Screen.Floors) }
        }
        Section("05", "알림") {
            SwitchRow("주차 알림", "차 연결이 끊기면 층을 물어봐요", s.notifyEnabled) { scope.launch { Settings.setNotify(ctx, it) } }
            val opts = listOf(0, 15, 30)
            LabeledSegmented("기록 안 하면 다시 알림", listOf("끄기", "15분", "30분"), opts.indexOf(s.remindMinutes).coerceAtLeast(0)) {
                scope.launch { Settings.setRemind(ctx, opts[it]) }
            }
            SwitchRow("잠금 화면에 층 버튼", "잠금을 풀지 않고 기록", s.lockscreenButtons) { scope.launch { Settings.setLockscreenButtons(ctx, it) } }
            LinkRow("소리 · 진동", "시스템 알림 설정") {
                ctx.startActivity(Intent(SysSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .putExtra(SysSettings.EXTRA_CHANNEL_ID, "parking"))
            }
        }
        Section("06", "퇴근") {
            SwitchRow("차에 다시 타면 지난 기록으로", "위젯 도장이 회색으로 바래요", s.fadeOnReconnect) { scope.launch { Settings.setFade(ctx, it) } }
        }
        Section("07", "위젯") {
            // 화면 순서: 라이트 / 다크 / 시스템, 저장 값: 1 / 2 / 0
            val toIndex = mapOf(1 to 0, 2 to 1, 0 to 2)
            val toTheme = listOf(1, 2, 0)
            LabeledSegmented("테마", listOf("라이트", "다크", "시스템"), toIndex[s.widgetTheme] ?: 2) {
                scope.launch { Settings.setWidgetTheme(ctx, toTheme[it]); Widgets.refresh(ctx) }
            }
        }
        Section("08", "상태 점검") {
            LinkRow("권한 · 배터리", if (health.problems == 0) "모두 정상" else "${health.problems}개 확인 필요", dot = health.problems > 0) {
                go(Screen.Health)
            }
        }
        Section("09", "기타") {
            LinkRow("기록 내보내기 (CSV)", "층 · 시각 · 기압 포함") {
                exporter.launch("cheungcheung-${LocalDate.now()}.csv")
            }
            DangerRow("주차 기록 모두 지우기") { confirmClear = true }
            LinkRow("앱 정보", BuildConfig.VERSION_NAME, onClick = null)
        }
    }

    if (carOpen) CarPickerDialog(s.carAddress, fonts.mono) { carOpen = false }
    if (companyOpen) CompanyDialog(s, fonts.mono) { companyOpen = false }
    if (confirmClear) ConfirmDialog(
        title = "주차 기록을 모두 지울까요?",
        body = "지난 주차권과 기압 기록이 모두 지워져요. 설정은 그대로예요. 먼저 CSV로 내보내 두면 좋아요.",
        confirm = "모두 지우기",
        onDismiss = { confirmClear = false },
    ) {
        confirmClear = false
        scope.launch {
            clearAll(ctx)
            toast = "주차 기록을 지웠어요"
            refreshWidget()
        }
    }
}

private suspend fun clearAll(ctx: Context) {
    AppDb.get(ctx).dao().deleteAll()
    Events.log(ctx, "주차 기록 모두 지움")
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(6.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, color = C.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(body, color = C.Sub, fontSize = 13.sp, lineHeight = 20.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) { PaperButton("취소", filled = false, onClick = onDismiss) }
                Column(Modifier.weight(1f)) { PaperButton(confirm, color = C.Red, onClick = onConfirm) }
            }
        }
    }
}

