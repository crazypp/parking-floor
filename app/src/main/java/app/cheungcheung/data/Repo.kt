package app.cheungcheung.data

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 층 개수, 이름, 잉크 색. 설정 화면이 생기면 DataStore 로 옮긴다. */
object Floors {
    const val COUNT = 7
    fun name(floor: Int) = "B$floor"

    /** 라이트 테마 잉크 (디자인 시안 그대로) */
    val ink = intArrayOf(0xFFC8402A.toInt(), 0xFFA8740A.toInt(), 0xFF2F7D46.toInt(), 0xFF13708A.toInt(),
        0xFF2C4A97.toInt(), 0xFF74469A.toInt(), 0xFF7B4B2E.toInt())
    /** 다크 테마 잉크 */
    val inkDark = intArrayOf(0xFFF07A5E.toInt(), 0xFFE0A93A.toInt(), 0xFF5FB878.toInt(), 0xFF4FB3CC.toInt(),
        0xFF8AA2E6.toInt(), 0xFFB58BD9.toInt(), 0xFFC99470.toInt())
}

/** 위젯·앱이 그리는 현재 주차권 상태 */
data class TicketState(
    val record: ParkingRecord?,
    /** 오늘 기록이고 아직 퇴근(재연결) 전 */
    val active: Boolean,
) {
    val floor: Int? get() = record?.floor
}

object Repo {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    fun today(): String = LocalDate.now(zone).toString()

    fun stateOf(r: ParkingRecord?): TicketState =
        TicketState(r, r != null && r.floor != null && r.date == today() && r.btReconnectAt == null)

    suspend fun current(context: Context): TicketState = stateOf(AppDb.get(context).dao().latest())

    /**
     * 층 기록. 오늘의 진행 중인 레코드가 있으면 층·시각만 바꾸고, 없으면 새 주차권을 끊는다.
     * 반환값: 레코드 id
     */
    suspend fun recordFloor(context: Context, floor: Int, source: String): Long {
        val dao = AppDb.get(context).dao()
        val now = System.currentTimeMillis()
        val last = dao.latest()
        val reuse = last != null && last.date == today() && last.btReconnectAt == null
        return if (reuse) {
            dao.update(last.copy(floor = floor, recordedAt = now, source = source))
            last.id
        } else {
            dao.insert(ParkingRecord(date = today(), floor = floor, recordedAt = now, source = source))
        }
    }

    suspend fun savePressureAtRecord(context: Context, id: Long, hPa: Float?, samples: Int) {
        if (hPa == null) return
        val dao = AppDb.get(context).dao()
        val r = dao.byId(id) ?: return
        dao.update(r.copy(pAtRecord = hPa, pSamples = mergeSamples(r.pSamples, record = samples)))
    }

    private fun mergeSamples(old: String?, ground: Int? = null, parked: Int? = null, record: Int? = null, ret: Int? = null): String {
        val p = (old ?: ",,,").split(",").toMutableList().also { while (it.size < 4) it.add("") }
        ground?.let { p[0] = it.toString() }
        parked?.let { p[1] = it.toString() }
        record?.let { p[2] = it.toString() }
        ret?.let { p[3] = it.toString() }
        return p.joinToString(",")
    }

    fun millisToLocal(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone)
}
