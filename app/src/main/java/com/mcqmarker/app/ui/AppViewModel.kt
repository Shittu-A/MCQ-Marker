package com.mcqmarker.app.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mcqmarker.app.MarkerApp
import com.mcqmarker.app.data.ResultEntity
import com.mcqmarker.app.data.TestEntity
import com.mcqmarker.app.data.TestWithStats
import com.mcqmarker.app.data.csvToInts
import com.mcqmarker.app.data.intsToCsv
import com.mcqmarker.app.export.Exporters
import com.mcqmarker.app.data.encodeHeaderFields
import com.mcqmarker.app.model.AnswerKey
import com.mcqmarker.app.model.GradedResult
import com.mcqmarker.app.model.Grader
import com.mcqmarker.app.model.IdCharset
import com.mcqmarker.app.model.Mark
import com.mcqmarker.app.model.OmrScan
import com.mcqmarker.app.model.SheetConfig
import com.mcqmarker.app.model.SheetLayout
import com.mcqmarker.app.omr.Annotator
import com.mcqmarker.app.omr.OmrProcessor
import com.mcqmarker.app.template.TemplateRenderer
import com.mcqmarker.app.util.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What a capture run should produce. Chosen per-scan on the capture screen, so the same test can
 * be graded normally on one sheet and used for a quick overlay on the next.
 */
enum class CaptureMode(val title: String, val blurb: String) {
    GRADE("Grade", "Score the sheet and show a full breakdown you can save."),
    OVERLAY("Overlay only", "Just mark the sheet image — no score screen, no database entry."),
    ID_CSV("ID → CSV", "Grade and file the result under the shaded student ID, ready for CSV export."),
    KEY("Read answer key", "Read a completed master sheet and use it as the answer key.");

    /** Whether a run in this mode should be written to the results database. */
    val persists: Boolean get() = this == GRADE || this == ID_CSV
}

data class EditorDraft(
    val testId: Long = 0L,
    val title: String = "New Test",
    val questionCount: Int = 20,
    val optionCount: Int = 4,
    val idSpec: List<IdCharset> = SheetConfig.numericId(4),
    val headerFields: List<String> = listOf("Name"),
    val answerKey: List<Int> = List(20) { Mark.BLANK }
) {
    fun config() = SheetConfig(
        questionCount = questionCount,
        optionCount = optionCount,
        idSpec = idSpec,
        headerFields = headerFields,
        title = title.ifBlank { "MCQ Answer Sheet" }
    )

    fun keyComplete() = answerKey.all { it >= 0 }

    /** Layout feasibility for the current draft, used to surface warnings in the editor. */
    fun layout() = SheetLayout(config())
}

/** Result of processing one photographed sheet, held transiently between Capture and Result screens. */
data class ScanState(
    val scan: OmrScan,
    val graded: GradedResult?,
    val annotated: Bitmap?,
    val config: SheetConfig,
    val testId: Long,
    val mode: CaptureMode = CaptureMode.GRADE,
    var saved: Boolean = false
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as MarkerApp).repository
    val openCvReady get() = (getApplication<Application>() as MarkerApp).openCvReady

    val tests: StateFlow<List<TestWithStats>> =
        repo.observeTests().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _editor = MutableStateFlow(EditorDraft())
    val editor: StateFlow<EditorDraft> = _editor.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)   // non-null = a blocking message
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _snack = MutableStateFlow<String?>(null)
    val snack: StateFlow<String?> = _snack.asStateFlow()
    fun consumeSnack() { _snack.value = null }

    private val _scanState = MutableStateFlow<ScanState?>(null)
    val scanState: StateFlow<ScanState?> = _scanState.asStateFlow()

    // Currently selected test (for detail screen).
    private val _currentTest = MutableStateFlow<TestEntity?>(null)
    val currentTest: StateFlow<TestEntity?> = _currentTest.asStateFlow()

    fun observeResults(testId: Long) = repo.observeResults(testId)

    // ---------------- Editor ----------------

    fun newTest() {
        _editor.value = EditorDraft()
    }

    fun loadTestForEdit(testId: Long) {
        viewModelScope.launch {
            val t = repo.getTest(testId) ?: return@launch
            val cfg = t.toConfig()
            _editor.value = EditorDraft(
                testId = t.id,
                title = t.title,
                questionCount = t.questionCount,
                optionCount = t.optionCount,
                idSpec = cfg.idSpec,
                headerFields = cfg.headerFields,
                answerKey = csvToInts(t.answerKeyCsv, t.questionCount)
            )
        }
    }

    fun updateEditor(transform: (EditorDraft) -> EditorDraft) {
        var d = transform(_editor.value)
        // Keep answerKey length in sync with question count.
        if (d.answerKey.size != d.questionCount) {
            d = d.copy(answerKey = List(d.questionCount) { d.answerKey.getOrElse(it) { Mark.BLANK } })
        }
        // Clamp existing answers to the option count.
        d = d.copy(answerKey = d.answerKey.map { if (it >= d.optionCount) Mark.BLANK else it })
        _editor.value = d
    }

    fun setKeyAnswer(question: Int, option: Int) {
        val list = _editor.value.answerKey.toMutableList()
        list[question] = if (list[question] == option) Mark.BLANK else option
        _editor.value = _editor.value.copy(answerKey = list)
    }

    /** Wipe every answer in the draft key — the "start again" on the key step. */
    fun clearAnswerKey() {
        _editor.value = _editor.value.copy(
            answerKey = List(_editor.value.questionCount) { Mark.BLANK }
        )
    }

    fun saveEditor(onSaved: (Long) -> Unit) {
        val d = _editor.value
        viewModelScope.launch {
            val id: Long
            if (d.testId == 0L) {
                id = repo.createTest(d.config(), AnswerKey(d.answerKey))
            } else {
                id = d.testId
                repo.updateTest(
                    TestEntity(
                        id = d.testId,
                        title = d.config().title,
                        questionCount = d.questionCount,
                        optionCount = d.optionCount,
                        idDigits = d.idSpec.size,
                        answerKeyCsv = intsToCsv(d.answerKey),
                        idSpec = IdCharset.encode(d.idSpec),
                        headerFieldsCsv = encodeHeaderFields(d.headerFields)
                    )
                )
            }
            _snack.value = "Test saved"
            onSaved(id)
        }
    }

    // ---------------- Template ----------------

    fun sharePdfTemplate(perPage: Int = 1, onFile: (File) -> Unit) {
        val cfg = _editor.value.config()
        viewModelScope.launch {
            val file = withContext(Dispatchers.Default) {
                TemplateRenderer.renderPdf(getApplication(), cfg, perPage)
            }
            onFile(file)
        }
    }

    fun sharePdfForTest(testId: Long, perPage: Int = 1, onFile: (File) -> Unit) {
        viewModelScope.launch {
            val t = repo.getTest(testId) ?: return@launch
            val file = withContext(Dispatchers.Default) {
                TemplateRenderer.renderPdf(getApplication(), t.toConfig(), perPage)
            }
            onFile(file)
        }
    }

    fun previewBitmap(config: SheetConfig, onBmp: (Bitmap) -> Unit) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) { TemplateRenderer.renderBitmap(config, 1000) }
            onBmp(bmp)
        }
    }

    // ---------------- Detail ----------------

    fun selectTest(testId: Long) {
        viewModelScope.launch { _currentTest.value = repo.getTest(testId) }
    }

    fun deleteTest(test: TestEntity, onDone: () -> Unit) {
        viewModelScope.launch { repo.deleteTest(test); onDone() }
    }

    fun deleteResult(result: ResultEntity) {
        viewModelScope.launch { repo.deleteResult(result) }
    }

    fun exportCsv(testId: Long, onFile: (File) -> Unit) {
        viewModelScope.launch {
            val t = repo.getTest(testId) ?: return@launch
            val results = repo.listResults(testId)
            if (results.isEmpty()) { _snack.value = "No results to export yet"; return@launch }
            val file = withContext(Dispatchers.Default) { Exporters.exportCsv(getApplication(), t, results) }
            onFile(file)
        }
    }

    fun exportPdf(testId: Long, onFile: (File) -> Unit) {
        viewModelScope.launch {
            val t = repo.getTest(testId) ?: return@launch
            val results = repo.listResults(testId)
            if (results.isEmpty()) { _snack.value = "No results to export yet"; return@launch }
            val file = withContext(Dispatchers.Default) { Exporters.exportPdfReport(getApplication(), t, results) }
            onFile(file)
        }
    }

    // ---------------- OMR processing ----------------

    /** Process a captured/imported bitmap. On GRADE it produces a ScanState; on KEY it fills the editor key. */
    fun processImage(bitmap: Bitmap, testId: Long, mode: CaptureMode, onGraded: () -> Unit, onKey: () -> Unit) {
        if (!openCvReady) { _snack.value = "OpenCV failed to load on this device"; return }
        _busy.value = "Reading sheet…"
        viewModelScope.launch {
            val test = repo.getTest(testId)
            val config = test?.toConfig() ?: _editor.value.config()
            val outcome = withContext(Dispatchers.Default) { OmrProcessor.process(bitmap, config) }
            _busy.value = null
            if (!outcome.success) { _snack.value = outcome.message; return@launch }

            if (mode == CaptureMode.KEY) {
                _editor.value = _editor.value.copy(
                    answerKey = List(config.questionCount) { outcome.answers.getOrElse(it) { Mark.BLANK } }
                        .map { if (it < 0) Mark.BLANK else it }
                )
                _snack.value = "Answer key read from sheet — review before saving"
                onKey()
                return@launch
            }

            // Every non-KEY mode still grades — the overlay's colours come from the comparison —
            // the modes differ only in what they do with the result afterwards.
            val key = test?.toAnswerKey() ?: AnswerKey(_editor.value.answerKey)
            val graded = Grader.grade(outcome.studentId, outcome.answers, key)
            val annotated = withContext(Dispatchers.Default) {
                outcome.warped?.let { Annotator.annotate(it, outcome.questionRows, outcome.answers, key) }
            }
            val state = ScanState(outcome, graded, annotated, config, testId, mode)
            _scanState.value = state

            if (mode == CaptureMode.ID_CSV) {
                // This mode files results under the shaded ID, so an unreadable ID is a real
                // failure rather than a cosmetic one — say so instead of storing a "?" row.
                val id = outcome.studentId
                if (id.isBlank() || id.contains('?')) {
                    _snack.value =
                        "Couldn't read the shaded student ID (${if (id.isBlank()) "none found" else id}). " +
                            "Result not filed — re-shade the ID or use Grade mode."
                } else if (testId != 0L) {
                    saveResultInternal(state)
                    _snack.value = "Filed $id — ${graded.scoreLabel}"
                }
            }
            onGraded()
        }
    }

    fun saveCurrentResult(onSaved: () -> Unit) {
        val state = _scanState.value ?: return
        val graded = state.graded ?: return
        if (state.saved) { onSaved(); return }
        viewModelScope.launch {
            saveResultInternal(state)
            _snack.value = "Result saved for ${graded.studentId.ifBlank { "student" }}"
            onSaved()
        }
    }

    /** Persist a scan's result plus its review image. Shared by manual save and ID_CSV auto-file. */
    private suspend fun saveResultInternal(state: ScanState) {
        val graded = state.graded ?: return
        if (state.saved) return
        val imagePath = state.annotated?.let {
            withContext(Dispatchers.Default) {
                Files.saveReviewImage(getApplication(), it, "r_${System.currentTimeMillis()}")
            }
        }
        repo.saveResult(state.testId, graded, state.scan.answers, imagePath)
        state.saved = true
    }

    fun clearScan() { _scanState.value = null }

    // ---------------- Saving to the phone's storage ----------------

    /** Save the annotated overlay of the current scan into the device gallery. */
    fun saveOverlayToGallery() {
        val state = _scanState.value ?: return
        val bmp = state.annotated ?: run { _snack.value = "No overlay image to save"; return }
        viewModelScope.launch {
            val stamp = System.currentTimeMillis()
            val who = state.graded?.studentId?.takeIf { it.isNotBlank() && !it.contains('?') } ?: "sheet"
            val result = withContext(Dispatchers.Default) {
                Files.saveImageToPictures(getApplication(), bmp, "mcq_${who}_$stamp.jpg")
            }
            _snack.value = result.fold(
                onSuccess = { "Saved to ${it.location}" },
                onFailure = { "Couldn't save image: ${it.message ?: "unknown error"}" }
            )
        }
    }

    /** Save an already-produced export file (CSV/PDF) into the device Downloads folder. */
    fun saveFileToDownloads(file: File, mime: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                Files.saveToDownloads(getApplication(), file, mime, file.name)
            }
            _snack.value = result.fold(
                onSuccess = { "Saved ${it.displayName} to ${it.location}" },
                onFailure = { "Couldn't save file: ${it.message ?: "unknown error"}" }
            )
        }
    }

    /** Build the CSV for a test and drop it straight into Downloads. */
    fun exportCsvToDownloads(testId: Long) =
        exportCsv(testId) { saveFileToDownloads(it, "text/csv") }

    /** Build the PDF report for a test and drop it straight into Downloads. */
    fun exportPdfToDownloads(testId: Long) =
        exportPdf(testId) { saveFileToDownloads(it, "application/pdf") }

    /** Save the printable blank sheet for a test into Downloads. */
    fun saveTemplateToDownloads(testId: Long, perPage: Int = 1) =
        sharePdfForTest(testId, perPage) { saveFileToDownloads(it, "application/pdf") }

    // ---------------- Editor mutations for the advanced options ----------------

    fun setIdColumnCount(count: Int) {
        val n = count.coerceIn(0, SheetConfig.MAX_ID_COLUMNS)
        val current = _editor.value.idSpec
        val next = List(n) { current.getOrElse(it) { IdCharset.DIGITS } }
        _editor.value = _editor.value.copy(idSpec = next)
    }

    fun setIdColumnCharset(index: Int, charset: IdCharset) {
        val current = _editor.value.idSpec.toMutableList()
        if (index !in current.indices) return
        current[index] = charset
        _editor.value = _editor.value.copy(idSpec = current)
    }

    fun addHeaderField(label: String) {
        val clean = label.replace("|", " ").trim()
        if (clean.isEmpty()) return
        val current = _editor.value.headerFields
        if (current.size >= SheetConfig.MAX_HEADER_FIELDS) {
            _snack.value = "At most ${SheetConfig.MAX_HEADER_FIELDS} header fields fit on the sheet"
            return
        }
        if (current.any { it.equals(clean, ignoreCase = true) }) {
            _snack.value = "\"$clean\" is already on the sheet"
            return
        }
        _editor.value = _editor.value.copy(headerFields = current + clean)
    }

    fun removeHeaderField(index: Int) {
        val current = _editor.value.headerFields.toMutableList()
        if (index !in current.indices) return
        current.removeAt(index)
        _editor.value = _editor.value.copy(headerFields = current)
    }
}
