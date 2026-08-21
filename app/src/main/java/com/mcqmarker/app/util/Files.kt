package com.mcqmarker.app.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

object Files {

    private fun dir(context: Context, name: String): File =
        File(context.filesDir, name).apply { if (!exists()) mkdirs() }

    /** Persists a bitmap under files/reviews and returns the absolute path. */
    fun saveReviewImage(context: Context, bitmap: Bitmap, name: String): String {
        val file = File(dir(context, "reviews"), "$name.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return file.absolutePath
    }

    fun uriFor(context: Context, file: File) =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun shareFile(context: Context, file: File, mime: String, title: String) {
        val uri = uriFor(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun viewImage(context: Context, path: String) {
        val uri = uriFor(context, File(path))
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "image/jpeg")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    // ---------------- Saving to the phone's own storage ----------------
    //
    // Everything above hands a file to *another* app via FileProvider. These write into the
    // device's shared collections instead, so the file survives uninstall and shows up in
    // Files / Gallery without going through a share sheet.
    //
    // On API 29+ this uses MediaStore and needs no permission at all. On API 24-28 there is no
    // MediaStore.Downloads, so we write the public directory directly, which does require
    // WRITE_EXTERNAL_STORAGE (declared with maxSdkVersion=28 in the manifest).

    /** Where a save landed, for user-facing confirmation. */
    data class Saved(val displayName: String, val location: String)

    /** Copy [source] into the device Downloads collection. */
    fun saveToDownloads(context: Context, source: File, mime: String, displayName: String): Result<Saved> =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MCQ Marker")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create a Downloads entry")
                resolver.openOutputStream(uri).use { out ->
                    out ?: error("Could not open Downloads for writing")
                    source.inputStream().use { it.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Saved(displayName, "Downloads/MCQ Marker")
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "MCQ Marker"
                ).apply { if (!exists()) mkdirs() }
                val target = uniqueFile(dir, displayName)
                source.inputStream().use { input ->
                    FileOutputStream(target).use { input.copyTo(it) }
                }
                Saved(target.name, "Downloads/MCQ Marker")
            }
        }

    /** Save a bitmap as a JPEG into the device Pictures collection (visible in the gallery). */
    fun saveImageToPictures(context: Context, bitmap: Bitmap, displayName: String): Result<Saved> =
        runCatching {
            val name = if (displayName.endsWith(".jpg")) displayName else "$displayName.jpg"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MCQ Marker")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create a Pictures entry")
                resolver.openOutputStream(uri).use { out: OutputStream? ->
                    out ?: error("Could not open Pictures for writing")
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Saved(name, "Pictures/MCQ Marker")
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "MCQ Marker"
                ).apply { if (!exists()) mkdirs() }
                val target = uniqueFile(dir, name)
                FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                // Make it visible to the gallery without a reboot.
                context.sendBroadcast(
                    Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, android.net.Uri.fromFile(target))
                )
                Saved(target.name, "Pictures/MCQ Marker")
            }
        }

    /** Avoid clobbering an existing file on the legacy path by suffixing (1), (2), ... */
    private fun uniqueFile(dir: File, name: String): File {
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var candidate = File(dir, name)
        var i = 1
        while (candidate.exists()) {
            val suffix = if (ext.isEmpty()) "" else ".$ext"
            candidate = File(dir, "$base($i)$suffix")
            i++
        }
        return candidate
    }

    fun viewPdf(context: Context, file: File) {
        val uri = uriFor(context, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
