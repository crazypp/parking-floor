package app.cheungcheung.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import app.cheungcheung.data.Floors
import app.cheungcheung.data.ParkingRecord
import app.cheungcheung.data.Repo
import app.cheungcheung.sensor.Pressure
import app.cheungcheung.widget.TicketGeometry
import app.cheungcheung.widget.TicketRenderer
import app.cheungcheung.widget.Widgets
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PaperBg = Color(0xFFF3EFE4)
private val Ink = Color(0xFF23221F)
private val Sub = Color(0xFF5E5B53)
private val Line = Color(0xFFD6CFBE)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { HomeScreen() }
    }
}

@Composable
private fun HomeScreen() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val latest by dao.latestFlow().collectAsState(initial = null)
    val history by dao.historyFlow(60).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val mono = remember { FontFamily(Font("fonts/IBMPlexMono-Regular.ttf", ctx.assets)) }
    val barlow = remember { FontFamily(Font("fonts/BarlowCondensed-ExtraBold.ttf", ctx.assets)) }
    val state = Repo.stateOf(latest)

    fun record(floor: Int) = scope.launch {
        val id = Repo.recordFloor(ctx, floor, "app")
        Widgets.refresh(ctx)
        val (hPa, n) = Pressure.sample(ctx)
        Repo.savePressureAtRecord(ctx, id, hPa, n)
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(modifier = Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher), contentDescription = null,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Text("층층", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }

        // 위젯과 같은 렌더러로 그린 주차권 + 투명 층 버튼
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(236.dp)) {
            val wDp = maxWidth.value
            val hDp = 236f
            val g = TicketGeometry(wDp, hDp)
            val bmp = remember(latest, wDp) { TicketRenderer.render(ctx, state, wDp, hDp, dark = false, maxPixels = 2_000_000) }
            Image(bmp.asImageBitmap(), contentDescription = state.floor?.let { "주차한 층 " + Floors.name(it) } ?: "주차 기록 없음",
                contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(g.tearYDp.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().height(g.buttonAreaDp.dp).padding(horizontal = g.buttonPadDp.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(g.buttonGapDp.dp),
                ) {
                    for (i in 1..Floors.COUNT) {
                        Box(
                            Modifier.weight(1f).height(g.buttonHeightDp.dp)
                                .semantics { contentDescription = Floors.name(i) + "에 주차" }
                                .clickable { record(i) },
                        )
                    }
                }
            }
        }

        Text(
            "위젯이나 위 버튼으로 기록해요. 자동 알림은 다음 단계에서 켜집니다.",
            color = Sub, fontSize = 13.sp,
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("지난 주차권", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${history.size}장", color = Sub, fontSize = 12.sp, fontFamily = mono)
        }
        HorizontalDivider(color = Line)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(history, key = { it.id }) { r -> HistoryRow(r, mono, barlow) }
        }
    }
}

private val dateFmt = DateTimeFormatter.ofPattern("MM.dd E", Locale.KOREAN)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

@Composable
private fun HistoryRow(r: ParkingRecord, mono: FontFamily, barlow: FontFamily) {
    val floor = r.floor ?: return
    val color = Color(Floors.ink[floor - 1])
    val at = r.recordedAt?.let { Repo.millisToLocal(it) }
    val time = buildString {
        append(at?.format(timeFmt) ?: "--:--")
        r.btReconnectAt?.let { append(" → ").append(Repo.millisToLocal(it).format(timeFmt)) }
    }
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(width = 46.dp, height = 32.dp).border(2.dp, color, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(Floors.name(floor), color = color, fontFamily = barlow, fontSize = 20.sp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(at?.format(dateFmt) ?: r.date, color = Ink, fontSize = 14.sp)
            r.pAtRecord?.let { Text("%.2f hPa".format(it), color = Sub, fontSize = 11.sp, fontFamily = mono) }
        }
        Text(time, color = Sub, fontSize = 13.sp, fontFamily = mono)
    }
    HorizontalDivider(color = Line.copy(alpha = 0.6f))
}

