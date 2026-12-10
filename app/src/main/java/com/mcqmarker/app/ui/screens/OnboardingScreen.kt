package com.mcqmarker.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mcqmarker.app.ui.components.ActionBar
import com.mcqmarker.app.ui.components.StepAction
import com.mcqmarker.app.ui.components.StepBar
import kotlinx.coroutines.launch

private class OnboardingPage(val icon: ImageVector, val title: String, val body: String)

private val pages = listOf(
    OnboardingPage(
        Icons.Filled.School,
        "Mark a whole class in minutes",
        "MCQ Marker grades shaded multiple-choice answer sheets with your phone's camera, " +
            "so you spend less time marking and more time teaching. It all runs on your phone, " +
            "with no internet needed, and your students' results never leave it."
    ),
    OnboardingPage(
        Icons.Filled.Print,
        "Set up a test once",
        "Choose how many questions and options your test has, then print the app's own " +
            "answer sheets, with 1, 2 or 4 per page. Type in the answer key, or just scan a " +
            "sheet you've shaded with the correct answers."
    ),
    OnboardingPage(
        Icons.Filled.CameraAlt,
        "Point, scan, done",
        "Hold your phone over a student's sheet. The app reads every bubble, scores it " +
            "instantly, and shows the marked sheet: green for right, red for wrong. You can " +
            "also import photos from your gallery."
    ),
    OnboardingPage(
        Icons.Filled.BarChart,
        "See how your class did",
        "Every score is saved by test. See the class average and which questions students " +
            "struggled with, then export a CSV for your records or a PDF report to share."
    )
)

/** Shown once, on first launch. [onDone] persists that and moves on to Home. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex

    Scaffold(
        bottomBar = {
            ActionBar(
                primary = StepAction(if (last) "Get started" else "Next") {
                    if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
                secondary = if (pager.currentPage > 0) StepAction("Back") {
                    scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
                } else null
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(48.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!last) TextButton(onClick = onDone) { Text("Skip") }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { i -> PageContent(pages[i]) }
            StepBar(step = pager.currentPage + 1, totalSteps = pages.size)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PageContent(page: OnboardingPage) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(120.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                page.icon,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(Modifier.height(32.dp))
        Text(
            page.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            page.body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
