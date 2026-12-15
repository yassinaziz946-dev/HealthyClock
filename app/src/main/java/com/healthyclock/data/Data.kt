package com.healthyclock.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** times = "08:00,20:00"; daysMask bit0=Sunday..bit6=Saturday; endDate=0 means ongoing. */
@Entity
data class Medicine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String, val dose: String, val times: String,
    val daysMask: Int = 127, val endDate: Long = 0L
)

/** status: PENDING | TAKEN | MISSED */
@Entity
data class DoseLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medId: Long, val medName: String, val dose: String,
    val scheduledAt: Long, val status: String = "PENDING", val confirmedAt: Long = 0
)

@Dao
interface MedDao {
    @Query("SELECT * FROM Medicine ORDER BY name") fun medicines(): Flow<List<Medicine>>
    @Query("SELECT * FROM Medicine") suspend fun allMedicines(): List<Medicine>
    @Query("SELECT * FROM Medicine WHERE id=:id") suspend fun medicine(id: Long): Medicine?
    @Insert suspend fun insert(m: Medicine): Long
    @Update suspend fun update(m: Medicine)
    @Query("DELETE FROM Medicine WHERE id=:id") suspend fun deleteMedicine(id: Long)
    @Insert suspend fun insertLog(l: DoseLog): Long
    @Query("SELECT * FROM DoseLog WHERE id=:id") suspend fun log(id: Long): DoseLog?
    @Query("SELECT * FROM DoseLog WHERE medId=:medId AND scheduledAt=:at LIMIT 1") suspend fun logAt(medId: Long, at: Long): DoseLog?
    @Query("UPDATE DoseLog SET status=:s, confirmedAt=:c WHERE id=:id") suspend fun setStatus(id: Long, s: String, c: Long)
    @Query("SELECT * FROM DoseLog ORDER BY scheduledAt DESC") fun logs(): Flow<List<DoseLog>>
}

@Database(entities = [Medicine::class, DoseLog::class], version = 1, exportSchema = false)
abstract class DB : RoomDatabase() {
    abstract fun dao(): MedDao
    companion object {
        @Volatile private var inst: DB? = null
        fun get(c: Context): DB = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, DB::class.java, "healthyclock.db").build().also { inst = it }
        }
    }
}
