package app.cheungcheung.data

import android.content.Context
import android.util.Log
import androidx.room.Entity
import androidx.room.PrimaryKey

/** 상태 점검 화면의 "최근 동작 기록". 최근 50개만 남긴다. */
@Entity(tableName = "event_log")
data class EventLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val msg: String,
)

object Events {
    suspend fun log(context: Context, msg: String) {
        Log.i("Cheungcheung", msg)
        val dao = AppDb.get(context).dao()
        dao.insertEvent(EventLog(at = System.currentTimeMillis(), msg = msg))
        dao.trimEvents(50)
    }
}
