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

    /**
     * 차 연결이 끊김 = 주차. 층이 비어 있는 새 주차권을 끊고 id 를 돌려준다.
     * 오늘 아직 층을 안 고른 주차권이 있으면 그것을 다시 쓴다 (끊김이 여러 번 와도 한 장).
     */
    suspend fun onCarParked(context: Context, at: Long, arrivedAt: Long? = null, ground: Float? = null, groundSamples: Int = 0): Long {
        val dao = AppDb.get(context).dao()
        val last = dao.latest()
        val samples = if (ground != null) mergeSamples(null, ground = groundSamples) else null
        return if (last != null && last.date == today() && last.floor == null && last.btReconnectAt == null) {
            dao.update(last.copy(btDisconnectAt = at, arrivedAt = arrivedAt ?: last.arrivedAt,
                pGround = ground ?: last.pGround, pGroundAt = if (ground != null) arrivedAt else last.pGroundAt,
                pSamples = if (ground != null) mergeSamples(last.pSamples, ground = groundSamples) else last.pSamples))
            last.id
        } else {
            dao.insert(ParkingRecord(date = today(), btDisconnectAt = at, arrivedAt = arrivedAt,
                pGround = ground, pGroundAt = if (ground != null) arrivedAt else null, pSamples = samples))
        }
    }

    suspend fun saveParkedPressure(context: Context, id: Long, hPa: Float?, samples: Int, at: Long) {
        if (hPa == null) return
        val dao = AppDb.get(context).dao()
        val r = dao.byId(id) ?: return
        dao.update(r.copy(pParked = hPa, pParkedAt = at, pSamples = mergeSamples(r.pSamples, parked = samples)))
    }

    /**
     * 차에 다시 탐 = 출차. 오늘 층을 기록한 주차권이 진행 중이면 "지난 기록"으로 바꾸고 id 를 돌려준다.
     * 층을 안 고른 빈 주차권은 지운다 (주차가 아니었던 짧은 정차).
     */
    suspend fun onCarReturned(context: Context, at: Long): Long? {
        val dao = AppDb.get(context).dao()
        val last = dao.latest() ?: return null
        if (last.date != today() || last.btReconnectAt != null) return null
        if (last.floor == null) {
            dao.delete(last)
            return null
        }
        dao.update(last.copy(btReconnectAt = at))
        return last.id
    }

    suspend fun saveReturnPressure(context: Context, id: Long, hPa: Float?, samples: Int, at: Long) {
        if (hPa == null) return
        val dao = AppDb.get(context).dao()
        val r = dao.byId(id) ?: return
        dao.update(r.copy(pReturn = hPa, pReturnAt = at, pSamples = mergeSamples(r.pSamples, ret = samples)))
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
