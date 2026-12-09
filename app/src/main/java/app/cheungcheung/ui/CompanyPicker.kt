package app.cheungcheung.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings as SysSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.Settings
import app.cheungcheung.geo.CompanyFence
import kotlinx.coroutines.launch

private val Paper = Color(0xFFFBF9F3)
private val InkC = Color(0xFF23221F)
private val SubC = Color(0xFF5E5B53)
private val LineC = Color(0xFFD6CFBE)
private val Green = Color(0xFF2F7D46)
private val Red = Color(0xFFB23A25)

/** 홈 화면의 회사 상태 줄. 누르면 회사 위치 등록 */
@Composable
fun CompanyStatus(mono: FontFamily) {
    val ctx = LocalContext.current
    val s by Settings.flow(ctx).collectAsState(initial = AppSettings())
    var open by remember { mutableStateOf(false) }
    val always = CompanyFence.hasFine(ctx) && CompanyFence.hasBackground(ctx)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { open = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).background(if (s.hasCompany && always) Green else Red, CircleShape))
        Text(
            when {
                !s.hasCompany -> "회사 위치 없음 · 회사에서 눌러서 등록"
                !always -> "위치 권한을 '항상 허용'으로 바꿔 주세요"
                else -> "회사 근처에서만 알림 · 반경 ${s.companyRadius}m"
            },
            color = SubC, fontSize = 13.sp,
        )
    }
    if (open) CompanyDialog(s, mono) { open = false }
}

@Composable
private fun CompanyDialog(s: AppSettings, mono: FontFamily, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var radius by remember { mutableIntStateOf(s.companyRadius) }
    var refresh by remember { mutableIntStateOf(0) }
    val fine = remember(refresh) { CompanyFence.hasFine(ctx) }
    val bg = remember(refresh) { CompanyFence.hasBackground(ctx) }

    val fineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    fun register() = scope.launch {
        busy = true; msg = "위치를 찾는 중…"
        val loc = CompanyFence.currentLocation(ctx)
        if (loc == null) {
            msg = "위치를 못 찾았어요. 지상(건물 밖)에서 다시 시도해 주세요."
        } else {
            Settings.setCompany(ctx, loc.latitude, loc.longitude)
            msg = "등록했어요 · 정확도 ${loc.accuracy.toInt()}m"
        }
        busy = false
    }

    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().background(Paper, RoundedCornerShape(6.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("회사", color = InkC, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                "지하에서는 GPS가 약해요. 출근길에 지상에서 이 반경 안에 들어오면 \"회사 도착\"으로 기록하고, " +
                    "그 뒤에 차에서 내릴 때만 층을 물어봐요. 위치는 이 폰 안에만 저장돼요.",
                color = SubC, fontSize = 13.sp,
            )
            Text(if (s.hasCompany) "등록됨" else "아직 등록 안 됨", color = if (s.hasCompany) Green else Red,
                fontSize = 13.sp, fontWeight = FontWeight.Bold)

            Text("인식 반경", color = SubC, fontSize = 12.sp, fontFamily = mono)
            Row(Modifier.fillMaxWidth().border(2.dp, InkC, RoundedCornerShape(4.dp))) {
                for (r in listOf(150, 300, 500)) {
                    val on = r == radius
                    Box(
                        Modifier.weight(1f).height(44.dp).background(if (on) InkC else Paper)
                            .clickable { radius = r; scope.launch { Settings.setCompanyRadius(ctx, r) } },
                        contentAlignment = Alignment.Center,
                    ) { Text("${r}m", color = if (on) Paper else InkC, fontFamily = mono, fontSize = 14.sp) }
                }
            }

            if (!fine) {
                DialogButton("1. 위치 권한 허용", filled = true) {
                    fineLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            } else {
                DialogButton(if (busy) "찾는 중…" else "지금 위치로 등록", filled = true, enabled = !busy) { register() }
                if (!bg) {
                    Text("출근길에 백그라운드로 도착을 알려면 위치를 '항상 허용'으로 바꿔야 해요.", color = Red, fontSize = 12.sp)
                    DialogButton("2. 위치 '항상 허용'으로 바꾸기", filled = false) {
                        runCatching { bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }.onFailure {
                            ctx.startActivity(Intent(SysSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                        }
                    }
                }
            }
            msg?.let { Text(it, color = InkC, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun DialogButton(label: String, filled: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(50.dp)
            .background(if (filled) InkC else Paper, RoundedCornerShape(4.dp))
            .border(2.dp, InkC, RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (filled) Paper else InkC, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}
