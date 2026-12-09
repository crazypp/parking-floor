package app.cheungcheung.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cheungcheung.R
import app.cheungcheung.data.AppDb
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.FloorSpec
import app.cheungcheung.data.ParkingRecord
import app.cheungcheung.data.Repo
import app.cheungcheung.data.Settings
import app.cheungcheung.sensor.Pressure
import app.cheungcheung.widget.TicketGeometry
import app.cheungcheung.widget.TicketRenderer
import app.cheungcheung.widget.Widgets
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Screen { Home, Settings, Commute, Floors, Health }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}

@Composable
private fun App() {
    val ctx = LocalContext.current
    val fonts = remember {
        Fonts(
            mono = FontFamily(Font("fonts/IBMPlexMono-Regular.ttf", ctx.assets)),
            barlow = FontFamily(Font("fonts/BarlowCondensed-ExtraBold.ttf", ctx.assets)),
        )
    }
    var screen by rememberSaveable { mutableIntStateOf(Screen.Home.ordinal) }
    val go: (Screen) -> Unit = { screen = it.ordinal }
    BackHandler(enabled = screen != Screen.Home.ordinal) {
        screen = if (screen == Screen.Settings.ordinal) Screen.Home.ordinal else Screen.Settings.ordinal
    }
    CompositionLocalProvider(LocalFonts provides fonts) {
        Box(Modifier.fillMaxSize().background(C.Paper).safeDrawingPadding()) {
            when (Screen.entries[screen]) {
                Screen.Home -> HomeScreen(go)
                Screen.Settings -> SettingsScreen(go)
                Screen.Commute -> CommuteScreen { go(Screen.Settings) }
                Screen.Floors -> FloorsScreen { go(Screen.Settings) }
                Screen.Health -> HealthScreen { go(Screen.Settings) }
            }
        }
    }
}

@Composable
private fun HomeScreen(go: (Screen) -> Unit) {
    RequestPermissionsOnce()
    val ctx = LocalContext.current
    val fonts = LocalFonts.current
    val dao = remember { AppDb.get(ctx).dao() }
    val latest by dao.latestFlow().collectAsState(initial = null)
    val history by dao.historyFlow(60).collectAsState(initial = emptyList())
    val s by Settings.flow(ctx).collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()
    val state = Repo.stateOf(latest)
    val spec = s.floors
    val health = rememberHealth()

    fun record(floor: Int) = scope.launch {
        val id = Repo.recordFloor(ctx, floor, "app")
        Widgets.refresh(ctx)
        val (hPa, n) = Pressure.sample(ctx)
        Repo.savePressureAtRecord(ctx, id, hPa, n)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)))
            Spacer(Modifier.width(10.dp))
            Text("층층", color = C.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(44.dp).clickable { go(Screen.Settings) }.semantics { contentDescription = "설정" },
                contentAlignment = Alignment.Center,
            ) { GearIcon() }
        }

        // 위젯과 같은 렌더러로 그린 주차권 + 투명 층 버튼
        BoxWithConstraints(Modifier.fillMaxWidth().height(236.dp)) {
            val wDp = maxWidth.value
            val g = TicketGeometry(wDp, 236f)
            val bmp = remember(latest, spec, wDp) { TicketRenderer.render(ctx, state, spec, wDp, 236f, dark = false, maxPixels = 2_000_000) }
            Image(bmp.asImageBitmap(), state.floor?.let { "주차한 층 " + spec.name(it) } ?: "주차 기록 없음",
                contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(g.tearYDp.dp))
                Row(
                    Modifier.fillMaxWidth().height(g.buttonAreaDp.dp).padding(horizontal = g.buttonPadDp.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(g.buttonGapDp.dp),
                ) {
                    for (i in 1..spec.count) {
                        Box(Modifier.weight(1f).height(g.buttonHeightDp.dp)
                            .semantics { contentDescription = spec.name(i) + "에 주차" }
                            .clickable { record(i) })
                    }
                }
            }
        }

        StatusLine(s, health) { go(if (health.problems > 0 || s.carAddress == null) Screen.Health else Screen.Settings) }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("지난 주차권", color = C.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${history.size}장", color = C.Sub, fontSize = 12.sp, fontFamily = fonts.mono)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(history, key = { it.id }) { r -> HistoryRow(r, spec) }
        }
    }
}

@Composable
private fun StatusLine(s: AppSettings, health: HealthState, onClick: () -> Unit) {
    val ok = health.problems == 0 && s.carAddress != null && s.notifyEnabled
    val text = when {
        s.carAddress == null -> "자동 알림 꺼짐 · 눌러서 내 차 고르기"
        !s.notifyEnabled -> "자동 알림 꺼짐 · 설정에서 켜기"
        health.problems > 0 -> "확인 필요 ${health.problems}개 · 눌러서 상태 점검"
        else -> "자동 알림 켜짐 · %02d:%02d~%02d:%02d".format(s.windowStart / 60, s.windowStart % 60, s.windowEnd / 60, s.windowEnd % 60) +
            (if (s.hasCompany) " · 회사 근처" else "")
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (ok) C.Green else C.Red, CircleShape))
        Text(text, color = C.Sub, fontSize = 13.sp)
    }
}

@Composable
private fun GearIcon() {
    Canvas(Modifier.size(24.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.width * 0.16f
        drawCircle(C.Ink, r, c, style = Stroke(width = 4f))
        for (k in 0 until 8) {
            val a = Math.toRadians(k * 45.0)
            val dx = kotlin.math.cos(a).toFloat(); val dy = kotlin.math.sin(a).toFloat()
            drawLine(C.Ink, Offset(c.x + dx * size.width * 0.28f, c.y + dy * size.width * 0.28f),
                Offset(c.x + dx * size.width * 0.44f, c.y + dy * size.width * 0.44f), 4.5f)
        }
    }
}

private val dateFmt = DateTimeFormatter.ofPattern("MM.dd E", Locale.KOREAN)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun HistoryRow(r: ParkingRecord, spec: FloorSpec) {
    val floor = r.floor ?: return
    val fonts = LocalFonts.current
    val color = Color(spec.ink(floor))
    val at = r.recordedAt?.let { Repo.millisToLocal(it) }
    val time = buildString {
        append(at?.format(timeFmt) ?: "--:--")
        r.btReconnectAt?.let { append(" → ").append(Repo.millisToLocal(it).format(timeFmt)) }
    }
    val pressure = r.pParked ?: r.pAtRecord
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(width = 46.dp, height = 32.dp).border(2.dp, color, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(spec.short(floor), color = color, fontFamily = fonts.barlow, fontSize = 20.sp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(at?.format(dateFmt) ?: r.date, color = C.Ink, fontSize = 14.sp)
            pressure?.let { Text("%.2f hPa".format(it), color = C.Sub, fontSize = 11.sp, fontFamily = fonts.mono) }
        }
        Text(time, color = C.Sub, fontSize = 13.sp, fontFamily = fonts.mono)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line2))
}
