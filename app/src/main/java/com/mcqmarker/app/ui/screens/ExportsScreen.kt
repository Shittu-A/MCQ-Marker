package com.mcqmarker.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.components.NavTile
import com.mcqmarker.app.ui.components.SheetPrintDialog
import com.mcqmarker.app.util.Files

/** The three things this test can turn into a file. */
private enum class ExportKind(val title: String, val mime: String) {
    SHEET("Blank answer sheet", "application/pdf"),
    CSV("Results CSV", "text/csv"),
    REPORT("PDF report", "application/pdf")
}

/**
 * Everything this test can produce as a file, on one screen. Each tile asks the one question that
 * matters — keep it on the phone, or hand it to another app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportsScreen(vm: AppViewModel, nav: NavController, testId: Long) {
    val context = LocalContext.current
    val results by vm.observeResults(testId).collectAsStateWithLifecycle(initialValue = emptyList())
    var pending by remember { mutableStateOf<ExportKind?>(null) }
    val hasResults = results.isNotEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Print & export") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
        ) {
            item(key = "sheet") {
                NavTile(
                    icon = Icons.Default.Print,
                    title = "Blank answer sheet",
                    subtitle = "The PDF students fill in — customize 1, 2 or 4 per page",
                    onClick = { pending = ExportKind.SHEET }
                )
            }
            item(key = "csv") {
                NavTile(
                    icon = Icons.Default.TableChart,
                    title = "Results CSV",
                    subtitle = if (hasResults)
                        "${results.size} rows, one column per question"
                    else "Nothing graded yet",
                    tint = MaterialTheme.colorScheme.secondary,
                    enabled = hasResults,
                    onClick = { pending = ExportKind.CSV }
                )
            }
            item(key = "report") {
                NavTile(
                    icon = Icons.Default.PictureAsPdf,
                    title = "PDF report",
                    subtitle = if (hasResults)
                        "Roster, class average and item analysis"
                    else "Nothing graded yet",
                    tint = MaterialTheme.colorScheme.tertiary,
                    enabled = hasResults,
                    onClick = { pending = ExportKind.REPORT }
                )
            }

            item(key = "note") {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Print the sheet from here",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "The reader samples the same grid the PDF draws, so a sheet printed " +
                                "from this app always lines up. Photocopies are fine; scaling the " +
                                "page to a different size is not.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (pending == ExportKind.SHEET) {
        SheetPrintDialog(
            onDismiss = { pending = null },
            onConfirm = { perPage, toPhone ->
                pending = null
                if (toPhone) vm.saveTemplateToDownloads(testId, perPage)
                else vm.sharePdfForTest(testId, perPage) { f ->
                    Files.shareFile(context, f, "application/pdf", "Print answer sheet")
                }
            }
        )
    } else pending?.let { kind ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(kind.title) },
            text = { Text("Save it into your phone's Downloads folder, or send it to another app?") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    when (kind) {
                        ExportKind.CSV -> vm.exportCsvToDownloads(testId)
                        ExportKind.REPORT -> vm.exportPdfToDownloads(testId)
                        ExportKind.SHEET -> Unit
                    }
                }) { Text("Save to phone") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pending = null
                    when (kind) {
                        ExportKind.CSV -> vm.exportCsv(testId) { f ->
                            Files.shareFile(context, f, kind.mime, "Export CSV")
                        }
                        ExportKind.REPORT -> vm.exportPdf(testId) { f ->
                            Files.shareFile(context, f, kind.mime, "Export report")
                        }
                        ExportKind.SHEET -> Unit
                    }
                }) { Text("Share") }
            }
        )
    }
}
