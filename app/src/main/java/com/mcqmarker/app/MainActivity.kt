package com.mcqmarker.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.CaptureMode
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.screens.CaptureScreen
import com.mcqmarker.app.ui.screens.ExportsScreen
import com.mcqmarker.app.ui.screens.HomeScreen
import com.mcqmarker.app.ui.screens.OnboardingScreen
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
    private val updateManager by lazy { AppUpdateManagerFactory.create(this) }
    private val updateLauncher = registerForActivityResult(StartIntentSenderForResult()) { }
    private var updateReady by mutableStateOf(false)
    private val updateListener = InstallStateUpdatedListener {
        if (it.installStatus() == InstallStatus.DOWNLOADED) updateReady = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateManager.registerListener(updateListener)
        if (savedInstanceState == null) checkForUpdate()
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        val start = if (prefs.getBoolean("onboarded", false)) Routes.HOME else Routes.ONBOARDING

        // Dark-only app: pin the system bars to dark (light icons) so they never render for a
        // light theme the rest of the app doesn't use.
        val darkBars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = darkBars, navigationBarStyle = darkBars)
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
                LaunchedEffect(updateReady) {
                    if (updateReady && snackbarHost.showSnackbar(
                            "An update has downloaded.", "Restart", duration = SnackbarDuration.Indefinite
                        ) == SnackbarResult.ActionPerformed
                    ) updateManager.completeUpdate()
                }

                // Each screen owns its own Scaffold/insets; here we only host the graph and
                // overlay the snackbar so insets are never applied twice.
                Box(Modifier.fillMaxSize()) {
                    NavHost(
                        navController = nav,
                        startDestination = start,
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
                        composable(Routes.ONBOARDING) {
                            OnboardingScreen(onDone = {
                                prefs.edit().putBoolean("onboarded", true).apply()
                                nav.navigate(Routes.HOME) {
                                    popUpTo(Routes.ONBOARDING) { inclusive = true }
                                }
                            })
                        }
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

    override fun onResume() {
        super.onResume()
        updateManager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) updateReady = true
            // A forced update the user left mid-way must be resumed, or they'd be stuck on the old build.
            if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                startUpdate(info, AppUpdateType.IMMEDIATE)
            }
        }
    }

    override fun onDestroy() {
        updateManager.unregisterListener(updateListener)
        super.onDestroy()
    }

    /**
     * Play in-app updates. Normal releases download in the background and offer a restart;
     * releases uploaded with in-app update priority 4-5 block the app until installed.
     */
    private fun checkForUpdate() {
        updateManager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) return@addOnSuccessListener
            val type = if (info.updatePriority() >= 4) AppUpdateType.IMMEDIATE else AppUpdateType.FLEXIBLE
            if (info.isUpdateTypeAllowed(type)) startUpdate(info, type)
        }
    }

    private fun startUpdate(info: AppUpdateInfo, type: Int) {
        updateManager.startUpdateFlowForResult(
            info, updateLauncher, AppUpdateOptions.newBuilder(type).build()
        )
    }
}
