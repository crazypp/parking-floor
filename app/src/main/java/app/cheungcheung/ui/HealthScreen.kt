package app.cheungcheung.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings as SysSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.cheungcheung.R
import app.cheungcheung.data.AppDb
import app.cheungcheung.data.Repo
import app.cheungcheung.geo.CompanyFence
import app.cheungcheung.notify.ParkingNotifier
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

enum class HealthKey { Notify, Location, Bluetooth, Battery }

data class HealthItem(val key: HealthKey, val title: String, val purpose: String, val state: String, val ok: Boolean, val icon: Int)

class HealthState(val items: List<HealthItem>) {
    val problems: Int get() = items.count { !it.ok }
}

private fun Context.granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

fun checkHealth(ctx: Context): HealthState {
    val nm = ctx.getSystemService(NotificationManager::class.java)
    val channelOff = nm.getNotificationChannel("parking")?.importance == NotificationManager.IMPORTANCE_NONE
    val notifOk = ctx.granted(Manifest.permission.POST_NOTIFICATIONS) && nm.areNotificationsEnabled() && !channelOff
    val fine = ctx.granted(Manifest.permission.ACCESS_FINE_LOCATION)
    val coarse = ctx.granted(Manifest.permission.ACCESS_COARSE_LOCATION)
    val bg = ctx.granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    val bt = ctx.granted(Manifest.permission.BLUETOOTH_CONNECT)
    val battery = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    return HealthState(listOf(
        HealthItem(HealthKey.Notify, "알림", "주차 층을 묻는 알림",
            when { notifOk -> "허용됨"; channelOff -> "주차 알림 채널 꺼짐"; else -> "허용 안 됨" }, notifOk, R.drawable.picto_bell),
        HealthItem(HealthKey.Location, "위치 · 항상 허용", "출근길에 회사 도착을 지상에서 기록",
            when {
                fine && bg -> "항상 허용 · 정확한 위치"
                coarse && !fine -> "대략적 위치만 허용됨"
                fine -> "앱 사용 중에만 허용됨"
                else -> "허용 안 됨"
            }, fine && bg, R.drawable.picto_pin_radius),
        HealthItem(HealthKey.Bluetooth, "근처 기기 (블루투스)", "차 연결 끊김 감지", if (bt) "허용됨" else "허용 안 됨", bt, R.drawable.picto_car_signal),
        HealthItem(HealthKey.Battery, "배터리 · 제한 없음", "삼성 절전이 이벤트를 막지 않게", if (battery) "제한 없음" else "최적화됨 (제한될 수 있음)",
            battery, R.drawable.picto_battery),
    ))
}

/** 화면에 돌아올 때마다 다시 확인한다 (설정 앱에서 바꾸고 돌아오는 경우) */
@Composable
fun rememberHealth(): HealthState {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    return remember(tick) { checkHealth(ctx) }
}

private val logFmt = DateTimeFormatter.ofPattern("MM.dd HH:mm")

@SuppressLint("BatteryLife")
@Composable
fun HealthScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val fonts = LocalFonts.current
    val scope = rememberCoroutineScope()
    val health = rememberHealth()
    val events by remember { AppDb.get(ctx).dao().eventsFlow(10) }.collectAsState(initial = emptyList())
    val multi = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    val single = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun openAppSettings() = ctx.startActivity(
        Intent(SysSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))

    fun fix(key: HealthKey) {
        when (key) {
            HealthKey.Notify ->
                if (!ctx.granted(Manifest.permission.POST_NOTIFICATIONS)) single.launch(Manifest.permission.POST_NOTIFICATIONS)
                else ctx.startActivity(Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName))
            HealthKey.Location ->
                if (!CompanyFence.hasFine(ctx)) multi.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                else runCatching { single.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }.onFailure { openAppSettings() }
            HealthKey.Bluetooth -> single.launch(Manifest.permission.BLUETOOTH_CONNECT)
            HealthKey.Battery -> runCatching {
                ctx.startActivity(Intent(SysSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
            }.onFailure { openAppSettings() }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TopBar("상태 점검", onBack)
        Text("자동 알림이 뜨려면 아래 네 가지가 모두 필요해요. 하나라도 빠지면 위젯 버튼만 동작합니다.",
            color = C.Sub, fontSize = 14.sp, lineHeight = 22.sp)

        Column(Modifier.fillMaxWidth().background(C.Card, RoundedCornerShape(6.dp)).padding(horizontal = 16.dp)) {
            health.items.forEachIndexed { i, it ->
                Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(it.icon), null, Modifier.size(40.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(it.title, color = C.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(it.purpose, color = C.Sub, fontSize = 12.sp)
                        Text(it.state, color = if (it.ok) C.Green else C.Red, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (!it.ok) {
                        Box(
                            Modifier.height(40.dp).background(C.Red, RoundedCornerShape(4.dp)).clickable { fix(it.key) }.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("해결하기", color = C.Card, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                if (i < health.items.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line2))
            }
        }

        Column(
            Modifier.fillMaxWidth().border(2.dp, C.Line, RoundedCornerShape(6.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MonoLabel("최근 동작 기록")
            if (events.isEmpty()) Text("아직 기록이 없어요", color = C.Sub, fontSize = 13.sp)
            for (e in events) {
                Row {
                    Text(Repo.millisToLocal(e.at).format(logFmt), color = C.Sub, fontSize = 12.sp, fontFamily = fonts.mono)
                    Spacer(Modifier.size(10.dp))
                    Text(e.msg, color = C.Ink, fontSize = 13.sp)
                }
            }
        }

        PaperButton("시험 알림 보내기", filled = false) {
            scope.launch { ParkingNotifier.ask(ctx, ParkingNotifier.TEST_RECORD, System.currentTimeMillis()) }
        }
        Text("시험 알림의 층 버튼은 기록을 남기지 않아요.", color = C.Sub, fontSize = 12.sp)
    }
}
