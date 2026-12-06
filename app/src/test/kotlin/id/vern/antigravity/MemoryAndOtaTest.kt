package id.vern.antigravity

import id.vern.antigravity.service.ProjectContextMemoryService
import id.vern.antigravity.util.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryAndOtaTest {

    @Test
    fun pcCleanMode_skipsExtraInjectionOnResumedOrBrandNewChatsAndRecoversOnFailure() {
        val prepWithHistory = ProjectContextMemoryService.TurnContextPreparation(
            resolvedProjectPath = "/tmp/demo",
            conversationMemory = "User asked to fix login\nAssistant edited Auth.kt",
            projectMemory = "Other chats updated Gradle config",
            hasPriorTurns = true,
            idleGapMs = 60L * 60L * 1000L, // 1 hour idle
            wasInterrupted = false,
            projectUpdatedByOtherConv = true
        )

        // 1. Normal resumed session in pc_clean -> 0 extra characters added (matches PC)
        assertEquals(
            "add logout button",
            prepWithHistory.decoratePrompt("add logout button", wasResumedSession = true, memoryMode = ProjectContextMemoryService.MEMORY_MODE_PC_CLEAN)
        )

        // 2. Resumed session after mid-turn crash -> compact recovery only
        val crashedPrep = prepWithHistory.copy(wasInterrupted = true)
        val crashedOut = crashedPrep.decoratePrompt("continue", wasResumedSession = true, memoryMode = ProjectContextMemoryService.MEMORY_MODE_PC_CLEAN)
        assertTrue(crashedOut.contains("previous turn was interrupted"))
        assertTrue(crashedOut.contains("fix login"))

        // 3. Brand new conversation in existing workspace -> clean PC start (no cross-chat injection)
        val freshChatPrep = prepWithHistory.copy(hasPriorTurns = false, conversationMemory = "")
        assertEquals(
            "hello",
            freshChatPrep.decoratePrompt("hello", wasResumedSession = false, memoryMode = ProjectContextMemoryService.MEMORY_MODE_PC_CLEAN)
        )

        // 4. Native resume failed on existing chat -> recovers previous conversation automatically
        val lostSessionOut = prepWithHistory.decoratePrompt("continue fix", wasResumedSession = false, memoryMode = ProjectContextMemoryService.MEMORY_MODE_PC_CLEAN)
        assertTrue(lostSessionOut.contains("AUTOMATIC SESSION RECOVERY"))
        assertTrue(lostSessionOut.contains("Auth.kt"))

        // 5. Smart Full still injects idle continuity refresh
        val fullOut = prepWithHistory.decoratePrompt("next", wasResumedSession = true, memoryMode = ProjectContextMemoryService.MEMORY_MODE_SMART_FULL)
        assertTrue(fullOut.contains("CONTEXT CONTINUITY REFRESH"))

        // 6. Off mode never modifies prompt
        assertEquals(
            "continue fix",
            prepWithHistory.decoratePrompt("continue fix", wasResumedSession = false, memoryMode = ProjectContextMemoryService.MEMORY_MODE_OFF)
        )
    }

    @Test
    fun updateChecker_parsesAtomFeedExpandedAssetsAndIgnoresCoreTag() {
        assertFalse(UpdateChecker.isSemverTag("core-v1"))
        assertTrue(UpdateChecker.isSemverTag("v1.0.14"))
        assertTrue(UpdateChecker.isNewerVersion("1.0.12", "v1.0.14"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.14", "core-v1"))

        val atomSample = """
            <feed>
              <entry>
                <id>tag:github.com,2008:Repository/123/core-v1</id>
                <link rel="alternate" type="text/html" href="https://github.com/Apel100/Antigravity/releases/tag/core-v1"/>
                <content type="html">&lt;p&gt;Bootstrap archive&lt;/p&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/123/v1.0.14</id>
                <link rel="alternate" type="text/html" href="https://github.com/Apel100/Antigravity/releases/tag/v1.0.14"/>
                <content type="html">&lt;ul&gt;&lt;li&gt;PC Clean token mode&lt;/li&gt;&lt;li&gt;OTA fallback&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/123/v1.0.13</id>
                <link rel="alternate" type="text/html" href="https://github.com/Apel100/Antigravity/releases/tag/v1.0.13"/>
                <content type="html">&lt;p&gt;Older&lt;/p&gt;</content>
              </entry>
            </feed>
        """.trimIndent()
        val atomMeta = UpdateChecker.parseAtomLatestSemverRelease(atomSample)
        assertNotNull(atomMeta)
        assertEquals("v1.0.14", atomMeta!!.first)
        assertTrue(atomMeta.second.contains("PC Clean token mode"))

        val htmlAssets = """
            <a href="/Apel100/Antigravity/releases/download/v1.0.14/Antigravity-v1.0.14.apk">Antigravity-v1.0.14.apk</a>
        """.trimIndent()
        val apkPair = UpdateChecker.extractApkUrlFromExpandedAssets(htmlAssets, "Apel100", "Antigravity", "v1.0.14")
        assertNotNull(apkPair)
        assertEquals("https://github.com/Apel100/Antigravity/releases/download/v1.0.14/Antigravity-v1.0.14.apk", apkPair!!.first)
        assertEquals("Antigravity-v1.0.14.apk", apkPair.second)
    }
}
