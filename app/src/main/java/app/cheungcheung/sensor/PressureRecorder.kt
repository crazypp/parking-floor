package app.cheungcheung.sensor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.cheungcheung.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 층 버튼을 누른 순간의 기압을 따로 잰다.
 * 위젯 버튼 처리는 차례대로 실행되므로, 그 안에서 3초씩 기다리면 다음 버튼이 밀린다.
 * 그래서 기록은 바로 끝내고 측정은 이 수신기에 맡긴다. 연달아 누르면 진행 중인 측정 하나만 남긴다.
 */
class PressureRecorder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, 0)
        if (id <= 0 || !running.compareAndSet(false, true)) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val (hPa, n) = Pressure.sample(context)
                Repo.savePressureAtRecord(context, id, hPa, n)
            } finally {
                running.set(false)
                pending.finish()
            }
        }
    }

    companion object {
        private const val EXTRA_ID = "id"
        private val running = AtomicBoolean(false)

        fun request(context: Context, recordId: Long) {
            context.sendBroadcast(Intent(context, PressureRecorder::class.java).putExtra(EXTRA_ID, recordId))
        }
    }
}
