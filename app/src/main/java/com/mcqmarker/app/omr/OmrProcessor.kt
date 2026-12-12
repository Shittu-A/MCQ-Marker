package com.mcqmarker.app.omr

import android.graphics.Bitmap
import com.mcqmarker.app.model.Bubble
import com.mcqmarker.app.model.Mark
import com.mcqmarker.app.model.OmrScan
import com.mcqmarker.app.model.SheetConfig
import com.mcqmarker.app.model.SheetLayout
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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
    // A marker must be clearly darker than the paper right around it. Measured on a faint, patchy
    // print: real markers 0.77-0.91, desk grain and print noise >= 0.94.
    private const val MARKER_CONTRAST_MAX = 0.93
    private const val VERIFY_TOP_N = 20           // best-shaped quads re-checked after warping
    // Texture allowed in the blank margins after removing lighting: real sheets measured <= 0.010,
    // quads through background or bubbles >= 0.028.
    private const val MARGIN_CV_MAX = 0.025

    // Grid self-alignment (see fitGrid). Scores are mean ring darkness minus nearby paper, in grey
    // levels; a real printed grid scored ~90 on a faint print, a wrong one well under half that.
    private const val MIN_FIT_SCORE = 20.0
    private const val FIT_MARGIN = 3.0            // a fit must beat the as-configured grid by this
    private val RING_RADII = floatArrayOf(0.9f, 1f, 1.1f)
    private val RING_DIRS = Array(16) { k ->
        val a = 2 * PI * k / 16
        floatArrayOf(cos(a).toFloat(), sin(a).toFloat())
    }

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

        val corners = locate(gray)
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

        // Slide each block of the configured grid onto the bubbles actually printed, so a sheet
        // printed with slightly different settings (e.g. an extra header line) still reads right.
        val dark = Darkness(flat)
        val answerFit = fitGrid(
            dark,
            layout.questionRows.groupBy { it.numberAnchor.x }.values.map { col -> col.map { it.options } }
        )
        val rows = layout.questionRows.map { row -> row.copy(options = row.options.map(answerFit::map)) }
        val idFit = if (layout.idColumns.isEmpty()) null
        else fitGrid(dark, layout.idColumns.map { col -> col.bubbles.map { listOf(it) } })

        // ---- Read answers ----
        val answers = ArrayList<Int>(config.questionCount)
        val optionFill = ArrayList<FloatArray>(config.questionCount)
        for (row in rows) {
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
                val b = idFit!!.map(col.bubbles[v])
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
            rgba, work, gray, warpedRgba, warpedGray, warpedEven, flat, markMask, transform
        ).forEach { it.release() }

        return OmrScan(
            success = true,
            message = "OK",
            answers = answers,
            studentId = sb.toString(),
            optionFill = optionFill,
            warped = warpedBitmap,
            questionRows = rows
        )
    }

    /**
     * Live-camera check: the four marker centres (TL, TR, BR, BL) as x,y fractions of [source]'s
     * width/height, or null when the sheet isn't fully and reliably in view.
     */
    fun locateMarkers(source: Bitmap, maxDim: Double = 1280.0): FloatArray? {
        val rgba = Mat()
        Utils.bitmapToMat(source, rgba)
        val full = Mat()
        Imgproc.cvtColor(rgba, full, Imgproc.COLOR_RGBA2GRAY)
        val scale = min(1.0, maxDim / max(full.cols(), full.rows()).toDouble())
        val gray = Mat()
        if (scale < 1.0) Imgproc.resize(full, gray, Size(), scale, scale, Imgproc.INTER_AREA)
        else full.copyTo(gray)
        val pts = locate(gray)
        val out = pts?.let {
            FloatArray(8) { i ->
                if (i % 2 == 0) (it[i / 2].x / gray.cols()).toFloat()
                else (it[i / 2].y / gray.rows()).toFloat()
            }
        }
        listOf(rgba, full, gray).forEach { it.release() }
        return out
    }

    /** Marker centres in [gray]'s pixel space, ordered TL, TR, BR, BL; null if not found. */
    private fun locate(gray: Mat): Array<Point>? {
        // Even out the lighting *before* thresholding: CLAHE lifts local contrast so a strong
        // shadow/glare gradient across the page no longer defeats the global Otsu cut used for
        // marker detection. (See findMarkerCenters for the adaptive-threshold fallback.)
        val even = Mat()
        applyClahe(gray, even)
        val blur = Mat()
        Imgproc.GaussianBlur(even, blur, Size(5.0, 5.0), 0.0)
        val found = findMarkerCenters(blur, gray)
        even.release()
        blur.release()
        return found
    }

    /** Shift/stretch mapping a configured block of bubbles onto the printed one. */
    private class GridFit(val dx: Float, val dy: Float, val sy: Float, val y0: Float) {
        fun map(b: Bubble) = Bubble(b.cx + dx, y0 + (b.cy - y0) * sy + dy, b.r * sy)
    }

    /** Ink darkness (0 = paper, 255 = black) of the flat-fielded warped sheet, clamped lookups. */
    private class Darkness(flat: Mat) {
        val w = flat.cols()
        val h = flat.rows()
        private val px = ByteArray(w * h).also { flat.get(0, 0, it) }
        fun at(x: Float, y: Float): Int =
            255 - (px[y.toInt().coerceIn(0, h - 1) * w + x.toInt().coerceIn(0, w - 1)].toInt() and 0xff)
    }

    /** How strongly a printed ring sits where [fit] puts [b]: ring darkness minus nearby paper. */
    private fun ringScore(d: Darkness, b: Bubble, fit: GridFit): Double {
        val m = fit.map(b)
        var ring = 0
        var paper = 0
        for (dir in RING_DIRS) {
            var best = 0
            for (k in RING_RADII) best = max(best, d.at(m.cx + dir[0] * m.r * k, m.cy + dir[1] * m.r * k))
            ring += best
            paper += d.at(m.cx + dir[0] * m.r * 1.6f, m.cy + dir[1] * m.r * 1.6f)
        }
        return (ring - paper).toDouble() / RING_DIRS.size
    }

    /**
     * Find the shift/stretch that lands a block of the configured grid on the printed bubble
     * rings. [groups] are vertical stacks (a question column, an id column) of rows of bubbles.
     *
     * The grid is periodic, so a fit one row off still matches all but one row. "Phantom" rows one
     * pitch above and below every stack must land on empty paper, which is what makes the true fit
     * win by a wide margin rather than a few percent. Falls back to the grid as configured when no
     * clear printed grid is found.
     */
    private fun fitGrid(d: Darkness, groups: List<List<List<Bubble>>>): GridFit {
        val real = groups.flatMap { it.flatten() }
        val phantoms = groups.flatMap { rows ->
            val pitch = if (rows.size >= 2) rows[1][0].cy - rows[0][0].cy else rows[0][0].r * 3f
            rows.first().map { it.copy(cy = it.cy - pitch) } + rows.last().map { it.copy(cy = it.cy + pitch) }
        }
        val y0 = real.minOf { it.cy }
        fun score(f: GridFit) =
            real.sumOf { ringScore(d, it, f) } / real.size - phantoms.sumOf { ringScore(d, it, f) } / phantoms.size

        val identity = GridFit(0f, 0f, 1f, y0)
        val identityScore = score(identity)
        var best = identity
        var bestScore = identityScore
        fun consider(f: GridFit) {
            val sc = score(f)
            if (sc > bestScore) { bestScore = sc; best = f }
        }
        for (si in 0..20) for (di in -75..75) consider(GridFit(0f, di * 2f, 0.8f + si * 0.02f, y0))
        val coarse = best
        for (i in -4..4) for (j in -4..4) {
            consider(GridFit(0f, coarse.dy + i * 0.5f, coarse.sy + j * 0.005f, y0))
        }
        val fine = best
        for (dx in -20..20) consider(GridFit(dx.toFloat(), fine.dy, fine.sy, y0))
        return if (bestScore < MIN_FIT_SCORE || bestScore - identityScore < FIT_MARGIN) identity else best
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
    private fun findMarkerCenters(grayBlur: Mat, gray: Mat): Array<Point>? {
        val imgArea = grayBlur.rows().toDouble() * grayBlur.cols()

        val otsu = Mat()
        Imgproc.threshold(grayBlur, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY_INV or Imgproc.THRESH_OTSU)
        val fromOtsu = bestQuad(squareCandidates(otsu, gray, imgArea), gray, imgArea)
        otsu.release()
        if (fromOtsu != null) return fromOtsu

        // Adaptive fallback. Block must be large relative to a marker so its solid interior isn't
        // read as local background; the close then fills any pitting before the shape filters run.
        // Lenient first; stricter offsets then cut a faint marker free of the paper grain that a
        // lenient cut fuses onto it (seen on a low-toner print photographed on a rug).
        val block = ((min(grayBlur.rows(), grayBlur.cols()) / 8) or 1).coerceIn(31, 199)
        val closeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(11.0, 11.0))
        for (offset in doubleArrayOf(8.0, 14.0, 20.0)) {
            val adaptive = Mat()
            Imgproc.adaptiveThreshold(
                grayBlur, adaptive, 255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY_INV,
                block, offset
            )
            Imgproc.morphologyEx(adaptive, adaptive, Imgproc.MORPH_CLOSE, closeKernel)
            val found = bestQuad(squareCandidates(adaptive, gray, imgArea), gray, imgArea)
            adaptive.release()
            if (found != null) {
                closeKernel.release()
                return found
            }
        }
        closeKernel.release()
        return null
    }

    /** A dark, solidly filled, square-ish blob: a possible corner marker. */
    private data class SquareBlob(
        val cx: Double, val cy: Double, val area: Double, val side: Double, val contrast: Double
    )

    /**
     * Every square-ish solid blob in a binary image that is clearly darker than its surroundings,
     * darkest first (capped at [MAX_CANDIDATES]).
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
    private fun squareCandidates(binIn: Mat, gray: Mat, imgArea: Double): List<SquareBlob> {
        // Open, not close: a faint marker touching print or the sheet edge must be cut free of it.
        val bin = binIn.clone()
        Imgproc.morphologyEx(
            bin, bin, Imgproc.MORPH_OPEN,
            Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        )

        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(bin, contours, Mat(), Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        bin.release()

        val blobs = ArrayList<SquareBlob>()
        for (cnt in contours) {
            val area = Imgproc.contourArea(cnt)
            if (area < imgArea * MARKER_MIN_AREA_FRAC || area > imgArea * MARKER_MAX_AREA_FRAC) continue

            // Shape is judged loosely (rotated box + solidity) rather than demanding a clean
            // 4-corner polygon: a patchy, low-toner print gives ragged marker outlines.
            val rr = Imgproc.minAreaRect(MatOfPoint2f(*cnt.toArray()))
            val w = rr.size.width
            val h = rr.size.height
            if (min(w, h) < MARKER_MIN_SIDE_PX) continue
            if (w / h < 0.5 || w / h > 2.0) continue
            if (area / (w * h) < 0.60) continue
            val hullIdx = MatOfInt()
            Imgproc.convexHull(cnt, hullIdx)
            val pts = cnt.toArray()
            val hullArea = Imgproc.contourArea(MatOfPoint(*hullIdx.toArray().map { pts[it] }.toTypedArray()))
            hullIdx.release()
            if (hullArea <= 0.0 || area / hullArea < 0.80) continue

            val m = Imgproc.moments(cnt)
            if (m.m00 == 0.0) continue
            val cx = m.m10 / m.m00
            val cy = m.m01 / m.m00
            val side = sqrt(w * h)
            val contrast = ringContrast(gray, cx, cy, 0.3 * side, 0.5 * side, side) ?: continue
            if (contrast > MARKER_CONTRAST_MAX) continue
            blobs.add(SquareBlob(cx, cy, area, side, contrast))
        }
        return blobs.sortedBy { it.contrast }.take(MAX_CANDIDATES)
    }

    /**
     * Mean of the box of half-size [inner] divided by the mean of the ring between half-sizes
     * [gap] and [outer], all centred on ([cx],[cy]). Below 1 means darker than its surroundings.
     */
    private fun ringContrast(
        gray: Mat, cx: Double, cy: Double, inner: Double, gap: Double, outer: Double
    ): Double? {
        val (si, ni) = boxSum(gray, cx, cy, inner)
        val (sg, ng) = boxSum(gray, cx, cy, gap)
        val (so, no) = boxSum(gray, cx, cy, outer)
        if (ni == 0 || no <= ng) return null
        val ring = (so - sg) / (no - ng)
        return if (ring <= 0.0) null else (si / ni) / ring
    }

    /** Pixel sum and count of the square of half-size [half] around ([cx],[cy]), clipped. */
    private fun boxSum(gray: Mat, cx: Double, cy: Double, half: Double): Pair<Double, Int> {
        val x0 = max(0, (cx - half).toInt())
        val y0 = max(0, (cy - half).toInt())
        val x1 = min(gray.cols(), (cx + half).toInt() + 1)
        val y1 = min(gray.rows(), (cy + half).toInt() + 1)
        if (x1 <= x0 || y1 <= y0) return 0.0 to 0
        val roi = gray.submat(Rect(x0, y0, x1 - x0, y1 - y0))
        val sum = Core.sumElems(roi).`val`[0]
        roi.release()
        return sum to (x1 - x0) * (y1 - y0)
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
    private fun bestQuad(cands: List<SquareBlob>, gray: Mat, imgArea: Double): Array<Point>? {
        if (cands.size < 4) return null
        val scored = ArrayList<Pair<Array<Point>, Double>>()
        val n = cands.size
        for (a in 0 until n - 3) for (b in a + 1 until n - 2)
            for (c in b + 1 until n - 1) for (d in c + 1 until n) {
                scoreQuad(listOf(cands[a], cands[b], cands[c], cands[d]), imgArea)?.let { scored.add(it) }
            }
        // A plausible shape is not proof: a wrong quad warps desk into the sheet frame and grades
        // garbage. Accept only one whose warped corners really show dark squares on paper.
        return scored.sortedByDescending { it.second }.take(VERIFY_TOP_N)
            .firstOrNull { markersVerified(it.first, gray) }?.first
    }

    /** Warp [gray] by the candidate corners and check each canonical marker spot is dark on paper. */
    private fun markersVerified(pts: Array<Point>, gray: Mat): Boolean {
        val w = SheetLayout.WIDTH.toDouble()
        val h = SheetLayout.HEIGHT.toDouble()
        val i = SheetLayout.MARKER_INSET.toDouble()
        val dst = arrayOf(Point(i, i), Point(w - i, i), Point(w - i, h - i), Point(i, h - i))
        val transform = Imgproc.getPerspectiveTransform(MatOfPoint2f(*pts), MatOfPoint2f(*dst))
        val warped = Mat()
        Imgproc.warpPerspective(gray, warped, transform, Size(w, h))
        val half = SheetLayout.MARKER_SIZE / 2.0
        val ok = dst.all { p ->
            val c = ringContrast(warped, p.x, p.y, half - 6, half, half + 14)
            c != null && c < MARKER_CONTRAST_MAX
        } && marginsAreBlankPaper(warped)
        transform.release()
        warped.release()
        return ok
    }

    /**
     * The sheet's outer margins (outside the markers) are blank paper on a real sheet. A quad drawn
     * through a busy background (a rug, a desk) or a stray blob warps texture into them instead.
     * Slow lighting gradients are divided out first so a shadow across the page doesn't count.
     */
    private fun marginsAreBlankPaper(warped: Mat): Boolean {
        val f = Mat()
        warped.convertTo(f, CvType.CV_32F)
        val bg = Mat()
        Imgproc.GaussianBlur(f, bg, Size(0.0, 0.0), 25.0)
        Core.max(bg, Scalar(1.0), bg)
        Core.divide(f, bg, f)
        val strips = listOf(
            Rect(22, 130, 28, 1154), Rect(950, 130, 28, 1154), // left, right
            Rect(130, 22, 740, 28), Rect(130, 1364, 740, 28)   // top, bottom
        )
        val clean = strips.all { r ->
            val sub = f.submat(r)
            val mean = MatOfDouble()
            val sd = MatOfDouble()
            Core.meanStdDev(sub, mean, sd)
            val m = mean.toArray()[0]
            val cv = if (m > 0.0) sd.toArray()[0] / m else Double.MAX_VALUE
            listOf(sub, mean, sd).forEach { it.release() }
            cv <= MARGIN_CV_MAX
        }
        f.release()
        bg.release()
        return clean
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
