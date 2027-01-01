package app.sounddownloader

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Date
import kotlin.math.roundToInt

interface SettingsActions {
    fun back()
    fun signIn(site: Site)
    fun signOut(site: Site)
    fun pickFolder()
    fun defaultFolder()
    fun language(code: String)
    fun manualLog(on: Boolean)
    fun log()
    fun update(change: (SettingsData) -> SettingsData)
}

@Composable
fun SettingsScreen(
    data: SettingsData,
    accounts: Map<Site, Account>,
    target: String,
    manualLog: Boolean,
    logActive: Boolean,
    logUntil: Long?,
    actions: SettingsActions,
    languagesOpen: Boolean = false,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackBar(stringResource(R.string.settings), actions::back) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Section(stringResource(R.string.accounts)) {
                Site.entries.forEachIndexed { i, site ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    AccountSettings(site, accounts[site] ?: Account.Unknown, actions)
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Note(stringResource(R.string.accounts_note))
            }
            Section(stringResource(R.string.saving)) {
                LinkRow(stringResource(R.string.folder), target, onClick = actions::pickFolder)
                if (data.folderUri != null) OutlinedButton(actions::defaultFolder, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(stringResource(R.string.folder_default))
                }
                SwitchRow(stringResource(R.string.category_folders), stringResource(R.string.category_folders_text), data.categoryFolders) { on ->
                    actions.update { it.copy(categoryFolders = on) }
                }
            }
            Section(stringResource(R.string.downloads)) {
                PauseSetting(data, actions)
                FormatSetting(data, actions)
                SwitchRow(stringResource(R.string.remove_hearts), stringResource(R.string.remove_hearts_text), data.removeHearts) { on ->
                    actions.update { it.copy(removeHearts = on) }
                }
                Note(stringResource(R.string.bank_note))
            }
            LanguageSection(data.language, actions, languagesOpen)
            LogSection(data, manualLog, logActive, logUntil, actions)
            Section(stringResource(R.string.about)) {
                Note(stringResource(R.string.about_version, stringResource(R.string.app_name), BuildConfig.VERSION_NAME))
                Note(stringResource(R.string.about_text))
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(
    text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun AccountSettings(site: Site, account: Account, actions: SettingsActions) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(site.label, style = MaterialTheme.typography.titleMedium)
            Text(
                accountText(account), style = MaterialTheme.typography.bodyMedium,
                color = if (account is Account.SignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (account is Account.SignedIn) {
            OutlinedButton(onClick = { actions.signOut(site) }) { Text(stringResource(R.string.sign_out)) }
        } else if (account != Account.NotNeeded) {
            Button(onClick = { actions.signIn(site) }) { Text(stringResource(R.string.sign_in)) }
        }
    }
}

@Composable
private fun PauseSetting(data: SettingsData, actions: SettingsActions) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.pause_seconds, data.pauseSeconds), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.pause_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            data.pauseSeconds.toFloat(), { value -> actions.update { it.copy(pauseSeconds = value.roundToInt()) } },
            valueRange = Settings.PAUSE_RANGE.first.toFloat()..Settings.PAUSE_RANGE.last.toFloat(),
        )
    }
}

@Composable
private fun FormatSetting(data: SettingsData, actions: SettingsActions) {
    var open by remember { mutableStateOf(false) }
    Column {
        LinkRow(stringResource(R.string.bank_format), formatName(data.bankFormat)) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            Settings.BANK_FORMATS.forEach { format ->
                DropdownMenuItem(
                    text = { Text(formatName(format)) },
                    onClick = {
                        open = false
                        actions.update { it.copy(bankFormat = format) }
                    },
                )
            }
        }
    }
}

private fun formatName(format: String) = format.substringBefore('-').uppercase()

@Composable
fun LanguageRows(current: String, onPick: (String) -> Unit) {
    Languages.all.forEach { language ->
        Row(
            Modifier.fillMaxWidth().selectable(language.code == current, role = Role.RadioButton) { onPick(language.code) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RadioButton(language.code == current, onClick = null)
            Text(language.nativeName, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun LanguageSection(current: String, actions: SettingsActions, initiallyOpen: Boolean) {
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    Section(stringResource(R.string.language)) {
        LinkRow(
            Languages.byCode(current).nativeName, stringResource(if (open) R.string.language_close else R.string.language_open),
            trailing = { AppIcon(R.drawable.ic_expand, null, Modifier.rotate(if (open) 180f else 0f)) },
        ) { open = !open }
        AnimatedVisibility(open) { Column { LanguageRows(current, actions::language) } }
    }
}

@Composable
private fun LogSection(data: SettingsData, manual: Boolean, active: Boolean, until: Long?, actions: SettingsActions) {
    val context = LocalContext.current
    Section(stringResource(R.string.debug_log)) {
        Note(
            when {
                !active -> stringResource(R.string.log_state_off)
                until != null -> stringResource(
                    R.string.log_state_until,
                    DateFormat.getMediumDateFormat(context).format(Date(until)) + ", " + DateFormat.getTimeFormat(context).format(Date(until)),
                )
                else -> stringResource(R.string.log_state_on)
            },
        )
        SwitchRow(stringResource(R.string.log_now), stringResource(R.string.log_now_text), manual, actions::manualLog)
        SwitchRow(stringResource(R.string.log_permanent), null, data.logPermanent) { on -> actions.update { it.copy(logPermanent = on) } }
        var text by rememberSaveable(data.logPermanent) { mutableStateOf(data.logMinutes.toString()) }
        val number = text.toIntOrNull()
        OutlinedTextField(
            text,
            { entry ->
                text = entry.filter { it.isDigit() }.take(4)
                text.toIntOrNull()?.takeIf { it in Settings.LOG_MINUTES }?.let { minutes -> actions.update { it.copy(logMinutes = minutes) } }
            },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            enabled = !data.logPermanent, singleLine = true, isError = number == null || number !in Settings.LOG_MINUTES,
            label = { Text(stringResource(R.string.log_minutes)) },
            supportingText = { Text(stringResource(R.string.log_minutes_text, Settings.LOG_MINUTES.last)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        LinkRow(stringResource(R.string.log_open), stringResource(R.string.log_open_text), onClick = actions::log)
    }
}
