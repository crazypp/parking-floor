package app.cheungcheung.export

import android.content.Context
import android.net.Uri
import app.cheungcheung.data.AppDb
import app.cheungcheung.data.Repo
import app.cheungcheung.data.Settings
import java.time.format.DateTimeFormatter

/**
 * 주차 기록을 CSV 로 내보낸다 (분석용: 층과 기압 차이의 관계 보기).
 * 엑셀에서 한글이 깨지지 않게 UTF-8 BOM 을 붙인다. 반환값: 기록 수
 */
object CsvExport {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private fun t(ms: Long?) = ms?.let { Repo.millisToLocal(it).format(fmt) } ?: ""
    private fun p(v: Float?) = v?.let { "%.2f".format(it) } ?: ""

    suspend fun write(context: Context, uri: Uri): Int {
        val rows = AppDb.get(context).dao().all()
        val spec = Settings.get(context).floors
        val header = listOf(
            "id", "date", "floor", "floor_name", "recorded_at", "source", "arrived_at", "bt_disconnect_at", "bt_reconnect_at",
            "p_ground", "p_ground_at", "p_parked", "p_parked_at", "p_at_record", "p_return", "p_return_at", "p_samples",
            "d_parked_minus_ground",
        )
        val sb = StringBuilder("\uFEFF").append(header.joinToString(",")).append("\n")
        for (r in rows) {
            val d = if (r.pParked != null && r.pGround != null) "%.2f".format(r.pParked - r.pGround) else ""
            sb.append(listOf(
                r.id.toString(), r.date, r.floor?.toString() ?: "", "\"" + (r.floor?.let { spec.name(it) } ?: "").replace("\"", "\"\"") + "\"",
                t(r.recordedAt), r.source ?: "", t(r.arrivedAt), t(r.btDisconnectAt), t(r.btReconnectAt),
                p(r.pGround), t(r.pGroundAt), p(r.pParked), t(r.pParkedAt), p(r.pAtRecord), p(r.pReturn), t(r.pReturnAt),
                "\"" + (r.pSamples ?: "") + "\"", d,
            ).joinToString(",")).append("\n")
        }
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(sb.toString().toByteArray(Charsets.UTF_8)) }
        return rows.size
    }
}
