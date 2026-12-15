package dev.agentbrowser.x

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.agentbrowser.ui.LocalStrings

/** A length as a clock reads it: "0:32", "1:02:05". */
fun clockTime(ms: Long): String {
    val seconds = ms / 1000
    val (h, m, s) = Triple(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** The qualities a post's videos come in; tapping one saves it. Several videos are listed one after another. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveVideoSheet(post: XPost, onSave: (name: String, url: String) -> Unit, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
            Text(s.saveVideo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp))
            post.videos.forEachIndexed { index, video ->
                val about = listOfNotNull(
                    if (post.videos.size > 1) s.videoNumber(index + 1) else null,
                    if (video.gif) "GIF" else video.durationMs?.let(::clockTime),
                ).joinToString(" · ")
                if (about.isNotEmpty()) {
                    Text(
                        about,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
                    )
                }
                video.variants.forEach { variant ->
                    ListItem(
                        headlineContent = { Text(xQualityLabel(variant)) },
                        supportingContent = if (variant.width > 0 && variant.height > 0) {
                            { Text("${variant.width}×${variant.height}") }
                        } else {
                            null
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable {
                            onSave(xFileName(post, index, post.videos.size), variant.url)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}
