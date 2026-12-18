package com.offlinevoice.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.offlinevoice.android.util.SystemIntegrationStatus

private data class PermissionItemSpec(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val isGranted: Boolean,
    val grantedLabel: String,
    val pendingLabel: String,
    val actionLabel: String,
    val manageLabel: String,
    val onAction: () -> Unit
)

/**
 * Dedicated Permission Manager sub-screen inside Keyboard Settings.
 * Displays live Granted / Not Granted badges (updated automatically on `ON_RESUME`) and opens
 * the exact Android permission prompt or system settings screen when clicked.
 */
@Composable
fun KeyboardPermissionsScreen(
    systemStatus: SystemIntegrationStatus,
    onRequestSmsPermissions: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestScreenReadingPermission: () -> Unit,
    onOpenImeSettings: () -> Unit,
    onSwitchDefaultIme: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val items = listOf(
        PermissionItemSpec(
            id = "accessibility",
            title = "Accessibility Service (Screen Reading & Auto-Fill)",
            description = "Reads on-screen text and labels, auto-solves math captchas (e.g. 13 + 19), and fills case-sensitive text captchas into the focused box on device.",
            icon = Icons.Filled.AccessibilityNew,
            isGranted = systemStatus.isAccessibilityServiceEnabled,
            grantedLabel = "Granted",
            pendingLabel = "Not Granted",
            actionLabel = "Enable Service",
            manageLabel = "Manage",
            onAction = onOpenAccessibilitySettings
        ),
        PermissionItemSpec(
            id = "screen_reading",
            title = "Screen Reading / MediaProjection (Captcha OCR)",
            description = "Grants on-demand screen frame capture for offline ML Kit OCR to read image-based math and alphanumeric captchas. No screenshots are saved or uploaded.",
            icon = Icons.Filled.ScreenshotMonitor,
            isGranted = systemStatus.isScreenReadingGranted,
            grantedLabel = "Granted",
            pendingLabel = "Not Granted",
            actionLabel = "Allow Screen Read",
            manageLabel = "Stop / Reset",
            onAction = onRequestScreenReadingPermission
        ),
        PermissionItemSpec(
            id = "sms_otp",
            title = "SMS OTP Auto-Read (RECEIVE_SMS & READ_SMS)",
            description = "Detects incoming OTP verification texts instantly and reads recent SMS codes when you focus any OTP box.",
            icon = Icons.Filled.Sms,
            isGranted = systemStatus.hasAllSmsOtpPermissions,
            grantedLabel = "Granted",
            pendingLabel = if (systemStatus.hasReceiveSmsPermission || systemStatus.hasReadSmsPermission) {
                "Not Granted (Partial)"
            } else {
                "Not Granted"
            },
            actionLabel = "Grant SMS",
            manageLabel = "Settings",
            onAction = onRequestSmsPermissions
        ),
        PermissionItemSpec(
            id = "storage_backup",
            title = "Storage Access (/storage/emulated/0/BornoVoice)",
            description = "Saves suggestion.json and clipboard.json directly in /storage/emulated/0/BornoVoice/ so your backups are visible in any file manager.",
            icon = Icons.Filled.FolderOpen,
            isGranted = systemStatus.hasStorageAccessPermission,
            grantedLabel = "Granted",
            pendingLabel = "Not Granted",
            actionLabel = "Allow Storage",
            manageLabel = "Settings",
            onAction = onRequestStoragePermission
        ),
        PermissionItemSpec(
            id = "notification_listener",
            title = "Notification Listener Access",
            description = "Catches OTP codes from incoming SMS, WhatsApp, banking, and 2FA push notifications in real time.",
            icon = Icons.Filled.NotificationsActive,
            isGranted = systemStatus.isNotificationListenerEnabled,
            grantedLabel = "Granted",
            pendingLabel = "Not Granted",
            actionLabel = "Enable Access",
            manageLabel = "Manage",
            onAction = onOpenNotificationListenerSettings
        ),
        PermissionItemSpec(
            id = "ime_enabled",
            title = "BornoVoice Keyboard Enabled",
            description = "Allows Android to run BornoVoice Keyboard across apps, browsers, and OTP forms.",
            icon = Icons.Filled.Keyboard,
            isGranted = systemStatus.isImeEnabled,
            grantedLabel = "Granted",
            pendingLabel = "Not Granted",
            actionLabel = "Enable IME",
            manageLabel = "IME Settings",
            onAction = onOpenImeSettings
        ),
        PermissionItemSpec(
            id = "ime_default",
            title = "Default Active Keyboard",
            description = "Sets BornoVoice as the active keyboard so Number Pad mode and OTP Auto-Fill trigger automatically.",
            icon = Icons.Filled.Security,
            isGranted = systemStatus.isImeDefault,
            grantedLabel = "Granted",
            pendingLabel = "Not Granted",
            actionLabel = "Select Default",
            manageLabel = "Switch",
            onAction = onSwitchDefaultIme
        ),
        PermissionItemSpec(
            id = "mic",
            title = "Microphone Access (RECORD_AUDIO)",
            description = "Required for Auto-Detect Voice Typing from the keyboard top bar and Voice Test Pad.",
            icon = Icons.Filled.Mic,
            isGranted = systemStatus.hasMicPermission,
            grantedLabel = "Granted",
            pendingLabel = "Not Granted",
            actionLabel = "Grant Mic",
            manageLabel = "Settings",
            onAction = onRequestMicPermission
        ),
        PermissionItemSpec(
            id = "battery",
            title = "Unrestricted Background Activity",
            description = "Prevents Android battery savers from pausing OTP notification, SMS listeners, and 5-minute JSON auto-backups.",
            icon = Icons.Filled.BatteryChargingFull,
            isGranted = systemStatus.isIgnoringBatteryOptimizations,
            grantedLabel = "Granted",
            pendingLabel = "Not Granted",
            actionLabel = "Allow Always",
            manageLabel = "Battery",
            onAction = onOpenBatteryOptimizationSettings
        )
    )

    val grantedCount = items.count { it.isGranted }
    val allReady = grantedCount == items.size

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SubScreenHeader(
                title = "Permission Manager",
                subtitle = "$grantedCount of ${items.size} Granted · Tap any missing permission to grant",
                onBack = onBack
            )

            // Live readiness banner
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = if (allReady) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    }
                ),
                border = BorderStroke(
                    1.dp,
                    if (allReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (systemStatus.isOtpAutoFillReady &&
                            systemStatus.hasStorageAccessPermission &&
                            systemStatus.isAccessibilityServiceEnabled
                        ) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Filled.Warning
                        },
                        contentDescription = null,
                        tint = if (systemStatus.isOtpAutoFillReady &&
                            systemStatus.hasStorageAccessPermission &&
                            systemStatus.isAccessibilityServiceEnabled
                        ) {
                            Color(0xFF16A34A)
                        } else {
                            Color(0xFFDC2626)
                        },
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (allReady) {
                                "All Keyboard, OCR, OTP & Storage Permissions Granted"
                            } else if (systemStatus.isOtpAutoFillReady && systemStatus.isAccessibilityServiceEnabled) {
                                "OTP & Captcha Assistant Active ($grantedCount/${items.size} Granted)"
                            } else {
                                "Action Required ($grantedCount/${items.size} Permissions Granted)"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tap any row or button to open Android settings directly. Status updates live when you return.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Individual permission cards inside grouped surface
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    items.forEachIndexed { index, spec ->
                        PermissionManagerRow(spec = spec)
                        if (index < items.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onOpenAppInfoSettings,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("perm_open_app_info")
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text("Open App Info Settings (Restricted Settings / All Permissions)")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PermissionManagerRow(spec: PermissionItemSpec) {
    val statusBg = if (spec.isGranted) {
        Color(0xFF16A34A).copy(alpha = 0.14f)
    } else {
        Color(0xFFDC2626).copy(alpha = 0.14f)
    }
    val statusFg = if (spec.isGranted) {
        Color(0xFF15803D)
    } else {
        Color(0xFFB91C1C)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = spec.onAction)
            .padding(16.dp)
            .testTag("perm_row_${spec.id}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = spec.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = spec.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = spec.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = statusBg,
                border = BorderStroke(1.dp, statusFg.copy(alpha = 0.35f)),
                modifier = Modifier.testTag("perm_status_${spec.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (spec.isGranted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                        contentDescription = null,
                        tint = statusFg,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (spec.isGranted) spec.grantedLabel else spec.pendingLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = statusFg
                    )
                }
            }

            if (spec.isGranted) {
                OutlinedButton(
                    onClick = spec.onAction,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testTag("perm_btn_${spec.id}")
                ) {
                    Text(spec.manageLabel)
                    Spacer(Modifier.size(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Button(
                    onClick = spec.onAction,
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("perm_btn_${spec.id}")
                ) {
                    Text(spec.actionLabel)
                }
            }
        }
    }
}
