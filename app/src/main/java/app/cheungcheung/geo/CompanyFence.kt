package app.cheungcheung.geo

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.SystemClock
import android.util.Log
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.Events
import app.cheungcheung.data.Settings
import app.cheungcheung.sensor.Pressure
import app.cheungcheung.widget.TAG
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 회사 지오펜스. 출근길에 차가 연결될 때만 등록하고, 연결이 끊기면 해제한다.
 * 그 사이(보통 30~60분)만 Play 서비스가 기지국·Wi-Fi 위주로 위치를 본다.
 */
object CompanyFence {
    private const val FENCE_ID = "company"
    /** 진입 뒤 이 시간 안에 차 연결이 끊기면 회사에 주차한 것으로 본다 */
    const val ARRIVAL_VALID_MS = 60 * 60_000L
    /** 마지막 위치가 이보다 오래됐으면 끊긴 그 자리에서 위치를 새로 받는다 */
    private const val FRESH_FIX_MS = 60_000L
    /** 새 위치를 기다리는 시간 (지하주차장에서는 못 받을 수 있다) */
    private const val CURRENT_FIX_TIMEOUT_MS = 12_000L
    /** 지오펜스 기록이 없을 때 마지막 위치를 쓰는 한도. 넘으면 모름 */
    private const val LAST_LOCATION_MAX_AGE_MS = 15 * 60_000L
    /**
     * 오래된 위치는 그 뒤로 이만큼 달렸을 수 있다고 보고 반경을 넓힌다 (초속 15m ≈ 시속 54km).
     * 지오펜스는 회사로 다가갈수록 위치를 5분 간격으로 보므로, 도착 직전 위치가 1km 넘게 떨어져 있을 수 있다.
     */
    private const val DRIVE_SPEED_MPS = 15f

    fun hasFine(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun hasBackground(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun pendingIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 300, Intent(ctx, GeofenceReceiver::class.java),
        // Play 서비스가 이벤트 정보를 채워 넣으므로 MUTABLE 이어야 한다.
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    @SuppressLint("MissingPermission")
    suspend fun arm(ctx: Context, s: AppSettings) {
        if (!s.hasCompany) return
        if (!hasFine(ctx) || !hasBackground(ctx)) { Log.w(TAG, "fence: location permission missing"); return }
        Settings.setArrived(ctx, null)
        Settings.setGroundPressure(ctx, null, 0)
        val fence = Geofence.Builder()
            .setRequestId(FENCE_ID)
            .setCircularRegion(s.companyLat!!, s.companyLng!!, s.companyRadius.toFloat())
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
            .setNotificationResponsiveness(2 * 60_000)
            .setExpirationDuration(4 * 60 * 60_000L)
            .build()
        val req = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER) // 이미 안이면 바로 도착
            .addGeofence(fence)
            .build()
        runCatching { LocationServices.getGeofencingClient(ctx).addGeofences(req, pendingIntent(ctx)).await() }
            .onSuccess { Events.log(ctx, "출근길 시작 · 회사 지오펜스 켬") }
            .onFailure { Log.w(TAG, "fence arm failed: $it") }
    }

    suspend fun disarm(ctx: Context) {
        runCatching { LocationServices.getGeofencingClient(ctx).removeGeofences(pendingIntent(ctx)).await() }
            .onSuccess { Log.i(TAG, "fence disarmed") }
    }

    /** 지오펜스 진입: 도착 시각과 지상 기압을 기억해 둔다 */
    suspend fun onEnter(ctx: Context) {
        val now = System.currentTimeMillis()
        Settings.setArrived(ctx, now)
        val (hPa, n) = Pressure.sample(ctx)
        Settings.setGroundPressure(ctx, hPa, n)
        Events.log(ctx, "회사 도착 (지상 기압 ${hPa ?: "-"} hPa)")
    }

    /** [near] true / false / null(알 수 없음 → 알림을 띄우는 쪽으로), [why] 는 동작 기록에 남길 근거 */
    data class NearCheck(val near: Boolean?, val why: String)

    /**
     * 지금 회사 근처인가.
     * 1) 60분 안에 지오펜스 진입 2) 1분 안의 위치, 없으면 지금 위치를 새로 받음
     * 3) 못 받으면 15분 안의 마지막 위치를 지난 시간만큼 반경을 넓혀서 4) 모름
     */
    @SuppressLint("MissingPermission")
    suspend fun isNearCompany(ctx: Context, s: AppSettings, now: Long): NearCheck {
        if (!s.hasCompany) return NearCheck(null, "회사 미등록")
        s.arrivedAt?.let { if (now - it in 0..ARRIVAL_VALID_MS) return NearCheck(true, "지오펜스 진입") }
        if (!hasFine(ctx)) return NearCheck(null, "위치 권한 없음")
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        var loc = withTimeoutOrNull(2000) { runCatching { client.lastLocation.await() }.getOrNull() }
        if (loc == null || ageMs(loc) > FRESH_FIX_MS) {
            val cts = CancellationTokenSource()
            val req = CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY) // 지하에서도 Wi-Fi·기지국으로 잡히게
                .setMaxUpdateAgeMillis(FRESH_FIX_MS)
                .setDurationMillis(CURRENT_FIX_TIMEOUT_MS)
                .build()
            val cur = withTimeoutOrNull(CURRENT_FIX_TIMEOUT_MS + 1000) {
                runCatching { client.getCurrentLocation(req, cts.token).await() }.getOrNull()
            }
            if (cur == null) cts.cancel() else loc = cur
        }
        val l = loc ?: return NearCheck(null, "위치 없음")
        val age = ageMs(l)
        if (age > LAST_LOCATION_MAX_AGE_MS) return NearCheck(null, "위치 ${age / 60_000}분 전")
        val d = FloatArray(1)
        Location.distanceBetween(l.latitude, l.longitude, s.companyLat!!, s.companyLng!!, d)
        val slack = l.accuracy + DRIVE_SPEED_MPS * age / 1000f
        val why = "${d[0].toInt()}m · ${age / 1000}초 전 위치 · 허용 ${(s.companyRadius + slack).toInt()}m"
        Log.i(TAG, "near check: $why (acc ${l.accuracy.toInt()}m)")
        return NearCheck(d[0] <= s.companyRadius + slack, why)
    }

    private fun ageMs(l: Location) =
        ((SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000).coerceAtLeast(0)

    /** 회사에서 "지금 위치로 등록": 정확한 위치 한 번 */
    @SuppressLint("MissingPermission")
    suspend fun currentLocation(ctx: Context): Location? {
        if (!hasFine(ctx)) return null
        val cts = CancellationTokenSource()
        return withTimeoutOrNull(20_000) {
            runCatching {
                LocationServices.getFusedLocationProviderClient(ctx)
                    .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
            }.getOrNull()
        }.also { if (it == null) cts.cancel() }
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ev = GeofencingEvent.fromIntent(intent) ?: return
        if (ev.hasError()) { Log.w(TAG, "fence error ${ev.errorCode}"); return }
        if (ev.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try { CompanyFence.onEnter(context) } finally { pending.finish() }
        }
    }
}
