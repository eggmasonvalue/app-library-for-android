package dev.eggmasonvalue.applibrary.decision

import org.json.JSONObject

private const val GEMINI_MODEL = "gemini-decision-1"
private const val GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/decisions"

class GeminiDecisionClient(
    private val apiKey: String,
) : DecisionClient {
    override val maxQuestionsPerRequest = 1_000
    override val maxOptionsPerChoice = 255

    override suspend fun decide(
        state: JSONObject,
        questions: Map<String, Question>,
        onStatus: ((String) -> Unit)?,
    ): DecisionResult {
        if (apiKey.isBlank()) throw DecisionException("Enter a Gemini API key in settings")
        validateQuestions(questions)
        return postDecision(
            endpoint = GEMINI_ENDPOINT,
            authHeader = "x-goog-api-key",
            credential = apiKey,
            payload = buildGeminiRequest(state, questions),
            onStatus = onStatus,
            errorDetail = { it.optJSONObject("error")?.optString("message") },
            parse = ::parseGeminiResponse,
        )
    }
}

internal fun buildGeminiRequest(
    state: JSONObject,
    questions: Map<String, Question>,
): JSONObject =
    JSONObject()
        .put("model", GEMINI_MODEL)
        .put("input", state.toString())
        .put("questions", encodeQuestions(questions, "true_description", "false_description"))

internal fun parseGeminiResponse(
    response: JSONObject,
    latencyMs: Long,
): DecisionResult =
    parseDecisionResponse {
        DecisionResult(
            answers = response.getJSONObject("answers").readAnswers(noulHasConfidence = true),
            inputTokens = response.getJSONObject("usage").getInt("total_input_tokens"),
            model = GEMINI_MODEL,
            latencyMs = latencyMs,
        )
    }
