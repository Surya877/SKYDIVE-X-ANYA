package com.example.data_layer

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "voice_evaluations")
data class VoiceEvaluationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val voiceId: String,
    val voiceDisplayName: String,
    val presetName: String,
    val sampleTitle: String,
    val naturalness: Int,
    val clarity: Int,
    val warmth: Int,
    val intonation: Int,
    val consistency: Int,
    val measuredLatencyMs: Long,
    val totalDurationMs: Long,
    val createdAtMillis: Long = System.currentTimeMillis(),
) {
    val averageScore: Float
        get() = (naturalness + clarity + warmth + intonation + consistency) / 5f
}

@Dao
interface VoiceEvaluationDao {
    @Query("SELECT * FROM voice_evaluations ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<VoiceEvaluationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(evaluation: VoiceEvaluationEntity)

    @Query("DELETE FROM voice_evaluations WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Database(
    entities = [VoiceEvaluationEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class SkydiveLocalDatabase : RoomDatabase() {
    abstract fun voiceEvaluationDao(): VoiceEvaluationDao

    companion object {
        @Volatile
        private var INSTANCE: SkydiveLocalDatabase? = null

        fun getInstance(context: Context): SkydiveLocalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SkydiveLocalDatabase::class.java,
                    "skydive_anya_local.db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class VoiceEvaluationRepository(private val dao: VoiceEvaluationDao) {
    val evaluations: Flow<List<VoiceEvaluationEntity>> = dao.observeAll()

    suspend fun saveEvaluation(evaluation: VoiceEvaluationEntity) {
        dao.insert(evaluation)
    }

    suspend fun deleteEvaluation(id: Long) {
        dao.deleteById(id)
    }
}
