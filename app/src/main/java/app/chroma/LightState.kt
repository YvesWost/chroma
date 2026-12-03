package app.chroma

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import java.util.Locale
import kotlin.math.roundToInt

/** Which control a drag is currently driving. */
enum class Zone { NONE, HUE, OUTPUT, PAD }

/** A stored light setting: the colour in HSV plus the output level. */
data class Preset(val hue: Float, val saturation: Float, val value: Float, val level: Float)

const val PRESET_COUNT = 6

/**
 * The whole light: hue/saturation/value pick the colour, level picks how much of it reaches
 * the room. Value and level are deliberately separate — value is a property of the colour
 * (a dark red is still red), level drives the backlight and the overall dimming.
 */
class LightState(
    hue: Float,
    saturation: Float,
    value: Float,
    level: Float,
    presets: List<Preset?>,
) {
    var hue by mutableFloatStateOf(hue)
    var saturation by mutableFloatStateOf(saturation)
    var value by mutableFloatStateOf(value)
    var level by mutableFloatStateOf(level)

    val presets = mutableStateListOf<Preset?>().apply { addAll(presets) }

    var zone by mutableStateOf(Zone.NONE)
    var lastZone by mutableStateOf(Zone.NONE)
    var hudVisible by mutableStateOf(false)
    var idleTick by mutableIntStateOf(0)

    /** The configured colour, before output dimming. */
    val baseColor: Color get() = hsvColor(hue, saturation, value)

    /** What the screen actually shows. */
    val outputColor: Color get() = dim(baseColor, level)

    fun current() = Preset(hue, saturation, value, level)

    fun apply(p: Preset) {
        hue = wrapHue(p.hue)
        saturation = p.saturation.coerceIn(0f, 1f)
        value = p.value.coerceIn(0f, 1f)
        level = p.level.coerceIn(0f, 1f)
    }

    /** Back to the upstream gloomy night light: pure red, very low output. */
    fun applyNight() = apply(Preset(0f, 1f, 1f, 0.15f))

    fun hex(): String {
        val c = baseColor
        return String.format(
            Locale.US,
            "#%02X%02X%02X",
            (c.red * 255f).roundToInt(),
            (c.green * 255f).roundToInt(),
            (c.blue * 255f).roundToInt(),
        )
    }
}

fun wrapHue(h: Float): Float = ((h % 360f) + 360f) % 360f

/** HSV to an sRGB colour. Hue in degrees, saturation and value in [0, 1]. */
fun hsvColor(h: Float, s: Float, v: Float): Color {
    val sector = wrapHue(h) / 60f
    val i = sector.toInt().coerceIn(0, 5)
    val f = sector - i
    val p = v * (1f - s)
    val q = v * (1f - s * f)
    val t = v * (1f - s * (1f - f))
    return when (i) {
        0 -> Color(v, t, p)
        1 -> Color(q, v, p)
        2 -> Color(p, v, t)
        3 -> Color(p, q, v)
        4 -> Color(t, p, v)
        else -> Color(v, p, q)
    }
}

/** Colour intensity at level 0, so the dimmest setting goes below the hardware minimum. */
private const val MIN_COLOR_SCALE = 0.05f

/** Scales a colour so level 0 still shows a faint glow and level 1 is the full colour. */
fun dim(color: Color, level: Float): Color {
    val f = MIN_COLOR_SCALE + (1f - MIN_COLOR_SCALE) * level
    return Color(color.red * f, color.green * f, color.blue * f)
}

/** Reads and writes the light settings. Nothing leaves the device. */
object LightStore {
    private const val KEY_HUE = "hue"
    private const val KEY_SAT = "saturation"
    private const val KEY_VAL = "value"
    private const val KEY_LEVEL = "level"
    private const val KEY_PRESETS = "presets"

    fun load(activity: Activity): LightState {
        val prefs = activity.getPreferences(Activity.MODE_PRIVATE)
        val encoded = prefs.getString(KEY_PRESETS, "").orEmpty()
        val presets = ArrayList<Preset?>(PRESET_COUNT)
        val parts = encoded.split("|")
        for (i in 0 until PRESET_COUNT) {
            presets.add(parts.getOrNull(i)?.let { decode(it) })
        }
        return LightState(
            hue = wrapHue(prefs.getFloat(KEY_HUE, 0f)),
            saturation = prefs.getFloat(KEY_SAT, 1f).coerceIn(0f, 1f),
            value = prefs.getFloat(KEY_VAL, 1f).coerceIn(0f, 1f),
            level = prefs.getFloat(KEY_LEVEL, 0.15f).coerceIn(0f, 1f),
            presets = presets,
        )
    }

    fun save(activity: Activity, state: LightState) {
        val encoded = state.presets.joinToString("|") { it?.let(::encode) ?: "" }
        activity.getPreferences(Activity.MODE_PRIVATE).edit {
            putFloat(KEY_HUE, state.hue)
            putFloat(KEY_SAT, state.saturation)
            putFloat(KEY_VAL, state.value)
            putFloat(KEY_LEVEL, state.level)
            putString(KEY_PRESETS, encoded)
        }
    }

    private fun encode(p: Preset): String =
        String.format(Locale.US, "%.2f,%.4f,%.4f,%.4f", p.hue, p.saturation, p.value, p.level)

    private fun decode(s: String): Preset? {
        if (s.isBlank()) return null
        val f = s.split(",").mapNotNull { it.toFloatOrNull() }
        if (f.size != 4) return null
        return Preset(wrapHue(f[0]), f[1].coerceIn(0f, 1f), f[2].coerceIn(0f, 1f), f[3].coerceIn(0f, 1f))
    }
}