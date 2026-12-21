package app.cheungcheung.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.DeleteColumn
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.AutoMigrationSpec
import android.content.Context
import kotlinx.coroutines.flow.Flow

/**
 * 주차 한 번 = 레코드 한 장 (주차권 No. = id).
 * 시각은 epoch millis. 아직 모르는 값은 null.
 */
@Entity(tableName = "parking_record")
data class ParkingRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 주차한 날짜 yyyy-MM-dd (로컬) */
    val date: String,
    /** 1 = B1 … 7 = B7. 아직 안 골랐으면 null */
    val floor: Int? = null,
    val recordedAt: Long? = null,
    /** widget / notification / app */
    val source: String? = null,
    val arrivedAt: Long? = null,
    val btDisconnectAt: Long? = null,
    val btReconnectAt: Long? = null,
)

@Dao
interface ParkingDao {
    @Query("SELECT * FROM parking_record ORDER BY id DESC LIMIT 1")
    suspend fun latest(): ParkingRecord?

    @Query("SELECT * FROM parking_record ORDER BY id DESC LIMIT 1")
    fun latestFlow(): Flow<ParkingRecord?>

    @Query("SELECT * FROM parking_record WHERE floor IS NOT NULL ORDER BY id DESC LIMIT :limit")
    fun historyFlow(limit: Int): Flow<List<ParkingRecord>>

    @Query("SELECT * FROM parking_record WHERE id = :id")
    suspend fun byId(id: Long): ParkingRecord?

    @Insert
    suspend fun insert(r: ParkingRecord): Long

    @Update
    suspend fun update(r: ParkingRecord)

    @Delete
    suspend fun delete(r: ParkingRecord)

    @Query("SELECT * FROM parking_record ORDER BY id")
    suspend fun all(): List<ParkingRecord>

    @Query("DELETE FROM parking_record")
    suspend fun deleteAll()

    @Insert
    suspend fun insertEvent(e: EventLog)

    @Query("DELETE FROM event_log WHERE id NOT IN (SELECT id FROM event_log ORDER BY id DESC LIMIT :keep)")
    suspend fun trimEvents(keep: Int)

    @Query("SELECT * FROM event_log ORDER BY id DESC LIMIT :limit")
    fun eventsFlow(limit: Int): Flow<List<EventLog>>
}

/** v3: 기압 기능을 빼면서 기압 열을 지운다 (층·시각 기록은 그대로) */
@DeleteColumn.Entries(
    DeleteColumn(tableName = "parking_record", columnName = "pGround"),
    DeleteColumn(tableName = "parking_record", columnName = "pGroundAt"),
    DeleteColumn(tableName = "parking_record", columnName = "pParked"),
    DeleteColumn(tableName = "parking_record", columnName = "pParkedAt"),
    DeleteColumn(tableName = "parking_record", columnName = "pAtRecord"),
    DeleteColumn(tableName = "parking_record", columnName = "pReturn"),
    DeleteColumn(tableName = "parking_record", columnName = "pReturnAt"),
    DeleteColumn(tableName = "parking_record", columnName = "pSamples"),
)
class DropPressure : AutoMigrationSpec

@Database(
    entities = [ParkingRecord::class, EventLog::class],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3, spec = DropPressure::class)],
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): ParkingDao

    companion object {
        @Volatile private var instance: AppDb? = null

        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "cheungcheung.db")
                .build().also { instance = it }
        }
    }
}
