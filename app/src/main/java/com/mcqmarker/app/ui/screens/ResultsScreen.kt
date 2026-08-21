package com.mcqmarker.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.data.ResultEntity
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.CaptureMode
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.EmptyState
import com.mcqmarker.app.ui.components.StatBlock
import com.mcqmarker.app.ui.components.scoreColor
import com.mcqmarker.app.util.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Every sheet graded for one test: the roster, and a way into each marked image. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(vm: AppViewModel, nav: NavController, testId: Long) {
    val context = LocalContext.current
    val results by vm.observeResults(testId).collectAsStateWithLifecycle(initialValue = emptyList())
    var pendingDelete by remember { mutableStateOf<ResultEntity?>(null) }
    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    val average = if (results.isEmpty()) 0f else results.map { it.percent }.average().toFloat()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Results") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { nav.navigate(Routes.exports(testId)) },
                        enabled = results.isNotEmpty()
                    ) { Icon(Icons.Default.TableChart, "Export") }
                }
            )
        },
        floatingActionButton = {
            if (results.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { nav.navigate(Routes.capture(testId, CaptureMode.GRADE)) },
                    icon = { Icon(Icons.Default.CameraAlt, null) },
                    text = { Text("Grade another") }
                )
            }
        }
    ) { padding ->
        if (results.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Default.CameraAlt,
                    title = "Nothing graded yet",
                    message = "Scan a completed sheet and its score lands here."
                )
            }
            return@Scaffold
        }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)
        ) {
            item(key = "summary") {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        StatBlock("${results.size}", "sheets")
                        StatBlock("${"%.0f".format(average)}%", "average")
                        StatBlock("${"%.0f".format(results.minOf { it.percent })}%", "lowest")
                        StatBlock("${"%.0f".format(results.maxOf { it.percent })}%", "highest")
                    }
                }
            }

            items(results, key = { it.id }) { r ->
                ResultRow(
                    result = r,
                    time = timeFmt.format(Date(r.createdAt)),
                    modifier = Modifier.animateItem(),
                    onOpen = { r.imagePath?.let { Files.viewImage(context, it) } },
                    onDelete = { pendingDelete = r }
                )
            }
        }
    }

    pendingDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this result?") },
            text = {
                Text(
                    "${r.studentId.ifBlank { "This sheet" }} — ${r.correctCount}/${r.scoredQuestions}. " +
                        "The saved marked image stays in your gallery if you exported it."
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteResult(r); pendingDelete = null }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ResultRow(
    result: ResultEntity,
    time: String,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = scoreColor(result.percent)
    Card(
        modifier.fillMaxWidth().clickable(enabled = result.imagePath != null) { onOpen() }
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${"%.0f".format(result.percent)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tint
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    result.studentId.ifBlank { "(no ID read)" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "${result.correctCount}/${result.scoredQuestions} correct" +
                        (if (result.blankCount > 0) " · ${result.blankCount} blank" else "") +
                        (if (result.multipleCount > 0) " · ${result.multipleCount} multi" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (result.imagePath != null) {
                        Icon(
                            Icons.Default.Image,
                            null,
                            Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        if (result.imagePath != null) "Tap to see the marked sheet · $time" else time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, "Delete result", tint = Color(0xFF9E9E9E))
            }
        }
    }
}
