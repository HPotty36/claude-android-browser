package dev.agentbrowser.site

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.agentbrowser.ui.LocalStrings
import dev.agentbrowser.ui.Strings

/** How a camera is named to the user: which way it faces, or its number when the engine does not say. */
fun cameraLabel(camera: MediaDevice, index: Int, s: Strings): String = when (facingOf(camera.name)) {
    CameraFacing.FRONT -> s.frontCamera
    CameraFacing.BACK -> s.backCamera
    CameraFacing.OTHER -> s.cameraNumber(index + 1)
}

/** The question for a page's request. Tapping outside it says no, as the block button does. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SiteAskDialog(ask: SiteAsk) {
    val s = LocalStrings.current
    when (ask) {
        is SiteAsk.Media -> {
            val wantsCamera = ask.cameras.isNotEmpty()
            val wantsMicrophone = ask.microphones.isNotEmpty()
            var camera by remember(ask) { mutableStateOf(preferredCamera(ask.cameras)) }
            var microphone by remember(ask) { mutableStateOf(wantsMicrophone) }
            AlertDialog(
                onDismissRequest = ask::refuse,
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            when {
                                wantsCamera && wantsMicrophone -> s.asksForCameraAndMicrophone(ask.site)
                                wantsCamera -> s.asksForCamera(ask.site)
                                else -> s.asksForMicrophone(ask.site)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        val choices = cameraChoices(ask.cameras)
                        if (choices.size > 1) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                choices.forEachIndexed { index, each ->
                                    FilterChip(
                                        selected = camera == each,
                                        onClick = { camera = each },
                                        label = { Text(cameraLabel(each, index, s)) },
                                    )
                                }
                            }
                        }
                        if (wantsCamera && wantsMicrophone) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .toggleable(value = microphone, role = Role.Checkbox, onValueChange = { microphone = it })
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = microphone, onCheckedChange = null)
                                Text(s.alsoMicrophone, Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { ask.allow(camera, if (microphone) ask.microphones.firstOrNull() else null) }) {
                        Text(s.permissionAllow)
                    }
                },
                dismissButton = { TextButton(onClick = ask::refuse) { Text(s.permissionBlock) } },
            )
        }
        is SiteAsk.Access -> AlertDialog(
            onDismissRequest = ask::refuse,
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when (ask.access) {
                            SiteAccess.LOCATION -> s.asksForLocation(ask.site)
                            SiteAccess.STORAGE -> s.asksForStorage(ask.site)
                            SiteAccess.LOCAL_NETWORK -> s.asksForLocalNetwork(ask.site)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    ask.embeddedIn?.let { Text(s.shownInside(it), style = MaterialTheme.typography.bodyMedium) }
                }
            },
            confirmButton = { TextButton(onClick = ask::allow) { Text(s.permissionAllow) } },
            dismissButton = { TextButton(onClick = ask::refuse) { Text(s.permissionBlock) } },
        )
    }
}
