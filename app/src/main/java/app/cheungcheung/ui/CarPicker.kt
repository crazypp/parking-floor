package app.cheungcheung.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.Settings
import kotlinx.coroutines.launch

private val Paper = Color(0xFFFBF9F3)
private val InkC = Color(0xFF23221F)
private val SubC = Color(0xFF5E5B53)
private val Green = Color(0xFF2F7D46)
private val Red = Color(0xFFB23A25)

private val perms = arrayOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.BLUETOOTH_CONNECT)

private fun Context.granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

@Composable
fun RequestPermissionsOnce() {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        val missing = perms.filterNot { ctx.granted(it) }
        if (missing.isNotEmpty()) launcher.launch(missing.toTypedArray())
    }
}

/** 홈 화면의 "자동 알림" 상태 줄. 누르면 내 차 고르기 */
@Composable
fun CarStatus(mono: FontFamily) {
    val ctx = LocalContext.current
    val s by Settings.flow(ctx).collectAsState(initial = AppSettings())
    var open by remember { mutableStateOf(false) }
    val ready = s.carAddress != null && s.notifyEnabled && perms.all { ctx.granted(it) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { open = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (ready) Green else Red, CircleShape))
        Text(
            when {
                s.carAddress == null -> "자동 알림 꺼짐 · 눌러서 내 차 고르기"
                !perms.all { ctx.granted(it) } -> "알림·블루투스 권한이 필요해요"
                else -> "자동 알림 켜짐 · ${s.carName} · 평일 %02d:%02d~%02d:%02d".format(
                    s.windowStart / 60, s.windowStart % 60, s.windowEnd / 60, s.windowEnd % 60)
            },
            color = SubC, fontSize = 13.sp,
        )
    }
    if (open) CarPickerDialog(current = s.carAddress, mono = mono) { open = false }
}

private data class Dev(val address: String, val name: String, val isCar: Boolean)

@SuppressLint("MissingPermission")
private fun bonded(ctx: Context): List<Dev> {
    if (!ctx.granted(Manifest.permission.BLUETOOTH_CONNECT)) return emptyList()
    val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
    return adapter.bondedDevices.map {
        Dev(it.address, it.name ?: it.address, it.bluetoothClass?.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO)
    }.sortedWith(compareByDescending<Dev> { it.isCar }.thenBy { it.name })
}

@Composable
private fun CarPickerDialog(current: String?, mono: FontFamily, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val devices = remember { bonded(ctx) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().background(Paper, RoundedCornerShape(6.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("내 차", color = InkC, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("차 블루투스를 하나 골라 주세요. 이 기기와 연결이 끊기면 주차한 것으로 봅니다.", color = SubC, fontSize = 13.sp)
            if (devices.isEmpty()) {
                Text("페어링된 기기가 없거나 블루투스 권한이 없어요.", color = Red, fontSize = 13.sp)
            }
            for (d in devices) {
                val selected = d.address.equals(current, ignoreCase = true)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .border(if (selected) 2.dp else 1.dp, if (selected) InkC else Color(0xFFD6CFBE), RoundedCornerShape(4.dp))
                        .clickable {
                            scope.launch { Settings.setCar(ctx, d.address, d.name); onClose() }
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(d.name, color = InkC, fontSize = 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f))
                    if (d.isCar) Text("차", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    if (selected) { Spacer(Modifier.width(8.dp)); Text("선택됨", color = InkC, fontSize = 12.sp, fontFamily = mono) }
                }
            }
        }
    }
}
