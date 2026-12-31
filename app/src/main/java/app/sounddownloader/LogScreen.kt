package app.sounddownloader

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import java.io.File

interface LogActions {
    fun back()
    fun open(file: File)
    fun share(file: File)
    fun save(file: File)
    fun deleteAll()
}

@Composable
fun LogListScreen(files: List<File>, actions: LogActions) {
    val context = LocalContext.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BackBar(stringResource(R.string.debug_log), actions::back) {
                if (files.isNotEmpty()) TextButton(actions::deleteAll) { Text(stringResource(R.string.delete_all)) }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (files.isEmpty()) item {
                Text(stringResource(R.string.log_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(files, key = { it.name }) { file ->
                Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.medium) {
                    LinkRow(file.name, context.sizeText(file.length())) { actions.open(file) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogFileScreen(file: File, text: String, actions: LogActions) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackBar(file.name, actions::back) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { actions.share(file) }) { Text(stringResource(R.string.share)) }
                OutlinedButton(onClick = { actions.save(file) }) { Text(stringResource(R.string.save_as)) }
            }
            val lines = text.lines()
            SelectionContainer(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()), contentPadding = PaddingValues(16.dp)) {
                    items(lines.size) { Text(lines[it], style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, softWrap = false) }
                }
            }
        }
    }
}
