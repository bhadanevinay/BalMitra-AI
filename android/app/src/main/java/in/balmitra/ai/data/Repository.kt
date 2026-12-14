package `in`.balmitra.ai.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.room.withTransaction
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import `in`.balmitra.ai.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.max

val Context.preferences by preferencesDataStore(name = "balmitra_preferences")

class LocalFailure(val key: String) : Exception(key)

private data class ProfilesResponse(val items: List<ServerProfile> = emptyList())
private data class ServerProfile(val id: String, val nickname: String, val standard: Int, val language: String, val avatar: String)
private data class ServerQuizResult(val correct: Int = 0, val total: Int = 3)
private data class ServerLesson(
    val id: String,
    val profileId: String,
    val content: LessonContent,
    val createdAt: Long,
    val expiresAt: Long,
    val quizResult: ServerQuizResult? = null,
    val audioStatus: String? = null,
)
private data class ServerLessonsResponse(val items: List<ServerLesson> = emptyList())
private data class ServerUsageResponse(val remaining: Int = 5, val imageRemaining: Int = 3, val resetsAt: Long = 0)
private data class ServerQuizScoreResponse(val correct: Int = 0, val total: Int = 3)
data class NarrationResult(val source: String, val url: String? = null, val expiresAt: Long = 0L, val reason: String? = null)

class Repository(val context: Context, private val backend: BackendClient? = null) {
    val db = Room.databaseBuilder(context, LearningDatabase::class.java, "balmitra.db")
        .fallbackToDestructiveMigration(true)
        .build()
    val dao = db.learning()
    val gson = Gson()
    val preferences = context.preferences
    val generationLock = Mutex()
    val catalog: List<CatalogItem> by lazy {
        context.assets.open("catalog.json").bufferedReader().use {
            gson.fromJson(it, object : TypeToken<List<CatalogItem>>() {}.type)
        }
    }

    suspend fun pref(key: String, fallback: String = "") = preferences.data.first()[stringPreferencesKey(key)] ?: fallback
    suspend fun setPref(key: String, value: String) {
        preferences.edit { it[stringPreferencesKey(key)] = value }
    }

    suspend fun safeNow(): Long {
        val now = System.currentTimeMillis()
        val last = preferences.data.first()[longPreferencesKey("lastClock")] ?: 0
        if (now + 120_000 < last) throw LocalFailure("offline_clock")
        if (now > last) preferences.edit { it[longPreferencesKey("lastClock")] = max(last, now) }
        return now
    }

    suspend fun cleanup() {
        val now = safeNow()
        dao.expire(now)
        dao.expireUsage((now - LearningPolicy.RETENTION_MS) / 86400000)
        withContext(Dispatchers.IO) {
            val dir = context.cacheDir.resolve("capture")
            if (dir.canonicalFile.parentFile == context.cacheDir.canonicalFile) {
                dir.listFiles()?.filter { now - it.lastModified() > 3600000 }?.forEach { it.delete() }
            }
        }
    }

    // --- Backend-synced production API methods ---

    private fun ServerLesson.toEntity(): LessonEntity {
        val key = "${content.subject}:${LearningPolicy.normalize(content.topic).take(40)}"
        return LessonEntity(
            id = id,
            profileId = profileId,
            key = key,
            action = "explain",
            content = gson.toJson(content),
            createdAt = createdAt,
            expiresAt = expiresAt,
            score = quizResult?.correct,
            audioStatus = audioStatus ?: "native",
        )
    }

    suspend fun syncProfiles(): List<ProfileEntity> {
        val client = backend ?: return dao.profilesOnce()
        val raw = client.get("profiles")
        val list = gson.fromJson(raw, ProfilesResponse::class.java).items.map {
            ProfileEntity(it.id, it.nickname, it.standard, it.language, it.avatar)
        }
        db.withTransaction {
            dao.clearProfiles()
            list.forEach { dao.putProfile(it) }
        }
        return list
    }

    suspend fun createProfileRemote(nickname: String, standard: Int, language: String, avatar: String): ProfileEntity {
        val client = backend ?: return newProfile(standard, language, avatar)
        val body = mapOf("nickname" to nickname.trim(), "standard" to standard.coerceIn(1, 10), "language" to language, "avatar" to avatar)
        val created = gson.fromJson(client.postJson("profiles", body), ServerProfile::class.java)
        val entity = ProfileEntity(created.id, created.nickname, created.standard, created.language, created.avatar)
        dao.putProfile(entity)
        return entity
    }

    suspend fun updateProfileRemote(id: String, nickname: String, standard: Int, language: String, avatar: String): ProfileEntity {
        val client = backend ?: throw LocalFailure("server_unreachable")
        val body = mapOf("nickname" to nickname.trim(), "standard" to standard.coerceIn(1, 10), "language" to language, "avatar" to avatar)
        val updated = gson.fromJson(client.patchJson("profiles/$id", body), ServerProfile::class.java)
        val entity = ProfileEntity(updated.id, updated.nickname, updated.standard, updated.language, updated.avatar)
        dao.putProfile(entity)
        return entity
    }

    suspend fun deleteProfileRemote(id: String) {
        backend?.delete("profiles/$id")
        deleteProfile(id)
    }

    suspend fun syncLessons(profileId: String): List<LessonEntity> {
        val client = backend ?: return emptyList()
        val raw = client.get("lessons?profileId=$profileId")
        val items = gson.fromJson(raw, ServerLessonsResponse::class.java).items.map { it.toEntity() }
        db.withTransaction {
            dao.deleteProfileLessons(profileId)
            items.forEach { dao.putLesson(it) }
        }
        return items
    }

    suspend fun fetchUsage(profileId: String): Pair<Int, Long> {
        val client = backend ?: return remaining(profileId) to ((safeNow() / 86400000 + 1) * 86400000)
        val u = gson.fromJson(client.get("usage?profileId=$profileId"), ServerUsageResponse::class.java)
        return u.remaining to u.resetsAt
    }

    suspend fun generateRemote(
        profileId: String,
        text: String,
        inputType: String = "text",
        action: String = "explain",
        imageBytes: ByteArray? = null,
        stage: (String) -> Unit,
    ): LessonEntity = generationLock.withLock {
        val client = backend ?: return@withLock generate(profileId, text, inputType, action, stage)
        stage("validating")
        val cleanText = if (inputType == "image") LearningPolicy.cleanOcrText(text) else text.trim()
        if (inputType == "image") {
            if (imageBytes == null && cleanText.isBlank()) throw LocalFailure("needs_clearer_image")
        } else if (!LearningPolicy.safeTopic(cleanText)) {
            throw LocalFailure("invalid_topic")
        }
        stage("loading_content")
        val idempotency = UUID.randomUUID().toString()
        val raw = if (imageBytes != null) {
            client.postImage("lessons", profileId, action, cleanText, imageBytes, idempotency)
        } else {
            client.postJson(
                "lessons",
                mapOf("profileId" to profileId, "text" to cleanText, "inputType" to inputType, "action" to action),
                idempotency,
            )
        }
        stage("saving")
        val lesson = gson.fromJson(raw, ServerLesson::class.java).toEntity()
        dao.putLesson(lesson)
        lesson
    }

    suspend fun requestNarrationRemote(profileId: String, lessonId: String): NarrationResult {
        val client = backend ?: return NarrationResult("native", reason = "offline")
        val raw = client.postJson("lessons/$lessonId/narration?profileId=$profileId", emptyMap<String, String>())
        return gson.fromJson(raw, NarrationResult::class.java)
    }

    suspend fun scoreRemote(profileId: String, lessonId: String, answers: Map<String, String>): Int {
        val client = backend ?: return score(lessonId, answers)
        val payload = mapOf("answers" to answers.entries.map { mapOf("questionId" to it.key, "optionId" to it.value) })
        val raw = client.postJson("lessons/$lessonId/quiz-result?profileId=$profileId", payload)
        val result = gson.fromJson(raw, ServerQuizScoreResponse::class.java).correct
        dao.lesson(lessonId)?.let { dao.putLesson(it.copy(score = result)) }
        return result
    }

    suspend fun deleteLessonRemote(profileId: String, lessonId: String) {
        backend?.delete("lessons/$lessonId?profileId=$profileId")
        dao.deleteLesson(lessonId)
    }

    suspend fun deleteAccountRemote() {
        backend?.delete("account")
        clearAll(false)
    }

    // --- Local cache & unit-test methods ---

    suspend fun newProfile(standard: Int, language: String, avatar: String): ProfileEntity = db.withTransaction {
        val profiles = dao.profilesOnce()
        if (profiles.size >= 3) throw LocalFailure("profile_limit")
        val name = listOf("Explorer", "Mitra", "Asha").first { n -> profiles.none { it.nickname == n } }
        ProfileEntity(UUID.randomUUID().toString(), name, standard.coerceIn(1, 10), language, avatar).also { dao.putProfile(it) }
    }

    suspend fun remaining(profileId: String): Int {
        val day = safeNow() / 86400000
        return minOf(5 - (dao.usage(profileId, day)?.count ?: 0), 10 - dao.parentCount(day)).coerceAtLeast(0)
    }

    suspend fun generate(
        profileId: String,
        text: String,
        inputType: String = "text",
        action: String = "explain",
        stage: (String) -> Unit,
    ): LessonEntity = generationLock.withLock {
        withContext(Dispatchers.IO) {
            stage("validating")
            if (!LearningPolicy.safeTopic(text)) throw LocalFailure("invalid_topic")
            val normalized = LearningPolicy.normalize(text)
            val matches = catalog.filter { c ->
                c.aliases.any { a -> LearningPolicy.normalize(a) == normalized || (a.length > 4 && normalized.contains(LearningPolicy.normalize(a))) }
            }
            if (matches.size != 1) throw LocalFailure("invalid_topic")
            val item = matches.first()
            val p = dao.profile(profileId) ?: throw LocalFailure("lesson_expired")
            val now = safeNow()
            val cacheKey = "${item.key}:${p.standard}:${p.language}"
            dao.cached(profileId, cacheKey, action, now)?.let { return@withContext it }
            stage("loading_content")
            val content = item.translations.getValue(p.language).levels.getValue(LearningPolicy.level(p.standard, action)).copy(standard = p.standard)
            val variant = when (action) {
                "example" -> content.copy(example = item.translations.getValue(p.language).alternateExample)
                "story" -> content.copy(sections = listOf(item.translations.getValue(p.language).levels.getValue("young").sections.first()) + content.sections.drop(1))
                else -> content
            }.let { l -> l.copy(speechText = listOf(l.topic, *l.sections.map { it.body }.toTypedArray(), l.example, *l.recap.toTypedArray()).joinToString(" ")) }
            if (!LearningPolicy.validate(variant)) throw LocalFailure("error_generic")
            val lesson = LessonEntity(UUID.randomUUID().toString(), profileId, cacheKey, action, gson.toJson(variant), now, now + LearningPolicy.RETENTION_MS)
            stage("saving")
            db.withTransaction {
                val day = now / 86400000
                val u = dao.usage(profileId, day) ?: UsageEntity(profileId, day, 0, 0, 0)
                if (u.count >= 5 || dao.parentCount(day) >= 10 || (inputType == "image" && u.images >= 3)) throw LocalFailure("quota_reached")
                if (now - u.lastAt < 10000) throw LocalFailure("cooldown")
                dao.putUsage(u.copy(count = u.count + 1, images = u.images + if (inputType == "image") 1 else 0, lastAt = now))
                dao.putLesson(lesson)
            }
            lesson
        }
    }

    fun content(lesson: LessonEntity): LessonContent = gson.fromJson(lesson.content, LessonContent::class.java)

    suspend fun getLesson(id: String): LessonEntity? = dao.lesson(id)?.takeIf { LearningPolicy.valid(it.createdAt, it.expiresAt, safeNow()) }

    suspend fun score(id: String, answers: Map<String, String>): Int {
        val l = getLesson(id) ?: throw LocalFailure("lesson_expired")
        val score = LearningPolicy.score(content(l).quiz, answers)
        dao.putLesson(l.copy(score = score))
        return score
    }

    suspend fun deleteProfile(id: String) {
        db.withTransaction {
            dao.deleteProfileLessons(id)
            dao.deleteProfileUsage(id)
            dao.deleteProfile(id)
        }
    }

    suspend fun clearAll(withdraw: Boolean) {
        db.withTransaction {
            dao.clearLessons()
            dao.clearUsage()
            dao.clearProfiles()
        }
        preferences.edit {
            val locale = it[stringPreferencesKey("language")] ?: "en"
            it.clear()
            it[stringPreferencesKey("language")] = locale
            it[stringPreferencesKey("consent")] = if (withdraw) "withdrawn" else "pending"
        }
        withContext(Dispatchers.IO) {
            val dir = context.cacheDir.resolve("capture")
            if (dir.canonicalFile.parentFile == context.cacheDir.canonicalFile) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }
}
