package com.offlinevoice.android.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.example.R
import com.offlinevoice.core.keyboard.KeyboardLanguageId
import com.offlinevoice.core.keyboard.KeyboardThemeSpec
import com.offlinevoice.core.keyboard.OutputScriptStyle
import com.offlinevoice.core.keyboard.TranslationLangOption
import com.offlinevoice.core.keyboard.TranslationLanguageCatalog

/**
 * Modular Gboard-style Translate bar, inline Language Picker, and Native-vs-Phonetic Script Popup
 * views for [VoiceKeyboardIME]. Keeps the IME class concise and responsive.
 */
object KeyboardTranslateViews {

    class TranslateBarHolder(
        val root: LinearLayout,
        val closeBtn: TextView,
        val sourceLangBtn: TextView,
        val swapBtn: TextView,
        val targetLangBtn: TextView,
        val scriptToggleBtn: TextView,
        val inputBox: LinearLayout,
        val inputScroll: HorizontalScrollView,
        val inputFieldText: TextView,
        val cursorView: View,
        val statusText: TextView,
        val micBtn: ImageView,
        val clearBtn: TextView,
        val commitBtn: TextView,
    )

    fun createTranslateBar(
        context: Context,
        onClose: () -> Unit,
        onPickSourceLang: () -> Unit,
        onSwapLangs: () -> Unit,
        onPickTargetLang: () -> Unit,
        onPickScriptStyle: () -> Unit,
        onLongPressInput: (View) -> Unit,
        onToggleMic: () -> Unit,
        onClearBuffer: () -> Unit,
        onCommitBuffer: () -> Unit,
    ): TranslateBarHolder {
        val dp = { v: Int -> dp(context, v) }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(6), dp(4), dp(6), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        // Row 1: [←] [Detect ▾] [⇄] [English ▾] [Script pill]
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(34),
            ).apply { bottomMargin = dp(4) }
        }

        val closeBtn = TextView(context).apply {
            text = "←"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = "Exit translate mode"
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(30)).apply { marginEnd = dp(4) }
            setOnClickListener { onClose() }
        }

        val sourceLangBtn = TextView(context).apply {
            text = "Detect ▾"
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(4), dp(8), dp(4))
            contentDescription = "Select source language"
            layoutParams = LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(3) }
            setOnClickListener { onPickSourceLang() }
        }

        val swapBtn = TextView(context).apply {
            text = "⇄"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = "Swap languages"
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(3) }
            setOnClickListener { onSwapLangs() }
        }

        val targetLangBtn = TextView(context).apply {
            text = "English ▾"
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(4), dp(8), dp(4))
            contentDescription = "Select target language"
            layoutParams = LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(4) }
            setOnClickListener { onPickTargetLang() }
        }

        val scriptToggleBtn = TextView(context).apply {
            text = "Native"
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(7), dp(4), dp(7), dp(4))
            contentDescription = "Choose output script style"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(30),
            )
            setOnClickListener { onPickScriptStyle() }
        }

        headerRow.addView(closeBtn)
        headerRow.addView(sourceLangBtn)
        headerRow.addView(swapBtn)
        headerRow.addView(targetLangBtn)
        headerRow.addView(scriptToggleBtn)

        // Row 2: [Type here to translate… | ] [🎤] [✕] [✓]
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36),
            )
        }

        val inputBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            isLongClickable = true
            isClickable = true
            setPadding(dp(10), dp(3), dp(8), dp(3))
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
            setOnLongClickListener {
                onLongPressInput(this)
                true
            }
        }

        val inputScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = false
            isLongClickable = true
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnLongClickListener {
                onLongPressInput(inputBox)
                true
            }
        }

        val inputLineRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isLongClickable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            setOnLongClickListener {
                onLongPressInput(inputBox)
                true
            }
        }

        val inputFieldText = TextView(context).apply {
            text = "Type here to translate…"
            maxLines = 1
            isSingleLine = true
            includeFontPadding = false
            setPadding(0, 0, 0, 0)
            isLongClickable = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setOnLongClickListener {
                onLongPressInput(inputBox)
                true
            }
        }

        val cursorView = View(context).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                dp(2).coerceAtLeast(2),
                dp(15),
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
        }

        inputLineRow.addView(inputFieldText)
        inputLineRow.addView(cursorView)
        inputScroll.addView(inputLineRow)

        val statusText = TextView(context).apply {
            text = ""
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            includeFontPadding = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
        }

        inputBox.addView(inputScroll)
        inputBox.addView(statusText)

        val micBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_keyboard_mic)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(7), dp(6), dp(7), dp(6))
            contentDescription = "Speak to translate"
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(32)).apply { marginEnd = dp(4) }
            setOnClickListener { onToggleMic() }
        }

        val clearBtn = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = "Clear translation input"
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(4) }
            setOnClickListener { onClearBuffer() }
        }

        val commitBtn = TextView(context).apply {
            text = "✓"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = "Commit translated text"
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(32))
            setOnClickListener { onCommitBuffer() }
        }

        inputRow.addView(inputBox)
        inputRow.addView(micBtn)
        inputRow.addView(clearBtn)
        inputRow.addView(commitBtn)

        root.addView(headerRow)
        root.addView(inputRow)

        return TranslateBarHolder(
            root = root,
            closeBtn = closeBtn,
            sourceLangBtn = sourceLangBtn,
            swapBtn = swapBtn,
            targetLangBtn = targetLangBtn,
            scriptToggleBtn = scriptToggleBtn,
            inputBox = inputBox,
            inputScroll = inputScroll,
            inputFieldText = inputFieldText,
            cursorView = cursorView,
            statusText = statusText,
            micBtn = micBtn,
            clearBtn = clearBtn,
            commitBtn = commitBtn,
        )
    }

    fun styleTranslateBar(
        context: Context,
        holder: TranslateBarHolder,
        theme: KeyboardThemeSpec,
        sourceCode: String,
        targetCode: String,
        scriptStyle: OutputScriptStyle,
        inputBuffer: String,
        statusMessage: String?,
        isVoiceListening: Boolean = false,
    ) {
        val accent = theme.accent.toInt()
        val keyBg = theme.keyBg.toInt()
        val funcBg = theme.functionalKeyBg.toInt()
        val keyText = theme.keyText.toInt()
        val subText = theme.keySubText.toInt()
        val border = theme.keyBorder.toInt()
        val onAccent = contrastText(accent)
        val listeningRed = 0xFFDC2626.toInt()

        holder.root.setBackgroundColor(theme.toolbarBg.toInt())
        holder.closeBtn.background = rounded(context, funcBg, 8f)
        holder.closeBtn.setTextColor(keyText)

        val srcOpt = TranslationLanguageCatalog.byCode(sourceCode)
        val tgtOpt = TranslationLanguageCatalog.byCode(targetCode)
        holder.sourceLangBtn.text = if (srcOpt.code == TranslationLanguageCatalog.AUTO_CODE) {
            "Detect ▾"
        } else {
            "${srcOpt.displayName} ▾"
        }
        holder.sourceLangBtn.background = rounded(context, keyBg, 8f, border)
        holder.sourceLangBtn.setTextColor(keyText)

        holder.swapBtn.background = rounded(context, funcBg, 8f)
        holder.swapBtn.setTextColor(accent)

        holder.targetLangBtn.text = "${tgtOpt.displayName} ▾"
        holder.targetLangBtn.background = rounded(context, keyBg, 8f, accent)
        holder.targetLangBtn.setTextColor(keyText)

        val isRomanized = scriptStyle == OutputScriptStyle.ROMANIZED
        holder.scriptToggleBtn.text = if (isRomanized) tgtOpt.romanizedLabel else "Native"
        holder.scriptToggleBtn.background = rounded(
            context,
            if (isRomanized) accent else funcBg,
            8f,
            if (isRomanized) null else border,
        )
        holder.scriptToggleBtn.setTextColor(if (isRomanized) onAccent else keyText)

        holder.inputBox.background = rounded(context, keyBg, 10f, if (isVoiceListening) listeningRed else accent)
        holder.cursorView.setBackgroundColor(accent)
        if (inputBuffer.isEmpty()) {
            holder.inputFieldText.text = if (isVoiceListening) {
                "Speak now (${srcOpt.displayName})…"
            } else {
                "Type here to translate (${srcOpt.shortCode} → ${tgtOpt.shortCode})…"
            }
            holder.inputFieldText.setTextColor(if (isVoiceListening) accent else subText)
            holder.cursorView.clearAnimation()
            holder.cursorView.visibility = View.GONE
        } else {
            holder.inputFieldText.text = inputBuffer
            holder.inputFieldText.setTextColor(keyText)
            holder.cursorView.visibility = View.VISIBLE
            if (holder.cursorView.animation == null) {
                holder.cursorView.startAnimation(
                    AlphaAnimation(1f, 0f).apply {
                        duration = 520L
                        repeatMode = Animation.REVERSE
                        repeatCount = Animation.INFINITE
                    }
                )
            }
            holder.inputScroll.post {
                holder.inputScroll.fullScroll(View.FOCUS_RIGHT)
            }
        }

        if (isVoiceListening) {
            holder.statusText.visibility = View.VISIBLE
            holder.statusText.text = if (!statusMessage.isNullOrBlank()) {
                "● Listening · $statusMessage"
            } else {
                "● Listening (${srcOpt.shortCode}) · Tap ■ to stop"
            }
            holder.statusText.setTextColor(0xFFEF4444.toInt())
        } else if (!statusMessage.isNullOrBlank()) {
            holder.statusText.visibility = View.VISIBLE
            holder.statusText.text = statusMessage
            holder.statusText.setTextColor(accent)
        } else {
            holder.statusText.visibility = View.GONE
        }

        if (isVoiceListening) {
            holder.micBtn.setImageResource(R.drawable.ic_keyboard_stop)
            holder.micBtn.background = rounded(context, listeningRed, 8f)
            holder.micBtn.setColorFilter(0xFFFFFFFF.toInt())
            holder.micBtn.contentDescription = "Stop voice input"
        } else {
            holder.micBtn.setImageResource(R.drawable.ic_keyboard_mic)
            holder.micBtn.background = rounded(context, funcBg, 8f, border)
            holder.micBtn.setColorFilter(accent)
            holder.micBtn.contentDescription = "Speak to translate"
        }

        holder.clearBtn.background = rounded(context, funcBg, 8f)
        holder.clearBtn.setTextColor(keyText)
        holder.commitBtn.background = rounded(context, accent, 8f)
        holder.commitBtn.setTextColor(onAccent)
    }

    /**
     * Inline Language Picker Panel rendered inside the keyboard body.
     * Used by both the Voice "Select Language" button and Gboard-style Translate language pickers.
     */
    fun buildLanguagePickerPanel(
        context: Context,
        theme: KeyboardThemeSpec,
        title: String,
        subtitle: String,
        options: List<TranslationLangOption>,
        selectedCode: String,
        onSelect: (TranslationLangOption) -> Unit,
        onClose: () -> Unit,
    ): View {
        val dp = { v: Int -> dp(context, v) }
        val accent = theme.accent.toInt()
        val keyText = theme.keyText.toInt()
        val subText = theme.keySubText.toInt()
        val keyBg = theme.keyBg.toInt()
        val funcBg = theme.functionalKeyBg.toInt()
        val border = theme.keyBorder.toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bgStart.toInt())
            setPadding(dp(8), dp(6), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(250),
            )
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
        }

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(context).apply {
            text = title
            setTextColor(keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(context).apply {
            text = subtitle
            setTextColor(subText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        })

        val closeBtn = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(context, funcBg, 8f)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(32))
            setOnClickListener { onClose() }
        }
        header.addView(titleCol)
        header.addView(closeBtn)
        root.addView(header)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val normalizedSelected = TranslationLanguageCatalog.normalizeCode(selectedCode)
        options.chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(5) }
            }
            pair.forEachIndexed { idx, opt ->
                val isSelected = opt.code == normalizedSelected
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), dp(7), dp(10), dp(7))
                    background = rounded(
                        context,
                        if (isSelected) accent else keyBg,
                        10f,
                        if (isSelected) null else border,
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f,
                    ).apply {
                        if (idx == 0) marginEnd = dp(5)
                    }
                    setOnClickListener { onSelect(opt) }
                }
                val fg = if (isSelected) contrastText(accent) else keyText
                val fgSub = if (isSelected) fg else subText

                card.addView(TextView(context).apply {
                    text = if (isSelected) "✓ ${opt.displayName}" else opt.displayName
                    setTextColor(fg)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                card.addView(TextView(context).apply {
                    text = if (opt.hasNonLatinScript && opt.code != TranslationLanguageCatalog.AUTO_CODE) {
                        "${opt.nativeName} · ${opt.romanizedLabel}"
                    } else {
                        opt.nativeName
                    }
                    setTextColor(fgSub)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                row.addView(card)
            }
            if (pair.size == 1) {
                row.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
            listContainer.addView(row)
        }

        scroll.addView(listContainer)
        root.addView(scroll)
        return root
    }

    /**
     * Inline Script / Style Selection Popup rendered inside the keyboard body right after choosing
     * a target language (or tapping the script pill): Native Script vs. Phonetic / English Script.
     */
    fun buildScriptStylePopupPanel(
        context: Context,
        theme: KeyboardThemeSpec,
        language: TranslationLangOption,
        currentStyle: OutputScriptStyle,
        contextHint: String,
        onSelectStyle: (OutputScriptStyle) -> Unit,
        onBackToLanguages: () -> Unit,
        onClose: () -> Unit,
    ): View {
        val dp = { v: Int -> dp(context, v) }
        val accent = theme.accent.toInt()
        val keyText = theme.keyText.toInt()
        val subText = theme.keySubText.toInt()
        val keyBg = theme.keyBg.toInt()
        val funcBg = theme.functionalKeyBg.toInt()
        val border = theme.keyBorder.toInt()
        val onAccent = contrastText(accent)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bgStart.toInt())
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(236),
            )
        }

        // Top header with Back and Close
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) }
        }

        val backBtn = TextView(context).apply {
            text = "← Languages"
            gravity = Gravity.CENTER
            setTextColor(keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = rounded(context, funcBg, 8f)
            setOnClickListener { onBackToLanguages() }
        }
        val titleText = TextView(context).apply {
            text = "Choose Script · ${language.displayName}"
            gravity = Gravity.CENTER
            setTextColor(keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(keyText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(context, funcBg, 8f)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(30))
            setOnClickListener { onClose() }
        }
        header.addView(backBtn)
        header.addView(titleText)
        header.addView(closeBtn)
        root.addView(header)

        root.addView(TextView(context).apply {
            text = contextHint
            setTextColor(subText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) }
        })

        // Two prominent script cards: Native Script vs. Phonetic / English Script
        val cardsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }

        fun makeOptionCard(
            style: OutputScriptStyle,
            heading: String,
            badge: String,
            sample: String,
            marginEndPx: Int,
        ): LinearLayout {
            val selected = currentStyle == style
            val fg = if (selected) onAccent else keyText
            val fgSub = if (selected) onAccent else subText
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(
                    context,
                    if (selected) accent else keyBg,
                    12f,
                    if (selected) null else border,
                )
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    1f,
                ).apply { marginEnd = marginEndPx }
                setOnClickListener { onSelectStyle(style) }

                addView(TextView(context).apply {
                    text = if (selected) "✓ $heading" else heading
                    setTextColor(fg)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = Typeface.DEFAULT_BOLD
                })
                addView(TextView(context).apply {
                    text = badge
                    setTextColor(fgSub)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, dp(3), 0, dp(6))
                })
                addView(TextView(context).apply {
                    text = sample
                    setTextColor(fgSub)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                })
            }
        }

        cardsRow.addView(
            makeOptionCard(
                style = OutputScriptStyle.NATIVE,
                heading = "Native Script",
                badge = language.nativeName,
                sample = language.nativeSample,
                marginEndPx = dp(8),
            )
        )
        cardsRow.addView(
            makeOptionCard(
                style = OutputScriptStyle.ROMANIZED,
                heading = language.romanizedLabel,
                badge = "English / Phonetic letters",
                sample = language.romanizedSample,
                marginEndPx = 0,
            )
        )

        root.addView(cardsRow)
        return root
    }

    /**
     * Compact themed Paste popup anchored right above the Translate input box.
     */
    fun showPastePopup(
        anchor: View,
        context: Context,
        theme: KeyboardThemeSpec,
        clipPreview: String?,
        onPaste: () -> Unit,
    ): PopupWindow? {
        if (anchor.windowToken == null) return null
        val dp = { v: Int -> dp(context, v) }
        val accent = theme.accent.toInt()
        val keyBg = theme.keyBg.toInt()
        val keyText = theme.keyText.toInt()
        val subText = theme.keySubText.toInt()
        val hasClip = !clipPreview.isNullOrEmpty()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(context, keyBg, 12f, accent)
            elevation = dp(8).toFloat()
        }

        val pasteLabel = TextView(context).apply {
            text = if (hasClip) "Paste" else "Clipboard empty"
            setTextColor(if (hasClip) accent else subText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, if (hasClip) dp(8) else 0, 0)
        }
        container.addView(pasteLabel)

        if (hasClip) {
            val preview = clipPreview!!.replace('\n', ' ').trim()
            val snippet = if (preview.length > 26) preview.take(26) + "…" else preview
            container.addView(
                TextView(context).apply {
                    text = snippet
                    setTextColor(keyText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
        }

        container.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val popup = PopupWindow(
            container,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            false,
        ).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            isTouchable = true
            elevation = dp(8).toFloat()
        }

        container.setOnClickListener {
            popup.dismiss()
            if (hasClip) onPaste()
        }

        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val xPos = loc[0].coerceAtLeast(dp(8))
        val yPos = (loc[1] - container.measuredHeight - dp(6)).coerceAtLeast(0)
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, xPos, yPos)
        return popup
    }

    /**
     * Clean themed language picker popup anchored to the keyboard when long-pressing Spacebar.
     * Displays ONLY the layouts toggled ON in Keyboard Settings -> Languages.
     */
    fun showSpacebarLanguagePopup(
        anchor: View,
        context: Context,
        theme: KeyboardThemeSpec,
        enabledLanguages: List<KeyboardLanguageId>,
        activeLanguage: KeyboardLanguageId,
        onSelect: (KeyboardLanguageId) -> Unit,
    ): PopupWindow? {
        if (anchor.windowToken == null || enabledLanguages.isEmpty()) return null
        val dp = { v: Int -> dp(context, v) }
        val accent = theme.accent.toInt()
        val keyBg = theme.keyBg.toInt()
        val funcBg = theme.functionalKeyBg.toInt()
        val keyText = theme.keyText.toInt()
        val subText = theme.keySubText.toInt()
        val onAccent = contrastText(accent)

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(context, theme.bgEnd.toInt(), 16f, accent)
            elevation = dp(10).toFloat()
        }

        card.addView(
            TextView(context).apply {
                text = "Change language"
                setTextColor(subText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(8), 0, dp(8), dp(6))
            }
        )

        val popupWidth = (anchor.width * 0.78f).toInt().coerceIn(dp(220), dp(320))
        val popup = PopupWindow(
            card,
            popupWidth,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            false,
        ).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            isTouchable = true
            elevation = dp(10).toFloat()
        }

        val listWrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        enabledLanguages.forEachIndexed { idx, lang ->
            val selected = lang == activeLanguage
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = rounded(
                    context,
                    if (selected) accent else keyBg,
                    10f,
                    if (selected) null else funcBg,
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (idx > 0) topMargin = dp(5)
                }
                setOnClickListener {
                    popup.dismiss()
                    onSelect(lang)
                }
            }

            val labelCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            labelCol.addView(
                TextView(context).apply {
                    text = lang.nativeName
                    setTextColor(if (selected) onAccent else keyText)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    typeface = Typeface.DEFAULT_BOLD
                }
            )
            if (lang.displayName != lang.nativeName) {
                labelCol.addView(
                    TextView(context).apply {
                        text = lang.displayName
                        setTextColor(if (selected) onAccent else subText)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    }
                )
            }
            row.addView(labelCol)
            if (selected) {
                row.addView(
                    TextView(context).apply {
                        text = "✓"
                        setTextColor(onAccent)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                        typeface = Typeface.DEFAULT_BOLD
                    }
                )
            }
            listWrapper.addView(row)
        }

        val maxListHeight = dp(240)
        if (enabledLanguages.size > 4) {
            card.addView(
                ScrollView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        maxListHeight,
                    )
                    addView(listWrapper)
                }
            )
        } else {
            card.addView(listWrapper)
        }

        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val xPos = (loc[0] + (anchor.width - popupWidth) / 2).coerceAtLeast(dp(8))
        card.measure(
            View.MeasureSpec.makeMeasureSpec(popupWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val measuredH = card.measuredHeight
        val yPos = (loc[1] + anchor.height - measuredH - dp(54)).coerceAtLeast(dp(8))
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, xPos, yPos)
        return popup
    }

    private fun rounded(
        context: Context,
        fill: Int,
        radiusDp: Float,
        stroke: Int? = null,
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * context.resources.displayMetrics.density
            setColor(fill)
            if (stroke != null) {
                setStroke(dp(context, 1), stroke)
            }
        }
    }

    private fun contrastText(bgColor: Int): Int {
        val luminance = (0.299 * Color.red(bgColor) +
            0.587 * Color.green(bgColor) +
            0.114 * Color.blue(bgColor)) / 255.0
        return if (luminance > 0.6) 0xFF0E1420.toInt() else 0xFFFFFFFF.toInt()
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
