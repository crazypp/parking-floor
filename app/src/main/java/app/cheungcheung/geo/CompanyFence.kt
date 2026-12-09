package app.cheungcheung.geo

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.util.Log
import app.cheungcheung.data.AppSettings
import app.cheungcheung.data.Events
import app.cheungcheung.data.Settings
import app.cheungcheung.sensor.Pressure
import app.cheungcheung.widget.TAG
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
    /** 지오펜스 기록이 없을 때 마지막 위치를 믿는 시간 */
    private const val LAST_LOCATION_MAX_AGE_MS = 15 * 60_000L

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

    /**
     * 지금 회사 근처인가. true / false / null(알 수 없음 → 알림을 띄우는 쪽으로).
     * 1) 60분 안에 지오펜스 진입 2) 15분 안의 마지막 위치 3) 모름
     */
    @SuppressLint("MissingPermission")
    suspend fun isNearCompany(ctx: Context, s: AppSettings, now: Long): Boolean? {
        if (!s.hasCompany) return null
        s.arrivedAt?.let { if (now - it in 0..ARRIVAL_VALID_MS) return true }
        if (!hasFine(ctx)) return null
        val last = withTimeoutOrNull(2000) {
            runCatching { LocationServices.getFusedLocationProviderClient(ctx).lastLocation.await() }.getOrNull()
        } ?: return null
        if (now - last.time > LAST_LOCATION_MAX_AGE_MS) return null
        val d = FloatArray(1)
        Location.distanceBetween(last.latitude, last.longitude, s.companyLat!!, s.companyLng!!, d)
        Log.i(TAG, "near check: last location ${d[0].toInt()}m (acc ${last.accuracy.toInt()}m)")
        return d[0] <= s.companyRadius + last.accuracy
    }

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
