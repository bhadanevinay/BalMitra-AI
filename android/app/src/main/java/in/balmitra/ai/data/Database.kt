package `in`.balmitra.ai.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val nickname: String,
    val standard: Int,
    val language: String,
    val avatar: String,
)

@Entity(tableName = "lessons", indices = [Index("profileId"), Index("expiresAt")])
data class LessonEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val key: String,
    val action: String,
    val content: String,
    val createdAt: Long,
    val expiresAt: Long,
    val score: Int? = null,
    val audioStatus: String = "native",
)

@Entity(tableName = "usage", primaryKeys = ["profileId", "day"])
data class UsageEntity(
    val profileId: String,
    val day: Long,
    val count: Int,
    val images: Int,
    val lastAt: Long,
)

@Dao
interface LearningDao {
    @Query("SELECT * FROM profiles ORDER BY rowid") fun profiles(): Flow<List<ProfileEntity>>
    @Query("SELECT * FROM profiles ORDER BY rowid") suspend fun profilesOnce(): List<ProfileEntity>
    @Query("SELECT * FROM profiles WHERE id = :id") suspend fun profile(id: String): ProfileEntity?
    @Upsert suspend fun putProfile(profile: ProfileEntity)
    @Query("DELETE FROM profiles WHERE id = :id") suspend fun deleteProfile(id: String)

    @Query("SELECT * FROM lessons ORDER BY createdAt DESC") fun lessons(): Flow<List<LessonEntity>>
    @Query("SELECT * FROM lessons WHERE id = :id") suspend fun lesson(id: String): LessonEntity?
    @Query("SELECT * FROM lessons WHERE profileId = :profileId AND `key` = :key AND action = :action AND expiresAt > :now ORDER BY createdAt DESC LIMIT 1")
    suspend fun cached(profileId: String, key: String, action: String, now: Long): LessonEntity?
    @Upsert suspend fun putLesson(lesson: LessonEntity)
    @Query("DELETE FROM lessons WHERE id = :id") suspend fun deleteLesson(id: String)
    @Query("DELETE FROM lessons WHERE profileId = :id") suspend fun deleteProfileLessons(id: String)
    @Query("DELETE FROM usage WHERE profileId = :id") suspend fun deleteProfileUsage(id: String)
    @Query("DELETE FROM lessons WHERE expiresAt <= :now") suspend fun expire(now: Long)

    @Query("SELECT * FROM usage WHERE profileId = :id AND day = :day") suspend fun usage(id: String, day: Long): UsageEntity?
    @Query("SELECT COALESCE(SUM(count), 0) FROM usage WHERE day = :day") suspend fun parentCount(day: Long): Int
    @Upsert suspend fun putUsage(usage: UsageEntity)
    @Query("DELETE FROM usage WHERE day < :day") suspend fun expireUsage(day: Long)

    @Query("DELETE FROM profiles") suspend fun clearProfiles()
    @Query("DELETE FROM lessons") suspend fun clearLessons()
    @Query("DELETE FROM usage") suspend fun clearUsage()
}

@Database(entities = [ProfileEntity::class, LessonEntity::class, UsageEntity::class], version = 2, exportSchema = false)
abstract class LearningDatabase : RoomDatabase() {
    abstract fun learning(): LearningDao
}
