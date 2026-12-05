package dev.eggmasonvalue.applibrary.decision

import dev.eggmasonvalue.applibrary.settings.Provider
import dev.eggmasonvalue.applibrary.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

sealed interface Question {
    val instructions: String

    data class Noul(
        override val instructions: String,
        val trueCriteria: String? = null,
        val falseCriteria: String? = null,
    ) : Question

    data class Choice(
        override val instructions: String,
        val criteria: Map<String, String>,
    ) : Question

    data class Score(
        override val instructions: String,
        val criteria: List<String>,
    ) : Question
}

sealed interface Answer {
    val confidence: Double

    data class NoulAnswer(
        val probability: Double,
        override val confidence: Double,
    ) : Answer

    data class ChoiceAnswer(
        val choice: String,
        val probabilities: Map<String, Double>,
        override val confidence: Double,
    ) : Answer

    data class ScoreAnswer(
        val score: Double,
        val probabilities: List<Double>,
        override val confidence: Double,
    ) : Answer
}

data class DecisionResult(
    val answers: Map<String, Answer>,
    val inputTokens: Int,
    val model: String,
    val latencyMs: Long,
)

class DecisionException(
    message: String,
    val httpCode: Int? = null,
    val retryable: Boolean = false,
) : Exception(message)

interface DecisionClient {
    val maxQuestionsPerRequest: Int
    val maxOptionsPerChoice: Int
    val recommendedBatchSize: Int get() = 12

    suspend fun decide(
        state: JSONObject,
        questions: Map<String, Question>,
        onStatus: ((String) -> Unit)? = null,
    ): DecisionResult

    suspend fun testConnection(): DecisionResult =
        decide(JSONObject().put("value", "ready"), mapOf("ready" to Question.Noul("Is value equal to ready?")))

    companion object {
        fun forSettings(settings: Settings): DecisionClient =
            when (settings.provider) {
                Provider.GEMINI_DECISION_1 -> {
                    GeminiDecisionClient(settings.geminiApiKey.trim())
                }

                Provider.CLOUDFLARE_CLEF, Provider.CLOUDFLARE_CLEF_FLASH -> {
                    CloudflareClefClient(
                        accountId = settings.cloudflareAccountId.trim(),
                        apiToken = settings.cloudflareApiToken.trim(),
                        model = settings.provider.id,
                    )
                }
            }
    }
}

private val questionIdPattern = Regex("^[A-Za-z0-9_-]{1,64}$")

internal fun DecisionClient.validateQuestions(questions: Map<String, Question>) {
    require(questions.size in 1..maxQuestionsPerRequest) { "Expected 1 to $maxQuestionsPerRequest questions" }
    require(questions.keys.all(questionIdPattern::matches)) { "Question IDs must be 1-64 characters matching [A-Za-z0-9_-]+" }
    require(questions.values.filterIsInstance<Question.Choice>().all { it.criteria.size <= maxOptionsPerChoice }) {
        "Choice questions support at most $maxOptionsPerChoice options"
    }
}

internal fun encodeQuestions(
    questions: Map<String, Question>,
    trueKey: String,
    falseKey: String,
): JSONObject =
    JSONObject().apply {
        for ((id, question) in questions) {
            val json = JSONObject().put("instructions", question.instructions)
            when (question) {
                is Question.Noul -> {
                    json.put("type", "noul")
                    val criteria = JSONObject().put(trueKey, question.trueCriteria).put(falseKey, question.falseCriteria)
                    if (criteria.length() > 0) json.put("criteria", criteria)
                }

                is Question.Choice -> {
                    json.put("type", "choice").put("criteria", JSONObject(question.criteria))
                }

                is Question.Score -> {
                    json.put("type", "score").put("criteria", JSONArray(question.criteria))
                }
            }
            put(id, json)
        }
    }

internal fun JSONObject.readAnswers(noulHasConfidence: Boolean): Map<String, Answer> =
    keys().asSequence().associateWith { id ->
        val answer = getJSONObject(id)
        when (answer.getString("type")) {
            "noul" -> {
                val probability = answer.getDouble("noul")
                // Clef does not report noul confidence; use the probability of the likelier outcome.
                val confidence = if (noulHasConfidence) answer.getDouble("confidence") else maxOf(probability, 1 - probability)
                Answer.NoulAnswer(probability, confidence)
            }

            "choice" -> {
                val probabilities = answer.getJSONObject("probabilities")
                Answer.ChoiceAnswer(
                    choice = answer.getString("choice"),
                    probabilities = probabilities.keys().asSequence().associateWith { probabilities.getDouble(it) },
                    confidence = answer.getDouble("confidence"),
                )
            }

            "score" -> {
                val probabilities = answer.getJSONObject("probabilities")
                Answer.ScoreAnswer(
                    score = answer.getDouble("score"),
                    probabilities = List(probabilities.length()) { probabilities.getDouble(it.toString()) },
                    confidence = answer.getDouble("confidence"),
                )
            }

            else -> {
                throw JSONException("Unknown decision answer type")
            }
        }
    }

internal inline fun parseDecisionResponse(block: () -> DecisionResult): DecisionResult =
    try {
        block()
    } catch (_: JSONException) {
        throw DecisionException("Invalid decision response")
    }

private const val MAX_RETRIES = 5
private const val MAX_WAIT_SECONDS = 65L

internal fun parseRetryAfterSeconds(header: String?): Long? {
    val value = header?.trim()?.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } } ?: return null
    return value.toLongOrNull() ?: Long.MAX_VALUE
}

private data class HttpResponse(
    val code: Int,
    val body: String,
    val retryAfter: String?,
)

internal suspend fun postDecision(
    endpoint: String,
    authHeader: String,
    credential: String,
    payload: JSONObject,
    onStatus: ((String) -> Unit)?,
    errorDetail: (JSONObject) -> String?,
    parse: (JSONObject, Long) -> DecisionResult,
): DecisionResult {
    val started = System.nanoTime()
    val bytes = payload.toString().toByteArray(Charsets.UTF_8)
    for (attempt in 0..MAX_RETRIES) {
        val response =
            try {
                withContext(Dispatchers.IO) {
                    val connection = URL(endpoint).openConnection() as HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.instanceFollowRedirects = false
                        connection.connectTimeout = 20_000
                        connection.readTimeout = 90_000
                        connection.doOutput = true
                        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        connection.setRequestProperty("Accept", "application/json")
                        connection.setRequestProperty(authHeader, credential)
                        connection.setFixedLengthStreamingMode(bytes.size)
                        connection.outputStream.use { it.write(bytes) }
                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        HttpResponse(code, body, connection.getHeaderField("Retry-After"))
                    } finally {
                        connection.disconnect()
                    }
                }
            } catch (_: IOException) {
                throw DecisionException("Could not reach the decision provider", retryable = true)
            }
        if (response.code in 200..299) {
            val latencyMs = (System.nanoTime() - started) / 1_000_000
            return try {
                parse(JSONObject(response.body), latencyMs)
            } catch (_: JSONException) {
                throw DecisionException("Invalid decision response", response.code)
            } catch (exception: DecisionException) {
                val message = redactCredential(exception.message.orEmpty(), credential).take(300)
                throw DecisionException(message, exception.httpCode ?: response.code, exception.retryable)
            }
        }
        val retryable = response.code == 429 || response.code in 500..599
        if (!retryable || attempt == MAX_RETRIES) {
            val detail =
                try {
                    errorDetail(JSONObject(response.body))?.let { redactCredential(it, credential).take(300) }
                } catch (_: JSONException) {
                    null
                }
            val message = "Decision request failed (HTTP ${response.code})"
            throw DecisionException(if (detail.isNullOrBlank()) message else "$message: $detail", response.code, retryable)
        }
        val retryAfter = parseRetryAfterSeconds(response.retryAfter)?.coerceAtMost(MAX_WAIT_SECONDS) ?: 0L
        val backoffMs = (4_000L shl attempt) + Random.nextLong(1_000)
        val waitMs = maxOf(retryAfter * 1_000, backoffMs).coerceAtMost(MAX_WAIT_SECONDS * 1_000)
        if (response.code == 429) onStatus?.invoke("Waiting for rate limit (${(waitMs + 999) / 1_000}s)…")
        delay(waitMs)
    }
    error("Retry loop exhausted")
}

private fun redactCredential(
    message: String,
    credential: String,
): String {
    val secret = credential.removePrefix("Bearer ")
    return if (secret.isEmpty()) message else message.replace(secret, "[redacted]")
}
