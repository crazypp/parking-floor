package app.cheungcheung.bt

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.cheungcheung.data.Events
import app.cheungcheung.data.Repo
import app.cheungcheung.data.Settings
import app.cheungcheung.geo.CompanyFence
import app.cheungcheung.notify.ParkingNotifier
import app.cheungcheung.sensor.Pressure
import app.cheungcheung.widget.TAG
import app.cheungcheung.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * 차 블루투스 연결/끊김. 매니페스트에 등록돼 이벤트 때만 깨어나고 바로 끝난다 (상주 없음).
 * ACL_CONNECTED / ACL_DISCONNECTED 는 암시적 브로드캐스트 제한의 예외 항목이다.
 */
class BtReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val connected = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            else -> return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                CarEvents.handle(context, device.address, connected, force = false)
            } finally {
                pending.finish()
            }
        }
    }
}

object CarEvents {
    /**
     * [force] 는 테스트용: 출근 시간대·요일 조건을 무시한다.
     */
    suspend fun handle(context: Context, address: String, connected: Boolean, force: Boolean) {
        val s = Settings.get(context)
        if (s.carAddress == null || !s.carAddress.equals(address, ignoreCase = true)) return
        val now = System.currentTimeMillis()
        if (connected) onConnected(context, now, s.fadeOnReconnect, force) else onDisconnected(context, now, force)
    }

    private suspend fun onDisconnected(context: Context, now: Long, force: Boolean) {
        val s = Settings.get(context)
        CompanyFence.disarm(context)
        val commute = s.isCommuteTime(LocalDateTime.now())
        Log.i(TAG, "car disconnected commute=$commute force=$force notify=${s.notifyEnabled}")
        if (!(commute || force) || !s.notifyEnabled) {
            Events.log(context, "차 연결 끊김 · 출근 시간대 아님")
            return
        }
        val (near, why) = CompanyFence.isNearCompany(context, s, now)
        if (near == false && !force) {
            Events.log(context, "차 연결 끊김 · 회사 근처 아님 ($why)")
            return
        }
        Events.log(context, "차 연결 끊김 · " + when (near) { true -> "회사 근처"; null -> "위치 모름"; false -> "시험" } + " ($why) · 알림 보냄")
        val arrived = s.arrivedAt?.takeIf { now - it in 0..CompanyFence.ARRIVAL_VALID_MS }
        val id = Repo.onCarParked(context, now, arrived,
            if (arrived != null) s.groundPressure else null, s.groundSamples)
        ParkingNotifier.ask(context, id, now)
        ParkingNotifier.scheduleReminder(context, id, s.remindMinutes)
        Widgets.refresh(context)
        val (hPa, n) = Pressure.sample(context)
        Log.i(TAG, "parked pressure id=$id hPa=$hPa samples=$n")
        Repo.saveParkedPressure(context, id, hPa, n, now)
    }

    private suspend fun onConnected(context: Context, now: Long, fade: Boolean, force: Boolean) {
        ParkingNotifier.cancelAsk(context)
        val s = Settings.get(context)
        if (force || s.isArmTime(LocalDateTime.now())) CompanyFence.arm(context, s)
        if (!fade) return
        val id = Repo.onCarReturned(context, now)
        Log.i(TAG, "car connected, returned id=$id")
        if (id != null) Events.log(context, "차 다시 연결 · 지난 기록으로")
        Widgets.refresh(context)
        if (id != null) {
            val (hPa, n) = Pressure.sample(context)
            Repo.saveReturnPressure(context, id, hPa, n, now)
        }
    }
}
