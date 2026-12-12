package com.mcqmarker.app.model

import android.graphics.Bitmap

/**
 * Raw output of reading one photographed sheet, before it is compared to an answer key.
 *
 * @param answers per-question marked option (0-based index, or [Mark.BLANK]/[Mark.MULTIPLE])
 * @param studentId digits read from the ID block ("" if the sheet has no ID block)
 * @param optionFill fraction of dark pixels [0..1] under each option bubble (per question)
 * @param warped the rectified, top-down grayscale-derived colour bitmap of the sheet
 * @param questionRows the answer bubbles where they were actually found on [warped]
 */
data class OmrScan(
    val success: Boolean,
    val message: String,
    val answers: List<Int> = emptyList(),
    val studentId: String = "",
    val optionFill: List<FloatArray> = emptyList(),
    val warped: Bitmap? = null,
    val questionRows: List<QuestionRow> = emptyList()
) {
    companion object {
        fun failure(message: String) = OmrScan(false, message)
    }
}
