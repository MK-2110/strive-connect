package com.mk.striveconnect.core.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One protocol observation (also used for connection history and GATT errors). */
@Entity(tableName = "observations")
data class Observation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val serviceUuid: String?,
    val characteristicUuid: String?,
    val operation: String,
    val payloadHex: String,
    val payloadLength: Int,
    val gattStatus: Int?,
    /** true only when the data/event was actually reported by the watch/stack at this moment. */
    val verified: Boolean,
    val note: String? = null,
)

@Entity(tableName = "devices")
data class KnownDevice(
    @PrimaryKey val address: String,
    val name: String?,
    val lastRssi: Int,
    val lastSeen: Long,
    val advertisedServices: String,
)

@Dao
interface AppDao {
    @Insert suspend fun insertObservation(o: Observation)
    @Query("SELECT * FROM observations ORDER BY timestamp DESC, id DESC LIMIT :n")
    fun observeRecent(n: Int): Flow<List<Observation>>
    @Query("SELECT * FROM observations WHERE timestamp >= :since ORDER BY timestamp ASC, id ASC")
    suspend fun since(since: Long): List<Observation>
    @Query("SELECT COUNT(*) FROM observations") fun countObservations(): Flow<Int>
    @Query("DELETE FROM observations") suspend fun clearObservations()
    @Upsert suspend fun upsertDevices(d: List<KnownDevice>)
    @Query("SELECT * FROM devices ORDER BY lastSeen DESC") fun observeDevices(): Flow<List<KnownDevice>>
    @Query("DELETE FROM devices") suspend fun clearDevices()
}

@Database(entities = [Observation::class, KnownDevice::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao
}
