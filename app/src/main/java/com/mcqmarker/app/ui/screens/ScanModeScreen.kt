package com.mcqmarker.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.CaptureMode
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.NavTile

/**
 * Picks what a capture run should produce before the camera opens.
 *
 * Choosing first means the camera screen has exactly one control that matters — the shutter —
 * instead of a strip of mode chips competing with the sheet you are trying to line up.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanModeScreen(vm: AppViewModel, nav: NavController, testId: Long) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan a sheet") },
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
            item(key = "head") {
                Text(
                    "What should this scan do?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item(key = "grade") {
                NavTile(
                    icon = Icons.Default.CheckCircle,
                    title = CaptureMode.GRADE.title,
                    subtitle = CaptureMode.GRADE.blurb,
                    onClick = { nav.navigate(Routes.capture(testId, CaptureMode.GRADE)) }
                )
            }
            item(key = "idcsv") {
                NavTile(
                    icon = Icons.Default.Badge,
                    title = CaptureMode.ID_CSV.title,
                    subtitle = CaptureMode.ID_CSV.blurb,
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = { nav.navigate(Routes.capture(testId, CaptureMode.ID_CSV)) }
                )
            }
            item(key = "overlay") {
                NavTile(
                    icon = Icons.Default.Brush,
                    title = CaptureMode.OVERLAY.title,
                    subtitle = CaptureMode.OVERLAY.blurb,
                    tint = MaterialTheme.colorScheme.tertiary,
                    onClick = { nav.navigate(Routes.capture(testId, CaptureMode.OVERLAY)) }
                )
            }

            item(key = "tips") {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row {
                            Icon(Icons.Default.Lightbulb, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("For a clean read", fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "Lay the sheet flat in even light, fit all four corner squares inside " +
                                "the frame, and keep it roughly upright. Fully shaded bubbles in " +
                                "dark pen or pencil read best.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
