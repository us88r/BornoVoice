package com.offlinevoice.core.keyboard

/**
 * Pure-Kotlin Smart Enter key action resolver that maps Android EditorInfo `imeOptions`,
 * `inputType`, and host `packageName` to dynamic Enter key visuals and submission behavior.
 *
 * Ensures terminal emulators (e.g., Termux, ConnectBot, JuiceSSH) and raw `TYPE_NULL` or
 * `IME_ACTION_NONE` / `IME_ACTION_UNSPECIFIED` fields send raw `KeyEvent.KEYCODE_ENTER`
 * rather than `commitText("\n", 1)`.
 */
enum class SmartEnterAction(val fallbackLabel: String) {
    NEWLINE("↵"),
    GO("Go"),
    SEND("Send"),
    SEARCH("Search"),
    NEXT("Next"),
    DONE("Done"),
    PREVIOUS("Prev");

    companion object {
        // Mirror of android.view.inputmethod.EditorInfo and android.text.InputType constants
        const val IME_MASK_ACTION = 0x000000FF
        const val IME_ACTION_UNSPECIFIED = 0x00000000
        const val IME_ACTION_NONE = 0x00000001
        const val IME_ACTION_GO = 0x00000002
        const val IME_ACTION_SEARCH = 0x00000003
        const val IME_ACTION_SEND = 0x00000004
        const val IME_ACTION_NEXT = 0x00000005
        const val IME_ACTION_DONE = 0x00000006
        const val IME_ACTION_PREVIOUS = 0x00000007
        const val IME_FLAG_NO_ENTER_ACTION = 0x40000000
        const val TYPE_NULL = 0x00000000
        const val TYPE_TEXT_FLAG_MULTI_LINE = 0x00020000

        private val TERMINAL_PACKAGES = setOf(
            "com.termux",
            "com.termux.styling",
            "com.termux.api",
            "org.connectbot",
            "com.sonelli.juicessh",
            "com.server.auditor.ssh.client",
            "com.offsec.nethunter.termux",
            "jackpal.androidterm",
            "yarolegovich.materialterminal"
        )

        fun isTerminalPackage(packageName: String?): Boolean {
            if (packageName.isNullOrBlank()) return false
            val lower = packageName.lowercase()
            return lower in TERMINAL_PACKAGES ||
                lower.contains("termux") ||
                lower.contains("terminal") ||
                lower.endsWith(".ssh")
        }

        /**
         * Resolves the active input field's EditorInfo into a [SmartEnterSpec] governing both
         * Enter key rendering and tap behavior.
         */
        fun resolve(
            imeOptions: Int,
            inputType: Int,
            actionLabel: String? = null,
            actionId: Int = 0,
            packageName: String? = null
        ): SmartEnterSpec {
            val isTerminal = isTerminalPackage(packageName) || inputType == TYPE_NULL
            val noEnterAction = (imeOptions and IME_FLAG_NO_ENTER_ACTION) != 0
            val isMultiLine = (inputType and TYPE_TEXT_FLAG_MULTI_LINE) != 0
            val imeAction = imeOptions and IME_MASK_ACTION
            val cleanCustomLabel = actionLabel
                ?.trim()
                ?.takeIf { it.isNotEmpty() && it.length <= 8 }

            // Terminal apps (e.g., Termux) and TYPE_NULL raw views always require raw KEYCODE_ENTER
            if (isTerminal) {
                return SmartEnterSpec(
                    action = NEWLINE,
                    imeActionId = IME_ACTION_NONE,
                    customLabel = null,
                    shouldSubmitAction = false,
                    preferRawEnterKey = true
                )
            }

            // Explicit multi-line fields or fields disabling Enter action should send KEYCODE_ENTER
            // (with commitText("\n", 1) fallback only if the editor rejects key events)
            if (noEnterAction || isMultiLine) {
                return SmartEnterSpec(
                    action = NEWLINE,
                    imeActionId = IME_ACTION_NONE,
                    customLabel = null,
                    shouldSubmitAction = false,
                    preferRawEnterKey = true
                )
            }

            // Custom EditorInfo actionId + actionLabel from host apps (e.g. "Login", "Verify")
            if (actionId != 0 && !cleanCustomLabel.isNullOrEmpty()) {
                return SmartEnterSpec(
                    action = GO,
                    imeActionId = actionId,
                    customLabel = cleanCustomLabel,
                    shouldSubmitAction = true,
                    preferRawEnterKey = false
                )
            }

            return when (imeAction) {
                IME_ACTION_GO -> SmartEnterSpec(
                    action = GO,
                    imeActionId = IME_ACTION_GO,
                    customLabel = cleanCustomLabel,
                    shouldSubmitAction = true,
                    preferRawEnterKey = false
                )
                IME_ACTION_SEARCH -> SmartEnterSpec(
                    action = SEARCH,
                    imeActionId = IME_ACTION_SEARCH,
                    customLabel = cleanCustomLabel,
                    shouldSubmitAction = true,
                    preferRawEnterKey = false
                )
                IME_ACTION_SEND -> SmartEnterSpec(
                    action = SEND,
                    imeActionId = IME_ACTION_SEND,
                    customLabel = cleanCustomLabel,
                    shouldSubmitAction = true,
                    preferRawEnterKey = false
                )
                IME_ACTION_NEXT -> SmartEnterSpec(
                    action = NEXT,
                    imeActionId = IME_ACTION_NEXT,
                    customLabel = cleanCustomLabel,
                    shouldSubmitAction = true,
                    preferRawEnterKey = false
                )
                IME_ACTION_DONE -> SmartEnterSpec(
                    action = DONE,
                    imeActionId = IME_ACTION_DONE,
                    customLabel = cleanCustomLabel,
                    shouldSubmitAction = true,
                    preferRawEnterKey = false
                )
                IME_ACTION_PREVIOUS -> SmartEnterSpec(
                    action = PREVIOUS,
                    imeActionId = IME_ACTION_PREVIOUS,
                    customLabel = cleanCustomLabel,
                    shouldSubmitAction = true,
                    preferRawEnterKey = false
                )
                // IME_ACTION_NONE or IME_ACTION_UNSPECIFIED -> send raw KEYCODE_ENTER
                else -> SmartEnterSpec(
                    action = NEWLINE,
                    imeActionId = IME_ACTION_NONE,
                    customLabel = null,
                    shouldSubmitAction = false,
                    preferRawEnterKey = true
                )
            }
        }
    }
}

data class SmartEnterSpec(
    val action: SmartEnterAction,
    val imeActionId: Int,
    val customLabel: String?,
    val shouldSubmitAction: Boolean,
    val preferRawEnterKey: Boolean = false
)
