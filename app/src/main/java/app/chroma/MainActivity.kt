package app.chroma

import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import java.lang.ref.WeakReference
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Lowest backlight value; 0 switches the backlight off entirely on some devices. */
private const val MIN_BACKLIGHT = 0.01f

/** Brightness change per volume key press. */
private const val VOLUME_KEY_STEP = 0.05f

/**
 * When to nudge the backlight, after the activity starts or its window gains focus.
 * Android takes over the brightness shortly after one of these; dense nudges there keep a
 * stuck backlight short, later ones catch slow cases.
 */
private val NUDGE_TIMES = listOf(100, 200, 300, 400, 600, 1000, 1500).map { it.milliseconds }

/** How long a nudge holds the lowered backlight, so that Android ramps at least one step. */
private val NUDGE_DURATION = 33.milliseconds

/**
 * A nudge lowers the backlight to 95%, and to at most this. Outside high brightness mode
 * Android caps the window brightness (at 0.599 on a Fairphone 5); a nudge above the cap
 * would change nothing.
 */
private const val NUDGE_CEILING = 0.5f

class MainActivity : ComponentActivity() {
    private lateinit var light: LightState

    /**
     * Counts starts and focus gains, after which Android may take over the brightness
     * from the system; each restarts the backlight nudges.
     */
    private var takeoverCount by mutableIntStateOf(0)

    companion object {
        private var started: WeakReference<MainActivity>? = null

        /**
         * chroma while it is on screen and not closing, for the quick settings tile to show
         * as active and to close; the tile runs in the same process.
         */
        val open: MainActivity? get() = started?.get()?.takeUnless { it.isFinishing }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        light = LightStore.load(this)

        // From API 27 on, android:showWhenLocked in the manifest lets this show over the
        // lock screen. It has to be there rather than set here: System UI reads it from
        // the manifest to decide whether a tile tap needs unlocking first.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }

        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        setContent {
            // Drive the real backlight from the level. This overrides the system
            // brightness only while this window is in the foreground.
            LaunchedEffect(light.level) { setBacklight(light.level) }

            // Android takes over from the system brightness around the time the activity
            // starts or the window gains focus; nudge then, so that the backlight doesn't
            // get stuck.
            LaunchedEffect(takeoverCount) {
                val start = TimeSource.Monotonic.markNow()
                for (time in NUDGE_TIMES) {
                    delay(time - start.elapsedNow())
                    nudgeBacklight()
                }
            }

            Box(Modifier.fillMaxSize().background(light.outputColor)) {
                LightSurface(light) { LightStore.save(this@MainActivity, light) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        takeoverCount++
        started = WeakReference(this)
        ChromaTileService.update()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) takeoverCount++
    }

    /** Sets the window's backlight override to [value], but not below [MIN_BACKLIGHT]. */
    private fun setBacklight(value: Float) {
        window.attributes = window.attributes.apply {
            screenBrightness = value.coerceAtLeast(MIN_BACKLIGHT)
        }
    }

    /**
     * Lowers the backlight slightly for a moment, so that Android sends the display one more
     * brightness value. When Android takes over from the system brightness, e.g. on opening,
     * it jumps to the level in a single step. If that step starts below the DC dimming
     * threshold, some display code replaces it with a dim "transition point". Android still
     * believes the display is at the level and sends nothing more until the capped brightness
     * changes, so above the cap the backlight would stay stuck.
     */
    private suspend fun nudgeBacklight() {
        setBacklight(min(light.level, NUDGE_CEILING) * 0.95f)
        try {
            delay(NUDGE_DURATION)
        } finally {
            setBacklight(light.level)
        }
    }

    /** Volume up/down step the output level; holding a key repeats. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val step = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> VOLUME_KEY_STEP
            KeyEvent.KEYCODE_VOLUME_DOWN -> -VOLUME_KEY_STEP
            else -> return super.onKeyDown(keyCode, event)
        }
        light.level = (light.level + step).coerceIn(0f, 1f)
        light.lastZone = Zone.OUTPUT
        light.hudVisible = true
        light.idleTick++
        return true
    }

    override fun onStop() {
        super.onStop()
        if (started?.get() === this) started = null
        ChromaTileService.update()
        LightStore.save(this, light)
    }
}