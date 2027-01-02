package app.sounddownloader

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

interface HomeActions {
    fun openList()
    fun start()
    fun stop()
    fun reset()
    fun exit()
    fun signIn(site: Site)
    fun settings()
    fun log()
    fun zip()
    fun importZip()
    fun openBank()
    fun select(keys: Set<String>, selected: Boolean)
}

@StringRes
fun Problem.text(): Int = when (this) {
    Problem.NONE -> R.string.problem_none
    Problem.LOGIN -> R.string.problem_login
    Problem.GONE -> R.string.problem_gone
    Problem.REFUSED -> R.string.problem_refused
    Problem.CHECK -> R.string.problem_check
    Problem.BUSY -> R.string.problem_busy
    Problem.LIMIT -> R.string.problem_limit
    Problem.NETWORK -> R.string.problem_network
    Problem.SERVER -> R.string.problem_server
    Problem.BROWSER -> R.string.problem_browser
    Problem.LAYOUT -> R.string.problem_layout
    Problem.NOT_IN_ZIP -> R.string.problem_not_in_zip
    Problem.STORAGE -> R.string.problem_storage
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    items: List<SoundItem>,
    run: RunState,
    accounts: Map<Site, Account>,
    target: String,
    snackbar: SnackbarHostState,
    actions: HomeActions,
) {
    var menu by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                actions = {
                    IconButton(onClick = { menu = true }) {
                        AppIcon(R.drawable.ic_more, stringResource(R.string.menu), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        @Composable
                        fun entry(@StringRes text: Int, enabled: Boolean = true, action: () -> Unit) = DropdownMenuItem(
                            text = { Text(stringResource(text)) }, enabled = enabled,
                            onClick = {
                                menu = false
                                action()
                            },
                        )
                        entry(R.string.settings) { actions.settings() }
                        entry(R.string.debug_log) { actions.log() }
                        if (items.isNotEmpty()) entry(R.string.add_list, !run.running) { actions.openList() }
                        if (items.any { it.site == Site.BIGSOUNDBANK }) entry(R.string.import_zip, !run.running) { actions.importZip() }
                        if (items.any { it.status == Status.DONE }) entry(R.string.make_zip, !run.running) { actions.zip() }
                    }
                },
            )
        },
        bottomBar = { BottomButtons(items, run, actions) },
    ) { padding ->
        if (items.isEmpty()) Welcome(padding, accounts, actions) else SoundList(padding, items, run, accounts, target, actions)
    }
}

@Composable
private fun BottomButtons(items: List<SoundItem>, run: RunState, actions: HomeActions) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val open = items.count { it.selected && it.status != Status.DONE }
            val marked = items.count { it.waitsForPage }
            when {
                run.running -> Button(
                    actions::stop, Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSecondary),
                ) { Text(stringResource(R.string.stop)) }
                items.isEmpty() -> Button(actions::openList, Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.open_list)) }
                marked > 0 && marked == open -> Button(actions::openBank, Modifier.fillMaxWidth().height(52.dp)) {
                    Text(stringResource(R.string.open_bank, marked))
                }
                else -> Button(actions::start, Modifier.fillMaxWidth().height(52.dp), enabled = open > 0) {
                    Text(stringResource(R.string.start_download, open))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(actions::reset, Modifier.weight(1f), enabled = items.isNotEmpty()) {
                    Text(stringResource(R.string.reset), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(actions::exit, Modifier.weight(1f)) {
                    Text(stringResource(R.string.exit), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Welcome(padding: PaddingValues, accounts: Map<Site, Account>, actions: HomeActions) {
    LazyColumn(
        Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Panel.background).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                WaveformProgress(38f, Modifier.fillMaxWidth().height(64.dp))
                Text(stringResource(R.string.welcome_title), color = Panel.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.welcome_text), color = Panel.muted, style = MaterialTheme.typography.bodyLarge)
            }
        }
        item {
            Section(stringResource(R.string.accounts)) {
                Site.entries.forEachIndexed { i, site ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    AccountRow(site, accounts[site] ?: Account.Unknown, actions)
                }
            }
        }
    }
}

@Composable
fun accountText(account: Account): String = when (account) {
    Account.Unknown -> stringResource(R.string.account_unknown)
    Account.Checking -> stringResource(R.string.account_checking)
    Account.SignedOut -> stringResource(R.string.account_signed_out)
    Account.NotNeeded -> stringResource(R.string.account_not_needed)
    is Account.SignedIn ->
        if (account.name.isEmpty()) stringResource(R.string.account_signed_in) else stringResource(R.string.account_signed_in_as, account.name)
    is Account.Failed -> stringResource(account.problem.text())
}

@Composable
private fun AccountRow(site: Site, account: Account, actions: HomeActions) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(site.label, style = MaterialTheme.typography.bodyLarge)
            Text(accountText(account), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (account is Account.SignedIn) {
            AppIcon(R.drawable.ic_check, null, Modifier.padding(end = 12.dp), MaterialTheme.colorScheme.primary)
        } else if (account != Account.NotNeeded) {
            TextButton(onClick = { actions.signIn(site) }) { Text(stringResource(R.string.sign_in)) }
        }
    }
}

@Composable
private fun SoundList(
    padding: PaddingValues, items: List<SoundItem>, run: RunState, accounts: Map<Site, Account>, target: String, actions: HomeActions,
) {
    val groups = remember(items) { items.groupBy { it.list to it.category }.toList() }
    val lists = remember(items) { items.map { it.list }.distinct() }
    LazyColumn(
        Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "panel") { ProgressPanel(items, run, target) }
        val marked = items.count { it.waitsForPage }
        if (!run.running && marked > 0) item(key = "bank") { BankStep(marked, button = items.any { it.selected && it.status != Status.DONE && !it.waitsForPage }, actions) }
        if (!run.running && run.outcome != Outcome.NONE && (marked == 0 || run.outcome != Outcome.FINISHED || run.failed > 0 || run.limited > 0)) {
            item(key = "result") { Result(items, run, actions) }
        }
        val missing = Site.entries.filter { site -> items.any { it.site == site } && accounts[site].let { it !is Account.SignedIn && it != Account.NotNeeded } }
        if (missing.isNotEmpty() && !run.running) item(key = "accounts") {
            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(vertical = 4.dp)) { missing.forEach { AccountRow(it, accounts[it] ?: Account.Unknown, actions) } }
            }
        }
        for ((group, sounds) in groups) {
            val (list, category) = group
            item(key = "head:$list:$category") {
                CategoryHead(if (lists.size > 1) listOf(list, category).filter { it.isNotEmpty() }.joinToString(" · ") else category.ifEmpty { list }, sounds, run.running, actions)
            }
            item(key = "group:$list:$category") {
                Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.medium) {
                    sounds.forEachIndexed { i, sound ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        SoundRow(sound, run.running, actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressPanel(items: List<SoundItem>, run: RunState, target: String) {
    val context = LocalContext.current
    val started = run.running || run.outcome != Outcome.NONE
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Panel.background).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val selected = items.filter { it.selected && it.status != Status.DONE }
        if (started) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    context.percentText(run.percent), Modifier.weight(1f), color = Panel.text,
                    style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.files_of, run.done + run.failed, run.total), Modifier.padding(bottom = 6.dp),
                    color = Panel.muted, style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            Text(
                items.map { it.list }.distinct().joinToString(" + "), color = Panel.text, style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        WaveformProgress(if (started) run.percent else 0f, Modifier.fillMaxWidth().height(48.dp))
        if (started) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Stat(stringResource(R.string.elapsed), context.durationText(run.elapsedMs), Modifier.weight(1f))
                Stat(
                    stringResource(R.string.remaining),
                    when {
                        !run.running -> "–"
                        run.remainingMs == null -> stringResource(R.string.calculating)
                        else -> context.durationText(run.remainingMs)
                    },
                    Modifier.weight(1f),
                )
            }
            if (run.running) Text(
                listOf(
                    if (run.phase == Phase.RETRY) stringResource(R.string.phase_retry_in, run.waitSeconds.toInt()) else stringResource(run.phase.text),
                    run.title,
                ).filter { it.isNotEmpty() }.joinToString(": "),
                color = Panel.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
            )
        } else {
            val size = selected.sumOf { it.sizeBytes }
            Text(
                if (size > 0) stringResource(R.string.selection_size, selected.size, context.sizeText(size)) else stringResource(R.string.selection, selected.size),
                color = Panel.text, style = MaterialTheme.typography.bodyLarge,
            )
            Text(stringResource(R.string.target_folder, target), color = Panel.muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Panel.muted, style = MaterialTheme.typography.labelLarge)
        Text(value, color = Panel.text, style = MaterialTheme.typography.titleLarge)
    }
}

/** The one step the site leaves to the user. */
@Composable
private fun BankStep(marked: Int, button: Boolean, actions: HomeActions) {
    val colors = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(colors.secondaryContainer, colors.onSecondaryContainer), shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.bank_step_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.bank_step_text), style = MaterialTheme.typography.bodyMedium)
            // Otherwise the main button at the bottom does the same.
            if (button) Button(actions::openBank) { Text(stringResource(R.string.open_bank, marked)) }
        }
    }
}

@Composable
private fun Result(items: List<SoundItem>, run: RunState, actions: HomeActions) {
    val good = run.outcome == Outcome.FINISHED && run.failed == 0 && run.limited == 0
    val colors = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(if (good) colors.primaryContainer else colors.secondaryContainer, if (good) colors.onPrimaryContainer else colors.onSecondaryContainer),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(LocalContext.current.outcomeText(run), style = MaterialTheme.typography.bodyLarge)
            if (items.any { it.status == Status.DONE }) Button(actions::zip) { Text(stringResource(R.string.make_zip)) }
        }
    }
}

@Composable
private fun CategoryHead(title: String, sounds: List<SoundItem>, running: Boolean, actions: HomeActions) {
    val on = sounds.count { it.selected }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        TriStateCheckbox(
            when (on) {
                0 -> ToggleableState.Off
                sounds.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            },
            onClick = { actions.select(sounds.mapTo(HashSet()) { it.key }, on < sounds.size) }, enabled = !running,
        )
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.files_of, sounds.count { it.status == Status.DONE }, sounds.size), Modifier.padding(end = 8.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SoundRow(sound: SoundItem, running: Boolean, actions: HomeActions) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth()
            .toggleable(sound.selected, enabled = !running, role = Role.Checkbox) { actions.select(setOf(sound.key), it) }
            .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Checkbox(sound.selected, onCheckedChange = null, enabled = !running) }
        Column(Modifier.weight(1f).alpha(if (sound.selected || sound.status == Status.DONE) 1f else 0.6f)) {
            Text(sound.title, style = MaterialTheme.typography.bodyLarge)
            if (sound.note.isNotEmpty()) Text(sound.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                context.details(sound.author, if (sound.sizeBytes > 0) context.sizeText(sound.sizeBytes) else "", sound.license)
                    .ifEmpty { sound.site.label },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (sound.status == Status.FAILED) {
                Text(stringResource(sound.problem.text()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                if (sound.problem in setOf(Problem.LOGIN, Problem.CHECK) && !running) FilledTonalButton(onClick = { actions.signIn(sound.site) }, Modifier.padding(top = 4.dp)) {
                    Text(stringResource(if (sound.problem == Problem.LOGIN) R.string.sign_in else R.string.open_site))
                }
            } else if (sound.status == Status.WAITING && sound.problem == Problem.LIMIT) {
                Text(stringResource(R.string.problem_limit), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
            }
        }
        Spacer(Modifier.widthIn(min = 8.dp))
        when (sound.status) {
            Status.DONE -> AppIcon(R.drawable.ic_check, stringResource(R.string.status_done), tint = MaterialTheme.colorScheme.primary)
            Status.FAILED -> AppIcon(R.drawable.ic_error, stringResource(R.string.status_failed), tint = MaterialTheme.colorScheme.error)
            Status.RUNNING -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = MaterialTheme.colorScheme.secondary)
            Status.WAITING -> Unit
        }
    }
}

/** First start of the published edition: choose the language of the interface. */
@Composable
fun LanguageScreen(current: String, onPick: (String) -> Unit, onDone: () -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Button(onDone, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp)) { Text(stringResource(R.string.continue_button)) }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    WaveformProgress(100f, Modifier.padding(vertical = 16.dp).size(120.dp, 56.dp), lit = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.choose_language), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(
                        stringResource(R.string.choose_language_text), Modifier.padding(top = 6.dp), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.medium) {
                    LanguageRows(current, onPick)
                }
            }
        }
    }
}
