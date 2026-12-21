package dev.eggmasonvalue.applibrary.decision

import dev.eggmasonvalue.applibrary.settings.Provider
import dev.eggmasonvalue.applibrary.settings.Settings
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionClientTest {
    private val state = JSONObject("""{"app":"Navi","domains":["navi.com"]}""")
    private val questions =
        mapOf(
            "is_finance" to Question.Noul("Is this a finance app?", "Banking, payments, loans, or investing", "Unrelated to finance"),
            "category" to
                Question.Choice(
                    "Choose the best category for the app.",
                    mapOf("finance" to "Banking, payments, loans, or investing", "navigation" to "Maps and directions"),
                ),
            "relevance" to
                Question.Score("Rate relevance to personal finance.", listOf("Unrelated", "Somewhat related", "Directly relevant")),
            "no_criteria" to Question.Noul("Does the app have a name?"),
            "one_criterion" to Question.Noul("Is this related to finance?", trueCriteria = "Banking"),
        )

    @Test
    fun geminiRequestUsesStringInputAndTypedCriteria() {
        val request = buildGeminiRequest(state, questions)
        assertEquals("gemini-decision-2", request.getString("model"))
        assertEquals(state.toString(), request.get("input"))
        assertFalse(request.has("state"))
        val encoded = request.getJSONObject("questions")
        val noul = encoded.getJSONObject("is_finance")
        assertEquals("noul", noul.getString("type"))
        assertEquals("Is this a finance app?", noul.getString("instructions"))
        val criteria = noul.getJSONObject("criteria")
        assertEquals("Banking, payments, loans, or investing", criteria.getString("true_description"))
        assertEquals("Unrelated to finance", criteria.getString("false_description"))
        assertEquals(2, criteria.length())
        assertFalse(encoded.getJSONObject("no_criteria").has("criteria"))
        val partial = encoded.getJSONObject("one_criterion").getJSONObject("criteria")
        assertEquals("Banking", partial.getString("true_description"))
        assertFalse(partial.has("false_description"))
        assertChoiceAndScoreRequest(encoded)
    }

    @Test
    fun geminiParsesLiveMixedResponse() {
        val result = parseGeminiResponse(JSONObject(GEMINI_RESPONSE), latencyMs = 427)
        assertEquals("gemini-decision-2", result.model)
        assertEquals(245, result.inputTokens)
        assertEquals(427L, result.latencyMs)
        assertEquals(
            mapOf(
                "is_finance" to Answer.NoulAnswer(0.875175381122972, 0.875175381122972),
                "category" to
                    Answer.ChoiceAnswer(
                        "finance",
                        mapOf("finance" to 0.9368672457278273, "navigation" to 0.06313275427217281),
                        0.9368672457278273,
                    ),
                "relevance" to
                    Answer.ScoreAnswer(
                        1.7150342780188321,
                        listOf(0.060808852611253565, 0.1633480167586607, 0.7758431306300857),
                        0.7758431306300857,
                    ),
            ),
            result.answers,
        )
    }

    @Test
    fun geminiAcceptsFullZeroToOneNoulRange() {
        val response =
            JSONObject(
                """
                {
                  "answers": {
                    "exact_zero": {"type":"noul","noul":0.0,"confidence":1.0},
                    "exact_one": {"type":"noul","noul":1.0,"confidence":1.0},
                    "near_zero": {"type":"noul","noul":0.004,"confidence":0.996},
                    "near_one": {"type":"noul","noul":0.997,"confidence":0.997}
                  },
                  "usage": {"total_input_tokens": 50}
                }
                """.trimIndent(),
            )
        val parsed = parseGeminiResponse(response, latencyMs = 120)
        assertEquals(Answer.NoulAnswer(0.0, 1.0), parsed.answers["exact_zero"])
        assertEquals(Answer.NoulAnswer(1.0, 1.0), parsed.answers["exact_one"])
        assertEquals(Answer.NoulAnswer(0.004, 0.996), parsed.answers["near_zero"])
        assertEquals(Answer.NoulAnswer(0.997, 0.997), parsed.answers["near_one"])
    }

    @Test
    fun geminiRejectsMalformedAnswers() {
        val response = JSONObject(GEMINI_RESPONSE)
        val noul = response.getJSONObject("answers").getJSONObject("is_finance")
        noul.put("probability", noul.remove("noul"))
        assertThrows(DecisionException::class.java) { parseGeminiResponse(response, 0) }
    }

    @Test
    fun clefRequestUsesStringStateAndProviderCriteriaKeys() {
        val request = buildClefRequest(state, questions, "clef-flash")
        assertEquals("clef-flash", request.getString("model"))
        assertEquals(state.toString(), request.get("state"))
        assertFalse(request.has("input"))
        val encoded = request.getJSONObject("questions")
        val criteria = encoded.getJSONObject("is_finance").getJSONObject("criteria")
        assertEquals("Banking, payments, loans, or investing", criteria.getString("true"))
        assertEquals("Unrelated to finance", criteria.getString("false"))
        assertEquals(2, criteria.length())
        assertFalse(encoded.getJSONObject("no_criteria").has("criteria"))
        assertChoiceAndScoreRequest(encoded)
    }

    @Test
    fun clefParsesWrappedMixedResponse() {
        val response = JSONObject(CLEF_RESPONSE)
        val result = parseClefResponse(response, model = "clef", latencyMs = 317)
        assertEquals("clef-flash", result.model)
        assertEquals(111, result.inputTokens)
        assertEquals(317L, result.latencyMs)
        assertEquals(
            mapOf(
                "is_finance" to Answer.NoulAnswer(0.25, 0.75),
                "category" to Answer.ChoiceAnswer("travel", mapOf("travel" to 0.75, "finance" to 0.25), 0.75),
                "relevance" to Answer.ScoreAnswer(0.25, listOf(0.75, 0.25), 0.75),
            ),
            result.answers,
        )
    }

    @Test
    fun clefAcceptsUnwrappedResultWithoutUsageOrModel() {
        val result = JSONObject(CLEF_RESPONSE).getJSONObject("result")
        result.remove("model")
        result.remove("usage")
        val parsed = parseClefResponse(result, model = "clef", latencyMs = 0)
        assertEquals("clef", parsed.model)
        assertEquals(0, parsed.inputTokens)
        assertEquals(3, parsed.answers.size)
    }

    @Test
    fun clefRejectsFailedAndMalformedEnvelopes() {
        val error =
            assertThrows(DecisionException::class.java) {
                parseClefResponse(
                    JSONObject("""{"success":false,"errors":[{"code":10000,"message":"Authentication error"}],"result":null}"""),
                    "clef",
                    0,
                )
            }
        assertEquals("Cloudflare Workers AI: 10000: Authentication error", error.message)
        assertFalse(error.retryable)
        for (body in listOf("""{"success":false}""", """{"success":true,"errors":[{}]}""", """{"result":[]}""")) {
            assertThrows(DecisionException::class.java) { parseClefResponse(JSONObject(body), "clef", 0) }
        }
    }

    @Test
    fun retryAfterAcceptsNonnegativeWholeSeconds() {
        assertEquals(60L, parseRetryAfterSeconds(" 60 "))
        assertEquals(0L, parseRetryAfterSeconds("0"))
        assertEquals(Long.MAX_VALUE, parseRetryAfterSeconds("99999999999999999999"))
        for (header in listOf(null, "", "-1", "+10", "1.5", "Thu, 06 Aug 2026 10:00:00 GMT")) {
            assertNull(parseRetryAfterSeconds(header))
        }
    }

    @Test
    fun questionIdsMustMatchProviderFormat() {
        val client = GeminiDecisionClient("unused")
        val question = Question.Noul("Is this valid?")
        client.validateQuestions(listOf("a", "Az_9-", "x".repeat(64)).associateWith { question })
        for (id in listOf("7:1", "5:0", "", "app score", "é", "q\n", "x".repeat(65))) {
            assertThrows(IllegalArgumentException::class.java) { client.validateQuestions(mapOf(id to question)) }
        }
    }

    @Test
    fun settingsFactorySelectsProvidersAndLimits() {
        val gemini = DecisionClient.forSettings(Settings())
        val clef = DecisionClient.forSettings(Settings(provider = Provider.CLOUDFLARE_CLEF))
        val flash = DecisionClient.forSettings(Settings(provider = Provider.CLOUDFLARE_CLEF_FLASH))
        assertTrue(gemini is GeminiDecisionClient)
        assertTrue(clef is CloudflareClefClient)
        assertTrue(flash is CloudflareClefClient)
        assertEquals(1_000, gemini.maxQuestionsPerRequest)
        for (client in listOf(clef, flash)) assertEquals(64, client.maxQuestionsPerRequest)
        for (client in listOf(gemini, clef, flash)) {
            assertEquals(255, client.maxOptionsPerChoice)
            assertEquals(12, client.recommendedBatchSize)
        }
    }

    private fun assertChoiceAndScoreRequest(encoded: JSONObject) {
        val choice = encoded.getJSONObject("category")
        assertEquals("choice", choice.getString("type"))
        val options = choice.getJSONObject("criteria")
        assertEquals("Banking, payments, loans, or investing", options.get("finance"))
        assertEquals("Maps and directions", options.get("navigation"))
        val score = encoded.getJSONObject("relevance")
        assertEquals("score", score.getString("type"))
        val scale = score.getJSONArray("criteria")
        assertEquals(listOf("Unrelated", "Somewhat related", "Directly relevant"), List(scale.length()) { scale.get(it) })
    }

    private companion object {
        // Captured from HTTP 200 on v1beta/decisions (Decision 1 schema, compatible with Decision 2); only whitespace changed.
        val GEMINI_RESPONSE =
            """
            {
              "answers": {
                "is_finance": {"confidence":0.875175381122972,"noul":0.875175381122972,"type":"noul"},
                "relevance": {
                  "confidence":0.7758431306300857,
                  "score":1.7150342780188321,
                  "probabilities":{"2":0.7758431306300857,"1":0.1633480167586607,"0":0.060808852611253565},
                  "legend":{"2":"Directly relevant","1":"Somewhat related","0":"Unrelated"},
                  "type":"score"
                },
                "category": {
                  "confidence":0.9368672457278273,
                  "choice":"finance",
                  "probabilities":{"finance":0.9368672457278273,"navigation":0.06313275427217281},
                  "type":"choice"
                }
              },
              "usage": {
                "total_tokens":245,
                "total_input_tokens":245,
                "input_tokens_by_modality":[{"modality":"text","tokens":245}],
                "total_output_tokens":0
              }
            }
            """.trimIndent()

        val CLEF_RESPONSE =
            """
            {
              "success": true,
              "errors": [],
              "result": {
                "model": "clef-flash",
                "answers": {
                  "is_finance": {"type":"noul","noul":0.25},
                  "category": {"type":"choice","choice":"travel","probabilities":{"travel":0.75,"finance":0.25},"confidence":0.75},
                  "relevance": {"type":"score","score":0.25,"probabilities":{"1":0.25,"0":0.75},"confidence":0.75}
                },
                "usage": {"input_tokens":111,"output_tokens":0}
              }
            }
            """.trimIndent()
    }
}
