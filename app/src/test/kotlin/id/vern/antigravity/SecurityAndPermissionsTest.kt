package id.vern.antigravity

import id.vern.antigravity.executor.CustomApiExecutor
import id.vern.antigravity.service.PermissionConfigService
import id.vern.antigravity.service.PermissionRule
import id.vern.antigravity.util.SecurePrefsHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator

class SecurityAndPermissionsTest {

    @Test
    fun buildPermissionSets_turboAllowsWildcardsUnlessExplicitlyDeniedOrAsked() {
        val rules = listOf(
            PermissionRule("command", "rm -rf*", "deny"),
            PermissionRule("write_file", "/sdcard/*", "ask")
        )
        val sets = PermissionConfigService.buildPermissionSets(
            rules = rules,
            securityPreset = "Turbo Mode",
            existingAllow = listOf("read_file(/tmp/a.txt)")
        )
        assertTrue(sets.allow.contains("command(*)"))
        assertTrue(sets.allow.contains("write_file(*)"))
        assertTrue(sets.allow.contains("read_file(/tmp/a.txt)"))
        assertTrue(sets.deny.contains("command(rm -rf*)"))
        assertTrue(sets.ask.contains("write_file(/sdcard/*)"))
    }

    @Test
    fun buildPermissionSets_autoGrantsOnlyReadOnlyWildcardsAndStripsTurboWildcards() {
        val sets = PermissionConfigService.buildPermissionSets(
            rules = listOf(PermissionRule("command", "git status", "allow")),
            securityPreset = "Auto",
            existingAllow = listOf("command(*)", "write_file(*)", "read_file(/ws/*)")
        )
        assertTrue(sets.allow.contains("read_file(*)"))
        assertTrue(sets.allow.contains("read_url(*)"))
        assertTrue(sets.allow.contains("command(git status)"))
        assertTrue(sets.allow.contains("read_file(/ws/*)"))
        assertFalse(sets.allow.contains("command(*)"))
        assertFalse(sets.allow.contains("write_file(*)"))
    }

    @Test
    fun buildPermissionSets_requestReviewGrantsNoWildcardsAndEnforcesPrecedence() {
        val rules = listOf(
            PermissionRule("read_file", "/secret/*", "allow"),
            PermissionRule("read_file", "/secret/*", "deny"),
            PermissionRule("command", "pytest", "allow"),
            PermissionRule("command", "pytest", "ask")
        )
        val sets = PermissionConfigService.buildPermissionSets(
            rules = rules,
            securityPreset = "Request Review",
            existingAllow = listOf("command(*)", "read_url(*)", "mcp(custom)")
        )
        assertFalse(sets.allow.contains("command(*)"))
        assertFalse(sets.allow.contains("read_url(*)"))
        assertTrue(sets.allow.contains("mcp(custom)"))
        assertFalse(sets.allow.contains("read_file(/secret/*)"))
        assertTrue(sets.deny.contains("read_file(/secret/*)"))
        assertFalse(sets.allow.contains("command(pytest)"))
        assertTrue(sets.ask.contains("command(pytest)"))
    }

    @Test
    fun securePrefsHelper_aesGcmRoundTripAndTamperDetection() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val key = keyGen.generateKey()

        val secret = "sk-antigravity-secret-token-98765"
        val encrypted = SecurePrefsHelper.encryptWithSecretKey(key, secret)
        assertTrue(SecurePrefsHelper.isEncrypted(encrypted))
        assertFalse(encrypted.contains(secret))

        val decrypted = SecurePrefsHelper.decryptWithSecretKey(key, encrypted)
        assertEquals(secret, decrypted)

        // Malformed payload is rejected safely
        assertNull(SecurePrefsHelper.decryptWithSecretKey(key, encrypted.dropLast(1) + "!"))

        // Tamper an actual decoded ciphertext byte and verify GCM tag fails
        val parsed = SecurePrefsHelper.parseEncryptedPayload(encrypted)!!
        val tamperedCt = parsed.second.copyOf().apply { this[0] = (this[0].toInt() xor 0xFF).toByte() }
        val tampered = SecurePrefsHelper.formatEncryptedPayload(parsed.first, tamperedCt)
        var threwAuthError = false
        try {
            SecurePrefsHelper.decryptWithSecretKey(key, tampered)
        } catch (_: AEADBadTagException) {
            threwAuthError = true
        }
        assertTrue(threwAuthError)
        assertNull(SecurePrefsHelper.parseEncryptedPayload("plaintext-value"))
    }

    @Test
    fun customApiExecutor_securityPresetNormalization_respectsDefaultAndTurboMode() {
        assertTrue(CustomApiExecutor.isAutoRunCommandsPreset("Turbo"))
        assertTrue(CustomApiExecutor.isAutoRunCommandsPreset("Turbo Mode"))
        assertTrue(CustomApiExecutor.isAutoRunCommandsPreset("Auto"))
        assertFalse(CustomApiExecutor.isAutoRunCommandsPreset("Default"))
        assertFalse(CustomApiExecutor.isAutoRunCommandsPreset("Request Review"))

        assertTrue(CustomApiExecutor.isTurboPreset("Turbo"))
        assertTrue(CustomApiExecutor.isTurboPreset("Turbo Mode"))
        assertFalse(CustomApiExecutor.isTurboPreset("Auto"))
        assertFalse(CustomApiExecutor.isTurboPreset("Default"))
    }

    @Test
    fun securePrefsHelper_decryptOrNull_distinguishesPlaintextVsCorruptCiphertext() {
        assertEquals("", SecurePrefsHelper.decryptOrNull(""))
        assertEquals("legacy-plaintext", SecurePrefsHelper.decryptOrNull("legacy-plaintext"))
        assertNull(SecurePrefsHelper.decryptOrNull("enc:v1:invalid-base64-payload"))
    }
}
