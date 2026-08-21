package com.mcqmarker.app.omr

import android.graphics.Bitmap
import com.mcqmarker.app.model.Mark
import com.mcqmarker.app.model.OmrScan
import com.mcqmarker.app.model.SheetConfig
import com.mcqmarker.app.model.SheetLayout
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min

/**
 * Fully on-device OMR reader. Given a photo of a sheet produced by [TemplateRenderer] and its
 * [SheetConfig], it:
 *   1. finds the four solid corner markers,
 *   2. perspective-warps the sheet onto the canonical [SheetLayout] frame,
 *   3. measures the dark-fill fraction under every bubble,
 *   4. resolves a marked option per question (and the student-id digits).
 *
 * No network, no ML model — plain geometry + thresholding, so it runs anywhere OpenCV loads.
 */
object OmrProcessor {

    // Tuning. Marks are darker than the light-grey printed guide letters, so a fixed cut cleanly
    // ignores the print while catching pen/pencil shading.
    private const val MARK_GRAY_CUT = 160.0   // pixels darker than this count as a mark
    private const val SAMPLE_RADIUS_FRAC = 0.60
    private const val ABS_FILL = 0.30f        // minimum fill to consider a bubble shaded
    private const val MARGIN = 0.14f          // winner must beat runner-up by this much
    private const val MAX_DIM = 1600.0        // downscale huge photos for speed

    fun process(source: Bitmap, config: SheetConfig): OmrScan {
        val layout = SheetLayout(config)

        val rgba = Mat()
        Utils.bitmapToMat(source, rgba) // RGBA
        if (rgba.empty()) return OmrScan.failure("Could not read the image.")

        // Downscale for robust, fast contour work.
        val scale = min(1.0, MAX_DIM / max(rgba.cols(), rgba.rows()).toDouble())
        val work = Mat()
        if (scale < 1.0) Imgproc.resize(rgba, work, Size(), scale, scale, Imgproc.INTER_AREA)
        else rgba.copyTo(work)

        val gray = Mat()
        Imgproc.cvtColor(work, gray, Imgproc.COLOR_RGBA2GRAY)
        val blur = Mat()
        Imgproc.GaussianBlur(gray, blur, Size(5.0, 5.0), 0.0)

        val corners = findMarkerCenters(blur)
            ?: return OmrScan.failure(
                "Couldn't find the 4 corner markers. Make sure the whole sheet is visible, " +
                    "flat, and well lit."
            )

        // Warp onto the canonical frame using the marker centres.
        val srcPts = MatOfPoint2f(corners[0], corners[1], corners[2], corners[3])
        val dstPts = MatOfPoint2f(
            layout.markerCenters[0].toCv(),
            layout.markerCenters[1].toCv(),
            layout.markerCenters[2].toCv(),
            layout.markerCenters[3].toCv()
        )
        val transform = Imgproc.getPerspectiveTransform(srcPts, dstPts)
        val warpedRgba = Mat()
        Imgproc.warpPerspective(
            work, warpedRgba, transform,
            Size(SheetLayout.WIDTH.toDouble(), SheetLayout.HEIGHT.toDouble())
        )

        val warpedGray = Mat()
        Imgproc.cvtColor(warpedRgba, warpedGray, Imgproc.COLOR_RGBA2GRAY)
        // Flat-field correction: flatten uneven lighting so the paper reads as uniform white
        // regardless of shadows/glare, then a fixed cut cleanly separates pen/pencil marks from
        // paper (and from the very light printed guide letters).
        val flat = flatField(warpedGray)
        val markMask = Mat()
        Imgproc.threshold(flat, markMask, MARK_GRAY_CUT, 255.0, Imgproc.THRESH_BINARY_INV)

        // ---- Read answers ----
        val answers = ArrayList<Int>(config.questionCount)
        val optionFill = ArrayList<FloatArray>(config.questionCount)
        for (row in layout.questionRows) {
            val fills = FloatArray(config.optionCount) { o ->
                val b = row.options[o]
                fillFraction(markMask, b.cx, b.cy, b.r * SAMPLE_RADIUS_FRAC.toFloat())
            }
            optionFill.add(fills)
            answers.add(resolve(fills))
        }

        // ---- Read student id ----
        // Each column carries its own charset (10 digit rows or 26 letter rows), so the number of
        // bubbles per column varies and the winning index maps back through that column's symbols.
        val sb = StringBuilder()
        for (col in layout.idColumns) {
            val fills = FloatArray(col.bubbles.size) { v ->
                val b = col.bubbles[v]
                fillFraction(markMask, b.cx, b.cy, b.r * SAMPLE_RADIUS_FRAC.toFloat())
            }
            val picked = resolve(fills)
            sb.append(if (picked >= 0) col.charset.symbolAt(picked) else '?')
        }

        val warpedBitmap = Bitmap.createBitmap(
            warpedRgba.cols(), warpedRgba.rows(), Bitmap.Config.ARGB_8888
        )
        Utils.matToBitmap(warpedRgba, warpedBitmap)

        // Release native memory.
        listOf(rgba, work, gray, blur, warpedRgba, warpedGray, flat, markMask, transform).forEach { it.release() }

        return OmrScan(
            success = true,
            message = "OK",
            answers = answers,
            studentId = sb.toString(),
            optionFill = optionFill,
            warped = warpedBitmap
        )
    }

    /** Pick the winning option from per-option fill fractions, or BLANK/MULTIPLE. */
    private fun resolve(fills: FloatArray): Int {
        var best = -1; var bestV = -1f; var secondV = -1f
        for (i in fills.indices) {
            val v = fills[i]
            if (v > bestV) { secondV = bestV; bestV = v; best = i }
            else if (v > secondV) { secondV = v }
        }
        if (bestV < ABS_FILL) return Mark.BLANK
        if (secondV >= ABS_FILL && (bestV - secondV) < MARGIN) return Mark.MULTIPLE
        return best
    }

    /**
     * Illumination-normalise a grayscale sheet (flat-field correction).
     *
     * Estimates the paper background by morphologically closing away the small dark marks (a
     * kernel larger than any bubble), smooths it, then divides the original by that background.
     * The result: paper reads ~255 everywhere even under a strong lighting gradient or a glare
     * patch, while pen/pencil marks stay dark — making the fixed [MARK_GRAY_CUT] robust to uneven
     * light and dim photos.
     */
    private fun flatField(gray: Mat): Mat {
        val bg = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(41.0, 41.0))
        Imgproc.morphologyEx(gray, bg, Imgproc.MORPH_CLOSE, kernel)   // fill marks with paper
        Imgproc.GaussianBlur(bg, bg, Size(0.0, 0.0), 15.0)           // smooth the estimate
        val norm = Mat()
        Core.divide(gray, bg, norm, 255.0)                          // gray / background * 255
        bg.release()
        kernel.release()
        return norm
    }

    /** Fraction [0..1] of dark-mark pixels inside a disk of radius [r] centred at ([cx],[cy]). */
    private fun fillFraction(mask: Mat, cx: Float, cy: Float, r: Float): Float {
        val x0 = max(0, (cx - r).toInt())
        val y0 = max(0, (cy - r).toInt())
        val x1 = min(mask.cols(), (cx + r).toInt() + 1)
        val y1 = min(mask.rows(), (cy + r).toInt() + 1)
        if (x1 <= x0 || y1 <= y0) return 0f
        val roi = mask.submat(Rect(x0, y0, x1 - x0, y1 - y0))
        val circleMask = Mat.zeros(roi.size(), CvType.CV_8UC1)
        Imgproc.circle(
            circleMask, Point((cx - x0).toDouble(), (cy - y0).toDouble()), r.toInt(),
            Scalar(255.0), -1
        )
        val meanMark = Core.mean(roi, circleMask).`val`[0] // 0..255 (255 = all mark)
        circleMask.release()
        return (meanMark / 255.0).toFloat()
    }

    /**
     * Locate the four solid square corner markers and return their centres ordered
     * TL, TR, BR, BL to match [SheetLayout.markerCenters].
     */
    private fun findMarkerCenters(grayBlur: Mat): Array<Point>? {
        val bin = Mat()
        Imgproc.threshold(grayBlur, bin, 0.0, 255.0, Imgproc.THRESH_BINARY_INV or Imgproc.THRESH_OTSU)
        Imgproc.morphologyEx(
            bin, bin, Imgproc.MORPH_CLOSE,
            Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        )

        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(bin, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        val imgArea = (bin.rows() * bin.cols()).toDouble()

        val centers = ArrayList<Point>()
        for (cnt in contours) {
            val area = Imgproc.contourArea(cnt)
            if (area < imgArea * 0.0004 || area > imgArea * 0.05) continue

            val c2f = MatOfPoint2f(*cnt.toArray())
            val peri = Imgproc.arcLength(c2f, true)
            val approx = MatOfPoint2f()
            Imgproc.approxPolyDP(c2f, approx, 0.045 * peri, true)
            if (approx.total() != 4L) continue
            val approxPts = MatOfPoint(*approx.toArray())
            if (!Imgproc.isContourConvex(approxPts)) continue

            val rect = Imgproc.boundingRect(approxPts)
            val ar = rect.width.toDouble() / rect.height
            if (ar < 0.6 || ar > 1.7) continue
            if (area / (rect.width.toDouble() * rect.height) < 0.72) continue // solidly filled

            val m = Imgproc.moments(cnt)
            if (m.m00 == 0.0) continue
            centers.add(Point(m.m10 / m.m00, m.m01 / m.m00))
        }
        bin.release()
        if (centers.size < 4) return null

        // Pick the 4 extreme candidates by sum/diff of coordinates.
        val tl = centers.minByOrNull { it.x + it.y }!!
        val br = centers.maxByOrNull { it.x + it.y }!!
        val tr = centers.maxByOrNull { it.x - it.y }!!
        val bl = centers.minByOrNull { it.x - it.y }!!
        val chosen = listOf(tl, tr, br, bl)
        // Reject if any two coincide (degenerate — markers not all found).
        for (i in chosen.indices) for (j in i + 1 until chosen.size) {
            if (dist(chosen[i], chosen[j]) < 10.0) return null
        }
        return arrayOf(tl, tr, br, bl)
    }

    private fun dist(a: Point, b: Point) = Math.hypot(a.x - b.x, a.y - b.y)

    private fun com.mcqmarker.app.model.PointF2.toCv() = Point(x.toDouble(), y.toDouble())
}
