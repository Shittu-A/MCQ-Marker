# MCQ Marker — on-device OMR bubble-sheet grader

A native Android app (Kotlin + Jetpack Compose) that grades shaded multiple-choice answer
sheets **entirely on the device** — no network, no cloud, no ML model download. It generates its
own printable answer sheets, reads them with an OpenCV pipeline, grades against an answer key,
stores everything in a local database, and exports CSV/PDF reports.

## What it does

- **Design a test** — configurable questions (1–100), options per question (2–5, A–E), and an
  optional student-ID digit block.
- **Print the sheet** — the app renders a matching answer sheet (with corner alignment markers)
  to an A4 PDF you can print or share. **Customize** it to 1, 2, or 4 copies per page of paper
  (with dashed cut guides) for short quizzes.
- **Set the answer key** — type it in, or **scan a completed master "key" sheet** and let the app
  read it.
- **Grade** — capture sheets with the **live camera** or **import photos from the gallery**.
- **Review** — see the score, a per-question breakdown, and an **annotated overlay**
  (green = correct, red = wrong) rendered on the rectified sheet.
- **Store & export** — results persist in a local Room database (per test, with history and class
  average); export **CSV** (per-question) and a **PDF report** (roster + item analysis).

Everything computes locally, so it works fully offline.

## Screen flow

The UI is one job per screen — nothing stacks the whole app onto a single scrolling page.

```
Home  ──► New test wizard ─────────────────────────────────────────► Test hub
 │        1 Basics   title, questions, options                        │
 │        2 Sheet    student-ID columns, header fields                 │
 │        3 Key      tap the key, or scan a master sheet               │
 │        4 Review   see the printable sheet, save (and print)         │
 │                                                                     │
 └──► Test hub ─┬─► Scan a sheet ─► Camera ─► Result                   │
                ├─► Results  (roster, marked images)                   │
                ├─► Print & export  (blank sheet, CSV, PDF report)     │
                └─► Edit test  (re-enters the wizard on the same test) │
```

Every wizard step edits the same draft held by `AppViewModel`, so moving back and forth never
loses what you typed; nothing is written to the database until **Save** on the review step.
`ui/Routes.kt` lists every destination, and `ui/components/UiKit.kt` holds the shared pieces
(stepped header, bottom action bar, navigation tiles, score dial).

## How the grading works (OMR pipeline)

The key idea: a single geometry class, `model/SheetLayout`, computes the exact position of every
marker and bubble in a fixed *canonical* page frame. Both the printable template and the reader
use it, so a printed sheet is guaranteed to line up with what the grader samples.

`omr/OmrProcessor` then:
1. evens the lighting with **CLAHE** (local-contrast equalisation) so shadows/glare don't defeat
   thresholding,
2. finds the four solid black corner markers — global Otsu first, then an **adaptive local
   threshold** fallback for badly/unevenly lit photos; a span check rejects false quads so a bad
   capture reports "couldn't find markers" rather than mis-grading,
3. perspective-warps the photo so those four markers land exactly on the canonical frame,
4. CLAHE + **flat-field correction** flatten the paper to uniform white, then measures the
   dark-fill fraction under every bubble (guide letters are printed light so a fixed dark cut
   ignores them),
5. resolves a marked option per question (winner must beat the runner-up by a margin, else it's
   flagged blank or multiple), plus the student-ID digits.

`omr/Annotator` draws the review overlay; `model/Grader` compares answers to the key.

### Tuning knobs
See the constants at the top of `omr/OmrProcessor`:
- `MARK_GRAY_CUT` — pixels darker than this count as a pen/pencil mark.
- `ABS_FILL` / `MARGIN` — how full a bubble must be, and how much it must beat the runner-up.
- `SAMPLE_RADIUS_FRAC` — inner sampling radius (keeps the printed circle outline out of the sample).
- `CLAHE_CLIP` — local-contrast boost applied before thresholding (higher = more aggressive).

## Project structure

```
model/       SheetConfig, SheetLayout (shared geometry), grading + scan types
template/    TemplateRenderer  → printable Bitmap/PDF
omr/         OmrProcessor (OpenCV), Annotator
data/        Room entities, DAOs, database, Repository
camera/      CameraX capture composable
export/      CSV + PDF reporting
util/        image decoding, file sharing/FileProvider
ui/          AppViewModel, Routes, components/ (shared UI kit) and one file per screen:
             screens/ (Home, TestDetail hub, ScanMode, Results, Exports, Capture, Result)
             screens/wizard/ (Basics -> Sheet -> Key -> Review)
```

## Building & running

Requirements: **Android Studio (Ladybug or newer)** with an Android SDK, JDK 17. Min SDK 24
(Android 7.0), target/compile SDK 35.

1. Open the project folder in Android Studio and let it sync (it will download the correct Gradle
   and generate the Gradle wrapper JAR automatically — this repo intentionally ships without the
   binary `gradle/wrapper/gradle-wrapper.jar`).
2. Connect a device or start an emulator (a physical device is recommended for the camera).
3. Press **Run**.

If you prefer the command line, first generate the wrapper once with a local Gradle
(`gradle wrapper --gradle-version 8.9`), then use `./gradlew assembleDebug`.

### Testing on a PC (emulator / Windows Subsystem for Android)

`assembleDebug` (any Gradle invocation whose tasks are all `*Debug*`) produces a **single
universal APK** — `app/build/outputs/apk/debug/app-debug.apk` — that bundles every CPU
architecture, so one file installs anywhere without picking the right ABI. Its version name ends
in `-debug`. (Release builds still split per ABI to stay small.)

- **Android Studio emulator:** create an AVD (any recent x86_64 system image), start it, then
  drag `app-debug.apk` onto the emulator window — or `adb install -r app-debug.apk`.
- **Windows Subsystem for Android:** enable developer mode in the WSA settings, then
  `adb connect 127.0.0.1:58526` and `adb install -r app-debug.apk`.
- **The camera:** scanning needs a camera, which emulators only fake. Every capture screen also
  has a **"Gallery"** button — push a photo of a filled sheet to the device
  (`adb push sheet.jpg /sdcard/Download/`) and import it there to exercise the full grading
  pipeline without a real camera.
- To build just this APK from the command line: `./gradlew assembleDebug` (or, in the WSL
  setup, the recipe in the build memo). The per-ABI split only kicks in when a `*Release*` task
  is in the same invocation.

### Dependencies of note
- **OpenCV** via Maven Central: `org.opencv:opencv:4.11.0` (bundles native libs for all ABIs;
  initialized in `MarkerApp` with `OpenCVLoader.initLocal()`). If that exact version ever fails to
  resolve, try `4.10.0` or `4.9.0` in `app/build.gradle.kts`.
- **CameraX**, **Room** (KSP), **Navigation-Compose**, **Material 3**.

## Appearance
The app UI is **dark only** — it ignores the system light/dark setting so every screen looks the
same on any device (`ui/theme/Theme.kt`). The printed answer sheet stays white paper with solid
black markers, bubble outlines and text so it prints crisp and scans reliably; only the small
guide letters inside the bubbles are kept light (bold) so the reader never mistakes them for a
pen mark.

## Recommended capture tips (for accuracy)
- Print the sheet from the app so the markers/grid match exactly.
- Shade bubbles fully with a dark pen or pencil.
- Photograph the whole sheet flat, roughly upright, with all four corner markers visible. Even
  lighting is best, but CLAHE + flat-field correction + the adaptive marker fallback now tolerate
  moderate shadows, glare and dim light.

## Known limitations / next steps
- Assumes a roughly upright capture; a 180° rotation is not auto-corrected (the corner markers are
  symmetric). A future version can add an asymmetric marker to detect orientation.
- Single sheet per photo. Batch grading currently means importing/capturing sheets one after
  another. A true multi-sheet batch importer is a natural next addition. (Note: 2-up / 4-up
  printing tiles the sheet for economy, but each cut-out is still scanned one at a time.)
- Launcher icon is an adaptive icon (API 26+); pre-26 devices fall back to the default.
