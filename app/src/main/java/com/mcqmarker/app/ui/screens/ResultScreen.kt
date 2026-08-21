package com.mcqmarker.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.model.Mark
import com.mcqmarker.app.model.QStatus
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.CaptureMode
import com.mcqmarker.app.ui.components.ActionBar
import com.mcqmarker.app.ui.components.ScoreDial
import com.mcqmarker.app.ui.components.SectionTitle
import com.mcqmarker.app.ui.components.StatBlock
import com.mcqmarker.app.ui.components.StepAction

/** What one photographed sheet came to: the score, the marked image, and what to do with it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ResultScreen(vm: AppViewModel, nav: NavController) {
    val state by vm.scanState.collectAsStateWithLifecycle()

    // If we arrived without a scan (e.g., process failure), go back.
    LaunchedEffect(state) { if (state == null) nav.popBackStack() }
    val s = state ?: return
    val graded = s.graded ?: return

    // Overlay-only runs deliberately skip the score furniture — the marked image is the product.
    val overlayOnly = s.mode == CaptureMode.OVERLAY

    fun leave() {
        vm.clearScan()
        nav.popBackStack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (overlayOnly) "Marked sheet" else "Result") },
                navigationIcon = {
                    IconButton(onClick = { leave() }) { Icon(Icons.Default.Close, "Close") }
                }
            )
        },
        bottomBar = {
            ActionBar(
                secondary = if (s.annotated != null) StepAction(
                    label = "Save image",
                    onClick = { vm.saveOverlayToGallery() }
                ) else null,
                primary = if (s.mode.persists && !s.saved) StepAction(
                    label = "Save result",
                    onClick = { vm.saveCurrentResult { leave() } }
                ) else StepAction(label = "Done", onClick = { leave() })
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
        ) {
            if (!overlayOnly) {
                item(key = "score") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ScoreDial(
                                percent = graded.percent,
                                center = "${"%.0f".format(graded.percent)}%",
                                caption = graded.scoreLabel
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                graded.studentId.ifBlank { "No student ID read" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (s.saved) {
                                Text(
                                    "Saved to this test",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                StatBlock("${graded.correctCount}", "correct")
                                StatBlock("${graded.wrongCount}", "wrong")
                                StatBlock("${graded.blankCount}", "blank")
                                StatBlock("${graded.multipleCount}", "multi")
                            }
                        }
                    }
                }
            }

            s.annotated?.let { bmp ->
                item(key = "overlay") {
                    Card(Modifier.fillMaxWidth()) {
                        Column {
                            Row(
                                Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SectionTitle(
                                    "Marked sheet",
                                    "Green = correct, red = wrong"
                                )
                                TextButton(onClick = { vm.saveOverlayToGallery() }) {
                                    Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Gallery")
                                }
                            }
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Annotated sheet",
                                modifier = Modifier.fillMaxWidth().background(Color.White)
                            )
                        }
                    }
                }
            }

            if (overlayOnly) {
                item(key = "overlaynote") {
                    Text(
                        "${graded.scoreLabel} — overlay only, nothing was saved to the test.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                item(key = "perq") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            SectionTitle("Per question", "What the reader saw on each row")
                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (o in graded.outcomes) {
                                    val color = when (o.status) {
                                        QStatus.CORRECT -> Color(0xFF2E7D32)
                                        QStatus.WRONG -> Color(0xFFC62828)
                                        QStatus.BLANK -> Color(0xFF9E9E9E)
                                        QStatus.MULTIPLE -> Color(0xFFEF6C00)
                                        QStatus.UNKEYED -> Color(0xFF607D8B)
                                    }
                                    Surface(color = color, shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            "${o.index + 1}:${Mark.describe(o.marked)}",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(
                                                horizontal = 8.dp,
                                                vertical = 4.dp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
