package com.mcqmarker.app.ui.screens.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.CaptureMode
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.StepAction
import com.mcqmarker.app.ui.components.StepScaffold

/**
 * Wizard step 3 — the answer key, either tapped in or read off a completed master sheet.
 *
 * Scanning goes through the normal capture screen with test id 0, so the reader uses the draft
 * config on this screen rather than anything saved: the key can be read before the test exists.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WizardKeyScreen(vm: AppViewModel, nav: NavController) {
    val draft by vm.editor.collectAsStateWithLifecycle()
    val answered = draft.answerKey.count { it >= 0 }
    val total = draft.questionCount

    StepScaffold(
        title = "Answer key",
        step = 3,
        totalSteps = 4,
        onBack = { nav.popBackStack() },
        secondary = StepAction(
            label = "Scan key sheet",
            onClick = { nav.navigate(Routes.capture(0L, CaptureMode.KEY)) }
        ),
        primary = StepAction(
            label = "Next: review",
            onClick = { nav.navigate(Routes.WIZARD_REVIEW) }
        )
    ) {
        item(key = "progress") {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (answered == total)
                        MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "$answered of $total answered",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (answered == total) "Key complete."
                                else "Tap the correct option for each question, or scan a master sheet.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (answered > 0) {
                            TextButton(onClick = { vm.clearAnswerKey() }) {
                                Icon(Icons.Default.Backspace, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clear")
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { if (total == 0) 0f else answered.toFloat() / total },
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                }
            }
        }

        itemsIndexed(draft.answerKey, key = { i, _ -> "q$i" }) { i, marked ->
            Card(Modifier.fillMaxWidth().animateItem()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "${i + 1}",
                            fontWeight = FontWeight.Bold,
                            color = if (marked >= 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (o in 0 until draft.optionCount) {
                            FilterChip(
                                selected = marked == o,
                                onClick = { vm.setKeyAnswer(i, o) },
                                label = { Text(('A' + o).toString()) }
                            )
                        }
                    }
                }
            }
        }

        item(key = "tail") {
            Text(
                "Unanswered questions are skipped when scoring, so a partial key still grades " +
                    "the questions it covers.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
