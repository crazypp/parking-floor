package app.cheungcheung.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.cheungcheung.R
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.FloorSpec
import app.cheungcheung.data.Inks
import app.cheungcheung.data.Settings
import app.cheungcheung.widget.Widgets
import kotlinx.coroutines.delay

@Composable
fun FloorsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val fonts = LocalFonts.current
    val saved by Settings.flow(ctx).collectAsState(initial = AppSettings())
    // 이름을 고치는 동안 글자마다 저장하지 않도록 화면 안에서 들고 있다가 잠시 뒤 저장한다
    var spec by remember { mutableStateOf<FloorSpec?>(null) }
    LaunchedEffect(saved.floors) { if (spec == null) spec = saved.floors }
    val cur = spec ?: saved.floors
    var colorFor by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(spec) {
        val s = spec ?: return@LaunchedEffect
        if (s == saved.floors) return@LaunchedEffect
        delay(400)
        Settings.setFloors(ctx, s)
        Widgets.refresh(ctx)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TopBar("주차장 층", onBack)

        Row(
            Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(6.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(painterResource(R.drawable.picto_building), null, Modifier.size(40.dp))
            Text("층 수", color = C.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
            StepButton("−", "한 층 줄이기", cur.count > FloorSpec.MIN) { spec = cur.withCount(cur.count - 1) }
            Text("${cur.count}", color = C.Ink, fontSize = 26.sp, fontFamily = fonts.barlow, modifier = Modifier.width(36.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            StepButton("+", "한 층 늘리기", cur.count < FloorSpec.MAX) { spec = cur.withCount(cur.count + 1) }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MonoLabel("층 이름과 잉크 색 · 위젯 버튼에는 앞 3글자까지 보여요")
            Column(Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(6.dp)).padding(horizontal = 16.dp, vertical = 4.dp)) {
                for (f in 1..cur.count) {
                    val ink = Color(cur.ink(f))
                    Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(width = 52.dp, height = 36.dp).rotate(if (f % 2 == 0) 2f else -3f)
                                .border(3.dp, ink, RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Text(cur.short(f), color = ink, fontSize = 20.sp, fontFamily = fonts.barlow) }
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text("${f}번째 층 이름", color = C.Sub, fontSize = 11.sp)
                            BasicTextField(
                                value = cur.name(f),
                                onValueChange = { v ->
                                    val t = v.replace("\n", "").take(6)
                                    spec = cur.copy(names = cur.names.toMutableList().also { it[f - 1] = t })
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = C.Ink, fontSize = 16.sp),
                                cursorBrush = SolidColor(C.Ink),
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                                    .semantics { contentDescription = "${f}번째 층 이름" },
                            )
                            Box(Modifier.fillMaxWidth().height(2.dp).background(C.Line))
                        }
                        Box(
                            Modifier.size(44.dp).clickable { colorFor = f }.semantics { contentDescription = "${cur.name(f)} 색 바꾸기" },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size(26.dp).background(ink, CircleShape).border(2.dp, C.Card, CircleShape)) }
                    }
                    if (f < cur.count) Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line2))
                }
            }
        }
        Text("실제 주차장 기둥에 칠해진 색이 있다면 그 색으로 맞추면 더 잘 기억돼요. 층 수를 줄여도 지난 기록은 그대로 남아요.",
            color = C.Sub, fontSize = 12.sp, lineHeight = 19.sp)
    }

    colorFor?.let { f ->
        Dialog(onDismissRequest = { colorFor = null }) {
            Column(
                Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(6.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("${cur.name(f)} 잉크 색", color = C.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                for (row in Inks.names.indices.chunked(5)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (i in row) {
                            val sel = cur.inkIndex(f) == i
                            Column(
                                Modifier.weight(1f).clickable {
                                    spec = cur.copy(inks = cur.inks.toMutableList().also { it[f - 1] = i })
                                    colorFor = null
                                }.semantics { contentDescription = Inks.names[i] },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.size(40.dp).background(Color(Inks.light[i]), CircleShape)
                                    .border(if (sel) 3.dp else 0.dp, if (sel) C.Ink else Color.Transparent, CircleShape))
                                Text(Inks.names[i], color = C.Sub, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepButton(label: String, desc: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).border(2.dp, if (enabled) C.Ink else C.Line, RoundedCornerShape(4.dp))
            .clickable(enabled = enabled) { onClick() }.semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) C.Ink else C.Line, fontSize = 20.sp) }
}

