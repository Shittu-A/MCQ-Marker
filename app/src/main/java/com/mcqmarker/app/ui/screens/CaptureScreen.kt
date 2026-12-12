package com.mcqmarker.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mcqmarker.app.camera.CameraPreview
import com.mcqmarker.app.camera.captureBitmap
import com.mcqmarker.app.ui.AppViewModel
import com.mcqmarker.app.ui.CaptureMode
import com.mcqmarker.app.ui.Routes
import com.mcqmarker.app.ui.components.glass
import com.mcqmarker.app.util.Images

/**
 * The camera. What the capture is *for* was decided on the previous screen, so this one has a
 * single job: line the sheet up inside the frame and take the photo.
 */
@Composable
fun CaptureScreen(vm: AppViewModel, nav: NavController, testId: Long, mode: CaptureMode) {
    val context = LocalContext.current
    val busy by vm.busy.collectAsStateWithLifecycle()

    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCamera = granted }

    LaunchedEffect(Unit) { if (!hasCamera) permLauncher.launch(Manifest.permission.CAMERA) }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val executor = remember { ContextCompat.getMainExecutor(context) }

    // Live marker lock. The shutter only unlocks after a few consecutive frames agree, so a
    // momentary false lock or a moving hand can't trigger a scan of a half-framed sheet.
    var markers by remember { mutableStateOf<FloatArray?>(null) }
    var lockedFrames by remember { mutableStateOf(0) }
    val ready = lockedFrames >= 3

    // A read either produces a result to look at, or (key mode) fills the draft key and returns
    // to the wizard step that asked for it.
    fun handle(bitmap: android.graphics.Bitmap) {
        vm.processImage(
            bitmap, testId, mode,
            onGraded = { nav.navigate(Routes.RESULT) },
            onKey = { nav.popBackStack() }
        )
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) Images.decodeUpright(context, uri)?.let { handle(it) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCamera) {
            CameraPreview(
                onReady = { imageCapture = it },
                onMarkers = { found ->
                    markers = found
                    lockedFrames = if (found != null) lockedFrames + 1 else 0
                }
            )
            // Guide frame matching the sheet aspect ratio (1 : 1.414); green once locked.
            Box(
                Modifier.fillMaxWidth().padding(24.dp).aspectRatio(1f / 1.414f)
                    .align(Alignment.Center)
                    .border(
                        2.dp,
                        if (ready) Color(0xFF30D158) else Color.White.copy(alpha = 0.8f),
                        RoundedCornerShape(8.dp)
                    )
            )
            // The detected sheet outline, through the four marker centres.
            Canvas(Modifier.fillMaxSize()) {
                val m = markers ?: return@Canvas
                val color = if (ready) Color(0xFF30D158) else Color(0xFFFFD60A)
                val pts = List(4) { Offset(m[it * 2] * size.width, m[it * 2 + 1] * size.height) }
                val outline = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                    close()
                }
                drawPath(outline, color, style = Stroke(width = 3.dp.toPx()))
                pts.forEach { drawCircle(color, radius = 8.dp.toPx(), center = it) }
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Camera permission is needed to scan sheets. You can still import a photo " +
                        "from the gallery.",
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.size(12.dp))
                Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Grant camera")
                }
            }
        }

        // Header: leave, and a reminder of what this capture will do — glass over the live feed.
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.glass(CircleShape, onDark = true)) {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    if (mode == CaptureMode.KEY) "Scan the completed KEY sheet" else mode.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Text(
                if (mode == CaptureMode.KEY)
                    "The shaded answers on this sheet become the answer key."
                else mode.blurb,
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.glass(RoundedCornerShape(14.dp), onDark = true)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        // Footer: status pill, then gallery import on the left and the shutter dead centre.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                when {
                    !hasCamera -> "Fit all four corner squares inside the frame"
                    ready -> "Sheet locked — tap to scan"
                    markers != null -> "Hold steady…"
                    else -> "Fit all four corner squares inside the frame"
                },
                color = if (ready) Color(0xFF30D158) else Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.glass(CircleShape, onDark = true)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Spacer(Modifier.size(18.dp))
            Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
                Row(
                    Modifier.align(Alignment.CenterStart)
                        .glass(CircleShape, onDark = true)
                        .clickable(role = Role.Button) { galleryLauncher.launch("image/*") }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PhotoLibrary, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Gallery", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
                // iOS-camera shutter: white ring around a white disk; dimmed until the sheet locks.
                val canShoot = hasCamera && imageCapture != null && ready
                Box(
                    Modifier.align(Alignment.Center).size(80.dp)
                        .alpha(if (canShoot) 1f else 0.4f)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .semantics { contentDescription = "Capture" }
                        .clickable(enabled = canShoot, role = Role.Button) {
                            imageCapture?.captureBitmap(
                                executor,
                                onResult = { bmp -> handle(bmp) },
                                onError = { }
                            )
                        }
                )
            }
        }

        if (busy != null) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(Modifier.size(12.dp))
                    Text(
                        busy ?: "",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
