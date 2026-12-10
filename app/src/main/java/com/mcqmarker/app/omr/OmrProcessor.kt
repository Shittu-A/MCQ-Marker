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
    private const val MAX_DIM = 2000.0        // downscale huge photos for speed
    private const val CLAHE_CLIP = 2.5        // local-contrast boost; tames lighting gradients/glare

    // Corner-marker search. A marker is small in absolute terms and *tiny* as a share of a photo
    // that includes the desk around the sheet, so candidates are gated on pixel size and shape
    // alone; which four of them are real is decided by the geometry they form (see bestQuad).
    private const val MARKER_MIN_SIDE_PX = 6      // below this a marker can't be measured reliably
    private const val MARKER_MIN_AREA_FRAC = 1e-5 // floor that only excludes sensor speckle
    private const val MARKER_MAX_AREA_FRAC = 0.05
    private const val MAX_CANDIDATES = 32         // keeps the 4-subset search trivially cheap
    private const val MARKER_AREA_SPREAD = 2.6    // largest/smallest marker within one quad
    private const val SIDE_BALANCE_MIN = 0.55     // opposite sides of the quad, shorter/longer
    private const val QUAD_MIN_AREA_FRAC = 0.03   // the sheet must occupy a real part of the frame
    private const val QUAD_RATIO_MIN = 0.85
    private const val QUAD_RATIO_MAX = 2.7

    /** Height:width of the rectangle joining the four marker centres on the canonical sheet. */
    private val EXPECTED_RATIO =
        (SheetLayout.HEIGHT - 2 * SheetLayout.MARKER_INSET).toDouble() /
            (SheetLayout.WIDTH - 2 * SheetLayout.MARKER_INSET)

    /** A marker's side length as a fraction of the span between marker centres. */
    private val MARKER_SPAN_FRACTION =
        SheetLayout.MARKER_SIZE.toDouble() / (SheetLayout.WIDTH - 2 * SheetLayout.MARKER_INSET)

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
        // Even out the lighting *before* thresholding: CLAHE lifts local contrast so a strong
        // shadow/glare gradient across the page no longer defeats the global Otsu cut used for
        // marker detection. (See findMarkerCenters for the adaptive-threshold fallback.)
        val even = Mat()
        applyClahe(gray, even)
        val blur = Mat()
        Imgproc.GaussianBlur(even, blur, Size(5.0, 5.0), 0.0)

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
        // Local-contrast boost then flat-field correction: CLAHE first pulls faint pencil out of a
        // dim or unevenly lit photo, then flatField flattens the paper to uniform white regardless
        // of shadows/glare, so a fixed cut cleanly separates pen/pencil marks from paper (and from
        // the very light printed guide letters).
        val warpedEven = Mat()
        applyClahe(warpedGray, warpedEven)
        val flat = flatField(warpedEven)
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
        listOf(
            rgba, work, gray, even, blur, warpedRgba, warpedGray, warpedEven, flat, markMask, transform
        ).forEach { it.release() }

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

    /** CLAHE (contrast-limited adaptive histogram equalisation) on an 8-bit grayscale Mat. */
    private fun applyClahe(src: Mat, dst: Mat) {
        val clahe = Imgproc.createCLAHE(CLAHE_CLIP, Size(8.0, 8.0))
        clahe.apply(src, dst)
        clahe.collectGarbage()
    }

    /**
     * Locate the four solid square corner markers and return their centres ordered
     * TL, TR, BR, BL to match [SheetLayout.markerCenters].
     *
     * Two passes: a global Otsu cut first (fast, clean when the CLAHE-evened image is close to
     * uniform), then an adaptive local threshold if Otsu came up short - the adaptive pass copes
     * when one corner sits in deep shadow and another in glare, where a single global cut cannot
     * hold all four markers at once.
     */
    private fun findMarkerCenters(grayBlur: Mat): Array<Point>? {
        val imgArea = grayBlur.rows().toDouble() * grayBlur.cols()

        val otsu = Mat()
        Imgproc.threshold(grayBlur, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY_INV or Imgproc.THRESH_OTSU)
        val fromOtsu = bestQuad(squareCandidates(otsu, imgArea), imgArea)
        otsu.release()
        if (fromOtsu != null) return fromOtsu

        // Adaptive fallback. Block must be large relative to a marker so its solid interior isn't
        // read as local background; the close then fills any pitting before the shape filters run.
        val adaptive = Mat()
        val block = ((min(grayBlur.rows(), grayBlur.cols()) / 8) or 1).coerceIn(31, 199)
        Imgproc.adaptiveThreshold(
            grayBlur, adaptive, 255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY_INV,
            block, 8.0
        )
        Imgproc.morphologyEx(
            adaptive, adaptive, Imgproc.MORPH_CLOSE,
            Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(11.0, 11.0))
        )
        val found = bestQuad(squareCandidates(adaptive, imgArea), imgArea)
        adaptive.release()
        return found
    }

    /** A dark, solidly filled, square-ish blob: a possible corner marker. */
    private data class SquareBlob(
        val cx: Double, val cy: Double, val area: Double, val side: Double
    )

    /**
     * Every square-ish solid blob in a binary image, largest first (capped at [MAX_CANDIDATES]).
     *
     * Size is deliberately judged in *pixels*, not as a fraction of the frame: the camera sees a
     * wider field than the sheet fills, so a marker can sit well under a thousandth of the frame
     * and still be perfectly readable. Which four of these blobs are the real markers is settled
     * later by [bestQuad], on geometry rather than size.
     *
     * Contours are retrieved with RETR_LIST, not RETR_EXTERNAL: on a dark desk the inverted
     * threshold makes the background one big blob with the sheet as a hole inside it, which nests
     * the markers a level down where an external-only retrieval never sees them.
     */
    private fun squareCandidates(binIn: Mat, imgArea: Double): List<SquareBlob> {
        val bin = binIn.clone()
        Imgproc.morphologyEx(
            bin, bin, Imgproc.MORPH_CLOSE,
            Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        )

        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(bin, contours, Mat(), Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        bin.release()

        val blobs = ArrayList<SquareBlob>()
        for (cnt in contours) {
            val area = Imgproc.contourArea(cnt)
            if (area < imgArea * MARKER_MIN_AREA_FRAC || area > imgArea * MARKER_MAX_AREA_FRAC) continue

            val c2f = MatOfPoint2f(*cnt.toArray())
            val peri = Imgproc.arcLength(c2f, true)
            val approx = MatOfPoint2f()
            Imgproc.approxPolyDP(c2f, approx, 0.045 * peri, true)
            if (approx.total() != 4L) continue
            val approxPts = MatOfPoint(*approx.toArray())
            if (!Imgproc.isContourConvex(approxPts)) continue

            val rect = Imgproc.boundingRect(approxPts)
            if (min(rect.width, rect.height) < MARKER_MIN_SIDE_PX) continue
            val ar = rect.width.toDouble() / rect.height
            if (ar < 0.55 || ar > 1.8) continue
            if (area / (rect.width.toDouble() * rect.height) < 0.70) continue // solidly filled

            val m = Imgproc.moments(cnt)
            if (m.m00 == 0.0) continue
            blobs.add(
                SquareBlob(m.m10 / m.m00, m.m01 / m.m00, area, (rect.width + rect.height) / 2.0)
            )
        }
        return blobs.sortedByDescending { it.area }.take(MAX_CANDIDATES)
    }

    /**
     * Pick the four blobs that actually frame a sheet.
     *
     * Every 4-subset is tried (at most a few tens of thousands of very cheap tests) and kept only
     * if it looks like a photograph of the canonical marker rectangle: four similarly sized blobs,
     * a quad whose opposite sides roughly match, a height:width ratio near the sheet's, a marker
     * size in proportion to the quad it spans, and enough of the frame covered to be worth reading.
     * The winner is the best-shaped one - scoring on shape rather than raw size is what stops one
     * stray square elsewhere in the photo from dragging a corner off the sheet.
     */
    private fun bestQuad(cands: List<SquareBlob>, imgArea: Double): Array<Point>? {
        if (cands.size < 4) return null
        var best: Array<Point>? = null
        var bestScore = 0.0
        val n = cands.size
        for (a in 0 until n - 3) for (b in a + 1 until n - 2)
            for (c in b + 1 until n - 1) for (d in c + 1 until n) {
                val scored = scoreQuad(listOf(cands[a], cands[b], cands[c], cands[d]), imgArea)
                    ?: continue
                if (scored.second > bestScore) {
                    bestScore = scored.second
                    best = scored.first
                }
            }
        return best
    }

    /**
     * Validate one candidate quad and score it. Returns its corners ordered TL, TR, BR, BL with a
     * score (bigger is better), or null when the shape cannot be a photographed sheet.
     */
    private fun scoreQuad(quad: List<SquareBlob>, imgArea: Double): Pair<Array<Point>, Double>? {
        // Marker sizes must agree: perspective and focus vary them a little, an impostor a lot.
        if (quad.maxOf { it.area } / quad.minOf { it.area } > MARKER_AREA_SPREAD) return null

        // Order the four points around their centroid, then rotate so the top-left one leads.
        val cx = quad.sumOf { it.cx } / 4.0
        val cy = quad.sumOf { it.cy } / 4.0
        val ring = quad.sortedBy { Math.atan2(it.cy - cy, it.cx - cx) }
        val head = ring.indices.minByOrNull { ring[it].cx + ring[it].cy }!!
        val r = List(4) { ring[(head + it) % 4] }
        // r[0] is TL and r[2] is the corner opposite it; of r[1]/r[3], the righthand one is TR.
        val tr = if (r[1].cx > r[3].cx) r[1] else r[3]
        val bl = if (r[1].cx > r[3].cx) r[3] else r[1]
        val pts = arrayOf(
            Point(r[0].cx, r[0].cy), Point(tr.cx, tr.cy), Point(r[2].cx, r[2].cy), Point(bl.cx, bl.cy)
        )
        for (i in pts.indices) for (j in i + 1 until pts.size) {
            if (dist(pts[i], pts[j]) < 10.0) return null // degenerate - two blobs on top of each other
        }

        val top = dist(pts[0], pts[1]); val bottom = dist(pts[3], pts[2])
        val left = dist(pts[0], pts[3]); val right = dist(pts[1], pts[2])
        val hBalance = min(top, bottom) / max(top, bottom)
        val vBalance = min(left, right) / max(left, right)
        if (hBalance < SIDE_BALANCE_MIN || vBalance < SIDE_BALANCE_MIN) return null

        val w = (top + bottom) / 2.0
        val h = (left + right) / 2.0
        val ratio = h / w
        if (ratio < QUAD_RATIO_MIN || ratio > QUAD_RATIO_MAX) return null

        // A marker is a known fraction of the span between marker centres. Checking that tie kills
        // both a tight cluster of small look-alikes and a huge quad drawn through unrelated squares.
        val relative = (quad.sumOf { it.side } / 4.0) / (MARKER_SPAN_FRACTION * w)
        if (relative < 0.45 || relative > 2.2) return null

        val area = polygonArea(pts)
        if (area < imgArea * QUAD_MIN_AREA_FRAC) return null

        // Score: area, discounted by how far the quad strays from a sheet's proportions.
        val ratioQuality = 1.0 / (1.0 + Math.abs(Math.log(ratio / EXPECTED_RATIO)))
        return pts to area * hBalance * vBalance * ratioQuality
    }

    /** Shoelace area of a 4-point polygon given in order. */
    private fun polygonArea(p: Array<Point>): Double {
        var sum = 0.0
        for (i in p.indices) {
            val q = p[(i + 1) % p.size]
            sum += p[i].x * q.y - q.x * p[i].y
        }
        return Math.abs(sum) / 2.0
    }

    private fun dist(a: Point, b: Point) = Math.hypot(a.x - b.x, a.y - b.y)

    private fun com.mcqmarker.app.model.PointF2.toCv() = Point(x.toDouble(), y.toDouble())
}
