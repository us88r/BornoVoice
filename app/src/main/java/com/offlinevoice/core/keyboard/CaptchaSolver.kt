package com.offlinevoice.core.keyboard

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

enum class CaptchaKind {
    MATH,
    TEXT
}

data class CaptchaSolution(
    val rawText: String,
    val answer: String,
    val kind: CaptchaKind,
    val expression: String? = null,
    val detectedAtMs: Long = 0L
)

/**
 * Pure-Kotlin captcha field detector, arithmetic solver, and case-sensitive text extractor.
 *
 * Strictly preserves original uppercase/lowercase characters and digit order for text captchas
 * (e.g., `"fEkP52"` -> `"fEkP52"`).
 */
object CaptchaSolver {

    private val CAPTCHA_FIELD_KEYWORDS = listOf(
        "captcha",
        "security code",
        "enter security",
        "enter captcha",
        "captcha code",
        "captcha image",
        "captcha text",
        "enter characters",
        "type the characters",
        "enter shown",
        "text shown",
        "characters shown",
        "shown in image",
        "shown above",
        "type the text",
        "enter the text",
        "enter above",
        "verify captcha",
        "human verification",
        "verify you are human",
        "solve",
        "enter answer",
        "enter result",
        "math captcha",
        "security check",
        "image code",
        "image verification",
        "refresh captcha",
        "ক্যাপচা",
        "নিরাপত্তা কোড",
        "कैप्चा",
        "सुरक्षा कोड"
    )

    // Explicit OTP / non-captcha field exclusions so random screen text is NEVER typed into an OTP box
    private val NON_CAPTCHA_FIELD_EXCLUSIONS = listOf(
        "otp",
        "one-time",
        "one time",
        "sms code",
        "2fa",
        "two-factor",
        "two factor",
        "totp",
        "mfa",
        "auth code",
        "login code",
        "verification code",
        "email otp",
        "mobile otp",
        "aadhaar otp",
        "enter otp",
        "ওটিপি",
        "ओटीपी"
    )

    private val CAPTCHA_IMAGE_HINT_KEYWORDS = listOf(
        "captcha",
        "seccode",
        "security",
        "challenge",
        "verifimg",
        "imgcode",
        "capimg"
    )

    private val IGNORED_UI_WORDS = setOf(
        "captcha", "refresh", "reload", "retry", "reset", "submit", "verify", "verification",
        "enter", "type", "code", "security", "check", "image", "audio", "listen", "human",
        "please", "below", "above", "shown", "text", "letters", "numbers", "characters",
        "answer", "result", "solve", "login", "signin", "signup", "register", "continue",
        "password", "username", "email", "mobile", "phone", "number", "next", "back", "done",
        "close", "cancel", "search", "help", "change", "new", "invalid", "wrong", "required",
        "sensitive", "case", "match", "exact", "field", "input", "box", "button", "here",
        "aadhaar", "aadhar", "uidai", "npci", "seeding", "status", "bank", "portal", "home",
        "english", "hindi", "select", "send", "resend", "valid", "expire", "minutes", "seconds",
        "generate", "loading", "wait", "view", "download", "print", "update", "confirm"
    )

    // Matches expressions such as "13 + 19", "13 + 19 = ?", "25 - 7 =", "6 x 8", "24 ÷ 4 = ?"
    private val MATH_SYMBOL_REGEX = Regex(
        """(?<![\dA-Za-z.,])(\d{1,4})\s*([+\-×÷*/xX])\s*(\d{1,4})(?:\s*=\s*\??|\s*\?)?(?![\dA-Za-z.,])"""
    )

    // Matches word operators such as "13 plus 19", "20 minus 8", "7 times 6", "18 divided by 3"
    private val MATH_WORD_REGEX = Regex(
        """(?i)(?<!\d)(\d{1,4})\s+(plus|minus|times|multiplied\s+by|divided\s+by)\s+(\d{1,4})(?:\s*=\s*\??|\s*\?)?(?!\d)"""
    )

    // Matches potential date formats (e.g. "2026-12-18" or "12/18/2026") to reject false math hits
    private val DATE_LIKE_REGEX = Regex("""\b(?:\d{4}[-/]\d{1,2}[-/]\d{1,2}|\d{1,2}[-/]\d{1,2}[-/]\d{2,4})\b""")

    // Matches standalone alphanumeric captcha tokens (4..10 chars) while preserving original case
    private val TOKEN_CANDIDATE_REGEX = Regex("""\b([A-Za-z0-9]{4,10})\b""")

    // Matches noisy spaced OCR captcha tokens like "f E k P 5 2"
    private val SPACED_CAPTCHA_REGEX = Regex("""^(?:[A-Za-z0-9]\s+){3,9}[A-Za-z0-9]$""")

    /**
     * Returns true when the focused input field metadata looks like a captcha entry field.
     * Explicitly returns `false` for OTP / 2FA fields so captcha text is never misrouted into OTP boxes.
     */
    fun isCaptchaField(
        hintText: String? = null,
        labelText: String? = null,
        fieldName: String? = null,
        contentDescription: String? = null,
        viewIdResourceName: String? = null
    ): Boolean {
        val combined = listOfNotNull(hintText, labelText, fieldName, contentDescription, viewIdResourceName)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
        if (combined.isBlank()) return false
        val hasExplicitCaptcha = combined.contains("captcha") ||
            combined.contains("security code") ||
            combined.contains("math captcha") ||
            combined.contains("ক্যাপচা") ||
            combined.contains("कैप्चा")
        if (!hasExplicitCaptcha && NON_CAPTCHA_FIELD_EXCLUSIONS.any { combined.contains(it) }) {
            return false
        }
        return CAPTCHA_FIELD_KEYWORDS.any { combined.contains(it) }
    }

    /**
     * Returns true when a node's attributes suggest it is a captcha image (`<img>` / `ImageView`).
     */
    fun isLikelyCaptchaImageHint(
        contentDescription: String? = null,
        viewIdResourceName: String? = null,
        text: String? = null
    ): Boolean {
        val combined = listOfNotNull(contentDescription, viewIdResourceName, text)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
        if (combined.isBlank()) return false
        return CAPTCHA_IMAGE_HINT_KEYWORDS.any { combined.contains(it) }
    }

    /**
     * Returns true when the visible screen text contains captcha-related prompts or labels.
     */
    fun hasCaptchaContext(screenTexts: List<String>): Boolean {
        if (screenTexts.isEmpty()) return false
        val joined = screenTexts.joinToString(" ").lowercase(Locale.ROOT)
        return CAPTCHA_FIELD_KEYWORDS.any { joined.contains(it) }
    }

    /**
     * Scans all visible screen text fragments (from Accessibility node tree or ML Kit OCR)
     * and returns the best detected math or case-sensitive text captcha solution.
     */
    fun findBestCaptchaInScreenText(
        screenTexts: List<String>,
        hasCaptchaContext: Boolean = hasCaptchaContext(screenTexts),
        detectedAtMs: Long = System.currentTimeMillis()
    ): CaptchaSolution? {
        if (screenTexts.isEmpty()) return null

        // Priority 1: Arithmetic math captcha (exact calculation)
        for (line in screenTexts) {
            val math = solveMathCaptcha(
                text = line,
                requireQuestionOrEquals = !hasCaptchaContext,
                detectedAtMs = detectedAtMs
            )
            if (math != null) return math
        }

        // Also check across short adjacent fragments (e.g., TextViews split into "13", "+", "19")
        if (hasCaptchaContext) {
            val joinedShort = screenTexts
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.length <= 24 }
                .joinToString(" ")
            if (joinedShort.isNotBlank()) {
                val math = solveMathCaptcha(
                    text = joinedShort,
                    requireQuestionOrEquals = false,
                    detectedAtMs = detectedAtMs
                )
                if (math != null) return math
            }
        }

        // Priority 2: Case-sensitive text / alphanumeric captcha (only when captcha context exists)
        if (hasCaptchaContext) {
            return extractTextCaptcha(screenTexts, hasCaptchaContext = true, detectedAtMs = detectedAtMs)
        }
        return null
    }

    /**
     * Detects and accurately solves a math captcha expression such as:
     * `"13 + 19"`, `"13 + 19 = ?"`, `"24 ÷ 4 ="`, `"9 x 7"`, `"What is 15 minus 6?"`.
     */
    fun solveMathCaptcha(
        text: String,
        requireQuestionOrEquals: Boolean = false,
        detectedAtMs: Long = System.currentTimeMillis()
    ): CaptchaSolution? {
        val raw = text.trim()
        if (raw.isEmpty() || raw.length > 200) return null

        // Reject date strings like "2026-12-18" or "12/18/2026"
        if (DATE_LIKE_REGEX.containsMatchIn(raw)) return null

        val normalized = normalizeMathText(raw)
        val hasEqualsOrQuestion = normalized.contains('=') ||
            normalized.contains('?') ||
            raw.contains("what is", ignoreCase = true) ||
            raw.contains("solve", ignoreCase = true) ||
            raw.contains("captcha", ignoreCase = true)

        if (requireQuestionOrEquals && !hasEqualsOrQuestion) {
            return null
        }

        // Try symbolic arithmetic first
        for (match in MATH_SYMBOL_REGEX.findAll(normalized)) {
            val leftRaw = match.groupValues[1]
            val opRaw = match.groupValues[2]
            val rightRaw = match.groupValues[3]

            // Guard against phone-number fragments ("123-456") or dimensions unless explicit equation
            val matchedText = match.value.trim()
            if (opRaw == "-" && !hasEqualsOrQuestion && (leftRaw.length >= 3 && rightRaw.length >= 3)) {
                continue
            }
            if ((opRaw == "x" || opRaw == "X") && !hasEqualsOrQuestion && leftRaw.length >= 3 && rightRaw.length >= 3) {
                continue
            }
            if (opRaw == "/" && !hasEqualsOrQuestion) {
                // Avoid matching fractions/ratios like "3/5" in ordinary UI copy
                continue
            }

            val answer = evaluateBinaryOp(leftRaw, opRaw, rightRaw) ?: continue
            val prettyOp = when (opRaw) {
                "x", "X", "*" -> "×"
                "/" -> "÷"
                else -> opRaw
            }
            return CaptchaSolution(
                rawText = matchedText,
                answer = answer,
                kind = CaptchaKind.MATH,
                expression = "$leftRaw $prettyOp $rightRaw",
                detectedAtMs = detectedAtMs
            )
        }

        // Try word-based math prompts ("13 plus 19 = ?")
        val wordMatch = MATH_WORD_REGEX.find(normalized)
        if (wordMatch != null) {
            val leftRaw = wordMatch.groupValues[1]
            val opWord = wordMatch.groupValues[2].lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
            val rightRaw = wordMatch.groupValues[3]
            val opSymbol = when (opWord) {
                "plus" -> "+"
                "minus" -> "-"
                "times", "multiplied by" -> "×"
                "divided by" -> "÷"
                else -> return null
            }
            val answer = evaluateBinaryOp(leftRaw, opSymbol, rightRaw) ?: return null
            return CaptchaSolution(
                rawText = wordMatch.value.trim(),
                answer = answer,
                kind = CaptchaKind.MATH,
                expression = "$leftRaw $opSymbol $rightRaw",
                detectedAtMs = detectedAtMs
            )
        }

        return null
    }

    /**
     * Extracts a case-sensitive text or alphanumeric captcha token from OCR/screen lines.
     * Strictly preserves the exact uppercase/lowercase letters and digits in original order.
     */
    fun extractTextCaptcha(
        lines: List<String>,
        hasCaptchaContext: Boolean = true,
        detectedAtMs: Long = System.currentTimeMillis()
    ): CaptchaSolution? {
        if (lines.isEmpty()) return null

        var bestCandidate: String? = null
        var bestScore = Int.MIN_VALUE

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.length > 64) continue

            // Handle OCR output where captcha letters are spaced out: "f E k P 5 2"
            if (SPACED_CAPTCHA_REGEX.matches(line)) {
                val compacted = line.replace(Regex("""\s+"""), "")
                val score = scoreCaptchaToken(compacted, isStandaloneLine = true, hasCaptchaContext = hasCaptchaContext)
                if (score > bestScore) {
                    bestScore = score
                    bestCandidate = compacted
                }
                continue
            }

            val isStandaloneLine = !line.contains(' ')
            for (match in TOKEN_CANDIDATE_REGEX.findAll(line)) {
                val token = match.groupValues[1]
                val score = scoreCaptchaToken(
                    token = token,
                    isStandaloneLine = isStandaloneLine,
                    hasCaptchaContext = hasCaptchaContext
                )
                if (score > bestScore) {
                    bestScore = score
                    bestCandidate = token
                }
            }
        }

        val chosen = bestCandidate ?: return null
        val minThreshold = if (hasCaptchaContext) 35 else 65
        if (bestScore < minThreshold) return null

        return CaptchaSolution(
            rawText = chosen,
            answer = chosen, // Exact case-sensitive preservation!
            kind = CaptchaKind.TEXT,
            expression = null,
            detectedAtMs = detectedAtMs
        )
    }

    private fun scoreCaptchaToken(
        token: String,
        isStandaloneLine: Boolean,
        hasCaptchaContext: Boolean
    ): Int {
        if (token.length !in 4..10) return Int.MIN_VALUE
        if (IGNORED_UI_WORDS.contains(token.lowercase(Locale.ROOT))) return Int.MIN_VALUE

        val hasLower = token.any { it in 'a'..'z' }
        val hasUpper = token.any { it in 'A'..'Z' }
        val hasDigit = token.any { it in '0'..'9' }

        // Avoid picking common standalone dictionary words unless they have digits or mixed case
        if (!hasDigit && !(hasLower && hasUpper)) {
            if (!isStandaloneLine) return Int.MIN_VALUE
            // All-lowercase ordinary words like "welcome" are unlikely captchas
            if (hasLower && !hasUpper) return Int.MIN_VALUE
        }

        var score = 0
        if (token.length in 5..7) score += 30 else if (token.length in 4..8) score += 20 else score += 10
        if (hasLower && hasUpper) score += 35
        if (hasDigit && (hasLower || hasUpper)) score += 30
        if (isStandaloneLine) score += 20
        if (hasCaptchaContext) score += 15

        // Slight penalty for pure 4-digit years ("2026")
        if (token.all { it in '0'..'9' }) {
            val year = token.toIntOrNull()
            if (token.length == 4 && year != null && year in 1990..2035) {
                score -= 50
            } else {
                score += 5
            }
        }

        return score
    }

    private fun evaluateBinaryOp(leftRaw: String, op: String, rightRaw: String): String? {
        val left = leftRaw.toLongOrNull() ?: return null
        val right = rightRaw.toLongOrNull() ?: return null
        return when (op) {
            "+" -> (left + right).toString()
            "-" -> (left - right).toString()
            "*", "x", "X", "×" -> (left * right).toString()
            "/", "÷" -> {
                if (right == 0L) return null
                if (left % right == 0L) {
                    (left / right).toString()
                } else {
                    BigDecimal.valueOf(left)
                        .divide(BigDecimal.valueOf(right), 2, RoundingMode.HALF_UP)
                        .stripTrailingZeros()
                        .toPlainString()
                }
            }
            else -> null
        }
    }

    private fun normalizeMathText(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '\u09E6'..'\u09EF' -> sb.append(('0'.code + (ch.code - '\u09E6'.code)).toChar())
                in '\u0966'..'\u096F' -> sb.append(('0'.code + (ch.code - '\u0966'.code)).toChar())
                '＋' -> sb.append('+')
                '−', '–', '—' -> sb.append('-')
                '×', '⋅', '·' -> sb.append('×')
                '÷' -> sb.append('÷')
                '＝' -> sb.append('=')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
