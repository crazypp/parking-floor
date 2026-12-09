package app.cheungcheung.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.delay

/**
 * 기압계를 [durationMs] 동안만 켜서 읽고 중앙값(hPa)을 돌려준다. 계속 측정하지 않는다.
 * 기압계가 없거나 값이 없으면 (null, 0).
 */
object Pressure {
    suspend fun sample(context: Context, durationMs: Long = 3000): Pair<Float?, Int> {
        val sm = context.getSystemService(SensorManager::class.java) ?: return null to 0
        val sensor = sm.getDefaultSensor(Sensor.TYPE_PRESSURE) ?: return null to 0
        val values = ArrayList<Float>()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                synchronized(values) { values.add(e.values[0]) }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        try {
            delay(durationMs)
        } finally {
            sm.unregisterListener(listener)
        }
        val v = synchronized(values) { values.sorted() }
        if (v.isEmpty()) return null to 0
        val median = if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2f
        return (Math.round(median * 100) / 100f) to v.size
    }
}
