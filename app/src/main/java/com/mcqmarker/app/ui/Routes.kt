package com.mcqmarker.app.ui

/**
 * Every destination in the app, in one place.
 *
 * The flow is intentionally screen-by-screen: Home → a four-step test wizard → the test hub, and
 * from the hub separate screens for scanning, the roster and exports. Nothing stacks two jobs on
 * one page, so each route below is one job.
 */
object Routes {

    const val ONBOARDING = "onboarding"
    const val HOME = "home"

    // ---- Test wizard (steps 2-4 read the draft held by AppViewModel, so they take no args) ----
    const val WIZARD_BASICS = "wizard/basics?testId={testId}"
    const val WIZARD_SHEET = "wizard/sheet"
    const val WIZARD_KEY = "wizard/key"
    const val WIZARD_REVIEW = "wizard/review"

    /** Step 1. `testId` 0 starts a new test; anything else edits that test. */
    fun wizardBasics(testId: Long = 0L) = "wizard/basics?testId=$testId"

    // ---- Per-test screens ----
    const val DETAIL = "detail/{testId}"
    const val SCAN = "scan/{testId}"
    const val RESULTS = "results/{testId}"
    const val EXPORTS = "exports/{testId}"
    const val CAPTURE = "capture/{testId}/{mode}"
    const val RESULT = "result"

    fun detail(testId: Long) = "detail/$testId"
    fun scan(testId: Long) = "scan/$testId"
    fun results(testId: Long) = "results/$testId"
    fun exports(testId: Long) = "exports/$testId"
    fun capture(testId: Long, mode: CaptureMode) = "capture/$testId/${mode.name}"
}
