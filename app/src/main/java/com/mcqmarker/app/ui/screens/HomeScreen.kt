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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.data.TestWithStats
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.EmptyState
import com.mcqmarker.app.ui.components.StatBlock
import com.mcqmarker.app.ui.components.scoreColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The front door: every test you have made, and the way into a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val tests by vm.tests.collectAsStateWithLifecycle()
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.newTest(); nav.navigate(Routes.wizardBasics(0L)) },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("New test") }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)
        ) {
            item(key = "hero") { Hero(tests) }

            if (tests.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Default.FactCheck,
                        title = "No tests yet",
                        message = "Tap “New test” to set the questions, print a sheet, " +
                            "and start grading with the camera."
                    )
                }
            } else {
                item(key = "listhead") {
                    Text(
                        "YOUR TESTS",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(tests, key = { it.id }) { t ->
                    TestCard(
                        test = t,
                        date = dateFmt.format(Date(t.createdAt)),
                        modifier = Modifier.animateItem(),
                        onClick = { nav.navigate(Routes.detail(t.id)) }
                    )
                }
            }
        }
    }
}

/** iOS-style large title, then the two numbers a teacher actually cares about at a glance. */
@Composable
private fun Hero(tests: List<TestWithStats>) {
    val graded = tests.sumOf { it.resultCount }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text("MCQ Marker", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(2.dp))
        Text(
            "Print bubble sheets, scan them with the camera, grade offline.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (tests.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatBlock("${tests.size}", "tests")
                    StatBlock("$graded", "sheets graded")
                }
            }
        }
    }
}

@Composable
private fun TestCard(
    test: TestWithStats,
    date: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier.fillMaxWidth().clickable { onClick() }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${test.questionCount}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        test.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${test.questionCount} questions · ${test.optionCount} options" +
                            if (test.idDigits > 0) " · ${test.idDigits}-column ID" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (test.resultCount > 0) {
                    Text(
                        "${"%.0f".format(test.avgPercent)}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scoreColor(test.avgPercent.toFloat())
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (test.resultCount == 0) "Not graded yet"
                    else "${test.resultCount} sheet${if (test.resultCount == 1) "" else "s"} graded",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    date,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
