package com.mcqmarker.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.model.IdCharset
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.NavTile
import com.mcqmarker.app.ui.components.StatBlock
import com.mcqmarker.app.ui.components.scoreColor

/**
 * The hub for one test. It answers "what can I do with this test?" and nothing else — each answer
 * is its own screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestDetailScreen(vm: AppViewModel, nav: NavController, testId: Long) {
    val test by vm.currentTest.collectAsStateWithLifecycle()
    val results by vm.observeResults(testId).collectAsStateWithLifecycle(initialValue = emptyList())
    var confirmDelete by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(testId) { vm.selectTest(testId) }

    val average = if (results.isEmpty()) 0f
    else results.map { it.percent }.average().toFloat()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(test?.title ?: "Test") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, "More")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Edit test") },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = {
                                menuOpen = false
                                nav.navigate(Routes.wizardBasics(testId))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete test") },
                            leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menuOpen = false; confirmDelete = true }
                        )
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
            item(key = "stats") {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Column(Modifier.padding(20.dp)) {
                        test?.let { t ->
                            val cfg = t.toConfig()
                            Text(
                                "${t.questionCount} questions · ${t.optionCount} options" +
                                    if (cfg.idSpec.isNotEmpty()) {
                                        " · ID " + cfg.idSpec.joinToString("") {
                                            if (it == IdCharset.LETTERS) "A" else "9"
                                        }
                                    } else "",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (cfg.headerFields.isNotEmpty()) {
                                Text(
                                    "Header: ${cfg.headerFields.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            StatBlock("${results.size}", "graded")
                            StatBlock(
                                if (results.isEmpty()) "—" else "${"%.0f".format(average)}%",
                                "class average"
                            )
                            StatBlock(
                                if (results.isEmpty()) "—"
                                else "${"%.0f".format(results.maxOf { it.percent })}%",
                                "best"
                            )
                        }
                    }
                }
            }

            item(key = "actionshead") {
                Text(
                    "WHAT NEXT",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            item(key = "scan") {
                NavTile(
                    icon = Icons.Default.CameraAlt,
                    title = "Scan a sheet",
                    subtitle = "Camera or gallery — grade, file by ID, or mark only",
                    onClick = { nav.navigate(Routes.scan(testId)) }
                )
            }
            item(key = "results") {
                NavTile(
                    icon = Icons.Default.ListAlt,
                    title = "Results",
                    subtitle = if (results.isEmpty()) "No sheets graded yet"
                    else "Roster, per-sheet scores and marked images",
                    trailing = if (results.isEmpty()) null else "${results.size}",
                    tint = if (results.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                    else scoreColor(average),
                    onClick = { nav.navigate(Routes.results(testId)) }
                )
            }
            item(key = "exports") {
                NavTile(
                    icon = Icons.Default.Print,
                    title = "Print & export",
                    subtitle = "Blank answer sheet, results CSV, PDF report",
                    onClick = { nav.navigate(Routes.exports(testId)) }
                )
            }
            item(key = "edit") {
                NavTile(
                    icon = Icons.Default.Edit,
                    title = "Edit test",
                    subtitle = "Questions, student ID block and answer key",
                    onClick = { nav.navigate(Routes.wizardBasics(testId)) }
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete test?") },
            text = { Text("This removes the test and all ${results.size} graded results.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    test?.let { vm.deleteTest(it) { nav.popBackStack() } }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}
