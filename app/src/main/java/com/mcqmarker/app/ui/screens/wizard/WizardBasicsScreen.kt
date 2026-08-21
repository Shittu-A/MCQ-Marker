package com.mcqmarker.app.ui.screens.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.model.SheetConfig
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.StatBlock
import com.mcqmarker.app.ui.components.StepAction
import com.mcqmarker.app.ui.components.StepScaffold
import com.mcqmarker.app.ui.components.Stepper

/** Wizard step 1 — what the test is called and how big it is. */
@Composable
fun WizardBasicsScreen(vm: AppViewModel, nav: NavController, testId: Long) {
    val draft by vm.editor.collectAsStateWithLifecycle()

    // Entering with an id means "edit"; load that test into the draft once.
    LaunchedEffect(testId) {
        if (testId != 0L && draft.testId != testId) vm.loadTestForEdit(testId)
    }

    StepScaffold(
        title = if (testId == 0L) "New test" else "Edit test",
        subtitle = "Name the test and choose how many questions the sheet carries.",
        step = 1,
        totalSteps = 4,
        onBack = { nav.popBackStack() },
        primary = StepAction(
            label = "Next: student details",
            enabled = draft.title.isNotBlank(),
            onClick = { nav.navigate(Routes.WIZARD_SHEET) }
        )
    ) {
        item(key = "title") {
            OutlinedTextField(
                value = draft.title,
                onValueChange = { t -> vm.updateEditor { it.copy(title = t) } },
                label = { Text("Test title") },
                placeholder = { Text("e.g. Biology — Unit 3") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item(key = "questions") {
            Stepper(
                label = "Questions",
                value = draft.questionCount,
                range = 1..SheetConfig.MAX_QUESTIONS,
                sub = "Up to ${SheetConfig.MAX_QUESTIONS} on one page",
                onChange = { v -> vm.updateEditor { it.copy(questionCount = v) } }
            )
        }

        item(key = "options") {
            Stepper(
                label = "Options per question",
                value = draft.optionCount,
                range = 2..SheetConfig.MAX_OPTIONS,
                sub = "Answers A–${('A' + draft.optionCount - 1)}",
                onChange = { v -> vm.updateEditor { it.copy(optionCount = v) } }
            )
        }

        item(key = "summary") {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("This sheet will have", fontWeight = FontWeight.SemiBold)
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        StatBlock("${draft.questionCount}", "questions")
                        StatBlock("${draft.optionCount}", "options each")
                        StatBlock("${draft.questionCount * draft.optionCount}", "bubbles")
                    }
                }
            }
        }
    }
}
