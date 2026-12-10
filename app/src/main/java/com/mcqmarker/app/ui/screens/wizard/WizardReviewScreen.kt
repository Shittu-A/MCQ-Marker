package com.mcqmarker.app.ui.screens.wizard

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.model.IdCharset
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.NoticeCard
import com.mcqmarker.app.ui.components.SectionTitle
import com.mcqmarker.app.ui.components.SheetPrintDialog
import com.mcqmarker.app.ui.components.StepAction
import com.mcqmarker.app.ui.components.StepScaffold
import com.mcqmarker.app.util.Files

/** Wizard step 4 — see the actual sheet before it exists, then save (and print). */
@Composable
fun WizardReviewScreen(vm: AppViewModel, nav: NavController) {
    val context = LocalContext.current
    val draft by vm.editor.collectAsStateWithLifecycle()
    val config = remember(draft) { draft.config() }
    val layout = remember(draft) { draft.layout() }
    val answered = draft.answerKey.count { it >= 0 }

    var showPrint by remember { mutableStateOf(false) }

    // Rendering the page is real work, so it happens once per configuration, off the main thread.
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(config) {
        preview = null
        if (layout.isPrintable) vm.previewBitmap(config) { preview = it }
    }

    StepScaffold(
        title = "Review & save",
        subtitle = "This is exactly what prints — the reader samples the same grid.",
        step = 4,
        totalSteps = 4,
        onBack = { nav.popBackStack() },
        secondary = StepAction(
            label = "Print sheet",
            enabled = layout.isPrintable,
            onClick = { showPrint = true }
        ),
        primary = StepAction(
            label = if (draft.testId == 0L) "Save test" else "Save changes",
            onClick = {
                vm.saveEditor { id ->
                    nav.navigate(Routes.detail(id)) {
                        popUpTo(Routes.HOME) { inclusive = false }
                    }
                }
            }
        )
    ) {
        item(key = "preview") {
            Card(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f / 1.414f).background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = preview
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Answer sheet preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp)
                        )
                    } else if (layout.isPrintable) {
                        CircularProgressIndicator()
                    } else {
                        Text(
                            "Nothing to preview — fix the problems below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF666666)
                        )
                    }
                }
            }
        }

        item(key = "notes") { NoticeCard(layout.blocking, layout.warnings) }

        item(key = "summary") {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle("Summary")
                    SummaryRow("Title", config.title)
                    HorizontalDivider()
                    SummaryRow("Questions", "${draft.questionCount}")
                    HorizontalDivider()
                    SummaryRow(
                        "Options",
                        "${draft.optionCount} (A–${('A' + draft.optionCount - 1)})"
                    )
                    HorizontalDivider()
                    SummaryRow(
                        "Student ID",
                        if (draft.idSpec.isEmpty()) "None"
                        else draft.idSpec.joinToString("") {
                            if (it == IdCharset.LETTERS) "A" else "9"
                        }
                    )
                    HorizontalDivider()
                    SummaryRow(
                        "Header fields",
                        draft.headerFields.joinToString(", ").ifBlank { "None" }
                    )
                    HorizontalDivider()
                    SummaryRow(
                        "Answer key",
                        if (answered == draft.questionCount) "Complete"
                        else "$answered of ${draft.questionCount} set"
                    )
                }
            }
        }
    }

    if (showPrint) {
        SheetPrintDialog(
            onDismiss = { showPrint = false },
            onConfirm = { perPage, toPhone ->
                showPrint = false
                vm.sharePdfTemplate(perPage) { f ->
                    if (toPhone) vm.saveFileToDownloads(f, "application/pdf")
                    else Files.shareFile(context, f, "application/pdf", "Print answer sheet")
                }
            }
        )
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}
