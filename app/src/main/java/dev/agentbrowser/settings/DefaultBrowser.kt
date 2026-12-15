package dev.agentbrowser.settings

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.agentbrowser.ui.LocalStrings

/** Whether links other apps open come to this app. */
private fun isDefaultBrowser(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roles = context.getSystemService(RoleManager::class.java)
        if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) return roles.isRoleHeld(RoleManager.ROLE_BROWSER)
    }
    val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
    return context.packageManager.resolveActivity(probe, 0)?.activityInfo?.packageName == context.packageName
}

/**
 * Says whether this is the phone's browser and, while it is not, asks Android to make it so: with Android's
 * own question on Android 10 and later, through the default apps settings before that.
 */
@Composable
fun DefaultBrowserRow() {
    val s = LocalStrings.current
    val context = LocalContext.current
    var isDefault by remember { mutableStateOf(isDefaultBrowser(context)) }
    val asked = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = isDefaultBrowser(context)
    }
    // The answer may also change in Android's settings while this screen waits behind them.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) isDefault = isDefaultBrowser(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    ListItem(
        headlineContent = { Text(if (isDefault) s.isDefaultBrowser else s.makeDefaultBrowser) },
        supportingContent = { Text(s.defaultBrowserNote) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(enabled = !isDefault) {
            val roles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.getSystemService(RoleManager::class.java) else null
            val request =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
                } else {
                    Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                }
            runCatching { asked.launch(request) }
        },
    )
}
