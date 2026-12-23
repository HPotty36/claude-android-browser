package dev.agentbrowser.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.clickable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import dev.agentbrowser.translate.TranslateTarget
import dev.agentbrowser.ui.LocalStrings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.agentbrowser.browser.DesktopSite
import dev.agentbrowser.browser.SEARCH_ENGINES
import dev.agentbrowser.browser.displayHost
import dev.agentbrowser.ui.Language
import dev.agentbrowser.ui.ScreenScaffold
import dev.agentbrowser.ui.SectionLabel

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onClearBrowsingData: (done: () -> Unit) -> Unit = { it() },
    extraSections: @Composable (snackbar: SnackbarHostState) -> Unit = {},
) {
    val s = LocalStrings.current
    ScreenScaffold(title = s.settings, onBack = onBack) { snackbar ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionLabel(s.apiKeyTitle)
            ApiKeyField(settings)
            SectionLabel(s.model)
            ModelPicker(settings)
            SectionLabel(s.searchEngine)
            SearchEnginePicker(settings)
            DefaultBrowserRow()
            SectionLabel(s.desktopSite)
            DesktopSitePicker(settings)
            SectionLabel(s.translation)
            TranslationSettings(settings)
            SectionLabel(s.protection)
            ProtectionSwitches(settings)
            ClearBrowsingData(onClearBrowsingData, snackbar)
            SectionLabel(s.language)
            LanguagePicker(settings)
            extraSections(snackbar)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ApiKeyField(settings: AppSettings) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val hint by settings.apiKeyHint.collectAsState()
    var draft by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    DisposableEffect(visible) {
        val window = if (visible) context.findActivity()?.window else null
        val alreadySecure = window != null && (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (window != null && !alreadySecure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (window != null && !alreadySecure) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    Column(Modifier.padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            placeholder = { Text("sk-ant-…") },
            supportingText = {
                Text(hint?.let { s.apiKeySaved(it) } ?: s.apiKeyNote)
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
            ),
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (visible) s.hideKey else s.showKey,
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (hint != null) {
                TextButton(
                    onClick = { settings.setApiKey(null) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(s.delete) }
            }
            Button(
                onClick = {
                    settings.setApiKey(draft)
                    draft = ""
                },
                enabled = draft.isNotBlank(),
            ) { Text(s.save) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DesktopSitePicker(settings: AppSettings) {
    val s = LocalStrings.current
    val current by settings.desktopSite.collectAsState()
    val options = listOf(
        DesktopSite.AUTO to s.desktopSiteAuto,
        DesktopSite.ALWAYS to s.desktopSiteAlways,
        DesktopSite.NEVER to s.desktopSiteNever,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        options.forEachIndexed { index, (choice, label) ->
            SegmentedButton(
                selected = current == choice,
                onClick = { settings.setDesktopSite(choice) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TranslationSettings(settings: AppSettings) {
    val s = LocalStrings.current
    val automatic by settings.autoTranslate.collectAsState()
    val target by settings.translateTarget.collectAsState()
    SwitchRow(s.autoTranslate, s.autoTranslateNote, automatic, settings::setAutoTranslate)
    Text(
        s.translateTo,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp),
    )
    val options = listOf(TranslateTarget.KOREAN to s.languageKorean, TranslateTarget.ENGLISH to s.languageEnglish)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        options.forEachIndexed { index, (choice, label) ->
            SegmentedButton(
                selected = target == choice,
                onClick = { settings.setTranslateTarget(choice) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label) }
        }
    }
}

@Composable
private fun ProtectionSwitches(settings: AppSettings) {
    val s = LocalStrings.current
    val adBlock by settings.adBlock.collectAsState()
    val encryptedDns by settings.encryptedDns.collectAsState()
    val privacy by settings.privacy.collectAsState()
    val privateTabs by settings.privateTabs.collectAsState()
    SwitchRow(s.privateTabs, s.privateTabsNote, privateTabs, settings::setPrivateTabs)
    SwitchRow(s.strictTracking, s.strictTrackingNote, privacy.strictTracking) { settings.setPrivacy(privacy.copy(strictTracking = it)) }
    SwitchRow(s.adBlock, s.adBlockNote, adBlock, settings::setAdBlock)
    SwitchRow(s.stripTracking, s.stripTrackingNote, privacy.stripTracking) { settings.setPrivacy(privacy.copy(stripTracking = it)) }
    SwitchRow(s.httpsOnly, s.httpsOnlyNote, privacy.httpsOnly) { settings.setPrivacy(privacy.copy(httpsOnly = it)) }
    SwitchRow(s.doNotTrack, s.doNotTrackNote, privacy.doNotTrack) { settings.setPrivacy(privacy.copy(doNotTrack = it)) }
    SwitchRow(s.encryptedDns, s.encryptedDnsNote, encryptedDns, settings::setEncryptedDns)
}

@Composable
private fun ClearBrowsingData(clear: (done: () -> Unit) -> Unit, snackbar: SnackbarHostState) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(s.clearBrowsingData) },
        supportingContent = { Text(s.clearBrowsingDataNote) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable { asking = true },
    )
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(s.clearBrowsingDataQuestion) },
            text = { Text(s.clearBrowsingDataWarning) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    clear { scope.launch { snackbar.showSnackbar(s.browsingDataCleared) } }
                }) { Text(s.clear) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(s.cancel) } },
        )
    }
}

@Composable
private fun SwitchRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(note) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguagePicker(settings: AppSettings) {
    val s = LocalStrings.current
    val current by settings.language.collectAsState()
    // English and Korean are named in their own language so either can be found from the other.
    val options = listOf(
        Language.SYSTEM to s.languageSystem,
        Language.ENGLISH to s.languageEnglish,
        Language.KOREAN to s.languageKorean,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        options.forEachIndexed { index, (language, label) ->
            SegmentedButton(
                selected = current == language,
                onClick = { settings.setLanguage(language) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label) }
        }
    }
}

@Composable
private fun SearchEnginePicker(settings: AppSettings) {
    val s = LocalStrings.current
    val current by settings.searchEngine.collectAsState()
    SEARCH_ENGINES.forEach { engine ->
        val selected = engine.id == current.id
        ListItem(
            headlineContent = { Text(if (engine.id == "naver") s.naver else engine.name) },
            supportingContent = { Text(displayHost(engine.queryUrl)) },
            leadingContent = { RadioButton(selected = selected, onClick = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.selectable(selected = selected, role = Role.RadioButton) {
                settings.setSearchEngine(engine.id)
            },
        )
    }
}

@Composable
private fun ModelPicker(settings: AppSettings) {
    val s = LocalStrings.current
    val model by settings.model.collectAsState()
    val isCustom = KNOWN_MODELS.none { it.first == model }
    var customSelected by remember { mutableStateOf(isCustom) }
    var customDraft by remember { mutableStateOf(if (isCustom) model else "") }
    val focus = LocalFocusManager.current
    val rowColors = ListItemDefaults.colors(containerColor = Color.Transparent)

    KNOWN_MODELS.forEach { (id, label) ->
        val selected = !customSelected && model == id
        ListItem(
            headlineContent = { Text(label) },
            supportingContent = { Text(id, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) },
            leadingContent = { RadioButton(selected = selected, onClick = null) },
            colors = rowColors,
            modifier = Modifier.selectable(selected = selected, role = Role.RadioButton) {
                customSelected = false
                settings.setModel(id)
            },
        )
    }
    ListItem(
        headlineContent = { Text(s.customModel) },
        leadingContent = { RadioButton(selected = customSelected, onClick = null) },
        colors = rowColors,
        modifier = Modifier.selectable(selected = customSelected, role = Role.RadioButton) { customSelected = true },
    )
    if (customSelected) {
        OutlinedTextField(
            value = customDraft,
            onValueChange = { customDraft = it },
            singleLine = true,
            placeholder = { Text(s.modelId) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (customDraft.isNotBlank()) settings.setModel(customDraft)
                focus.clearFocus()
            }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
    }
}
