package com.offlinevoice.android.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offlinevoice.core.keyboard.KeyCornerStyle
import com.offlinevoice.core.keyboard.KeyDesignConfig
import com.offlinevoice.core.keyboard.KeyboardSettings
import com.offlinevoice.core.keyboard.KeyboardThemeCatalog
import com.offlinevoice.core.keyboard.KeyboardThemeSpec
import com.offlinevoice.core.keyboard.ThemeCategory
import java.io.File

@Composable
fun ThemeGalleryScreen(
    keyboardSettings: KeyboardSettings,
    onSelectTheme: (String) -> Unit,
    onToggleKeyBorders: (Boolean) -> Unit,
    onSelectCornerStyle: (KeyCornerStyle) -> Unit,
    onToggleKeyShadow: (Boolean) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onClearBackgroundPhoto: () -> Unit,
    onBlurChange: (Float) -> Unit,
    onDimChange: (Float) -> Unit,
    onNavigateBack: (() -> Unit)? = null
) {
    if (onNavigateBack != null) {
        BackHandler(onBack = onNavigateBack)
    }
    var selectedCategory by remember { mutableStateOf<ThemeCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val activeTheme = remember(keyboardSettings.selectedThemeId) {
        KeyboardThemeCatalog.findById(keyboardSettings.selectedThemeId)
    }

    val filteredThemes = remember(selectedCategory, searchQuery) {
        val base = if (selectedCategory == null) {
            KeyboardThemeCatalog.allThemes
        } else {
            KeyboardThemeCatalog.byCategory(selectedCategory!!)
        }
        val q = searchQuery.trim()
        if (q.isEmpty()) base else base.filter {
            it.name.contains(q, ignoreCase = true) || it.category.label.contains(q, ignoreCase = true)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onNavigateBack != null) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("theme_gallery_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Keyboard Settings",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${KeyboardThemeCatalog.allThemes.size} offline themes · Active: ${activeTheme.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Live Mini-Keyboard Preview
            item(span = { GridItemSpan(maxLineSpan) }) {
                LiveKeyboardThemePreview(
                    theme = activeTheme,
                    design = keyboardSettings.keyDesign
                )
            }

            // Key Design & Custom Background Customization Card
            item(span = { GridItemSpan(maxLineSpan) }) {
                KeyDesignCustomizationCard(
                    design = keyboardSettings.keyDesign,
                    onToggleKeyBorders = onToggleKeyBorders,
                    onSelectCornerStyle = onSelectCornerStyle,
                    onToggleKeyShadow = onToggleKeyShadow,
                    onPickBackgroundPhoto = onPickBackgroundPhoto,
                    onClearBackgroundPhoto = onClearBackgroundPhoto,
                    onBlurChange = onBlurChange,
                    onDimChange = onDimChange
                )
            }

            // Search + 5 Category Filter Chips
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Filled.Search, contentDescription = "Search themes")
                        },
                        placeholder = { Text("Search ${KeyboardThemeCatalog.allThemes.size} themes…") },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("theme_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All (${KeyboardThemeCatalog.allThemes.size})") }
                        )
                        ThemeCategory.entries.forEach { cat ->
                            val count = KeyboardThemeCatalog.byCategory(cat).size
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text("${cat.label} ($count)") }
                            )
                        }
                    }
                }
            }

            // 105 Theme Cards
            items(filteredThemes, key = { it.id }) { spec ->
                ThemeSwatchCard(
                    spec = spec,
                    isSelected = spec.id == activeTheme.id,
                    onClick = { onSelectTheme(spec.id) }
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun LiveKeyboardThemePreview(
    theme: KeyboardThemeSpec,
    design: KeyDesignConfig
) {
    val bgBitmap = remember(design.customBackgroundPath) {
        design.customBackgroundPath?.let { path ->
            val f = File(path)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
        }
    }
    val corner = design.cornerRadiusDp.dp
    val sampleRows = listOf(
        listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
        listOf("আ", "স", "ড", "ত", "গ", "হ", "জ", "ক", "ল")
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(
                Brush.linearGradient(
                    listOf(Color(theme.bgStart), Color(theme.bgEnd))
                )
            )
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
    ) {
        if (bgBitmap != null) {
            Image(
                bitmap = bgBitmap,
                contentDescription = "Custom keyboard background preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .then(
                        if (design.backgroundBlurRadius > 0.5f) {
                            Modifier.blur(design.backgroundBlurRadius.dp)
                        } else {
                            Modifier
                        }
                    )
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = design.backgroundDimOpacity))
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Mini toolbar preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "😊  📋  🎨",
                    fontSize = 12.sp,
                    color = Color(theme.keyText)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = Color(0xFF0B6E4F),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "🎤 বাংলা",
                            fontSize = 10.sp,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = Color(0xFF2B4C7E),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "🌐 EN",
                            fontSize = 10.sp,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            sampleRows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    row.forEach { label ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(30.dp)
                                .then(
                                    if (design.showKeyShadow) {
                                        Modifier.shadow(2.dp, RoundedCornerShape(corner))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clip(RoundedCornerShape(corner))
                                .background(
                                    if (bgBitmap != null) {
                                        Color(theme.keyBg).copy(alpha = 0.72f)
                                    } else {
                                        Color(theme.keyBg)
                                    }
                                )
                                .then(
                                    if (design.showKeyBorders) {
                                        Modifier.border(1.dp, Color(theme.keyBorder), RoundedCornerShape(corner))
                                    } else {
                                        Modifier
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = Color(theme.keyText),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Bottom row preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1.3f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(corner))
                        .background(Color(theme.functionalKeyBg)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("?123", color = Color(theme.keyText), fontSize = 10.sp)
                }
                Box(
                    modifier = Modifier
                        .weight(3.8f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(corner))
                        .background(Color(theme.keyBg))
                        .then(
                            if (design.showKeyBorders) {
                                Modifier.border(1.dp, Color(theme.keyBorder), RoundedCornerShape(corner))
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text("বাংলা Avro · Space", color = Color(theme.keySubText), fontSize = 10.sp)
                }
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .height(30.dp)
                        .clip(RoundedCornerShape(corner))
                        .background(Color(theme.accent)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("↵", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun KeyDesignCustomizationCard(
    design: KeyDesignConfig,
    onToggleKeyBorders: (Boolean) -> Unit,
    onSelectCornerStyle: (KeyCornerStyle) -> Unit,
    onToggleKeyShadow: (Boolean) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onClearBackgroundPhoto: () -> Unit,
    onBlurChange: (Float) -> Unit,
    onDimChange: (Float) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Key Design & Custom Background",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Key Borders (Outlined vs Flat)", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = design.showKeyBorders,
                    onCheckedChange = onToggleKeyBorders,
                    modifier = Modifier.testTag("key_borders_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Key Elevation / 3D Shadow", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = design.showKeyShadow,
                    onCheckedChange = onToggleKeyShadow,
                    modifier = Modifier.testTag("key_shadow_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Corners:", style = MaterialTheme.typography.bodyMedium)
                KeyCornerStyle.entries.forEach { style ->
                    FilterChip(
                        selected = design.cornerStyle == style,
                        onClick = { onSelectCornerStyle(style) },
                        label = { Text(style.label) }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPickBackgroundPhoto,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pick_keyboard_bg_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (design.customBackgroundPath != null) "Change Photo" else "Gallery Photo BG")
                }

                if (design.customBackgroundPath != null) {
                    OutlinedButton(
                        onClick = onClearBackgroundPhoto,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.testTag("clear_keyboard_bg_button")
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove photo", modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (design.customBackgroundPath != null) {
                Column {
                    Text(
                        text = "Background Blur: ${design.backgroundBlurRadius.toInt()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = design.backgroundBlurRadius,
                        onValueChange = onBlurChange,
                        valueRange = 0f..25f
                    )
                    Text(
                        text = "Background Dim Opacity: ${(design.backgroundDimOpacity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = design.backgroundDimOpacity,
                        onValueChange = onDimChange,
                        valueRange = 0f..0.85f
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeSwatchCard(
    spec: KeyboardThemeSpec,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(
                Brush.linearGradient(
                    listOf(Color(spec.bgStart), Color(spec.bgEnd))
                )
            )
            .border(
                width = if (isSelected) 2.2.dp else 1.dp,
                color = if (isSelected) Color(spec.accent) else Color(spec.keyBorder),
                shape = MaterialTheme.shapes.medium
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
            .testTag("theme_card_${spec.id}"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Mini 4-key row preview
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(spec.keyBg))
                        .border(0.75.dp, Color(spec.keyBorder), RoundedCornerShape(4.dp))
                )
            }
            Box(
                modifier = Modifier
                    .weight(1.1f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(spec.accent))
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spec.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color(spec.keyText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = spec.category.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(spec.keySubText),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected theme",
                    tint = Color(spec.accent),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
