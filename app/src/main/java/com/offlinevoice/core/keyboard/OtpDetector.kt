package com.offlinevoice.core.keyboard

import java.util.Locale

/**
 * Pure-Kotlin OTP field classifier and verification code extractor.
 *
 * Designed for Android IMEs using zero-permission SMS Retriever broadcasts, clipboard
 * notifications, and system autofill hints.
 */
object OtpDetector {

    // Mirror of android.text.InputType bitmask constants (pure Kotlin, zero android.* deps)
    const val TYPE_MASK_CLASS = 0x0000000F
    const val TYPE_MASK_VARIATION = 0x00000FF0
    const val TYPE_CLASS_TEXT = 0x00000001
    const val TYPE_CLASS_NUMBER = 0x00000002
    const val TYPE_CLASS_PHONE = 0x00000003
    const val TYPE_CLASS_DATETIME = 0x00000004
    const val TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010
    const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    const val TYPE_TEXT_FLAG_MULTI_LINE = 0x00020000

    private val OTP_AUTOFILL_HINTS = setOf(
        "smsotpcode",
        "otp",
        "onetimecode",
        "one-time-code",
        "2fa",
        "verificationcode",
        "securitycode",
        "passcode",
        "mfa",
        "totp",
        "authcode"
    )

    private val NUMERIC_AUTOFILL_HINTS = setOf(
        "phone",
        "phonenumber",
        "phonenational",
        "mobilenumber",
        "mobile",
        "tel",
        "postalcode",
        "zipcode"
    )

    private val NUMERIC_FIELD_KEYWORDS = listOf(
        "mobile number",
        "phone number",
        "telephone",
        "contact number",
        "enter mobile",
        "enter phone",
        "enter pin",
        "pin number",
        "atm pin",
        "zip code",
        "postal code",
        "মোবাইল নম্বর",
        "ফোন নম্বর",
        "পিন"
    )

    private val OTP_FIELD_KEYWORDS = listOf(
        "otp",
        "one-time",
        "one time",
        "verification",
        "verify",
        "security code",
        "passcode",
        "2fa",
        "two-factor",
        "two factor",
        "auth code",
        "login code",
        "confirm code",
        "confirmation code",
        "sms code",
        "pin code",
        "enter code",
        "6-digit",
        "4-digit",
        "digit code",
        "ওটিপি",
        "ভেরিফিকেশন",
        "কোড",
        "ओटीपी",
        "कोड"
    )

    private val OTP_MESSAGE_KEYWORDS = listOf(
        "otp",
        "one-time",
        "one time",
        "verification",
        "verify",
        "security code",
        "login code",
        "sign-in code",
        "signin code",
        "confirmation code",
        "passcode",
        "auth code",
        "2fa",
        "pin",
        "code",
        "g-",
        "fb-",
        "ওটিপি",
        "ভেরিফিকেশন",
        "কোড",
        "পিন",
        "ओटीपी",
        "कोड",
        "सत्यापन"
    )

    // Matches prefixed codes like "G-482916", "FB-901234", or standalone 4..8 digit numeric codes
    private val PREFIXED_NUMERIC_REGEX = Regex("""(?i)\b(?:G|FB|WA|TG|OTP)[-\s]?(\d{4,8})\b""")
    private val STANDALONE_NUMERIC_REGEX = Regex("""(?<![+\d.,])\b(\d{4,8})\b(?![\d.,-])""")
    // Matches 6..8 char uppercase alphanumeric codes containing both letters and digits (e.g. "A7K9P2")
    private val ALPHANUMERIC_OTP_REGEX = Regex("""\b(?=[A-Z0-9]{6,8}\b)(?=.*[A-Z])(?=.*\d)[A-Z0-9]{6,8}\b""")
    private val BARE_OTP_CLIPBOARD_REGEX = Regex("""^\s*(?:(?:G|FB|WA|OTP)[-\s]?)?(\d{4,8})\s*$""", RegexOption.IGNORE_CASE)
    private val CURRENCY_PREFIX_REGEX = Regex("""(?i)(?:rs\.?|inr|bdt|tk\.?|usd|eur|gbp|\$|€|£|৳|₹)\s*$""")
    private val PHONE_OR_HELPLINE_CONTEXT_REGEX = Regex("""(?i)(?:helpline|call|contact|support|phone|mobile|hotline|tel|dial|customer care)\s*[:\-]?\s*$""")
    private val EXPIRY_SUFFIX_REGEX = Regex("""(?i)^\s*(?:min|mins|minute|minutes|sec|secs|second|seconds|hr|hrs|hour|hours|days?)\b""")

    private val OTP_FIELD_EXCLUSIONS = listOf(
        "captcha",
        "security code",
        "math captcha",
        "aadhaar",
        "aadhar",
        "mobile number",
        "phone number",
        "amount",
        "quantity",
        "price",
        "zip code",
        "postal code",
        "pin code",
        "ifsc",
        "account number",
        "date of birth",
        "dob",
        "ক্যাপচা",
        "कैप्चा"
    )

    private val NON_OTP_CONTEXT_REGEX = Regex(
        """(?i)(?:pin\s*code|postal\s*code|zip\s*code|error\s*code|ifsc(?:\s*code)?|branch\s*code|captcha(?:\s*code)?|security\s*code\s*shown|tracking(?:\s*(?:id|no|number|code))?|order\s*(?:id|no|number)|ref(?:erence)?\s*(?:no|id|code))\s*(?:is|[:\-=])?\s*$"""
    )

    /**
     * Determines whether the focused host input field is likely expecting an OTP / 2FA code.
     * Explicitly excludes captcha, Aadhaar, mobile/phone, amount, and postal code fields.
     */
    fun isOtpField(
        inputType: Int,
        autofillHints: List<String> = emptyList(),
        hintText: String? = null,
        labelText: String? = null,
        fieldName: String? = null
    ): Boolean {
        val combinedMeta = listOfNotNull(hintText, labelText, fieldName)
            .joinToString(" ")
            .lowercase(Locale.ROOT)

        // Never classify captcha / Aadhaar / phone / postal fields as OTP fields
        val hasExplicitOtpWord = combinedMeta.contains("otp") ||
            combinedMeta.contains("one-time") ||
            combinedMeta.contains("one time") ||
            combinedMeta.contains("2fa") ||
            combinedMeta.contains("totp") ||
            combinedMeta.contains("ওটিপি") ||
            combinedMeta.contains("ओटीपी")
        if (!hasExplicitOtpWord && combinedMeta.isNotBlank() && OTP_FIELD_EXCLUSIONS.any { combinedMeta.contains(it) }) {
            return false
        }

        // 1. Explicit Android autofillHints (e.g. View.AUTOFILL_HINT_SMS_OTP, "oneTimeCode", "2fa")
        for (rawHint in autofillHints) {
            val normalized = rawHint.lowercase(Locale.ROOT).replace("_", "").replace(" ", "")
            if (OTP_AUTOFILL_HINTS.any { normalized.contains(it) }) {
                return true
            }
        }

        // 2. Hint / label / fieldName keyword match
        if (combinedMeta.isNotBlank() && OTP_FIELD_KEYWORDS.any { combinedMeta.contains(it) }) {
            return true
        }

        // 3. Number password (PIN / OTP boxes) or single-digit numeric OTP fields
        val inputClass = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        if (inputClass == TYPE_CLASS_NUMBER && variation == TYPE_NUMBER_VARIATION_PASSWORD && !combinedMeta.contains("atm")) {
            return true
        }
        if (inputClass == TYPE_CLASS_NUMBER && combinedMeta.contains("code") && !combinedMeta.contains("zip") && !combinedMeta.contains("postal")) {
            return true
        }

        return false
    }

    /**
     * Returns true when the focused field is a numeric, number-password, phone, or datetime input.
     */
    fun isNumericInput(inputType: Int): Boolean {
        val inputClass = inputType and TYPE_MASK_CLASS
        return inputClass == TYPE_CLASS_NUMBER ||
            inputClass == TYPE_CLASS_PHONE ||
            inputClass == TYPE_CLASS_DATETIME
    }

    /**
     * Returns true when focusing this input field should automatically switch the keyboard layout
     * to the 0-9 Number Pad (numeric, phone, number-password, OTP/PIN, or mobile number fields),
     * and false when it should stay in Standard Text Mode (`TYPE_CLASS_TEXT` or non-numeric).
     */
    fun shouldUseNumberPad(
        inputType: Int,
        autofillHints: List<String> = emptyList(),
        hintText: String? = null,
        labelText: String? = null,
        fieldName: String? = null
    ): Boolean {
        val inputClass = inputType and TYPE_MASK_CLASS
        if (inputClass == TYPE_CLASS_NUMBER ||
            inputClass == TYPE_CLASS_PHONE ||
            inputClass == TYPE_CLASS_DATETIME
        ) {
            return true
        }

        // Standard text passwords require letters/symbols rather than pure Number Pad
        val variation = inputType and TYPE_MASK_VARIATION
        if (inputClass == TYPE_CLASS_TEXT && variation == TYPE_TEXT_VARIATION_PASSWORD) {
            return false
        }

        // Multiline text editors should always remain in Standard Text Mode
        if ((inputType and TYPE_TEXT_FLAG_MULTI_LINE) != 0) {
            return false
        }

        if (isOtpField(inputType, autofillHints, hintText, labelText, fieldName)) {
            return true
        }

        for (rawHint in autofillHints) {
            val normalized = rawHint.lowercase(Locale.ROOT).replace("_", "").replace(" ", "")
            if (NUMERIC_AUTOFILL_HINTS.any { normalized.contains(it) }) {
                return true
            }
        }

        val combinedMeta = listOfNotNull(hintText, labelText, fieldName)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
        if (combinedMeta.isNotBlank() && NUMERIC_FIELD_KEYWORDS.any { combinedMeta.contains(it) }) {
            return true
        }

        return false
    }

    /**
     * Extracts the most likely 4–8 digit numeric (or 6–8 char alphanumeric) OTP verification code
     * from an SMS body or clipboard string.
     *
     * @param message Raw SMS text or clipboard content.
     * @param requireContextKeyword When true (default, used for SMS or arbitrary clipboard strings),
     *   requires an OTP/verification keyword unless the entire string is a bare 4–8 digit code.
     *   When false (e.g. focused field is confirmed OTP and clipboard holds a bare code), accepts
     *   a standalone 4–8 digit code directly while still rejecting years/amounts/phone numbers.
     */
    fun extractOtpCode(message: String, requireContextKeyword: Boolean = true): String? {
        val trimmed = message.trim()
        if (trimmed.isEmpty() || trimmed.length > 600) return null

        // Normalize Bengali & Devanagari numerals to ASCII digits so localized SMS OTPs work too
        val normalized = normalizeIndicDigits(trimmed)

        // Fast path: bare clipboard OTP like "482916" or "G-482916"
        val bareMatch = BARE_OTP_CLIPBOARD_REGEX.matchEntire(normalized)
        if (bareMatch != null) {
            val code = bareMatch.groupValues[1]
            if (!isLikelyStandaloneYear(code) || !requireContextKeyword) {
                return code
            }
        }

        val lower = normalized.lowercase(Locale.ROOT)
        val keywordPositions = findKeywordPositions(lower)
        val hasContextKeyword = keywordPositions.isNotEmpty()

        if (requireContextKeyword && !hasContextKeyword) {
            // Still allow explicit Google/Facebook prefixed verification codes like "G-482916"
            val prefixed = PREFIXED_NUMERIC_REGEX.find(normalized)
            return prefixed?.groupValues?.getOrNull(1)
        }

        // Priority 1: Explicit prefixed codes like "G-482916" or "FB-901234"
        PREFIXED_NUMERIC_REGEX.find(normalized)?.let { match ->
            return match.groupValues[1]
        }

        // Priority 2: Score all 4..8 digit numeric candidates by proximity to OTP keywords & length
        var bestCode: String? = null
        var bestScore = Int.MIN_VALUE

        for (match in STANDALONE_NUMERIC_REGEX.findAll(normalized)) {
            val code = match.groupValues[1]
            val start = match.range.first
            val end = match.range.last + 1

            val before = normalized.substring(maxOf(0, start - 28), start)
            val after = normalized.substring(end, minOf(normalized.length, end + 18))

            // Skip currency amounts ("Rs. 1500", "৳5000"), helplines, and non-OTP codes ("PIN code: 110001")
            if (CURRENCY_PREFIX_REGEX.containsMatchIn(before)) continue
            if (PHONE_OR_HELPLINE_CONTEXT_REGEX.containsMatchIn(before)) continue
            if (NON_OTP_CONTEXT_REGEX.containsMatchIn(before)) continue
            if (EXPIRY_SUFFIX_REGEX.containsMatchIn(after)) continue
            if (!hasContextKeyword && isLikelyStandaloneYear(code)) continue

            var score = when (code.length) {
                6 -> 100
                4 -> 85
                5 -> 75
                8 -> 70
                7 -> 65
                else -> 50
            }

            if (keywordPositions.isNotEmpty()) {
                val minDist = keywordPositions.minOf { pos -> kotlin.math.abs(start - pos) }
                // Strongly prefer numbers appearing right after/near an OTP keyword
                score += (90 - minDist.coerceAtMost(90))
                val precededByKeyword = keywordPositions.any { pos -> pos <= start && (start - pos) <= 45 }
                if (precededByKeyword) score += 45
            }

            if (isLikelyStandaloneYear(code)) {
                score -= 60
            }

            if (score > bestScore) {
                bestScore = score
                bestCode = code
            }
        }

        if (bestCode != null) return bestCode

        // Priority 3: 6..8 char uppercase alphanumeric OTP when message clearly contains OTP keywords
        if (hasContextKeyword) {
            ALPHANUMERIC_OTP_REGEX.find(normalized)?.let { return it.value }
        }

        return null
    }

    private fun findKeywordPositions(lower: String): List<Int> {
        val positions = mutableListOf<Int>()
        for (kw in OTP_MESSAGE_KEYWORDS) {
            var idx = lower.indexOf(kw)
            while (idx >= 0) {
                positions.add(idx)
                idx = lower.indexOf(kw, idx + kw.length)
            }
        }
        return positions
    }

    private fun isLikelyStandaloneYear(code: String): Boolean {
        if (code.length != 4) return false
        val year = code.toIntOrNull() ?: return false
        return year in 1990..2035
    }

    /**
     * Extracts a pure digit sequence (4..16 digits) suitable for sequential multi-box or single-box
     * entry (e.g., 4/6-digit OTPs, PINs, 10-digit phone numbers, and 12-digit Aadhaar/ID grids).
     *
     * Handles bare numbers ("482916", "123456789012"), grouped numbers ("1234 5678 9012",
     * "1234-5678-9012", "482 916"), prefixed OTPs ("G-482916"), and optionally full OTP SMS strings
     * when [allowFullSentenceOtp] is true.
     */
    fun extractMultiBoxDigits(text: String, allowFullSentenceOtp: Boolean = true): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 600) return null

        val normalized = normalizeIndicDigits(trimmed)

        if (normalized.length in 4..16 && normalized.all { it in '0'..'9' }) {
            return normalized
        }

        val barePrefixed = BARE_OTP_CLIPBOARD_REGEX.matchEntire(normalized)
        if (barePrefixed != null) {
            return barePrefixed.groupValues[1]
        }

        val onlyDigitsAndSeparators = normalized.all {
            it in '0'..'9' || it == ' ' || it == '-' || it == '\u00A0'
        }
        if (onlyDigitsAndSeparators) {
            val groups = normalized.split(' ', '-', '\u00A0').filter { it.isNotEmpty() }
            if (groups.isNotEmpty() && groups.all { group -> group.all { it in '0'..'9' } }) {
                val joined = groups.joinToString("")
                if (joined.length in 4..16) {
                    val isHyphenDate = normalized.contains('-') && (
                        groups.map { it.length } == listOf(4, 2, 2) ||
                            groups.map { it.length } == listOf(2, 2, 4)
                        )
                    if (allowFullSentenceOtp || !isHyphenDate) {
                        return joined
                    }
                }
            }
        }

        if (allowFullSentenceOtp) {
            val otp = extractOtpCode(normalized, requireContextKeyword = true)
            if (!otp.isNullOrEmpty() && otp.all { it in '0'..'9' || it.isLetter() }) {
                return otp
            }
        }
        return null
    }

    private fun normalizeIndicDigits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                in '\u09E6'..'\u09EF' -> sb.append(('0'.code + (ch.code - '\u09E6'.code)).toChar())
                in '\u0966'..'\u096F' -> sb.append(('0'.code + (ch.code - '\u0966'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}

