package app.ideon.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ideon.BuildConfig
import app.ideon.ui.components.IdeonIcons
import app.ideon.ui.theme.IdeonColors
import java.io.File

@Composable
fun UpdateBannerCard(
    state: UpdateUiState,
    onDownload: (AvailableUpdate) -> Unit,
    onInstall: (File) -> Unit,
    onDismiss: (String) -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val phase = state.phase
    val visibleUpdate = when (phase) {
        is UpdatePhase.Available -> phase.update.takeIf { it.tagName != state.dismissedTag }
        is UpdatePhase.Downloading -> phase.update
        is UpdatePhase.ReadyToInstall -> phase.update.takeIf { it.tagName != state.dismissedTag }
        else -> null
    } ?: return

    Surface(
        color = IdeonColors.CardSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, IdeonColors.Teal.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetails),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    val title = when (phase) {
                        is UpdatePhase.ReadyToInstall -> "Обновление v${visibleUpdate.versionName} готово"
                        is UpdatePhase.Downloading -> "Загрузка v${visibleUpdate.versionName}..."
                        else -> "Доступна v${visibleUpdate.versionName}"
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = IdeonColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = when (phase) {
                        is UpdatePhase.ReadyToInstall -> "Нажмите «Установить» — данные сохранятся"
                        is UpdatePhase.Downloading -> formatBytesProgress(phase.downloadedBytes, phase.totalBytes)
                        else -> visibleUpdate.sizeBytes.takeIf { it > 0L }?.let(::formatSizeMb)
                            ?: "Новый релиз GitHub"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 12.sp,
                        color = IdeonColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                when (phase) {
                    is UpdatePhase.Available -> {
                        Button(
                            onClick = { onDownload(phase.update) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IdeonColors.Teal,
                                contentColor = IdeonColors.Background,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(32.dp),
                        ) {
                            Text("Скачать", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(
                            onClick = { onDismiss(phase.update.tagName) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = IdeonIcons.Close,
                                contentDescription = "Скрыть",
                                tint = IdeonColors.TextMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    is UpdatePhase.ReadyToInstall -> {
                        Button(
                            onClick = { onInstall(phase.apkFile) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IdeonColors.Teal,
                                contentColor = IdeonColors.Background,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(32.dp),
                        ) {
                            Text("Установить", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    else -> Unit
                }
            }

            if (phase is UpdatePhase.Downloading) {
                Spacer(Modifier.height(8.dp))
                val fraction = if (phase.totalBytes > 0L) {
                    (phase.downloadedBytes.toFloat() / phase.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else null
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = IdeonColors.Teal,
                        trackColor = IdeonColors.BorderSubtle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                } else {
                    LinearProgressIndicator(
                        color = IdeonColors.Teal,
                        trackColor = IdeonColors.BorderSubtle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun UpdateSettingsDialog(
    state: UpdateUiState,
    onUpdateSource: (String) -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onToggleAutoDownloadWifi: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    onDownload: (AvailableUpdate) -> Unit,
    onInstall: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    var sourceDraft by remember(state.sourceInput) { mutableStateOf(state.sourceInput) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IdeonColors.Panel,
        title = {
            Column {
                Text("Обновления", color = IdeonColors.TextPrimary)
                Text(
                    text = "Текущая: v${BuildConfig.VERSION_NAME} (код ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = IdeonColors.TextSecondary,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = sourceDraft,
                    onValueChange = {
                        sourceDraft = it
                        onUpdateSource(it)
                    },
                    label = { Text("GitHub (owner/repo) или HTTPS URL") },
                    placeholder = { Text("username/ideon") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IdeonColors.Accent,
                        unfocusedBorderColor = IdeonColors.BorderSubtle,
                        focusedTextColor = IdeonColors.TextPrimary,
                        unfocusedTextColor = IdeonColors.TextPrimary,
                    ),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Проверять при запуске",
                        style = MaterialTheme.typography.bodySmall,
                        color = IdeonColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.autoCheckEnabled,
                        onCheckedChange = onToggleAutoCheck,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = IdeonColors.Background,
                            checkedTrackColor = IdeonColors.Teal,
                        ),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Скачивать по Wi-Fi",
                        style = MaterialTheme.typography.bodySmall,
                        color = IdeonColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.autoDownloadOnWifi,
                        onCheckedChange = onToggleAutoDownloadWifi,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = IdeonColors.Background,
                            checkedTrackColor = IdeonColors.Teal,
                        ),
                    )
                }

                when (val phase = state.phase) {
                    is UpdatePhase.Checking -> {
                        Text(
                            text = "Проверка GitHub Releases...",
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.TextSecondary,
                        )
                    }
                    is UpdatePhase.UpToDate -> {
                        Text(
                            text = "Установлена актуальная версия",
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.Teal,
                        )
                    }
                    is UpdatePhase.Available -> {
                        val sizeNote = phase.update.sizeBytes.takeIf { it > 0L }?.let { " · ${formatSizeMb(it)}" }.orEmpty()
                        Text(
                            text = "Доступна v${phase.update.versionName}$sizeNote",
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.Teal,
                            fontWeight = FontWeight.Medium,
                        )
                        if (phase.update.changelog.isNotBlank()) {
                            Text(
                                text = phase.update.changelog,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                color = IdeonColors.TextSecondary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    is UpdatePhase.Downloading -> {
                        Text(
                            text = "Загрузка v${phase.update.versionName}: ${formatBytesProgress(phase.downloadedBytes, phase.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.TextSecondary,
                        )
                        val frac = if (phase.totalBytes > 0L) {
                            (phase.downloadedBytes.toFloat() / phase.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else null
                        if (frac != null) {
                            LinearProgressIndicator(
                                progress = { frac },
                                color = IdeonColors.Teal,
                                trackColor = IdeonColors.BorderSubtle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp),
                            )
                        }
                    }
                    is UpdatePhase.ReadyToInstall -> {
                        Text(
                            text = "v${phase.update.versionName} скачана и проверена",
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.Teal,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    is UpdatePhase.Error -> {
                        Text(
                            text = phase.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = IdeonColors.Rose,
                        )
                    }
                    UpdatePhase.Idle -> Unit
                }
            }
        },
        confirmButton = {
            when (val phase = state.phase) {
                is UpdatePhase.ReadyToInstall -> {
                    Button(
                        onClick = { onInstall(phase.apkFile) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IdeonColors.Teal,
                            contentColor = IdeonColors.Background,
                        ),
                    ) {
                        Text("Установить")
                    }
                }
                is UpdatePhase.Available -> {
                    Button(
                        onClick = { onDownload(phase.update) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IdeonColors.Teal,
                            contentColor = IdeonColors.Background,
                        ),
                    ) {
                        Text("Скачать")
                    }
                }
                else -> {
                    val busy = phase is UpdatePhase.Checking || phase is UpdatePhase.Downloading
                    Button(
                        enabled = !busy,
                        onClick = {
                            onUpdateSource(sourceDraft)
                            onCheckNow()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IdeonColors.Accent,
                            contentColor = IdeonColors.Background,
                        ),
                    ) {
                        Text("Проверить")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = IdeonColors.TextSecondary)
            }
        },
    )
}

private fun formatSizeMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f МБ", mb)
}

private fun formatBytesProgress(downloaded: Long, total: Long): String {
    val dlMb = downloaded / (1024.0 * 1024.0)
    return if (total > 0L) {
        val totalMb = total / (1024.0 * 1024.0)
        val pct = ((downloaded * 100L) / total).coerceIn(0L, 100L)
        String.format(java.util.Locale.US, "%.1f / %.1f МБ (%d%%)", dlMb, totalMb, pct)
    } else {
        String.format(java.util.Locale.US, "%.1f МБ", dlMb)
    }
}
