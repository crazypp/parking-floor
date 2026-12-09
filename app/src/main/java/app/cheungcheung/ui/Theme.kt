package app.cheungcheung.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 디자인 시안의 종이·먹 색 */
object C {
    val Paper = Color(0xFFF3EFE4)
    val Card = Color(0xFFFBF9F3)
    val Ink = Color(0xFF23221F)
    val Sub = Color(0xFF5E5B53)
    val Line = Color(0xFFD6CFBE)
    val Line2 = Color(0xFFECE6D8)
    val Green = Color(0xFF2F7D46)
    val Red = Color(0xFFB23A25)
}

class Fonts(val mono: FontFamily, val barlow: FontFamily)
val LocalFonts = staticCompositionLocalOf<Fonts> { error("fonts") }

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(
                Modifier.size(44.dp).clickable(onClick = onBack).semantics { contentDescription = "뒤로" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(20.dp)) {
                    val w = size.width
                    drawLine(C.Ink, Offset(w * 0.65f, w * 0.15f), Offset(w * 0.3f, w * 0.5f), 5f)
                    drawLine(C.Ink, Offset(w * 0.3f, w * 0.5f), Offset(w * 0.65f, w * 0.85f), 5f)
                }
            }
        }
        Text(title, color = C.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun DashedLine(color: Color = C.Line, thickness: Dp = 2.dp) {
    Canvas(Modifier.fillMaxWidth().height(thickness)) {
        drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
    }
}

/** 번호가 붙은 설정 묶음 (주차권 카드) */
@Composable
fun Section(no: String, title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(6.dp)).padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
            Text(no, color = C.Sub, fontSize = 12.sp, fontFamily = LocalFonts.current.mono)
            Text("  $title", color = C.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        DashedLine()
        content()
    }
}

@Composable
private fun RowLine() = Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line2))

@Composable
fun LinkRow(label: String, value: String, dot: Boolean = false, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(label, color = C.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (dot) Box(Modifier.size(8.dp).background(C.Red, CircleShape))
        Text(value, color = C.Sub, fontSize = 14.sp)
        if (onClick != null) Text("›", color = C.Sub, fontSize = 20.sp)
    }
    RowLine()
}

@Composable
fun DangerRow(label: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick), contentAlignment = Alignment.CenterStart) {
        Text(label, color = C.Red, fontSize = 15.sp)
    }
    RowLine()
}

/** 각진 스위치 (주차권 컨셉: 둥근 토글 대신 네모) */
@Composable
fun SwitchRow(label: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable { onChange(!checked) }
            .semantics { role = Role.Switch; stateDescription = if (checked) "켜짐" else "꺼짐" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(label, color = C.Ink, fontSize = 15.sp)
            if (sub != null) Text(sub, color = C.Sub, fontSize = 12.sp)
        }
        Box(
            Modifier.width(48.dp).height(28.dp)
                .background(if (checked) C.Ink else C.Card, RoundedCornerShape(4.dp))
                .border(2.dp, C.Ink, RoundedCornerShape(4.dp))
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(18.dp).background(if (checked) C.Card else C.Ink, RoundedCornerShape(2.dp))) }
    }
    RowLine()
}

@Composable
fun Segmented(options: List<String>, selected: Int, mono: Boolean = false, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().border(2.dp, C.Ink, RoundedCornerShape(4.dp))) {
        options.forEachIndexed { i, o ->
            if (i > 0) Box(Modifier.width(2.dp).height(42.dp).background(C.Ink))
            val on = i == selected
            Box(
                Modifier.weight(1f).height(42.dp).background(if (on) C.Ink else C.Card).clickable { onSelect(i) }
                    .semantics { stateDescription = if (on) "선택됨" else "" },
                contentAlignment = Alignment.Center,
            ) {
                Text(o, color = if (on) C.Card else C.Ink, fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = if (mono) LocalFonts.current.mono else null)
            }
        }
    }
}

@Composable
fun LabeledSegmented(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, color = C.Ink, fontSize = 15.sp)
        Segmented(options, selected, onSelect = onSelect)
    }
    RowLine()
}

@Composable
fun PaperButton(label: String, filled: Boolean = true, color: Color = C.Ink, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(52.dp)
            .background(if (filled) color else Color.Transparent, RoundedCornerShape(4.dp))
            .border(2.dp, color, RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (filled) C.Card else color, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun MonoLabel(text: String) = Text(text, color = C.Sub, fontSize = 12.sp, fontFamily = LocalFonts.current.mono)
