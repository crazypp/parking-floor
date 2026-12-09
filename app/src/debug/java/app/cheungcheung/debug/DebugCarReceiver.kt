package app.cheungcheung.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.cheungcheung.bt.CarEvents
import app.cheungcheung.data.Settings
import app.cheungcheung.geo.CompanyFence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * adb shell am broadcast -a app.cheungcheung.DEBUG_CAR -n app.cheungcheung/.debug.DebugCarReceiver
 *     --ez connected false [--ez force true]
 * 등록한 차 주소로 연결/끊김을 처리한다. force 면 출근 시간대·회사 근처 조건을 무시한다.
 * --ez arrive true 이면 회사 지오펜스 진입을 흉내 낸다.
 */
class DebugCarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra("arrive", false)) {
            val p = goAsync()
            CoroutineScope(Dispatchers.Default).launch { try { CompanyFence.onEnter(context) } finally { p.finish() } }
            return
        }
        val connected = intent.getBooleanExtra("connected", false)
        val force = intent.getBooleanExtra("force", false)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val car = Settings.get(context).carAddress ?: return@launch
                CarEvents.handle(context, car, connected, force)
            } finally {
                pending.finish()
            }
        }
    }
}
