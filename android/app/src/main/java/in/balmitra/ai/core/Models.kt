package `in`.balmitra.ai.core

data class Section(val heading: String, val body: String)
data class Option(val id: String, val text: String)
data class Question(val id: String, val question: String, val options: List<Option>, val correctOptionId: String, val feedback: String)
data class LessonContent(val status: String = "ok", val topic: String, val subject: String, val language: String, val standard: Int, val extractedText: String = "", val sections: List<Section>, val example: String, val recap: List<String>, val speechText: String, val quiz: List<Question>)
data class CatalogTranslation(val topic: String, val levels: Map<String, LessonContent>, val alternateExample:String)
data class CatalogItem(val key: String, val subject: String, val aliases: List<String>, val translations: Map<String, CatalogTranslation>)

object LearningPolicy {
    const val RETENTION_MS = 15L * 24 * 60 * 60 * 1000
    fun valid(createdAt: Long, expiresAt: Long, now: Long) = createdAt <= now + 120_000 && expiresAt > now && expiresAt <= createdAt + RETENTION_MS
    fun normalize(text: String) = java.text.Normalizer.normalize(text.trim(), java.text.Normalizer.Form.NFKC).lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), " ")
    fun cleanOcrText(text: String): String = text
        .replace(Regex("\\r\\n?"), "\n")
        .split('\n')
        .map { it.replace(Regex("[^\\S\\n]+"), " ").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
    fun safeTopic(text: String): Boolean = text.isNotBlank() && text.length <= 500 && !Regex("@|https?:|\\d{10,}|ignore (all|previous)|system prompt|api.?key|my name|my school|my address|;", RegexOption.IGNORE_CASE).containsMatchIn(text)
    fun level(standard: Int, action: String) = if (action == "simpler" || standard <= 4) "young" else if (standard <= 7) "middle" else "senior"
    fun score(quiz: List<Question>, answers: Map<String, String>): Int {
        require(quiz.size == 3 && quiz.map { it.id }.distinct().size == 3)
        require(answers.size == 3 && answers.all { (id, option) -> quiz.any { q -> q.id == id && q.options.any { it.id == option } } })
        return quiz.count { answers[it.id] == it.correctOptionId }
    }
    fun validate(content: LessonContent): Boolean = content.standard in 1..10 && content.language in listOf("en", "hi", "mr") && content.sections.isNotEmpty() && content.quiz.size == 3 && content.quiz.map { it.id }.distinct().size == 3 && content.quiz.all { q -> q.options.size in 3..4 && q.options.map { it.id }.distinct().size == q.options.size && q.options.any { it.id == q.correctOptionId } } && content.quiz.map { it.correctOptionId }.distinct().size >= 2
}
