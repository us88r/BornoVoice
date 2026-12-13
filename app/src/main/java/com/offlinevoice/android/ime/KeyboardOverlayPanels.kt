package com.offlinevoice.android.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.example.R
import com.offlinevoice.core.keyboard.ClipboardItem
import com.offlinevoice.core.keyboard.EmojiCatalog
import com.offlinevoice.core.keyboard.EmojiCategory
import com.offlinevoice.core.keyboard.EmojiSkinTone
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.KeyboardThemeSpec
import com.offlinevoice.core.keyboard.OneHandedMode
import com.offlinevoice.core.keyboard.ThemeCategory

/**
 * Modular sub-panel views rendered inside VoiceKeyboardIME:
 * 1. Clipboard Manager Panel (up to 50 items, Pin/Lock, Delete, Clear Unpinned)
 * 2. Categorized Emoji & Symbol Panel (9 tabs, quick search tags, skin tone selector, Math/Currency/Kaomoji)
 * 3. Quick Theme Picker Panel (all 105 themes filterable by category)
 */
object KeyboardOverlayPanels {

    fun buildClipboardPanel(
        context: Context,
        theme: KeyboardThemeSpec,
        items: List<ClipboardItem>,
        onPaste: (ClipboardItem) -> Unit,
        onTogglePin: (ClipboardItem) -> Unit,
        onDelete: (ClipboardItem) -> Unit,
        onClearUnpinned: () -> Unit,
        onClose: () -> Unit
    ): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bgStart.toInt())
            setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 236)
            )
        }

        // Header row
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 36)
            ).apply { bottomMargin = dp(context, 6) }
        }

        val title = TextView(context).apply {
            text = "Clipboard (${items.size}/50)"
            setTextColor(theme.keyText.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val clearBtn = createChip(context, "Clear Unpinned", theme.functionalKeyBg.toInt(), theme.keyText.toInt()) {
            onClearUnpinned()
        }
        val closeBtn = createChip(context, "ABC", theme.accent.toInt(), contrastText(theme.accent.toInt())) {
            onClose()
        }

        header.addView(title)
        header.addView(clearBtn)
        header.addView(closeBtn)
        root.addView(header)

        if (items.isEmpty()) {
            val empty = TextView(context).apply {
                text = "Copied text will appear here automatically.\nTap any item to paste, or pin important clips."
                gravity = Gravity.CENTER
                setTextColor(theme.keySubText.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            }
            root.addView(empty)
            return root
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val listCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        for (item in items) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(
                    context,
                    theme.keyBg.toInt(),
                    10f,
                    if (item.isPinned) theme.accent.toInt() else theme.keyBorder.toInt()
                )
                setPadding(dp(context, 10), dp(context, 8), dp(context, 6), dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(context, 6) }
            }

            val textTv = TextView(context).apply {
                text = item.text
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(theme.keyText.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onPaste(item) }
            }

            val pinBtn = TextView(context).apply {
                text = if (item.isPinned) "📌" else "📍"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                alpha = if (item.isPinned) 1f else 0.55f
                setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4))
                setOnClickListener { onTogglePin(item) }
            }

            val delBtn = TextView(context).apply {
                text = "✕"
                gravity = Gravity.CENTER
                setTextColor(theme.keySubText.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4))
                setOnClickListener { onDelete(item) }
            }

            card.addView(textTv)
            card.addView(pinBtn)
            card.addView(delBtn)
            listCol.addView(card)
        }

        scroll.addView(listCol)
        root.addView(scroll)
        return root
    }

    fun buildEmojiPanel(
        context: Context,
        theme: KeyboardThemeSpec,
        selectedCategory: EmojiCategory,
        searchQuery: String,
        skinTone: EmojiSkinTone,
        recentEmojis: List<String>,
        onSelectCategory: (EmojiCategory) -> Unit,
        onSearchQueryChange: (String) -> Unit,
        onSelectSkinTone: (EmojiSkinTone) -> Unit,
        onEmojiTap: (String) -> Unit,
        onBackspace: () -> Unit,
        onClose: () -> Unit
    ): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bgStart.toInt())
            setPadding(dp(context, 8), dp(context, 6), dp(context, 8), dp(context, 6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 250)
            )
        }

        // Quick Search filter chips row + Skin tone selector (for People tab)
        val filterScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 34)
            ).apply { bottomMargin = dp(context, 4) }
        }
        val filterRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (selectedCategory == EmojiCategory.PEOPLE && searchQuery.isEmpty()) {
            for (tone in EmojiSkinTone.entries) {
                val active = tone == skinTone
                filterRow.addView(
                    createChip(
                        context,
                        tone.preview,
                        if (active) theme.accent.toInt() else theme.functionalKeyBg.toInt(),
                        theme.keyText.toInt()
                    ) { onSelectSkinTone(tone) }
                )
            }
        } else {
            val quickTags = listOf("All", "love", "laugh", "sad", "fire", "hand", "flag", "food", "taka", "kaomoji")
            for (tag in quickTags) {
                val isAll = tag == "All"
                val active = (isAll && searchQuery.isEmpty()) || searchQuery.equals(tag, ignoreCase = true)
                filterRow.addView(
                    createChip(
                        context,
                        if (isAll) "🔍 All" else "#$tag",
                        if (active) theme.accent.toInt() else theme.functionalKeyBg.toInt(),
                        if (active) contrastText(theme.accent.toInt()) else theme.keyText.toInt()
                    ) {
                        onSearchQueryChange(if (isAll) "" else tag)
                    }
                )
            }
        }
        filterScroll.addView(filterRow)
        root.addView(filterScroll)

        // Emoji grid body
        val entries = if (searchQuery.isNotBlank()) {
            EmojiCatalog.search(searchQuery)
        } else {
            EmojiCatalog.byCategory(selectedCategory, recentEmojis)
        }

        val gridScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val gridCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val isKaomojiTab = selectedCategory == EmojiCategory.MATH_KAOMOJI && searchQuery.isEmpty()
        val cols = if (isKaomojiTab) 4 else 8

        entries.chunked(cols).forEach { chunk ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(context, 40)
                )
            }
            for (entry in chunk) {
                val rendered = entry.render(skinTone)
                val cell = TextView(context).apply {
                    text = rendered
                    gravity = Gravity.CENTER
                    setTextColor(theme.keyText.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (rendered.length > 3) 12.5f else 22f)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                    setOnClickListener { onEmojiTap(rendered) }
                }
                row.addView(cell)
            }
            repeat(cols - chunk.size) {
                row.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                })
            }
            gridCol.addView(row)
        }
        gridScroll.addView(gridCol)
        root.addView(gridScroll)

        // Category Tabs + ABC + Backspace footer
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 40)
            ).apply { topMargin = dp(context, 4) }
        }

        footer.addView(createChip(context, "ABC", theme.accent.toInt(), contrastText(theme.accent.toInt())) {
            onClose()
        })

        val tabsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        val tabsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (cat in EmojiCategory.entries) {
            val active = cat == selectedCategory && searchQuery.isEmpty()
            val tabBtn = TextView(context).apply {
                text = cat.tabIcon
                gravity = Gravity.CENTER
                setTextColor(if (active) theme.accent.toInt() else theme.keySubText.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (cat == EmojiCategory.MATH_KAOMOJI) 12.5f else 17f)
                typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                background = if (active) rounded(context, theme.functionalKeyBg.toInt(), 8f, theme.accent.toInt()) else null
                setPadding(dp(context, 9), dp(context, 4), dp(context, 9), dp(context, 4))
                setOnClickListener { onSelectCategory(cat) }
            }
            tabsRow.addView(tabBtn)
        }
        tabsScroll.addView(tabsRow)
        footer.addView(tabsScroll)

        val backspaceIconBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_keyboard_backspace)
            setColorFilter(theme.keyText.toInt())
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Backspace"
            background = rounded(context, theme.functionalKeyBg.toInt(), 8f)
            setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6))
            layoutParams = LinearLayout.LayoutParams(
                dp(context, 42),
                dp(context, 32)
            ).apply { marginStart = dp(context, 4) }
            setOnClickListener { onBackspace() }
        }
        footer.addView(backspaceIconBtn)

        root.addView(footer)
        return root
    }

    fun buildQuickThemePanel(
        context: Context,
        currentTheme: KeyboardThemeSpec,
        selectedCategory: ThemeCategory,
        onSelectCategory: (ThemeCategory) -> Unit,
        onSelectTheme: (KeyboardThemeSpec) -> Unit,
        onOpenFullGallery: () -> Unit,
        onClose: () -> Unit
    ): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(currentTheme.bgStart.toInt())
            setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 246)
            )
        }

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 34)
            ).apply { bottomMargin = dp(context, 6) }
        }
        val title = TextView(context).apply {
            text = "Themes (${KeyboardThemeCatalog.allThemes.size})"
            setTextColor(currentTheme.keyText.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(title)
        header.addView(createChip(context, "Customize", currentTheme.functionalKeyBg.toInt(), currentTheme.keyText.toInt()) {
            onOpenFullGallery()
        })
        header.addView(createChip(context, "Done", currentTheme.accent.toInt(), contrastText(currentTheme.accent.toInt())) {
            onClose()
        })
        root.addView(header)

        // Category pills
        val catScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 34)
            ).apply { bottomMargin = dp(context, 6) }
        }
        val catRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (cat in ThemeCategory.entries) {
            val active = cat == selectedCategory
            catRow.addView(
                createChip(
                    context,
                    cat.label,
                    if (active) currentTheme.accent.toInt() else currentTheme.functionalKeyBg.toInt(),
                    if (active) contrastText(currentTheme.accent.toInt()) else currentTheme.keyText.toInt()
                ) { onSelectCategory(cat) }
            )
        }
        catScroll.addView(catRow)
        root.addView(catScroll)

        // Swatch Grid (3 columns)
        val themes = KeyboardThemeCatalog.byCategory(selectedCategory)
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        themes.chunked(3).forEach { rowItems ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(context, 56)
                ).apply { bottomMargin = dp(context, 6) }
            }
            for (spec in rowItems) {
                val isSelected = spec.id == currentTheme.id
                val swatch = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(spec.bgStart.toInt(), spec.bgEnd.toInt())
                    ).apply {
                        cornerRadius = dp(context, 10).toFloat()
                        setStroke(
                            dp(context, if (isSelected) 2 else 1),
                            if (isSelected) spec.accent.toInt() else spec.keyBorder.toInt()
                        )
                    }
                    setPadding(dp(context, 6), dp(context, 4), dp(context, 6), dp(context, 4))
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        1f
                    ).apply {
                        marginStart = dp(context, 3)
                        marginEnd = dp(context, 3)
                    }
                    setOnClickListener { onSelectTheme(spec) }
                }

                // Mini key preview dots
                val keyBar = View(context).apply {
                    background = rounded(context, spec.keyBg.toInt(), 4f, spec.keyBorder.toInt())
                    layoutParams = LinearLayout.LayoutParams(dp(context, 44), dp(context, 10)).apply {
                        bottomMargin = dp(context, 4)
                    }
                }
                val nameTv = TextView(context).apply {
                    text = if (isSelected) "✓ ${spec.name}" else spec.name
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    setTextColor(spec.keyText.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    typeface = if (isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                }

                swatch.addView(keyBar)
                swatch.addView(nameTv)
                row.addView(swatch)
            }
            repeat(3 - rowItems.size) {
                row.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                })
            }
            col.addView(row)
        }
        scroll.addView(col)
        root.addView(scroll)
        return root
    }

    fun buildToolsPanel(
        context: Context,
        theme: KeyboardThemeSpec,
        isCapsLockOn: Boolean,
        isNumberRowOn: Boolean,
        isResizeOrFloatingActive: Boolean,
        resizeModeBadge: String,
        activeLanguageBadge: String,
        onOpenThemes: () -> Unit,
        onOpenSettings: () -> Unit,
        onToggleCapsLock: () -> Unit,
        onOpenResizeMove: () -> Unit,
        onToggleNumberRow: () -> Unit,
        onOpenEmoji: () -> Unit,
        onCycleLanguage: () -> Unit,
        onOpenClipboard: () -> Unit,
        onClose: () -> Unit
    ): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bgStart.toInt())
            setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 236)
            )
        }

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 34)
            ).apply { bottomMargin = dp(context, 8) }
        }
        val title = TextView(context).apply {
            text = "Keyboard Tools"
            setTextColor(theme.keyText.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(title)
        header.addView(createChip(context, "Done", theme.accent.toInt(), contrastText(theme.accent.toInt())) {
            onClose()
        })
        root.addView(header)

        data class ToolTile(
            val icon: String,
            val label: String,
            val isActive: Boolean = false,
            val onClick: () -> Unit
        )

        val tiles = listOf(
            ToolTile("⇲", resizeModeBadge, isResizeOrFloatingActive, onOpenResizeMove),
            ToolTile("🎨", "Themes", false, onOpenThemes),
            ToolTile("⚙️", "Settings", false, onOpenSettings),
            ToolTile("⇪", if (isCapsLockOn) "CAPS On" else "CAPS Off", isCapsLockOn, onToggleCapsLock),
            ToolTile("123", if (isNumberRowOn) "Num On" else "Num Off", isNumberRowOn, onToggleNumberRow),
            ToolTile("😊", "Emoji", false, onOpenEmoji),
            ToolTile("🌐", activeLanguageBadge, false, onCycleLanguage),
            ToolTile("📋", "Clipboard", false, onOpenClipboard)
        )

        val gridCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        tiles.chunked(4).forEach { rowTiles ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                ).apply { bottomMargin = dp(context, 8) }
            }
            for (tile in rowTiles) {
                val cardBg = if (tile.isActive) theme.accent.toInt() else theme.keyBg.toInt()
                val textColor = if (tile.isActive) contrastText(cardBg) else theme.keyText.toInt()
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = rounded(
                        context = context,
                        fill = cardBg,
                        radiusDp = 12f,
                        stroke = if (tile.isActive) null else theme.keyBorder.toInt()
                    )
                    setPadding(dp(context, 4), dp(context, 8), dp(context, 4), dp(context, 8))
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        1f
                    ).apply {
                        marginStart = dp(context, 4)
                        marginEnd = dp(context, 4)
                    }
                    setOnClickListener { tile.onClick() }
                }

                val iconTv = TextView(context).apply {
                    text = tile.icon
                    gravity = Gravity.CENTER
                    setTextColor(textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (tile.icon.length > 2) 13.5f else 19f)
                    typeface = Typeface.DEFAULT_BOLD
                }
                val labelTv = TextView(context).apply {
                    text = tile.label
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.DEFAULT_BOLD
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(context, 4) }
                }

                card.addView(iconTv)
                card.addView(labelTv)
                row.addView(card)
            }
            gridCol.addView(row)
        }

        root.addView(gridCol)
        return root
    }

    /**
     * Live interactive Resize, Alignment & Floating Position control bar displayed directly
     * above the keyboard keys so users can watch the keyboard resize and reposition in real time.
     */
    fun buildResizeMoveBar(
        context: Context,
        theme: KeyboardThemeSpec,
        settings: KeyboardSettings,
        onHeightChange: (Int) -> Unit,
        onSelectFullWidth: () -> Unit,
        onSelectLeftAligned: () -> Unit,
        onSelectRightAligned: () -> Unit,
        onSelectFloating: () -> Unit,
        onWidthChange: (Float) -> Unit,
        onNudgeFloating: (dxDp: Int, dLiftDp: Int) -> Unit,
        onResetDefault: () -> Unit,
        onDone: () -> Unit
    ): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.toolbarBg.toInt())
            setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Row 1: Header + Reset Default + Done
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 6) }
        }
        val title = TextView(context).apply {
            text = "Resize & Position"
            setTextColor(theme.keyText.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val resetChip = createChip(
            context = context,
            label = "↺ Reset",
            bgColor = theme.functionalKeyBg.toInt(),
            textColor = theme.keyText.toInt(),
            onClick = onResetDefault
        )
        val doneChip = createChip(
            context = context,
            label = "✓ Done",
            bgColor = theme.accent.toInt(),
            textColor = contrastText(theme.accent.toInt()),
            onClick = onDone
        )
        header.addView(title)
        header.addView(resetChip)
        header.addView(doneChip)
        root.addView(header)

        // Row 2: Mode selector chips (Full Width / Left / Right / Floating)
        val modeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 8) }
        }

        fun addModeTab(label: String, selected: Boolean, onClick: () -> Unit) {
            val bg = if (selected) theme.accent.toInt() else theme.keyBg.toInt()
            val fg = if (selected) contrastText(bg) else theme.keyText.toInt()
            val tab = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(fg)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(context, 6), dp(context, 6), dp(context, 6), dp(context, 6))
                background = rounded(context, bg, 8f, if (selected) null else theme.keyBorder.toInt())
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(context, 4)
                }
                setOnClickListener { onClick() }
            }
            modeRow.addView(tab)
        }

        val isFull = !settings.isFloatingMode && settings.oneHandedMode == OneHandedMode.OFF
        val isLeft = !settings.isFloatingMode && settings.oneHandedMode == OneHandedMode.LEFT
        val isRight = !settings.isFloatingMode && settings.oneHandedMode == OneHandedMode.RIGHT
        val isFloat = settings.isFloatingMode

        addModeTab("Full", isFull, onSelectFullWidth)
        addModeTab("Left", isLeft, onSelectLeftAligned)
        addModeTab("Right", isRight, onSelectRightAligned)
        addModeTab("Float", isFloat, onSelectFloating)
        root.addView(modeRow)

        // Row 3: Vertical Height Adjustment (- [SeekBar] +)
        val currentH = settings.effectiveRowHeightDp.coerceIn(36, 68)
        val heightRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 6) }
        }
        val heightLabel = TextView(context).apply {
            text = "Height ${((currentH / 48f) * 100).toInt()}%"
            setTextColor(theme.keySubText.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(dp(context, 74), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val minusHeight = createChip(context, "−", theme.functionalKeyBg.toInt(), theme.keyText.toInt()) {
            onHeightChange((currentH - 3).coerceIn(36, 68))
        }
        val seekBar = SeekBar(context).apply {
            max = 68 - 36
            progress = currentH - 36
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val h = 36 + progress
                        heightLabel.text = "Height ${((h / 48f) * 100).toInt()}%"
                        onHeightChange(h)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        val plusHeight = createChip(context, "+", theme.functionalKeyBg.toInt(), theme.keyText.toInt()) {
            onHeightChange((currentH + 3).coerceIn(36, 68))
        }
        heightRow.addView(heightLabel)
        heightRow.addView(minusHeight)
        heightRow.addView(seekBar)
        heightRow.addView(plusHeight)
        root.addView(heightRow)

        // Row 4: Width & Floating Directional Nudge Controls (when Floating or One-Handed)
        if (isFloat || isLeft || isRight) {
            val moveRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val widthPct = (settings.floatingWidthFraction * 100).toInt()
            val widthLabel = TextView(context).apply {
                text = "W $widthPct%"
                setTextColor(theme.keySubText.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(context, 6) }
            }
            moveRow.addView(widthLabel)
            moveRow.addView(createChip(context, "−", theme.functionalKeyBg.toInt(), theme.keyText.toInt()) {
                onWidthChange((settings.floatingWidthFraction - 0.04f).coerceIn(0.72f, 1.0f))
            })
            moveRow.addView(createChip(context, "+", theme.functionalKeyBg.toInt(), theme.keyText.toInt()) {
                onWidthChange((settings.floatingWidthFraction + 0.04f).coerceIn(0.72f, 1.0f))
            })
            moveRow.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            })

            if (isFloat) {
                moveRow.addView(createChip(context, "←", theme.keyBg.toInt(), theme.keyText.toInt()) {
                    onNudgeFloating(-18, 0)
                })
                moveRow.addView(createChip(context, "↑", theme.keyBg.toInt(), theme.keyText.toInt()) {
                    onNudgeFloating(0, 22)
                })
                moveRow.addView(createChip(context, "↓", theme.keyBg.toInt(), theme.keyText.toInt()) {
                    onNudgeFloating(0, -22)
                })
                moveRow.addView(createChip(context, "→", theme.keyBg.toInt(), theme.keyText.toInt()) {
                    onNudgeFloating(18, 0)
                })
            } else {
                val swapLabel = if (isLeft) "Shift Right →" else "← Shift Left"
                moveRow.addView(createChip(context, swapLabel, theme.keyBg.toInt(), theme.keyText.toInt()) {
                    if (isLeft) onSelectRightAligned() else onSelectLeftAligned()
                })
            }
            root.addView(moveRow)
        }

        return root
    }

    private fun createChip(
        context: Context,
        label: String,
        bgColor: Int,
        textColor: Int,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5))
            background = rounded(context, bgColor, 8f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(context, 6) }
            setOnClickListener { onClick() }
        }
    }

    private fun rounded(context: Context, fill: Int, radiusDp: Float, stroke: Int? = null): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp.toInt()).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(context, 1), stroke)
        }
    }

    private fun contrastText(bgColor: Int): Int {
        return if (Color.luminance(bgColor) > 0.55f) 0xFF0B0F0E.toInt() else 0xFFFFFFFF.toInt()
    }

    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
}
