package com.musicplayer.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * Glassmorphism system — frosted translucent panels over a colorful backdrop.
 *
 * Compose has no native backdrop blur (`backdrop-filter`), so the frosted
 * look is EMULATED with the ingredients that make glass read as glass:
 *
 *  1. a translucent surface fill (the backdrop glows through it),
 *  2. a bright 1dp rim on the panel edge (light catching the glass),
 *  3. a soft specular sheen gradient on the upper half,
 *  4. a gentle drop shadow that lifts the pane off the backdrop,
 *  5. and a rich static backdrop ([GlassBackdrop]) behind everything so the
 *     transparency is always VISIBLE, not just theoretical.
 *
 * Strengths:
 *  [GlassStrength.OFF]    — the previous flat opaque look (fill + hairline).
 *  [GlassStrength.SUBTLE] — frosted: fill ~60% alpha, quiet rim + sheen.
 *  [GlassStrength.VIVID]  — liquid glass: fill ~40% alpha, brighter rim,
 *                           accent-tinted wash, deeper shadow.
 *
 * All colors derive from the active theme, so every one of the 10 themes
 * gets a matching glass skin automatically.
 */
enum class GlassStrength(val label: String) {
    OFF("Off"),
    SUBTLE("Subtle"),
    VIVID("Vivid"),
}

/** Parses a persisted strength key; unknown values fall back to SUBTLE. */
fun glassStrengthByKey(key: String?): GlassStrength =
    GlassStrength.entries.firstOrNull { it.name == key } ?: GlassStrength.SUBTLE

/**
 * Holder for the glass preference — same pattern as [AmbientManager]
 * (object + Compose snapshot state, restored by PlayerViewModel on init,
 * persisted on change). Any composable reading [current] subscribes to
 * live changes from the Appearance settings page.
 */
object GlassManager {
    private val strengthState = mutableStateOf(GlassStrength.SUBTLE)

    /** Currently active glass strength; OFF = flat opaque panels. */
    val current: GlassStrength
        get() = strengthState.value

    fun set(strength: GlassStrength) {
        strengthState.value = strength
    }
}

/** True when any backdrop layer should show through the root surfaces. */
fun backdropActive(): Boolean =
    GlassManager.current != GlassStrength.OFF || AmbientManager.current != AmbientStyle.OFF

/** Panel fill alpha per strength (1f = fully opaque). */
private fun GlassStrength.fillAlpha(): Float = when (this) {
    GlassStrength.OFF -> 1f
    GlassStrength.SUBTLE -> 0.62f
    GlassStrength.VIVID -> 0.42f
}

/**
 * Translucent variant of [base] for `Surface(color = …)` call sites: the
 * panel keeps its theme tint but lets the backdrop glow through. Returns
 * [base] unchanged while glass is OFF.
 */
@Composable
fun glassContainerColor(base: Color): Color {
    val strength = GlassManager.current
    if (strength == GlassStrength.OFF) return base
    return base.copy(alpha = strength.fillAlpha())
}

/**
 * Panel edge color: a bright glass rim while glass is on (white works over
 * both dark and light themes — the alpha differs), the theme's hairline
 * `outlineVariant` while off.
 */
@Composable
fun glassRim(): Color {
    val dark = ThemeManager.currentTheme.dark
    return when (GlassManager.current) {
        GlassStrength.OFF -> androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant
        GlassStrength.SUBTLE ->
            if (dark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.70f)
        GlassStrength.VIVID ->
            if (dark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.85f)
    }
}

/**
 * Specular sheen intensity (top-edge highlight) per theme brightness.
 * Light themes carry a stronger white sheen to read as glass on white.
 */
private fun sheenAlpha(dark: Boolean, strength: GlassStrength): Float = when (strength) {
    GlassStrength.OFF -> 0f
    GlassStrength.SUBTLE -> if (dark) 0.09f else 0.35f
    GlassStrength.VIVID -> if (dark) 0.16f else 0.50f
}

/**
 * The full glass treatment as a Modifier — for call sites that paint panels
 * with `background(...) + border(...)` chains instead of Material `Surface`.
 *
 * Layers (outside → inside):
 *  shadow (only when glass on) → translucent fill → sheen gradient on the
 *  upper half → bright rim → the caller's content.
 *
 * While OFF it degrades to the flat look: opaque fill + hairline border.
 *
 * [opaque] keeps the glass styling (sheen, bright rim, soft shadow) but
 * forces the fill to full alpha. Used by the floating dock and the mini
 * player: frosted translucency let scrolled titles bleed through behind
 * their icons/text, which the user rejected as distracting — those two
 * surfaces must stay solid in every glass mode.
 */
@Composable
fun Modifier.glassPanel(
    shape: Shape,
    fill: Color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
    elevation: Dp = 8.dp,
    opaque: Boolean = false,
): Modifier {
    val strength = GlassManager.current
    val dark = ThemeManager.currentTheme.dark
    val accent = ThemeManager.currentTheme.accent

    // OFF — flat look: opaque fill + hairline, no shadow (as before).
    if (strength == GlassStrength.OFF) {
        return this
            .background(fill, shape)
            .border(1.dp, glassRim(), shape)
    }

    // Opaque surfaces keep the glass chrome but never turn translucent.
    val fillAlpha = if (opaque) 1f else strength.fillAlpha()
    val rim = glassRim()
    val sheen = sheenAlpha(dark, strength)
    // VIVID adds a faint accent wash so panes pick up the theme's color.
    val wash = if (strength == GlassStrength.VIVID) accent.copy(alpha = if (dark) 0.07f else 0.05f) else Color.Transparent
    // Top of the fill is a touch lighter than the bottom — thick-glass depth.
    val fillTop = if (dark) {
        Color(
            red = (fill.red * 255 + 14).toInt().coerceAtMost(255) / 255f,
            green = (fill.green * 255 + 16).toInt().coerceAtMost(255) / 255f,
            blue = (fill.blue * 255 + 22).toInt().coerceAtMost(255) / 255f,
            alpha = fill.alpha,
        )
    } else {
        fill
    }

    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (dark) 0.45f else 0.18f),
            spotColor = accent.copy(alpha = if (dark) 0.22f else 0.12f),
        )
        .clip(shape)
        .drawBehind {
            // 1. Vertical fill — slightly brighter at the top; full alpha on
            //    opaque surfaces (dock / mini player), frosted otherwise.
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(fillTop.copy(alpha = fillAlpha), fill.copy(alpha = fillAlpha)),
                ),
            )
            // 2. Accent wash (VIVID) — pane picks up the theme color.
            if (wash != Color.Transparent) {
                drawRect(brush = Brush.radialGradient(listOf(wash, Color.Transparent)))
            }
            // 3. Specular sheen — light grazing the top of the pane.
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = sheen),
                        Color.White.copy(alpha = sheen * 0.35f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = size.height * 0.55f,
                ),
            )
        }
        .border(1.dp, rim, shape)
}

/**
 * Static backdrop for glass mode — painted at the root when the ambient
 * animation is OFF. Four large soft color blobs (theme accent + two hue
 * nudges + a deep shade) over the theme background. Fully deterministic
 * and time-independent: drawn once per size/theme change, ZERO per-frame
 * cost, so the transparency effect is always visible without the battery
 * price of the animated ambient styles.
 */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier) {
    val theme = ThemeManager.currentTheme
    val accent = theme.accent
    val base = theme.background
    val dark = theme.dark
    val blobAlpha = if (dark) 0.16f else 0.13f

    androidx.compose.foundation.Canvas(modifier = modifier.fillMaxSize()) {
        // Solid base — the root surfaces are transparent in glass mode, so
        // this layer is what actually paints the screen behind everything.
        drawRect(base)

        val w = size.width
        val h = size.height
        val m = min(w, h)

        val c1 = accent
        val c2 = Color(
            red = accent.red,
            green = (accent.green + 0.18f).coerceAtMost(1f),
            blue = accent.blue,
        )
        val c3 = Color(
            red = accent.red,
            green = accent.green,
            blue = (accent.blue + 0.25f).coerceAtMost(1f),
        )
        val c4 = Color(
            red = (accent.red * 0.35f + base.red * 0.65f),
            green = (accent.green * 0.35f + base.green * 0.65f),
            blue = (accent.blue * 0.35f + base.blue * 0.65f),
        )

        // Four drifting-looking but static blobs in a diagonal composition.
        val blobs = listOf(
            Triple(Offset(w * 0.16f, h * 0.18f), m * 0.85f, c1),
            Triple(Offset(w * 0.88f, h * 0.32f), m * 0.70f, c2),
            Triple(Offset(w * 0.30f, h * 0.86f), m * 0.75f, c3),
            Triple(Offset(w * 0.78f, h * 0.88f), m * 0.60f, c4),
        )
        blobs.forEach { (center, radius, color) ->
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = blobAlpha), Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }

        // Subtle vertical depth: slightly darker toward the bottom edge so
        // floating glass panels feel lit from above.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (dark) 0.02f else 0.05f),
                    Color.Transparent,
                    Color.Black.copy(alpha = if (dark) 0.16f else 0.04f),
                ),
            ),
        )
    }
}
