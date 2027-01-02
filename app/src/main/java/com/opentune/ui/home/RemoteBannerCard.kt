package com.opentune.ui.home

import com.opentune.ui.theme.AppShapes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import com.opentune.ui.theme.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.opentune.data.config.RemoteBanner
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.opentune.ui.theme.AppIcons

/**
 * Upstream OpenTune/Neptune remote banners are disabled in Sonix V2.
 */
internal fun homeBanner(banners: List<RemoteBanner>, discord: String): RemoteBanner? = null

internal fun isDiscord(url: String, discord: String): Boolean {
    if (url.isBlank()) return false
    if (discord.isNotBlank() && url == discord) return true
    val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return false
    return host == "discord.gg" || host == "discord.com" || host.endsWith(".discord.com")
}

@Composable
internal fun RemoteBannerCard(banner: RemoteBanner) {
    // Removed in Sonix V2.
}
