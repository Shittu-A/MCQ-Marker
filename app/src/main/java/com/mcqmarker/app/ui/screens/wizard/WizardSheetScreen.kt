package com.mcqmarker.app.ui.screens.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.model.IdCharset
import com.mcqmarker.app.model.SheetConfig
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.NoticeCard
import com.mcqmarker.app.ui.components.SectionTitle
import com.mcqmarker.app.ui.components.StepAction
import com.mcqmarker.app.ui.components.StepScaffold
import com.mcqmarker.app.ui.components.Stepper

/** Wizard step 2 — how a sheet says who it belongs to: the shaded ID block and written-in fields. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WizardSheetScreen(vm: AppViewModel, nav: NavController) {
    val draft by vm.editor.collectAsStateWithLifecycle()
    var newFieldLabel by remember { mutableStateOf("") }
    val layout = remember(draft) { draft.layout() }

    StepScaffold(
        title = "Student details",
        subtitle = "The ID block is shaded in bubbles, so the app can read it. Header fields are " +
            "handwritten — they show up on the marked image for you to read.",
        step = 2,
        totalSteps = 4,
        onBack = { nav.popBackStack() },
        primary = StepAction(
            label = "Next: answer key",
            onClick = { nav.navigate(Routes.WIZARD_KEY) }
        )
    ) {
        item(key = "idcount") {
            Stepper(
                label = "Student ID columns",
                value = draft.idSpec.size,
                range = 0..SheetConfig.MAX_ID_COLUMNS,
                sub = if (draft.idSpec.isEmpty()) "No machine-read ID on this sheet"
                else "Read automatically from the shaded grid",
                onChange = { v -> vm.setIdColumnCount(v) }
            )
        }

        if (draft.idSpec.isNotEmpty()) {
            item(key = "idtypes") {
                Card(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SectionTitle(
                            "ID column types",
                            "Letters need 26 bubbles per column against 10 for digits, " +
                                "so letter columns make the sheet tighter."
                        )
                        draft.idSpec.forEachIndexed { i, cs ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Position ${i + 1}",
                                    Modifier.width(92.dp),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                IdCharset.entries.forEach { option ->
                                    FilterChip(
                                        selected = cs == option,
                                        onClick = { vm.setIdColumnCharset(i, option) },
                                        label = { Text(option.label) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "headerfields") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(
                        "Header fields",
                        "Labelled lines printed at the top for the student to write on."
                    )
                    if (draft.headerFields.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            draft.headerFields.forEachIndexed { i, label ->
                                AssistChip(
                                    onClick = { vm.removeHeaderField(i) },
                                    label = { Text(label) },
                                    trailingIcon = {
                                        Icon(Icons.Default.Close, "Remove $label", Modifier.size(16.dp))
                                    }
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newFieldLabel,
                            onValueChange = { newFieldLabel = it },
                            label = { Text("Add field (e.g. Class)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        FilledIconButton(
                            onClick = { vm.addHeaderField(newFieldLabel); newFieldLabel = "" },
                            enabled = newFieldLabel.isNotBlank()
                        ) { Icon(Icons.Default.Add, "Add field") }
                    }
                }
            }
        }

        item(key = "notes") { NoticeCard(layout.blocking, layout.warnings) }
    }
}
