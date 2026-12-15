package com.musicplayer.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Ambient background styles — optional animated art behind all app content
 * (inspired by motion-graphics clips like flowing particle waves). Fully
 * dependency-free: a single [Canvas] driven by a [withFrameNanos] loop.
 *
 * Architecture notes (the parts that keep it cheap):
 *  - the frame loop writes a [mutableLongStateOf] clock; the Canvas lambda
 *    READS it → invalidation happens in the DRAW phase only, so there is no
 *    recomposition or re-layout per frame;
 *  - particle state lives in preallocated FloatArrays (no per-frame object
 *    allocation);
 *  - the loop is gated on lifecycle RESUMED (stops in background) and on a
 *    ~33ms frame budget (≈30fps) — decorative art does not need 60fps.
 *
 * Styles:
 *  [AmbientStyle.WAVE]      — flowing particle wave (reference look): glowing
 *                              dots riding stacked sines, drifting sideways.
 *  [AmbientStyle.PLEXUS]    — drifting particles + proximity link lines.
 *  [AmbientStyle.AURORA]    — soft layered gradient blobs breathing/drifting.
 *  [AmbientStyle.STARFIELD] — parallax twinkling star layers.
 *  [AmbientStyle.BOKEH]     — large soft translucent orbs.
 */
enum class AmbientStyle(val label: String) {
    OFF("Off"),
    WAVE("Particle wave"),
    PLEXUS("Plexus"),
    AURORA("Aurora"),
    STARFIELD("Starfield"),
    BOKEH("Bokeh orbs"),
}

/** Parses a persisted style key; unknown values fall back to OFF. */
fun ambientStyleByKey(key: String?): AmbientStyle =
    AmbientStyle.entries.firstOrNull { it.name == key } ?: AmbientStyle.OFF

/**
 * Holder for the ambient preference so any composable can read it without a
 * ViewModel — same pattern as [ThemeManager] (object + Compose snapshot
 * state, restored by PlayerViewModel on init, persisted on change).
 */
object AmbientManager {
    private val styleState = mutableStateOf(AmbientStyle.OFF)

    /** Currently active ambient style; OFF disables the layer entirely. */
    val current: AmbientStyle
        get() = styleState.value

    fun set(style: AmbientStyle) {
        styleState.value = style
    }
}

/**
 * The ambient layer. Place it BEHIND (z-below) all screens — callers make
 * the opaque full-screen surfaces translucent while it is active. Nothing
 * draws when the style is OFF.
 */
@Composable
fun AmbientBackground(
    modifier: Modifier = Modifier,
    style: AmbientStyle = AmbientManager.current,
) {
    if (style == AmbientStyle.OFF) return

    val accent = ThemeManager.currentTheme.accent
    val dark = ThemeManager.currentTheme.dark

    // Lifecycle gate: only animate while the app is visible (RESUMED).
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(true) }
    LaunchedEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
    }

    // Frame clock: the loop writes, the draw lambda reads → draw-phase-only
    // invalidation (no recomposition per frame).
    val frameNanos = remember { mutableLongStateOf(0L) }
    LaunchedEffect(style, resumed) {
        var last = 0L
        while (resumed) {
            withFrameNanos { now ->
                // ~30fps budget for decorative art.
                if (last == 0L || now - last >= 33_000_000L) {
                    frameNanos.longValue = now
                    last = now
                }
            }
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (!resumed) return@Canvas
        val now = frameNanos.longValue
        if (now == 0L) return@Canvas
        val t = now / 1_000_000_000f
        val painter = painterFor(style)
        painter.draw(scope = this, accent = accent, dark = dark, t = t)
    }
}

private fun painterFor(style: AmbientStyle): AmbientPainter = when (style) {
    AmbientStyle.WAVE -> WaveField
    AmbientStyle.PLEXUS -> PlexusField
    AmbientStyle.AURORA -> AuroraField
    AmbientStyle.STARFIELD -> StarfieldField
    AmbientStyle.BOKEH -> BokehField
    AmbientStyle.OFF -> NoPainter
}

/** Each style is a stateless painter over its cached particle state. */
internal interface AmbientPainter {
    fun draw(scope: DrawScope, accent: Color, dark: Boolean, t: Float)
}

internal object NoPainter : AmbientPainter {
    override fun draw(scope: DrawScope, accent: Color, dark: Boolean, t: Float) = Unit
}

/** Preallocated particle state; seeded deterministically, never reallocated. */
internal class ParticleField(val count: Int, private val seed: Long) {
    var x = FloatArray(count)
    var y = FloatArray(count)
    var phase = FloatArray(count)
    var speed = FloatArray(count)
    var size = FloatArray(count)
    var vx = FloatArray(count)
    var vy = FloatArray(count)
    private var initialized = false

    fun init(w: Float, h: Float) {
        if (initialized) return
        initialized = true
        val rnd = Random(seed)
        for (i in 0 until count) {
            x[i] = rnd.nextFloat() * w
            y[i] = rnd.nextFloat() * h
            phase[i] = rnd.nextFloat() * 6.2832f
            speed[i] = 0.4f + rnd.nextFloat() * 0.8f
            size[i] = 1.5f + rnd.nextFloat() * 2.5f
            vx[i] = (rnd.nextFloat() - 0.5f) * 44f
            vy[i] = (rnd.nextFloat() - 0.5f) * 44f
        }
    }
}

// -------------------------------------------------------------- 1. WAVE

internal object WaveField : AmbientPainter {
    private const val PARTICLES = 130
    private var field: ParticleField? = null

    override fun draw(scope: DrawScope, accent: Color, dark: Boolean, t: Float) {
        val w = scope.size.width
        val h = scope.size.height
        val f = field ?: ParticleField(PARTICLES, 7).also { field = it }
        f.init(w, h)

        val halo = accent.copy(alpha = if (dark) 0.30f else 0.20f)
        val core = accent.copy(alpha = if (dark) 0.85f else 0.65f)

        for (i in 0 until PARTICLES) {
            val xf = (f.x[i] + t * 22f * f.speed[i]) % w
            // Three stacked sines give the flowing-ribbon feel.
            val yf = h * 0.5f +
                h * 0.17f * sin(xf / w * 9.42f + t * 0.9f + f.phase[i]) +
                h * 0.07f * sin(xf / w * 19.5f - t * 1.3f)
            val cx = if (xf < 0f) xf + w else xf
            // Soft halo + bright core per particle.
            scope.drawCircle(halo, radius = f.size[i] * 3.0f, center = Offset(cx, yf))
            scope.drawCircle(core, radius = f.size[i] * 0.8f, center = Offset(cx, yf))
        }
    }
}

// ------------------------------------------------------------ 2. PLEXUS

internal object PlexusField : AmbientPainter {
    private const val PARTICLES = 60
    private var field: ParticleField? = null

    override fun draw(scope: DrawScope, accent: Color, dark: Boolean, t: Float) {
        val w = scope.size.width
        val h = scope.size.height
        val f = field ?: ParticleField(PARTICLES, 31).also { field = it }
        f.init(w, h)

        // Integrate positions analytically from time (no dt state needed):
        // deterministic, resume-safe, and allocation-free.
        for (i in 0 until PARTICLES) {
            f.x[i] = (f.x[i] + f.vx[i] * 0.016f + w) % w
            f.y[i] = (f.y[i] + f.vy[i] * 0.016f + h) % h
        }

        val dot = accent.copy(alpha = if (dark) 0.9f else 0.7f)
        val linkMax = min(w, h) * 0.16f
        val linkSquared = linkMax * linkMax
        val linkAlpha = if (dark) 0.30f else 0.20f

        for (i in 0 until PARTICLES) {
            scope.drawCircle(dot, radius = f.size[i], center = Offset(f.x[i], f.y[i]))
        }
        for (i in 0 until PARTICLES) {
            for (j in i + 1 until PARTICLES) {
                val dx = f.x[i] - f.x[j]
                val dy = f.y[i] - f.y[j]
                val d2 = dx * dx + dy * dy
                if (d2 < linkSquared) {
                    scope.drawLine(
                        color = accent.copy(alpha = linkAlpha * (1f - d2 / linkSquared)),
                        start = Offset(f.x[i], f.y[i]),
                        end = Offset(f.x[j], f.y[j]),
                        strokeWidth = 1f,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------ 3. AURORA

internal object AuroraField : AmbientPainter {
    override fun draw(scope: DrawScope, accent: Color, dark: Boolean, t: Float) {
        val w = scope.size.width
        val h = scope.size.height
        val alphaBase = if (dark) 0.20f else 0.14f

        // Three breathing gradient blobs drifting on sine paths; hue is
        // nudged per blob from the theme accent.
        repeat(3) { idx ->
            val c = when (idx) {
                0 -> accent
                1 -> Color(red = accent.red, green = (accent.green + 0.15f).coerceAtMost(1f), blue = accent.blue)
                else -> Color(red = accent.red, green = accent.green, blue = (accent.blue + 0.2f).coerceAtMost(1f))
            }
            val cx = w * (0.30f + 0.35f * sin(t * (0.11f + idx * 0.05f) + idx * 2.1f) + 0.5f * idx / 3f)
            val cy = h * (0.35f + 0.30f * cos(t * (0.09f + idx * 0.04f) + idx * 1.3f))
            val r = min(w, h) * (0.45f + 0.12f * sin(t * 0.2f + idx))
            scope.drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.copy(alpha = alphaBase), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                radius = r,
                center = Offset(cx, cy),
            )
        }
    }
}

// ---------------------------------------------------------- 4. STARFIELD

internal object StarfieldField : AmbientPainter {
    private const val STARS = 120
    private var xs: FloatArray? = null
    private var ys: FloatArray? = null
    private var depths: FloatArray? = null

    override fun draw(scope: DrawScope, accent: Color, dark: Boolean, t: Float) {
        val w = scope.size.width
        val h = scope.size.height
        if (xs == null) {
            val rnd = Random(97)
            xs = FloatArray(STARS) { rnd.nextFloat() * w }
            ys = FloatArray(STARS) { rnd.nextFloat() * h }
            depths = FloatArray(STARS) { rnd.nextFloat() }
        }
        val sx = xs!!
        val sy = ys!!
        val sd = depths!!

        for (i in 0 until STARS) {
            val depth = sd[i]
            val speed = 6f + 40f * depth
            var x = sx[i] - t * speed
            x = ((x % w) + w) % w
            val twinkle = 0.55f + 0.45f * sin(t * (1.5f + depth * 2.5f) + i * 1.7f)
            val alpha = (0.25f + 0.65f * depth) * twinkle * (if (dark) 1f else 0.8f)
            val r = 0.8f + 2.2f * depth
            scope.drawCircle(accent.copy(alpha = alpha), radius = r, center = Offset(x, sy[i]))
        }
    }
}

// ------------------------------------------------------------- 5. BOKEH

internal object BokehField : AmbientPainter {
    private const val ORBS = 14
    private var phase: FloatArray? = null

    override fun draw(scope: DrawScope, accent: Color, dark: Boolean, t: Float) {
        val w = scope.size.width
        val h = scope.size.height
        if (phase == null) {
            val rnd = Random(53)
            phase = FloatArray(ORBS) { rnd.nextFloat() * 6.2832f }
        }
        val alphaBase = if (dark) 0.09f else 0.07f

        for (i in 0 until ORBS) {
            val ph = phase!![i]
            val cx = w * (0.5f + 0.42f * sin(t * (0.07f + i * 0.013f) + ph))
            val cy = h * (0.5f + 0.40f * cos(t * (0.05f + i * 0.011f) + ph * 1.3f))
            val r = min(w, h) * (0.10f + 0.14f * abs(sin(ph * 3f)))
            val breathe = 0.7f + 0.3f * sin(t * 0.6f + ph * 2f)
            val c = if (i % 3 == 0) accent else Color(accent.red, (accent.green + 0.1f).coerceAtMost(1f), accent.blue)
            scope.drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(c.copy(alpha = alphaBase * breathe), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                radius = r,
                center = Offset(cx, cy),
            )
        }
    }
}
