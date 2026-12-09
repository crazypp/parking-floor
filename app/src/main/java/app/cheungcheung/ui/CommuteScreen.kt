package app.cheungcheung.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cheungcheung.data.AppDb
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.Holidays
import app.cheungcheung.data.Repo
import app.cheungcheung.data.Settings
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
private val dayFmt = DateTimeFormatter.ofPattern("MM.dd E", Locale.KOREAN)

@Composable
fun CommuteScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val fonts = LocalFonts.current
    val scope = rememberCoroutineScope()
    val s by Settings.flow(ctx).collectAsState(initial = AppSettings())
    val history by remember { AppDb.get(ctx).dao().historyFlow(10) }.collectAsState(initial = emptyList())

    // 최근 도착(차 연결 끊김) 시각 범위
    val arrivals = history.mapNotNull { (it.btDisconnectAt ?: it.recordedAt)?.let { ms -> Repo.millisToLocal(ms) } }
        .map { it.hour * 60 + it.minute }
    val arrMin = arrivals.minOrNull()
    val arrMax = arrivals.maxOrNull()

    fun pickTime(start: Boolean) {
        val cur = if (start) s.windowStart else s.windowEnd
        TimePickerDialog(ctx, { _, h, m ->
            val v = h * 60 + m
            scope.launch {
                if (start) Settings.setWindow(ctx, v, maxOf(s.windowEnd, v + 30)) else Settings.setWindow(ctx, minOf(s.windowStart, v - 30), v)
            }
        }, cur / 60, cur % 60, true).show()
    }

    fun addHoliday() {
        val t = LocalDate.now()
        DatePickerDialog(ctx, { _, y, mo, d ->
            val day = LocalDate.of(y, mo + 1, d).toString()
            scope.launch { Settings.setCustomHolidays(ctx, s.customHolidays + day) }
        }, t.year, t.monthValue - 1, t.dayOfMonth).show()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        TopBar("출근 시간대", onBack)

        Column(Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(6.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TimeBox(hm(s.windowStart), "시작 시각") { pickTime(true) }
                Text("→", color = C.Sub, fontSize = 22.sp)
                TimeBox(hm(s.windowEnd), "끝 시각") { pickTime(false) }
            }
            val lo = minOf(6 * 60, s.windowStart - 60, arrMin ?: Int.MAX_VALUE).coerceAtLeast(0) / 60 * 60
            val hi = maxOf(12 * 60, s.windowEnd + 60, arrMax ?: 0).coerceAtMost(24 * 60)
            Canvas(Modifier.fillMaxWidth().height(22.dp)) {
                fun x(m: Int) = size.width * (m - lo) / (hi - lo).toFloat()
                val top = size.height * 0.2f; val h = size.height * 0.6f
                drawRoundRect(Color(0xFFECE6D8), Offset(0f, top), Size(size.width, h), CornerRadius(4f))
                drawRoundRect(C.Ink, Offset(x(s.windowStart), top), Size(x(s.windowEnd) - x(s.windowStart), h), CornerRadius(4f))
                if (arrMin != null && arrMax != null) {
                    drawRoundRect(C.Green, Offset(x(arrMin) - 4, 2f), Size(x(arrMax) - x(arrMin) + 8, size.height - 4),
                        CornerRadius(6f), style = Stroke(width = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val step = if (hi - lo > 8 * 60) 4 * 60 else 2 * 60
                var m = lo
                while (m <= hi) { Text("%02d".format(m / 60), color = C.Sub, fontSize = 11.sp, fontFamily = fonts.mono); m += step }
            }
            Text(
                if (arrMin != null) "점선: 최근 주차 시각 ${hm(arrMin)} ~ ${hm(arrMax!!)}" else "기록이 쌓이면 최근 주차 시각이 점선으로 보여요",
                color = C.Green, fontSize = 12.sp,
            )
            Text("차 연결이 이 시간 안에 끊길 때만 층을 물어봐요. 지오펜스는 시작 2시간 전부터 켜질 수 있어요.", color = C.Sub, fontSize = 12.sp)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MonoLabel("요일")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("월", "화", "수", "목", "금", "토", "일").forEachIndexed { i, n ->
                    val on = s.days and (1 shl i) != 0
                    Box(
                        Modifier.weight(1f).height(44.dp)
                            .background(if (on) C.Ink else Color.Transparent, RoundedCornerShape(4.dp))
                            .border(2.dp, C.Ink, RoundedCornerShape(4.dp))
                            .clickable { scope.launch { Settings.setDays(ctx, s.days xor (1 shl i)) } }
                            .semantics { contentDescription = "${n}요일"; stateDescription = if (on) "선택됨" else "선택 안 됨" },
                        contentAlignment = Alignment.Center,
                    ) { Text(n, color = if (on) C.Card else C.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }

        Column(Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(6.dp)).padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            SwitchRow("한국 공휴일 제외", null, s.excludeHolidays) { scope.launch { Settings.setExcludeHolidays(ctx, it) } }
            Text("다가오는 쉬는 날", color = C.Sub, fontSize = 11.sp, fontFamily = fonts.mono, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            val today = LocalDate.now()
            val custom = s.customHolidays.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.filter { !it.isBefore(today) }
            val official = if (s.excludeHolidays) Holidays.upcoming(today, 6) else emptyList()
            val list = (official.map { Triple(it.first, it.second, false) } + custom.map { Triple(it, "직접 추가", true) })
                .sortedBy { it.first }.take(8)
            if (list.isEmpty()) Text("없음", color = C.Sub, fontSize = 13.sp)
            for ((d, name, mine) in list) {
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(d.format(dayFmt), color = C.Ink, fontSize = 13.sp, fontFamily = fonts.mono, modifier = Modifier.width(84.dp))
                    Text(name, color = C.Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    if (mine) {
                        Box(
                            Modifier.size(40.dp).clickable { scope.launch { Settings.setCustomHolidays(ctx, s.customHolidays - d.toString()) } }
                                .semantics { contentDescription = "${d.format(dayFmt)} 쉬는 날 빼기" },
                            contentAlignment = Alignment.Center,
                        ) { Text("×", color = Color(0xFF13708A), fontSize = 20.sp) }
                    } else {
                        Text("공휴일", color = C.Sub, fontSize = 11.sp,
                            modifier = Modifier.border(1.dp, C.Sub, RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                    }
                }
            }
            Box(Modifier.padding(top = 8.dp)) { PaperButton("+ 쉬는 날 직접 추가", filled = false) { addHoliday() } }
        }
    }
}

@Composable
private fun TimeBox(text: String, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.width(130.dp).height(64.dp).border(2.dp, C.Ink, RoundedCornerShape(4.dp)).clickable(onClick = onClick)
            .semantics { contentDescription = "$desc $text" },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = C.Ink, fontSize = 28.sp, fontFamily = LocalFonts.current.mono, fontWeight = FontWeight.SemiBold) }
}
