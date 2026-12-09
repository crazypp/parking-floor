package app.cheungcheung.sensor

import android.content.Context
import app.cheungcheung.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 층 버튼을 누른 순간의 기압을 앱 안 백그라운드에서 잰다.
 * 위젯 버튼 처리와 브로드캐스트는 앱마다 차례대로 전달되므로, 그 안에서(goAsync 포함) 3초를 붙잡고 있으면
 * 다음 버튼이 밀린다. 그래서 기록은 바로 끝내고 측정은 브로드캐스트와 무관한 코루틴으로 돌린다.
 * 연달아 누르면 진행 중인 측정 하나만 남긴다 (같은 주차 기록에 저장된다).
 */
object PressureRecorder {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = AtomicBoolean(false)

    fun request(context: Context, recordId: Long) {
        if (recordId <= 0 || !running.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            try {
                val (hPa, n) = Pressure.sample(app)
                Repo.savePressureAtRecord(app, recordId, hPa, n)
            } finally {
                running.set(false)
            }
        }
    }
}
