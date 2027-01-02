package com.opentune.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opentune.data.SonixUpdate
import com.opentune.ui.theme.AppIcons
import com.opentune.ui.theme.AppShapes
import com.opentune.ui.theme.Icon
import com.opentune.ui.theme.Text

private val OledSurface = Color(0xFF0B0812)
private val NeonViolet = Color(0xFF9D4EDD)
private val NeonVioletBright = Color(0xFFC084FC)
private val SubtleText = Color(0xFFC4B5D8)

/**
 * Compact dark-OLED violet-bordered Sonix update card used both:
 * - On Home (clean top slot where the old Neptune banner was)
 * - In Settings (directly under Search settings after the user taps Later)
 */
@Composable
internal fun SonixUpdateCard(
    release: SonixUpdate.SonixRelease,
    modifier: Modifier = Modifier,
    showLater: Boolean = !release.mandatory,
    onLater: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val downloading by SonixUpdate.downloading.collectAsState()
    val statusMsg by SonixUpdate.statusMessage.collectAsState()

    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = AppShapes.large,
        colors = CardDefaults.cardColors(containerColor = OledSurface),
        border = BorderStroke(1.2.dp, NeonViolet),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    ImageVector.vectorResource(AppIcons.SystemUpdate),
                    null,
                    Modifier.size(18.dp),
                    tint = NeonVioletBright,
                )
                Text(
                    "Update Available · ${release.versionName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (release.mandatory) {
                    Text(
                        "REQUIRED",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = NeonVioletBright,
                        modifier = Modifier
                            .background(NeonViolet.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            if (release.releaseNotes.isNotBlank()) {
                Text(
                    release.releaseNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = SubtleText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (release.sha256.isNotBlank()) {
                Text(
                    "SHA-256: ${release.sha256.take(16)}…",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = SubtleText.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            statusMsg?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonVioletBright,
                    maxLines = 2,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { SonixUpdate.downloadAndInstall(context, release) },
                    enabled = !downloading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonViolet,
                        contentColor = Color.White,
                    ),
                    shape = AppShapes.medium,
                    modifier = Modifier.heightIn(min = 38.dp),
                ) {
                    Text(if (downloading) "Downloading…" else "Update Now", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = { SonixUpdate.openMailDeveloper(context) },
                    border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    shape = AppShapes.medium,
                    modifier = Modifier.heightIn(min = 38.dp),
                ) {
                    Text("Mail", style = MaterialTheme.typography.labelLarge)
                }

                if (showLater && !release.mandatory && onLater != null) {
                    TextButton(
                        onClick = onLater,
                        colors = ButtonDefaults.textButtonColors(contentColor = SubtleText),
                        modifier = Modifier.heightIn(min = 38.dp),
                    ) {
                        Text("Later", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
