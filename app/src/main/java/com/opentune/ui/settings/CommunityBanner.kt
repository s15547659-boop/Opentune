package com.opentune.ui.settings

import com.opentune.ui.theme.AppShapes

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.opentune.ui.theme.Icon
import androidx.compose.material3.MaterialTheme
import com.opentune.ui.theme.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.vectorResource
import com.opentune.ui.theme.AppIcons

/**
 * Developer contact banner in About -> Community.
 * Keeps the purple accent card style and opens mailto:shanmusic816@gmail.com.
 */
@Composable
internal fun CommunityBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(
        modifier
            .fillMaxWidth()
            // The Poster layout's groups have no card to shape it, so it rounds itself.
            .then(
                if (com.opentune.ui.components.posterLayout()) Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    .clip(AppShapes.large)
                else Modifier,
            )
            .background(SONIX_VIOLET)
            .clickable {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_SENDTO, com.opentune.data.SonixUpdate.MAILTO_URL.toUri()))
                }
            }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(mailLogo, null, Modifier.size(26.dp), tint = Color.White)
        Box(Modifier.width(26.dp))
        Column(Modifier.weight(1f)) {
            Text("Mail Developer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(
                com.opentune.data.SonixUpdate.DEVELOPER_EMAIL,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Icon(ImageVector.vectorResource(AppIcons.KeyboardArrowRight), null, tint = Color.White, modifier = Modifier.padding(start = 12.dp))
    }
}

internal val SONIX_VIOLET = Color(0xFF7C3AED)

internal val mailLogo: ImageVector by lazy {
    ImageVector.Builder(name = "Mail", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply {
            addPath(
                pathData = PathParser().parsePathString(MAIL_PATH).toNodes(),
                fill = SolidColor(Color.White),
            )
        }
        .build()
}

private const val MAIL_PATH =
    "M20 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm0 4-8 5-8-5V6l8 5 8-5v2z"

internal val githubLogo: ImageVector by lazy {
    ImageVector.Builder(name = "GitHub", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply {
            addPath(
                pathData = PathParser().parsePathString(GITHUB_PATH).toNodes(),
                fill = SolidColor(Color.White),
            )
        }
        .build()
}

private const val GITHUB_PATH =
    "M12 .297c-6.63 0-12 5.373-12 12 0 5.303 3.438 9.8 8.205 11.385.6.113.82-.258.82-.577 0-.285-.01-1.04-.015-2.04-3.338.724-4.042-1.61-4.042-1.61C4.422 18.07 3.633 17.7 3.633 17.7c-1.087-.744.084-.729.084-.729 1.205.084 1.838 1.236 1.838 1.236 1.07 1.835 2.809 1.305 3.495.998.108-.776.417-1.305.76-1.605-2.665-.3-5.466-1.332-5.466-5.93 0-1.31.465-2.38 1.235-3.22-.135-.303-.54-1.523.105-3.176 0 0 1.005-.322 3.3 1.23.96-.267 1.98-.399 3-.405 1.02.006 2.04.138 3 .405 2.28-1.552 3.285-1.23 3.285-1.23.645 1.653.24 2.873.12 3.176.765.84 1.23 1.91 1.23 3.22 0 4.61-2.805 5.625-5.475 5.92.42.36.81 1.096.81 2.22 0 1.606-.015 2.896-.015 3.286 0 .315.21.69.825.57C20.565 22.092 24 17.592 24 12.297c0-6.627-5.373-12-12-12"
