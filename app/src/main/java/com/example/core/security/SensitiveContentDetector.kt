package com.example.core.security

/**
 * Detects sensitive fields and secrets (passwords, OTPs, API tokens, auth headers)
 * so Nexa never extracts or transmits sensitive screen content or logs credentials.
 */
object SensitiveContentDetector {

    private val sensitiveFieldKeywords = listOf(
        "password", "passcode", "pin", "otp", "one-time", "2fa", "mfa",
        "verification code", "security code", "cvv", "cvc", "secret",
        "private key", "seed phrase", "recovery phrase", "api key", "bearer"
    )

    private val secretPatterns = listOf(
        Regex("""AIza[0-9A-Za-z\-_]{20,}"""),
        Regex("""sk-[A-Za-z0-9]{20,}"""),
        Regex("""ghp_[A-Za-z0-9]{20,}"""),
        Regex("""Bearer\s+[A-Za-z0-9\-._~+/]+=*""", RegexOption.IGNORE_CASE),
        Regex("""\b\d{6}\b""")
    )

    fun isSensitiveUiField(
        isPasswordNode: Boolean,
        labelOrHint: String?,
        resourceId: String?
    ): Boolean {
        if (isPasswordNode) return true
        val combined = listOfNotNull(labelOrHint, resourceId).joinToString(" ").lowercase()
        return sensitiveFieldKeywords.any { combined.contains(it) }
    }

    fun containsPotentialSecret(text: String): Boolean {
        if (text.isBlank()) return false
        return secretPatterns.any { it.containsMatchIn(text) }
    }

    fun redactForLog(input: String): String {
        var result = input
        result = result.replace(Regex("""(Bearer\s+)[A-Za-z0-9\-._~+/]+=*""", RegexOption.IGNORE_CASE), "$1[REDACTED]")
        result = result.replace(Regex("""AIza[0-9A-Za-z\-_]{20,}"""), "[REDACTED_KEY]")
        result = result.replace(Regex("""sk-[A-Za-z0-9]{20,}"""), "[REDACTED_KEY]")
        result = result.replace(Regex("""ghp_[A-Za-z0-9]{20,}"""), "[REDACTED_TOKEN]")
        return result
    }
}
