package dev.eggmasonvalue.applibrary.decision

import org.json.JSONObject

class CloudflareClefClient(
    private val accountId: String,
    private val apiToken: String,
    private val model: String = "clef",
) : DecisionClient {
    init {
        require(model == "clef" || model == "clef-flash") { "Unsupported Clef model" }
    }

    override val maxQuestionsPerRequest = 64
    override val maxOptionsPerChoice = 255

    override suspend fun decide(
        state: JSONObject,
        questions: Map<String, Question>,
        onStatus: ((String) -> Unit)?,
    ): DecisionResult {
        if (!accountId.matches(Regex("[a-zA-Z0-9]+")) || apiToken.isBlank()) {
            throw DecisionException("Enter a valid Cloudflare account ID and API token in settings")
        }
        validateQuestions(questions)
        return postDecision(
            endpoint = "https://api.cloudflare.com/client/v4/accounts/$accountId/ai/run/@cf/cloudflare/$model",
            authHeader = "Authorization",
            credential = "Bearer $apiToken",
            payload = buildClefRequest(state, questions, model),
            onStatus = onStatus,
            errorDetail = ::clefErrorDetail,
            parse = { response, latencyMs -> parseClefResponse(response, model, latencyMs) },
        )
    }
}

internal fun buildClefRequest(
    state: JSONObject,
    questions: Map<String, Question>,
    model: String,
): JSONObject =
    JSONObject()
        .put("model", model)
        .put("state", state.toString())
        .put("questions", encodeQuestions(questions, "true", "false"))

internal fun parseClefResponse(
    response: JSONObject,
    model: String,
    latencyMs: Long,
): DecisionResult =
    parseDecisionResponse {
        if (!response.optBoolean("success", true) || (response.optJSONArray("errors")?.length() ?: 0) > 0) {
            val detail = clefErrorDetail(response)
            throw DecisionException(if (detail == null) "Cloudflare Workers AI rejected the request" else "Cloudflare Workers AI: $detail")
        }
        val result = if (response.has("result")) response.getJSONObject("result") else response
        DecisionResult(
            answers = result.getJSONObject("answers").readAnswers(noulHasConfidence = false),
            inputTokens = result.optJSONObject("usage")?.optInt("input_tokens") ?: 0,
            model = result.optString("model", model),
            latencyMs = latencyMs,
        )
    }

private fun clefErrorDetail(response: JSONObject): String? {
    val errors = response.optJSONArray("errors") ?: return null
    return (0 until errors.length())
        .mapNotNull { index ->
            val error = errors.optJSONObject(index) ?: return@mapNotNull null
            val code = error.optString("code").takeIf { it.isNotBlank() }
            val message = error.optString("message").takeIf { it.isNotBlank() }
            listOfNotNull(code, message).joinToString(": ").takeIf { it.isNotBlank() }
        }.joinToString("; ")
        .takeIf { it.isNotBlank() }
}
