package dev.agentbrowser.site

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.agentbrowser.ui.LocalStrings
import dev.agentbrowser.ui.Strings

/** How a camera is named to the user: which way it faces, or its number when the engine does not say. */
fun cameraLabel(camera: MediaDevice, index: Int, s: Strings): String = when (facingOf(camera.name)) {
    CameraFacing.FRONT -> s.frontCamera
    CameraFacing.BACK -> s.backCamera
    CameraFacing.OTHER -> s.cameraNumber(index + 1)
}

/** The question for a page's request. Tapping outside it says "not now"; the block button keeps the page from asking again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SiteAskDialog(ask: SiteAsk) {
    val s = LocalStrings.current
    val site = ask.asker.site
    var camera by remember(ask) { mutableStateOf((ask as? SiteAsk.Media)?.let { preferredCamera(it.cameras) }) }
    AlertDialog(
        onDismissRequest = ask::refuse,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    when {
                        ask.wants.containsAll(setOf(SiteAccess.CAMERA, SiteAccess.MICROPHONE)) -> s.asksForCameraAndMicrophone(site)
                        SiteAccess.CAMERA in ask.wants -> s.asksForCamera(site)
                        SiteAccess.MICROPHONE in ask.wants -> s.asksForMicrophone(site)
                        SiteAccess.LOCATION in ask.wants -> s.asksForLocation(site)
                        SiteAccess.STORAGE in ask.wants -> s.asksForStorage(site)
                        else -> s.asksForLocalNetwork(site)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                ask.asker.inside?.let { Text(s.shownInside(it), style = MaterialTheme.typography.bodyMedium) }
                ask.asker.part?.let { Text(s.requestedByPart(it), style = MaterialTheme.typography.bodyMedium) }
                val choices = cameraChoices((ask as? SiteAsk.Media)?.cameras.orEmpty())
                if (choices.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        choices.forEachIndexed { index, each ->
                            FilterChip(
                                selected = camera == each,
                                onClick = { camera = each },
                                label = { Text(cameraLabel(each, index, s)) },
                                leadingIcon = if (camera == each) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                } else null,
                            )
                        }
                    }
                }
                Text(s.blockLasts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (ask) {
                        is SiteAsk.Media -> ask.allow(camera)
                        is SiteAsk.Access -> ask.allow()
                    }
                },
            ) { Text(s.permissionAllow) }
        },
        dismissButton = { TextButton(onClick = ask::block) { Text(s.permissionBlock) } },
    )
}
