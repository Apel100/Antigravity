package id.vern.antigravity

import id.vern.antigravity.data.ChangedFileDetail
import id.vern.antigravity.data.TurnFileChanges
import id.vern.antigravity.service.SearchResultCategory
import id.vern.antigravity.service.TokenUsageTracker
import id.vern.antigravity.service.VoiceAssistantManager
import id.vern.antigravity.service.WorkspaceSearchService
import id.vern.antigravity.viewmodel.ConversationPersistence
import id.vern.antigravity.viewmodel.ConversationSummary
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class TokenAndSearchTest {

    @Test
    fun parseUsageJson_handlesGeminiOpenAiAnthropicAndAcpSchemas() {
        val gemini = JSONObject(
            """{"usageMetadata":{"promptTokenCount":120,"candidatesTokenCount":45,"cachedContentTokenCount":30,"totalTokenCount":165}}"""
        )
        val gParsed = TokenUsageTracker.parseUsageJson(gemini)
        assertNotNull(gParsed)
        assertEquals(120, gParsed!!.inputTokens)
        assertEquals(45, gParsed.outputTokens)
        assertEquals(30, gParsed.cachedTokens)
        assertEquals(165, gParsed.totalTokens)

        val openai = JSONObject(
            """{"usage":{"prompt_tokens":300,"completion_tokens":80,"total_tokens":380}}"""
        )
        val oParsed = TokenUsageTracker.parseUsageJson(openai)
        assertNotNull(oParsed)
        assertEquals(300, oParsed!!.inputTokens)
        assertEquals(80, oParsed.outputTokens)
        assertEquals(380, oParsed.totalTokens)

        val acp = JSONObject(
            """{"stats":{"tokens":{"input":50,"output":25,"cached":10}}}"""
        )
        val aParsed = TokenUsageTracker.parseUsageJson(acp)
        assertNotNull(aParsed)
        assertEquals(50, aParsed!!.inputTokens)
        assertEquals(25, aParsed.outputTokens)
        assertEquals(10, aParsed.cachedTokens)
        assertEquals(75, aParsed.totalTokens)

        assertNull(TokenUsageTracker.parseUsageJson(JSONObject("""{"status":"ok"}""")))

        val fallbackZero = JSONObject("""{"usage":{"prompt_tokens":0,"input_tokens":140,"completion_tokens":35}}""")
        val fParsed = TokenUsageTracker.parseUsageJson(fallbackZero)
        assertNotNull(fParsed)
        assertEquals(140, fParsed!!.inputTokens)
        assertEquals(35, fParsed.outputTokens)
    }

    @Test
    fun stripMarkdownForSpeech_cleansCodeAndFormatting() {
        val raw = """
            ### Summary
            Here is the [docs](https://example.com) and `inlineVar`:
            ```kotlin
            fun secret() = 42
            ```
            - Item **one**
        """.trimIndent()
        val spoken = VoiceAssistantManager.stripMarkdownForSpeech(raw)
        assertTrue(spoken.contains("Code block included in chat."))
        assertTrue(spoken.contains("docs"))
        assertTrue(spoken.contains("inlineVar"))
        assertTrue(!spoken.contains("```"))
        assertTrue(!spoken.contains("**"))
    }

    @Test
    fun workspaceSearchService_findsWorkspaceCodeAndConversationSnippets() {
        val tempRoot = Files.createTempDirectory("ag_search_test").toFile()
        try {
            val wsDir = tempRoot.resolve("ws").apply { mkdirs() }
            val ignored = wsDir.resolve("node_modules").apply { mkdirs() }
            ignored.resolve("ignored.js").writeText("const needleToken = 1;")
            wsDir.resolve("MainActivity.kt").writeText("fun initView() {\n    val needleToken = \"hello\"\n}\n")

            val fileHits = WorkspaceSearchService.searchWorkspaceFiles("needleToken", wsDir)
            assertTrue(fileHits.any { it.category == SearchResultCategory.CODE_LINE && it.title.contains("MainActivity.kt:2") })
            assertTrue(fileHits.none { it.title.contains("ignored.js") })

            val convDir = tempRoot.resolve("conversations").apply { mkdirs() }
            convDir.resolve("conv-1.json").writeText(
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "ASSISTANT")
                        put("content", "Configured uniqueSearchPhrase successfully.")
                    }
                ).toString()
            )
            val summaries = listOf(ConversationSummary("conv-1", "Setup Session", 1000L, 1))
            val convHits = WorkspaceSearchService.searchConversations("uniqueSearchPhrase", summaries, convDir)
            assertEquals(1, convHits.size)
            assertEquals("Setup Session", convHits.first().title)
            assertTrue(convHits.first().subtitle.contains("uniqueSearchPhrase"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun conversationPersistence_roundTripsTurnFileChanges() {
        val original = TurnFileChanges(
            totalFiles = 2,
            totalAdditions = 12,
            totalDeletions = 4,
            files = listOf(
                ChangedFileDetail("Main.kt", "app/Main.kt", "M", 10, 2, "+val x = 1\n-val x = 0"),
                ChangedFileDetail("New.kt", "app/New.kt", "A", 2, 2, "x".repeat(20_000))
            )
        )
        val encoded = ConversationPersistence.encodeTurnFileChanges(original)
        val decoded = ConversationPersistence.decodeTurnFileChanges(encoded)
        assertNotNull(decoded)
        assertEquals(2, decoded!!.totalFiles)
        assertEquals(12, decoded.totalAdditions)
        assertEquals(4, decoded.totalDeletions)
        assertEquals(2, decoded.files.size)
        assertEquals("Main.kt", decoded.files[0].name)
        assertEquals(16_384, decoded.files[1].diff.length)
    }
}
