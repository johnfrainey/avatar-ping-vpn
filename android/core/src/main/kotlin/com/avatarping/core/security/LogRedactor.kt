package com.avatarping.core.security

/**
 * Strips sensitive values (UUIDs, passwords, REALITY private/public keys, auth tokens,
 * and subscription query secrets) before any string reaches log buffers or Logcat.
 */
object LogRedactor {
    private val uuidRegex = Regex(
        """\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b"""
    )
    private val jsonSecretRegex = Regex(
        """"(id|password|privateKey|publicKey|shortId|token|secret|authorization|auth)"\s*:\s*"[^"]*"""",
        RegexOption.IGNORE_CASE
    )
    private val urlQuerySecretRegex = Regex(
        """([?&](token|key|password|pwd|pbk|sid|auth|secret|signature)=)[^&\s]+""",
        RegexOption.IGNORE_CASE
    )
    private val userInfoRegex = Regex("""(://[^:/\s]+:)[^@/\s]+(@)""")
    private val bearerRegex = Regex("""(Bearer\s+)[A-Za-z0-9._\-]+""", RegexOption.IGNORE_CASE)

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var output = input
        output = uuidRegex.replace(output, "[REDACTED_UUID]")
        output = jsonSecretRegex.replace(output) { "\"${it.groupValues[1]}\":\"[REDACTED]\"" }
        output = urlQuerySecretRegex.replace(output) { "${it.groupValues[1]}[REDACTED]" }
        output = userInfoRegex.replace(output) { "${it.groupValues[1]}[REDACTED]${it.groupValues[2]}" }
        output = bearerRegex.replace(output) { "${it.groupValues[1]}[REDACTED]" }
        return output
    }
}
