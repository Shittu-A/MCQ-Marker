package com.mcqmarker.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Rational
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import com.mcqmarker.app.omr.OmrProcessor
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * CameraX preview bound to the lifecycle. Exposes an [ImageCapture] use case via [onReady] so the
 * hosting screen can trigger a capture from its own shutter button.
 *
 * Preview and capture share a [ViewPort] matching the on-screen preview, so the photo contains
 * exactly what the user framed. Without it the still carries the sensor's full (much wider) field:
 * the sheet then lands small in a frame full of desk, which is what defeated corner-marker
 * detection even though all four markers sat neatly inside the on-screen guide.
 */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    onReady: (ImageCapture) -> Unit,
    /** Live marker centres (TL,TR,BR,BL as x,y fractions of the preview), or null. Main thread. */
    onMarkers: (FloatArray?) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    // Frames for the live "is the whole sheet in view?" check. 720p keeps a marker ~15px wide at
    // a normal scanning distance while leaving each frame cheap enough to check several a second.
    val analysis = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setResolutionSelector(
                ResolutionSelector.Builder().setResolutionStrategy(
                    ResolutionStrategy(
                        android.util.Size(1280, 720),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                ).build()
            )
            .build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            analysis.clearAnalyzer()
            analysisExecutor.shutdown()
        }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                val main = ContextCompat.getMainExecutor(ctx)
                analysis.setAnalyzer(analysisExecutor) { image ->
                    val found = try {
                        OmrProcessor.locateMarkers(image.toBitmap().framedUpright(image))
                    } catch (_: Throwable) {
                        null // OpenCV missing or a bad frame: just report "not found"
                    } finally {
                        image.close()
                    }
                    main.execute { onMarkers(found) }
                }
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    // Bind once the view has been measured: the viewport needs the preview's size.
                    previewView.post {
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val group = UseCaseGroup.Builder()
                            .addUseCase(preview)
                            .addUseCase(imageCapture)
                            .addUseCase(analysis)
                        if (previewView.width > 0 && previewView.height > 0) {
                            group.setViewPort(
                                ViewPort.Builder(
                                    Rational(previewView.width, previewView.height),
                                    previewView.display?.rotation ?: Surface.ROTATION_0
                                ).setScaleType(ViewPort.FILL_CENTER).build()
                            )
                        }
                        provider.unbindAll()
                        try {
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                group.build()
                            )
                            onReady(imageCapture)
                        } catch (_: Exception) {
                        }
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            }
        )
    }
}

/** Take a single photo and deliver an upright [Bitmap]. */
fun ImageCapture.captureBitmap(
    executor: Executor,
    onResult: (Bitmap) -> Unit,
    onError: (String) -> Unit
) {
    takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            try {
                val bmp = image.toUprightBitmap()
                onResult(bmp)
            } catch (t: Throwable) {
                onError(t.message ?: "Capture failed")
            } finally {
                image.close()
            }
        }

        override fun onError(exception: ImageCaptureException) {
            onError(exception.message ?: "Capture failed")
        }
    })
}

/**
 * Decode the still, trim it to the viewport the user actually saw, and stand it upright.
 *
 * An in-memory capture hands back the full buffer with the viewport reported separately in
 * [ImageProxy.getCropRect], so the crop has to be applied here or the extra field of view stays in
 * the picture.
 */
private fun ImageProxy.toUprightBitmap(): Bitmap {
    val buffer = planes[0].buffer
    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size).framedUpright(this)
}

/** Trim [this] full-buffer bitmap to [image]'s viewport crop and rotate it upright. */
private fun Bitmap.framedUpright(image: ImageProxy): Bitmap {
    val decoded = this
    val crop = image.cropRect
    val left = crop.left.coerceIn(0, decoded.width - 1)
    val top = crop.top.coerceIn(0, decoded.height - 1)
    val width = crop.width().coerceIn(1, decoded.width - left)
    val height = crop.height().coerceIn(1, decoded.height - top)
    val framed =
        if (left == 0 && top == 0 && width == decoded.width && height == decoded.height) decoded
        else Bitmap.createBitmap(decoded, left, top, width, height)

    val rotation = image.imageInfo.rotationDegrees
    if (rotation == 0) return framed
    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
    return Bitmap.createBitmap(framed, 0, 0, framed.width, framed.height, matrix, true)
}
