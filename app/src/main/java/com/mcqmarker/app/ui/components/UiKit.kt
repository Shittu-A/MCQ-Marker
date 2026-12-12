package com.mcqmarker.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared building blocks for the app screens.
 *
 * The app is deliberately one-job-per-screen: a step of the test wizard, the roster, the export
 * chooser. These pieces are what keep those screens looking like one product — a stepped header,
 * a standard bottom action bar, and tiles that read as "this takes you somewhere".
 */

/**
 * Liquid-glass surface for chrome that floats over content: a translucent tint, a soft top-down
 * sheen and a bright hairline rim. Compose can't blur what's behind a view without a new
 * dependency, so the glass reads through translucency instead.
 *
 * [onDark] forces the dark glass regardless of theme, for chrome over the camera feed.
 */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(28.dp), onDark: Boolean = false): Modifier {
    val dark = onDark || MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tint = if (dark) Color(0xFF1C1C1E) else Color.White
    val fill = if (dark) listOf(0.58f, 0.42f) else listOf(0.82f, 0.66f)
    val rim = if (dark) listOf(0.30f, 0.06f) else listOf(0.95f, 0.40f)
    return this
        .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
        .clip(shape)
        .background(Brush.verticalGradient(fill.map { tint.copy(alpha = it) }))
        .border(0.8.dp, Brush.verticalGradient(rim.map { Color.White.copy(alpha = it) }), shape)
}

/** A button in a [StepScaffold] bottom action bar. */
data class StepAction(
    val label: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/**
 * Frame for a single step of a multi-screen flow: back arrow, "Step n of m" progress, scrolling
 * body, and a fixed bottom bar so the way forward is always on screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepScaffold(
    title: String,
    step: Int,
    totalSteps: Int,
    onBack: () -> Unit,
    primary: StepAction,
    secondary: StepAction? = null,
    subtitle: String? = null,
    content: LazyListScope.() -> Unit
) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Column {
                            Text(title, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Step $step of $totalSteps",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    }
                )
                StepBar(step, totalSteps)
            }
        },
        bottomBar = { ActionBar(primary = primary, secondary = secondary) }
    ) { padding ->
        // Only the top inset is applied as padding: the list scrolls on underneath the floating
        // glass action bar, and the bottom content padding keeps its last item reachable above it.
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = padding.calculateBottomPadding() + 24.dp)
        ) {
            if (subtitle != null) {
                item(key = "step-subtitle") {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

/** Segmented progress: one filled bar per completed step. Reads faster than a percentage. */
@Composable
fun StepBar(step: Int, totalSteps: Int) {
    val done = MaterialTheme.colorScheme.primary
    val todo = MaterialTheme.colorScheme.surfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        for (i in 1..totalSteps) {
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i <= step) done else todo)
            )
        }
    }
}

/** Floating glass bar used by every stepped screen so "what happens next" never scrolls away. */
@Composable
fun ActionBar(primary: StepAction, secondary: StepAction? = null) {
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(34.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (secondary != null) {
                OutlinedButton(
                    onClick = secondary.onClick,
                    enabled = secondary.enabled,
                    modifier = Modifier.weight(1f).height(52.dp),
                    border = null,
                    // Apple's tinted "secondary" button: accent text on a faint accent fill.
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    )
                ) { Text(secondary.label) }
            }
            Button(
                onClick = primary.onClick,
                enabled = primary.enabled,
                modifier = Modifier.weight(if (secondary == null) 1f else 1.2f).height(52.dp)
            ) { Text(primary.label, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** A row that takes you to another screen: icon, title, one line of "why", chevron. */
@Composable
fun NavTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: String? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true
) {
    Card(
        Modifier.fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .clickable(enabled = enabled) { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // iOS Settings-style badge: white glyph on a solid rounded square.
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tint),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(21.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (trailing != null) {
                Text(
                    trailing,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Small titled block used above a group of controls. */
@Composable
fun SectionTitle(text: String, sub: String? = null) {
    Column {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (sub != null) {
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Plus/minus row for a bounded integer. */
@Composable
fun Stepper(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    sub: String? = null
) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                if (sub != null) {
                    Text(
                        sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(
                    onClick = { if (value > range.first) onChange(value - 1) },
                    enabled = value > range.first,
                    modifier = Modifier.size(38.dp)
                ) { Icon(Icons.Default.Remove, "Decrease $label") }
                Text(
                    "$value",
                    modifier = Modifier.width(52.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                FilledIconButton(
                    onClick = { if (value < range.last) onChange(value + 1) },
                    enabled = value < range.last,
                    modifier = Modifier.size(38.dp)
                ) { Icon(Icons.Default.Add, "Increase $label") }
            }
        }
    }
}

/** Blocking layout problems (red) and softer accuracy warnings (amber), before anything prints. */
@Composable
fun NoticeCard(blocking: List<String>, warnings: List<String>) {
    if (blocking.isEmpty() && warnings.isEmpty()) return
    val isError = blocking.isNotEmpty()
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer
    else MaterialTheme.colorScheme.tertiaryContainer
    val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer
    else MaterialTheme.colorScheme.onTertiaryContainer
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = bg)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = fg)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isError) "This sheet won't print" else "Heads-up",
                    fontWeight = FontWeight.SemiBold,
                    color = fg
                )
            }
            (blocking + warnings).forEach {
                Text("- $it", style = MaterialTheme.typography.bodySmall, color = fg)
            }
        }
    }
}

/** Centered "nothing here yet" state. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * "Customize print" chooser for the blank answer sheet: how many copies to tile onto one page,
 * then whether to keep the PDF on the phone or hand it to another app.
 *
 * Each tiled copy keeps its own corner markers, so a cut-out scans exactly like a full-page sheet
 * — handy for short quizzes where a full A4 per student is wasteful.
 */
@Composable
fun SheetPrintDialog(
    onDismiss: () -> Unit,
    onConfirm: (perPage: Int, toPhone: Boolean) -> Unit
) {
    var perPage by remember { mutableIntStateOf(1) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Print answer sheet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Copies of the sheet per page of paper",
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 4).forEach { n ->
                        FilterChip(
                            selected = perPage == n,
                            onClick = { perPage = n },
                            label = { Text(if (n == 1) "1" else "$n") }
                        )
                    }
                }
                Text(
                    when (perPage) {
                        2 -> "Two sheets side by side on a landscape page, with a dashed cut line."
                        4 -> "Four sheets in a 2×2 grid on a portrait page, with dashed cut lines."
                        else -> "One full A4 sheet per page."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (perPage != 1) {
                    Text(
                        "Print at 100% / \"actual size\" — do not let the printer shrink the page, " +
                            "or the reader's grid won't line up.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onConfirm(perPage, true) }) { Text("Save to phone") }
                TextButton(onClick = { onConfirm(perPage, false) }) { Text("Share") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Score colour ramp shared by the dial, the roster and the per-question chips. */
fun scoreColor(percent: Float): Color = when {
    percent >= 80f -> Color(0xFF28A745)
    percent >= 50f -> Color(0xFFF08A00)
    else -> Color(0xFFE5352B)
}

/** Circular score gauge — the headline of the result screen. */
@Composable
fun ScoreDial(
    percent: Float,
    center: String,
    caption: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 156.dp
) {
    val ring = scoreColor(percent)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = ring,
                startAngle = -90f,
                sweepAngle = 360f * (percent.coerceIn(0f, 100f) / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(center, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * One number plus its label; used in rows of two or three. Colours follow the surrounding
 * content colour so the same block works on a plain card and on a tinted one.
 */
@Composable
fun StatBlock(value: String, label: String, modifier: Modifier = Modifier, color: Color? = null) {
    val base = color ?: LocalContentColor.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = base
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = base.copy(alpha = 0.72f)
        )
    }
}
