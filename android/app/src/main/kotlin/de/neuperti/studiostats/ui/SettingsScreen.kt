@file:OptIn(ExperimentalMaterial3Api::class)

package de.neuperti.studiostats.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.neuperti.studiostats.BuildConfig
import de.neuperti.studiostats.data.*

/** Server settings as the UI sees them. The key itself is never part of this: only whether one is stored. */
data class SettingsUi(val serverUrl: String = DEFAULT_SERVER, val hasKey: Boolean = false)

@Composable
fun SettingsScreen(state: UiState, api: SettingsUi, onSave: (share: String, history: String, serverUrl: String, newKey: String?) -> Unit, onClearKey: () -> Unit, onOpenHidden: () -> Unit = {}) {
    var share by rememberSaveable(state.shareLink) { mutableStateOf(state.shareLink) }
    var history by rememberSaveable(state.historyLink) { mutableStateOf(state.historyLink) }
    var server by rememberSaveable(api.serverUrl) { mutableStateOf(api.serverUrl) }
    var key by rememberSaveable { mutableStateOf("") }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).fillMaxWidth().imePadding().padding(bottom = LocalBottomInset.current), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val themeCtx = androidx.compose.ui.platform.LocalContext.current
        val themeMode by ThemePrefs.mode(themeCtx).collectAsState()
        Text("Appearance", style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(selected = themeMode == m, onClick = { ThemePrefs.set(themeCtx, m) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) { Text(m.label) }
            }
        }
        Text(if (themeMode == ThemeMode.System) "Follows your phone's light or dark setting." else "Always ${themeMode.label.lowercase()}, whatever your phone is set to.",
            style = MaterialTheme.typography.bodySmall, color = muted)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Studio server", style = MaterialTheme.typography.titleMedium)
        Text("Content, Comments and Ideas come from your own server. The key is stored encrypted on this phone.", style = MaterialTheme.typography.bodySmall, color = muted)
        OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text("Server URL") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text("API key (app)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            supportingText = { Text(if (api.hasKey) "A key is saved. Paste a new one to replace it." else "Paste the app key (starts with stu_app_).") })
        if (api.hasKey) TextButton(onClearKey) { Text("Remove saved key") }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Nextcloud share link", style = MaterialTheme.typography.titleMedium)
        Text("Public link of the studio-stats folder. stats.json and live.json are read from it.", style = MaterialTheme.typography.bodySmall, color = muted)
        OutlinedTextField(share, { share = it }, Modifier.fillMaxWidth(), label = { Text("Share link") }, minLines = 2)
        OutlinedTextField(history, { history = it }, Modifier.fillMaxWidth(), label = { Text("History file link (optional)") },
            supportingText = { Text("Only if live.json is shared on its own.") }, minLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ onSave(share, history, server, key.ifBlank { null }); key = "" }) { Text("Save & refresh") }
            OutlinedButton({ share = DEFAULT_SHARE; history = ""; server = DEFAULT_SERVER }) { Text("Reset to default") }
        }
        state.fetchedAt?.let { Text("Last synced ${fmtMillis(it)}", style = MaterialTheme.typography.bodySmall) }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Hidden items", style = MaterialTheme.typography.titleMedium)
        Text("Posts and content you hid from the statistics. Unhide them here.", style = MaterialTheme.typography.bodySmall, color = muted)
        OutlinedButton(onOpenHidden) { Icon(SelectionIcons.EyeOff, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Hidden items") }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Lumorvoll Studio ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelMedium, color = muted)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        Text(remember { iconCheck(ctx) }, style = MaterialTheme.typography.labelMedium, color = muted)
        Text("Brand icons: Simple Icons (CC0)", style = MaterialTheme.typography.labelMedium, color = muted)
    }
}


/** What Android itself hands a launcher as this app's icon: shows whether the themed (monochrome) layer arrives. */
internal fun iconCheck(ctx: android.content.Context): String = runCatching {
    val pm = ctx.packageManager
    fun describe(d: android.graphics.drawable.Drawable): String = when {
        d !is android.graphics.drawable.AdaptiveIconDrawable -> "not adaptive (${d.javaClass.simpleName})"
        android.os.Build.VERSION.SDK_INT < 33 -> "adaptive (Android < 13: no themed icons)"
        d.monochrome != null -> "adaptive, themed layer present"
        else -> "adaptive, NO themed layer"
    }
    val launch = pm.getLaunchIntentForPackage(ctx.packageName)?.component
    val app = describe(pm.getApplicationIcon(ctx.packageName))
    val act = launch?.let { describe(pm.getActivityIcon(it)) } ?: "?"
    "Icon check: app $app; launcher entry $act (Android ${android.os.Build.VERSION.RELEASE}, SDK ${android.os.Build.VERSION.SDK_INT})"
}.getOrElse { "Icon check failed: ${it.javaClass.simpleName}" }
