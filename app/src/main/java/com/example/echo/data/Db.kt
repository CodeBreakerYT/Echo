package com.example.echo.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val addedAt: Long,
    val plays: Int = 0,
    val totalListenedMs: Long = 0,
    val lastPlayedAt: Long = 0,
)

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val path: String,
    val createdAt: Long,
    val durationMs: Long,
    val tags: String = "",
    val notes: String = "",
)

@Entity(tableName = "play_events")
data class PlayEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackUri: String,
    val playedAt: Long,
    val listenedMs: Long,
)

@Dao
interface EchoDao {
    @Insert suspend fun insertEvent(e: PlayEvent)
    @Query("SELECT * FROM play_events ORDER BY playedAt DESC") fun events(): Flow<List<PlayEvent>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTrack(t: TrackEntity): Long
    @Query("SELECT * FROM tracks ORDER BY addedAt DESC") fun tracks(): Flow<List<TrackEntity>>
    @Query("UPDATE tracks SET plays = plays + 1, lastPlayedAt = :t WHERE uri = :uri") suspend fun registerPlay(uri: String, t: Long)
    @Query("UPDATE tracks SET totalListenedMs = totalListenedMs + :ms WHERE uri = :uri") suspend fun addListened(uri: String, ms: Long)
    @Query("DELETE FROM tracks WHERE uri = :uri") suspend fun deleteTrack(uri: String)

    @Query("SELECT * FROM recordings ORDER BY createdAt DESC") fun recordings(): Flow<List<RecordingEntity>>
    @Insert suspend fun insertRecording(r: RecordingEntity): Long
    @Update suspend fun updateRecording(r: RecordingEntity)
    @Delete suspend fun deleteRecording(r: RecordingEntity)
}

@Database(entities = [TrackEntity::class, RecordingEntity::class, PlayEvent::class], version = 2, exportSchema = false)
abstract class EchoDb : RoomDatabase() {
    abstract fun dao(): EchoDao

    companion object {
        fun create(ctx: Context): EchoDb =
            Room.databaseBuilder(ctx, EchoDb::class.java, "echo.db")
                .addMigrations(object : androidx.room.migration.Migration(1, 2) {
                    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `play_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trackUri` TEXT NOT NULL, `playedAt` INTEGER NOT NULL, `listenedMs` INTEGER NOT NULL)")
                    }
                }).build()
    }
}
