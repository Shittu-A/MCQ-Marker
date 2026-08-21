package com.mcqmarker.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.CaptureMode
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.screens.CaptureScreen
import com.mcqmarker.app.ui.screens.ExportsScreen
import com.mcqmarker.app.ui.screens.HomeScreen
import com.mcqmarker.app.ui.screens.ResultScreen
import com.mcqmarker.app.ui.screens.ResultsScreen
import com.mcqmarker.app.ui.screens.ScanModeScreen
import com.mcqmarker.app.ui.screens.TestDetailScreen
import com.mcqmarker.app.ui.screens.wizard.WizardBasicsScreen
import com.mcqmarker.app.ui.screens.wizard.WizardKeyScreen
import com.mcqmarker.app.ui.screens.wizard.WizardReviewScreen
import com.mcqmarker.app.ui.screens.wizard.WizardSheetScreen
import com.mcqmarker.app.ui.theme.MCQMarkerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MCQMarkerTheme {
                val vm: AppViewModel = viewModel()
                val nav = rememberNavController()
                val snackbarHost = remember { SnackbarHostState() }
                val snack by vm.snack.collectAsStateWithLifecycle()

                LaunchedEffect(snack) {
                    snack?.let {
                        snackbarHost.showSnackbar(it)
                        vm.consumeSnack()
                    }
                }

                // Each screen owns its own Scaffold/insets; here we only host the graph and
                // overlay the snackbar so insets are never applied twice.
                Box(Modifier.fillMaxSize()) {
                    NavHost(
                        navController = nav,
                        startDestination = Routes.HOME,
                        // Directional slide + fade so navigation reads as movement rather than a cut.
                        enterTransition = {
                            slideInHorizontally(tween(280)) { it / 6 } + fadeIn(tween(220))
                        },
                        exitTransition = {
                            slideOutHorizontally(tween(280)) { -it / 8 } + fadeOut(tween(180))
                        },
                        popEnterTransition = {
                            slideInHorizontally(tween(280)) { -it / 8 } + fadeIn(tween(220))
                        },
                        popExitTransition = {
                            slideOutHorizontally(tween(280)) { it / 6 } + fadeOut(tween(180))
                        }
                    ) {
                        composable(Routes.HOME) { HomeScreen(vm, nav) }

                        // ---- Test wizard: one step per screen, all writing the same draft ----
                        composable(
                            Routes.WIZARD_BASICS,
                            arguments = listOf(navArgument("testId") {
                                type = NavType.LongType; defaultValue = 0L
                            })
                        ) { entry ->
                            WizardBasicsScreen(
                                vm, nav,
                                testId = entry.arguments?.getLong("testId") ?: 0L
                            )
                        }
                        composable(Routes.WIZARD_SHEET) { WizardSheetScreen(vm, nav) }
                        composable(Routes.WIZARD_KEY) { WizardKeyScreen(vm, nav) }
                        composable(Routes.WIZARD_REVIEW) { WizardReviewScreen(vm, nav) }

                        // ---- One test: hub, then a screen per job ----
                        composable(
                            Routes.DETAIL,
                            arguments = listOf(navArgument("testId") { type = NavType.LongType })
                        ) { entry ->
                            TestDetailScreen(vm, nav, entry.arguments?.getLong("testId") ?: 0L)
                        }
                        composable(
                            Routes.SCAN,
                            arguments = listOf(navArgument("testId") { type = NavType.LongType })
                        ) { entry ->
                            ScanModeScreen(vm, nav, entry.arguments?.getLong("testId") ?: 0L)
                        }
                        composable(
                            Routes.RESULTS,
                            arguments = listOf(navArgument("testId") { type = NavType.LongType })
                        ) { entry ->
                            ResultsScreen(vm, nav, entry.arguments?.getLong("testId") ?: 0L)
                        }
                        composable(
                            Routes.EXPORTS,
                            arguments = listOf(navArgument("testId") { type = NavType.LongType })
                        ) { entry ->
                            ExportsScreen(vm, nav, entry.arguments?.getLong("testId") ?: 0L)
                        }

                        composable(
                            Routes.CAPTURE,
                            arguments = listOf(
                                navArgument("testId") { type = NavType.LongType },
                                navArgument("mode") { type = NavType.StringType }
                            )
                        ) { entry ->
                            val testId = entry.arguments?.getLong("testId") ?: 0L
                            val mode = CaptureMode.valueOf(
                                entry.arguments?.getString("mode") ?: CaptureMode.GRADE.name
                            )
                            CaptureScreen(vm, nav, testId, mode)
                        }

                        composable(Routes.RESULT) { ResultScreen(vm, nav) }
                    }

                    SnackbarHost(snackbarHost, modifier = Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
}
