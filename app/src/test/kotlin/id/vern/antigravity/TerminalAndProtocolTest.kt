package id.vern.antigravity

import id.vern.antigravity.browser.WebViewBrowserManager
import id.vern.antigravity.executor.McpClientManager
import id.vern.antigravity.gateway.SystemGatewayServer
import id.vern.antigravity.service.AnsiTerminalParser
import id.vern.antigravity.service.LspClientService
import id.vern.antigravity.service.LspMessageFramer
import id.vern.antigravity.service.SshServerProfile
import id.vern.antigravity.service.SshWorkspaceService
import id.vern.antigravity.service.TerminalSessionManager
import id.vern.antigravity.viewmodel.GitStatusDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalAndProtocolTest {

    @Test
    fun ansiTerminalParser_parsesStandard256RgbAndStrip() {
        val seq = "\u001B[1;31mERR\u001B[0m \u001B[38;5;196m256\u001B[38;2;10;20;30mRGB\u001B[0m"
        val spans = AnsiTerminalParser.parseSpans(seq)
        assertEquals(4, spans.size)
        assertEquals("ERR", spans[0].text)
        assertTrue(spans[0].bold)
        assertEquals(0xFFEF5350L, spans[0].fgHex)

        assertEquals(" ", spans[1].text)
        assertFalse(spans[1].bold)
        assertNull(spans[1].fgHex)

        assertEquals("256", spans[2].text)
        assertEquals(0xFFFF0000L, spans[2].fgHex)

        assertEquals("RGB", spans[3].text)
        assertEquals(0xFF0A141EL, spans[3].fgHex)

        assertEquals("ERR 256RGB", AnsiTerminalParser.stripAllAnsi(seq))
    }

    @Test
    fun lspMessageFramer_handlesCoalescedAndPartialFrames() {
        val m1 = LspMessageFramer.encode("""{"jsonrpc":"2.0","id":1,"result":{"ok":true}}""")
        val m2 = LspMessageFramer.encode("""{"jsonrpc":"2.0","method":"textDocument/publishDiagnostics","params":{}}""")
        val combined = m1 + m2
        val splitPoint = combined.size - 10
        val firstChunk = combined.copyOfRange(0, splitPoint)
        val secondChunk = combined.copyOfRange(splitPoint, combined.size)

        val (decoded1, rem1) = LspMessageFramer.decodeAll(firstChunk)
        assertEquals(1, decoded1.size)
        assertEquals(1, decoded1[0].optInt("id"))
        assertTrue(rem1.isNotEmpty())

        val (decoded2, rem2) = LspMessageFramer.decodeAll(rem1 + secondChunk)
        assertEquals(1, decoded2.size)
        assertEquals("textDocument/publishDiagnostics", decoded2[0].optString("method"))
        assertEquals(0, rem2.size)

        assertEquals(Pair(1, 3), LspMessageFramer.offsetToLineChar("abc\ndefg", 7))
        assertEquals("python", LspMessageFramer.languageIdForExtension("PY"))
    }

    @Test
    fun mcpClientManager_sanitizesToolNamesAndParsesSseRpc() {
        val sanitized = McpClientManager.sanitizeToolName("my.github/server", "search code:issues!")
        assertTrue(sanitized.startsWith("mcp__my_github_server__"))
        assertTrue(sanitized.length <= 64)
        assertTrue(sanitized.matches(Regex("^[a-zA-Z0-9_-]+$")))

        val sse = """
            event: message
            data: {"jsonrpc":"2.0","id":10,"result":{"tools":[]}}
            data: {"jsonrpc":"2.0","id":11,"result":{"content":[{"type":"text","text":"done"}]}}
        """.trimIndent()
        val parsed = McpClientManager.parseJsonRpcResponseFromStream(sse, expectedId = 11)
        assertNotNull(parsed)
        assertEquals(11, parsed!!.optInt("id"))
        assertEquals("done", parsed.getJSONObject("result").getJSONArray("content").getJSONObject(0).getString("text"))
    }

    @Test
    fun gitStatusDelegate_parsesPorcelainWithLeadingSpacesAndDiffLineNumbers() {
        val unstaged = GitStatusDelegate.parsePorcelainStatusLine(" M app/Main.kt")
        assertNotNull(unstaged)
        assertFalse(unstaged!!.isStaged)
        assertTrue(unstaged.hasUnstagedChanges)
        assertEquals("Main.kt", unstaged.name)
        assertEquals("app", unstaged.relativePath)
        assertTrue(unstaged.isKotlin)

        val staged = GitStatusDelegate.parsePorcelainStatusLine("A  src/NewFile.py")
        assertNotNull(staged)
        assertTrue(staged!!.isStaged)
        assertFalse(staged.hasUnstagedChanges)

        val renamed = GitStatusDelegate.parsePorcelainStatusLine("R  old/A.kt -> new/B.kt")
        assertNotNull(renamed)
        assertTrue(renamed!!.isStaged)
        assertEquals("B.kt", renamed.name)
        assertEquals("new", renamed.relativePath)

        val diff = """
            @@ -10,3 +12,4 @@
             unchanged
            -old line
            +new line 1
            +new line 2
        """.trimIndent()
        val parsedLines = GitStatusDelegate.parseUnifiedDiffLineNumbers(diff)
        assertEquals(null, parsedLines[0].newLineNumber) // @@ header
        assertEquals(12, parsedLines[1].newLineNumber)   // unchanged
        assertEquals(null, parsedLines[2].newLineNumber) // removed line does not advance newLineNumber
        assertEquals(13, parsedLines[3].newLineNumber)   // +new line 1
        assertEquals(14, parsedLines[4].newLineNumber)   // +new line 2
    }

    @Test
    fun webViewAllowlistAndSshCommands_behaveAccurately() {
        assertTrue(WebViewBrowserManager.isUrlAllowedByAllowlist("https://api.github.com/repos", "*.github.com"))
        assertFalse(WebViewBrowserManager.isUrlAllowedByAllowlist("https://evil.com/phish", "*.github.com, docs.python.org"))
        assertTrue(WebViewBrowserManager.isUrlAllowedByAllowlist("https://any.example.org/", ""))

        val profileKey = SshServerProfile(
            label = "Prod",
            host = "10.0.0.5",
            port = 2222,
            username = "deploy",
            remotePath = "/srv/app",
            keyPath = "/data/user/0/id.vern.antigravity/files/home/.ssh/id_ed25519"
        )
        val cmd = SshWorkspaceService.buildSshCommand(profileKey, "ls")
        assertTrue(cmd.contains("-o BatchMode=yes"))
        assertTrue(cmd.contains("-p 2222"))
        assertTrue(cmd.contains("-i '/data/user/0/id.vern.antigravity/files/home/.ssh/id_ed25519'"))
        assertTrue(cmd.contains("'deploy'@'10.0.0.5'"))
    }

    @Test
    fun lspClientService_normalizesSingleSlashUriToCanonicalFileUri() {
        assertEquals("file:///data/user/0/app/main.py", LspClientService.normalizeFileUri("file:/data/user/0/app/main.py"))
        assertEquals("file:///data/user/0/app/main.py", LspClientService.normalizeFileUri("file:///data/user/0/app/main.py"))
        val sampleFile = java.io.File("/tmp/sample.py")
        assertTrue(LspClientService.toLspFileUri(sampleFile).startsWith("file:///"))
    }

    @Test
    fun systemGatewayServer_parsesMultibyteUtf8BodyByByteLengthAndExtractsToken() {
        val jsonBody = """{"message":"বাংলা টেস্ট 🚀"}"""
        val bodyBytes = jsonBody.toByteArray(Charsets.UTF_8)
        val rawHttp = (
            "POST /toast HTTP/1.1\r\n" +
                "Host: 127.0.0.1:45161\r\n" +
                "X-Agy-Token: secret-token-123\r\n" +
                "Content-Length: ${bodyBytes.size}\r\n" +
                "\r\n"
            ).toByteArray(Charsets.UTF_8) + bodyBytes

        val parsed = SystemGatewayServer.parseHttpRequest(java.io.ByteArrayInputStream(rawHttp))
        assertNotNull(parsed)
        assertEquals("/toast", parsed!!.rawPath)
        assertEquals("secret-token-123", parsed.providedToken)
        assertEquals(jsonBody, parsed.body)

        val skippedBody = SystemGatewayServer.parseHttpRequest(java.io.ByteArrayInputStream(rawHttp)) { _, _ -> false }
        assertNotNull(skippedBody)
        assertEquals("", skippedBody!!.body)
    }

    @Test
    fun securityHardening_shellQuoteSshHostAndGatewayUrlSchemes() {
        assertEquals("'/tmp/my repo'\\''s dir'", GitStatusDelegate.shellQuote("/tmp/my repo's dir"))
        assertTrue(SshWorkspaceService.isSafeHostOrUser("deploy@host".substringBefore('@')))
        assertFalse(SshWorkspaceService.isSafeHostOrUser("-oProxyCommand=id"))
        assertFalse(SshWorkspaceService.isSafeHostOrUser("bad host"))

        assertTrue(WebViewBrowserManager.isUrlAllowedByAllowlist("https://docs.github.com/en", "https://*.github.com/"))
        assertTrue(WebViewBrowserManager.isUrlAllowedByAllowlist("https://github.com/", "github.com:443"))

        assertTrue(SystemGatewayServer.isSafeExternalUrl("https://example.com"))
        assertTrue(SystemGatewayServer.isSafeExternalUrl("mailto:test@example.com"))
        assertFalse(SystemGatewayServer.isSafeExternalUrl("file:///data/data/secret"))
        assertFalse(SystemGatewayServer.isSafeExternalUrl("intent://scan/#Intent;end"))
        assertFalse(SystemGatewayServer.isSafeExternalUrl("content://com.example/data"))
    }

    @Test
    fun terminalSessionManager_supportsBufferCapAndSafeSessionClose() {
        assertEquals(10_000, TerminalSessionManager.DEFAULT_MAX_BUFFER_LINES)
        assertFalse(TerminalSessionManager.canCloseSession(TerminalSessionManager.AGY_SESSION_NAME))
        assertFalse(TerminalSessionManager.canCloseSession(TerminalSessionManager.currentSessionName.value))

        TerminalSessionManager.newSession()
        val addedSession = TerminalSessionManager.currentSessionName.value
        assertTrue(TerminalSessionManager.canCloseSession(addedSession))
        assertTrue(TerminalSessionManager.closeSession(addedSession))
        assertFalse(TerminalSessionManager.sessionNames.contains(addedSession))
        assertFalse(TerminalSessionManager.canCloseSession(TerminalSessionManager.currentSessionName.value))
    }
}
