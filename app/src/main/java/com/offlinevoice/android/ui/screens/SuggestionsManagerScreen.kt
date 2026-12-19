package com.offlinevoice.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.offlinevoice.core.keyboard.CustomWordPolicy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dedicated Suggestions & Learned Dictionary screen:
 * - Manage learned typing words (add, edit, permanently delete)
 * - Save & Restore JSON directly from `BornoVoice/Suggestion/suggestion.json`
 * - Shows 5-minute automatic background backup status
 */
@Composable
fun SuggestionsManagerScreen(
    learnedWords: Map<String, Int>,
    suggestionFilePath: String,
    lastAutoSaveMs: Long?,
    isBackupBusy: Boolean,
    backupMessage: String?,
    backupSucceeded: Boolean,
    onAddWord: (String) -> Unit,
    onEditWord: (oldWord: String, newWord: String) -> Unit,
    onDeleteWord: (String) -> Unit,
    onSaveBackupNow: () -> Unit,
    onRestoreFromFolder: () -> Unit,
    onImportJsonFile: () -> Unit,
    onNavigateBack: () -> Unit,
    customWordFeedback: String? = null,
    customWordFeedbackIsError: Boolean = false,
    onClearCustomWordFeedback: () -> Unit = {}
) {
    BackHandler(onBack = onNavigateBack)

    var newWordInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var editingWord by remember { mutableStateOf<String?>(null) }
    var editBuffer by remember { mutableStateOf("") }

    val liveDuplicateKey = remember(learnedWords, newWordInput) {
        if (newWordInput.isBlank()) null
        else CustomWordPolicy.findDuplicateKey(learnedWords, newWordInput)
    }

    val sortedEntries = remember(learnedWords, searchQuery) {
        val q = searchQuery.trim()
        learnedWords.entries
            .filter { q.isEmpty() || it.key.contains(q, ignoreCase = true) }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
    }

    val autoSaveLabel = remember(lastAutoSaveMs) {
        if (lastAutoSaveMs == null) {
            "Auto-saves every 5 min"
        } else {
            val formatted = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(lastAutoSaveMs))
            "Auto-saved $formatted · every 5 min"
        }
    }

    if (editingWord != null) {
        AlertDialog(
            onDismissRequest = { editingWord = null },
            title = { Text("Edit Learned Word") },
            text = {
                OutlinedTextField(
                    value = editBuffer,
                    onValueChange = { editBuffer = it },
                    singleLine = true,
                    label = { Text("Word") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_edit_word_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val original = editingWord
                        if (original != null && editBuffer.isNotBlank()) {
                            onEditWord(original, editBuffer.trim())
                        }
                        editingWord = null
                    },
                    enabled = editBuffer.isNotBlank(),
                    modifier = Modifier.testTag("dialog_save_word_button")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingWord = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SubScreenHeader(
                    title = "Suggestions & Dictionary",
                    subtitle = "${learnedWords.size} learned word(s) · Long-press any suggestion on the keyboard to edit or delete",
                    onBack = onNavigateBack
                )
            }

            // Dedicated BornoVoice/Suggestion/ JSON Backup & Restore Card
            item {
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "BornoVoice/Suggestion/ JSON",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = autoSaveLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = suggestionFilePath,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onSaveBackupNow,
                                enabled = !isBackupBusy,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_save_suggestions_json")
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Save Now", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onRestoreFromFolder,
                                enabled = !isBackupBusy,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_restore_suggestions_json")
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Restore", maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = onImportJsonFile,
                            enabled = !isBackupBusy,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_import_suggestions_json")
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import External Suggestions .json")
                        }

                        if (!backupMessage.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (backupSucceeded) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("suggestions_backup_status")
                            ) {
                                Text(
                                    text = backupMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (backupSucceeded) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    },
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Quick add custom word
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newWordInput,
                            onValueChange = {
                                newWordInput = it
                                if (customWordFeedback != null) {
                                    onClearCustomWordFeedback()
                                }
                            },
                            singleLine = true,
                            isError = liveDuplicateKey != null,
                            placeholder = { Text("Add custom word (English / বাংলা)…") },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manual_word_input")
                        )
                        Button(
                            onClick = {
                                val candidate = newWordInput.trim()
                                if (candidate.isNotEmpty()) {
                                    onAddWord(candidate)
                                    if (liveDuplicateKey == null) {
                                        newWordInput = ""
                                    }
                                }
                            },
                            enabled = newWordInput.isNotBlank(),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("add_manual_word_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add word")
                        }
                    }

                    val inlineNotice = when {
                        liveDuplicateKey != null -> "\"$liveDuplicateKey\" already exists (duplicate blocked)."
                        !customWordFeedback.isNullOrBlank() -> customWordFeedback
                        else -> null
                    }
                    val noticeIsError = liveDuplicateKey != null || customWordFeedbackIsError
                    if (inlineNotice != null) {
                        Text(
                            text = inlineNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (noticeIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .testTag("duplicate_word_warning")
                        )
                    }
                }
            }

            if (learnedWords.size > 6) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        placeholder = { Text("Search learned words…") },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_learned_words_input")
                    )
                }
            }

            if (sortedEntries.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (learnedWords.isEmpty()) "No learned words yet" else "No matching words",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Words you type in any app are learned automatically and backed up every 5 minutes to BornoVoice/Suggestion/.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(sortedEntries, key = { it.key }) { (word, freq) ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = word,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Used $freq×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            IconButton(
                                onClick = {
                                    editingWord = word
                                    editBuffer = word
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "Edit $word",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            IconButton(
                                onClick = { onDeleteWord(word) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete $word",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
