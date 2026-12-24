package io.github.deluf.c1tydash.ui

import android.graphics.Color.RGBToHSV
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.deluf.c1tydash.led.Effect
import io.github.deluf.c1tydash.led.KELVIN_RANGE
import io.github.deluf.c1tydash.led.LedController
import io.github.deluf.c1tydash.led.LedState
import io.github.deluf.c1tydash.led.LinkStatus
import io.github.deluf.c1tydash.led.PROTOCOL_VERSION
import io.github.deluf.c1tydash.led.SPEED_RANGE
import io.github.deluf.c1tydash.led.Palette
import io.github.deluf.c1tydash.led.Param
import io.github.deluf.c1tydash.led.toBytes
import io.github.deluf.c1tydash.ui.theme.Dash
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class LedTab(val title: String) { EFFECTS("Effects"), COLOR("Color"), SETUP("Setup") }

private typealias Change = ((LedState) -> LedState) -> Unit

private fun rgb(value: Int) = Color(0xFF000000.toInt() or value)
private fun Color.toRgb() = toArgb() and 0xFFFFFF
private fun Int.channel(shift: Int) = this shr shift and 0xFF
private fun Int.withChannel(shift: Int, value: Int) = this and (0xFF shl shift).inv() or (value shl shift)

/** Name, position in 0xRRGGBB and slider color. */
private val CHANNELS = listOf(
    Triple("Red", 16, Dash.Red), Triple("Green", 8, Dash.Green), Triple("Blue", 0, Dash.Blue),
)

private fun percent(v: Int) = "${(v * 100 / 255f).roundToInt()}%"

@Composable
fun LedScreen(controller: LedController) {
    val state by controller.state.collectAsState()
    val status by controller.status.collectAsState()
    var tab by rememberSaveable { mutableStateOf(LedTab.EFFECTS) }
    val connected = status as? LinkStatus.Connected
    // For debugging without a controller. Lasts until the next connection.
    var popupDismissed by remember { mutableStateOf(false) }
    LaunchedEffect(connected != null) { if (connected != null) popupDismissed = false }
    val blocked = connected == null && !popupDismissed

    Box {
        Column(
            // Under the popup nothing can be reached, not even by accessibility services.
            Modifier.fillMaxSize().then(if (blocked) Modifier.clearAndSetSemantics {} else Modifier).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text("Ambient light", Modifier.width(300.dp), fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Segmented(LedTab.entries, tab, { it.title }, { tab = it }, Modifier.weight(1f))
            }
            val change: Change = controller::update
            val content = Modifier.weight(1f)
            when (tab) {
                LedTab.EFFECTS -> EffectsTab(state, change, { tab = LedTab.COLOR }, content)
                LedTab.COLOR -> ColorTab(state, change, content)
                LedTab.SETUP -> SetupTab(state, connected, change, controller, content)
            }
        }
        if (blocked) ConnectionPopup(status, controller::retryPermission) { popupDismissed = true }
    }
}

/** Covers the screen until the controller is back. Only a triple tap, meant for debugging, dismisses it. */
@Composable
private fun ConnectionPopup(status: LinkStatus, retryPermission: () -> Unit, dismiss: () -> Unit) {
    val (title, text) = when (status) {
        LinkStatus.NoPermission ->
            "USB access needed" to "Android must allow the app to use the light controller."
        is LinkStatus.Connecting ->
            "Connecting…" to "Waiting for an answer from ${status.device}."
        is LinkStatus.Incompatible ->
            "Update needed" to "The controller speaks version ${status.protocol} of the protocol, but the app " +
                "needs version $PROTOCOL_VERSION. Flash the matching firmware, or update the app."
        else ->
            "Controller not found" to "Check USB connection"
    }
    val failed = status is LinkStatus.Disconnected || status is LinkStatus.Incompatible
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier.fillMaxSize().background(Color(0xB3000000)).pointerInput(Unit) {
            var taps = 0
            var lastTap = 0L
            detectTapGestures {
                val now = SystemClock.uptimeMillis()
                taps = if (now - lastTap < 600) taps + 1 else 1
                lastTap = now
                if (taps == 3) dismiss()
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(520.dp)
                .clip(shape)
                .background(if (failed) Dash.RedDark else Dash.CardHigh)
                .border(3.dp, if (failed) Dash.Red else Color.Transparent, shape)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(text, fontSize = 19.sp, lineHeight = 26.sp, color = if (failed) Color.White else Dash.TextDim, textAlign = TextAlign.Center)
            if (status == LinkStatus.NoPermission) {
                DashButton("Allow USB access", retryPermission, Modifier.padding(top = 8.dp).fillMaxWidth())
            }
        }
    }
}

// ---- Effects ----------------------------------------------------------------------------------

@Composable
private fun EffectsTab(state: LedState, change: Change, editColors: () -> Unit, modifier: Modifier) {
    val phase = animationPhase(state.speed)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Effect.entries.chunked(2).forEach { row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { effect ->
                        EffectTile(
                            effect, state, phase,
                            selected = effect == state.effect,
                            onClick = { change { it.copy(effect = effect) } },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
        Card(Modifier.weight(1f).fillMaxHeight()) {
            val uses = state.effect.params
            Text(state.effect.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (uses.isEmpty()) Text("The lights are off.", fontSize = 19.sp, color = Dash.TextDim)
            if (Param.COLOR in uses || Param.PALETTE in uses) {
                val palette = Param.PALETTE in uses
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Dash.CardHigh)
                        .clickable(role = Role.Button, onClick = editColors)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(if (palette) "Palette" else "Color", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    if (palette) {
                        Text(state.palette.title, fontSize = 18.sp, color = Dash.TextDim)
                        Box(Modifier.size(120.dp, 36.dp).background(paletteBrush(state.palette), RoundedCornerShape(10.dp)))
                    } else {
                        Box(Modifier.size(40.dp).background(rgb(state.color), CircleShape))
                    }
                }
            }
            if (Param.SPEED in uses) {
                DashSlider("Speed", state.speed, SPEED_RANGE, { v -> change { it.copy(speed = v) } }, format = { "$it / min" })
            }
            if (Param.DEPTH in uses) {
                DashSlider("Depth", state.depth, 0..255, { v -> change { it.copy(depth = v) } }, format = ::percent)
            }
        }
    }
}

/** Position in the current cycle, 0 to 1, at [speed] cycles per minute. Same clock as the firmware. */
@Composable
private fun animationPhase(speed: Int): FloatState {
    val phase = remember { mutableFloatStateOf(0f) }
    val currentSpeed by rememberUpdatedState(speed)
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                phase.floatValue = (phase.floatValue + (now - last) / 60e9f * currentSpeed) % 1f
                last = now
            }
        }
    }
    return phase
}

@Composable
private fun EffectTile(
    effect: Effect, state: LedState, phase: FloatState, selected: Boolean, onClick: () -> Unit, modifier: Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) Dash.Track else Dash.Card)
            .border(3.dp, if (selected) Dash.Blue else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(20.dp),
    ) {
        // The phase is only read while drawing, so the animation does not recompose anything.
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val radius = size.width / (SAMPLE_LEDS * 2.6f)
            val color = previewColor(effect, state, phase.floatValue)
            for (i in 0 until SAMPLE_LEDS) {
                val center = Offset((i + .5f) * size.width / SAMPLE_LEDS, size.height / 2)
                drawCircle(Dash.CardHigh, radius, center)
                drawCircle(color.copy(alpha = color.alpha * .25f), radius * 1.6f, center)
                drawCircle(color, radius, center)
            }
        }
        Text(effect.title, fontSize = 22.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

private const val SAMPLE_LEDS = 7

/** The same formulas as firmware/src/effects.cpp. */
private fun previewColor(effect: Effect, s: LedState, phase: Float): Color = when (effect) {
    Effect.OFF -> Color.Transparent
    Effect.STATIC -> rgb(s.color)
    Effect.PULSE -> rgb(s.color).copy(alpha = 1f - s.depth / 255f * (1f + cos(phase * 2 * PI.toFloat())) / 2f)
    Effect.CYCLE -> {
        val position = phase * 16
        val entry = position.toInt()
        lerp(rgb(s.palette.colors[entry % 16]), rgb(s.palette.colors[(entry + 1) % 16]), position - entry)
    }
}

private fun paletteBrush(palette: Palette) = Brush.horizontalGradient((palette.colors + palette.colors[0]).map(::rgb))

// ---- Color -----------------------------------------------------------------------------------

/** In order of hue, one every 30 degrees plus amber, and white. */
private val PRESETS = listOf(
    "Red" to 0xFF0000, "Orange" to 0xFF8000, "Amber" to 0xFFBF00, "Yellow" to 0xFFFF00, "Lime" to 0x80FF00,
    "Green" to 0x00FF00, "Mint" to 0x00FF80, "Cyan" to 0x00FFFF, "Azure" to 0x0080FF, "Blue" to 0x0000FF,
    "Violet" to 0x8000FF, "Magenta" to 0xFF00FF, "Rose" to 0xFF0080, "White" to 0xFFFFFF,
)

@Composable
private fun ColorTab(state: LedState, change: Change, modifier: Modifier) {
    val setColor = { c: Int -> change { it.copy(color = c) } }

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Card(Modifier.width(430.dp).fillMaxHeight()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                ColorWheel(state.color, setColor, Modifier.fillMaxHeight().aspectRatio(1f))
            }
            CHANNELS.forEach { (name, shift, fill) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name.take(1), Modifier.width(32.dp), fontSize = 19.sp, fontWeight = FontWeight.Medium)
                    SliderTrack(
                        name, state.color.channel(shift), 0..255,
                        { v -> change { it.copy(color = it.color.withChannel(shift, v)) } }, Modifier.weight(1f), fill,
                    )
                    Text(
                        "${state.color.channel(shift)}", Modifier.width(48.dp),
                        fontSize = 19.sp, color = Dash.TextDim, textAlign = TextAlign.End,
                    )
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Card(Modifier.fillMaxWidth()) {
                PRESETS.chunked(7).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { (name, c) ->
                            Column(
                                Modifier.weight(1f).clickable(role = Role.Button) { setColor(c) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(64.dp)
                                        .border(3.dp, if (c == state.color) Dash.Blue else Color.Transparent, CircleShape)
                                        .padding(7.dp)
                                        .background(rgb(c), CircleShape),
                                )
                                Text(name, fontSize = 15.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Card(Modifier.fillMaxWidth().weight(1f)) {
                Label("Palette", value = if (Param.PALETTE in state.effect.params) "" else "Used by ${Effect.CYCLE.title}")
                Palette.entries.chunked(2).forEach { row ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { p ->
                            PaletteTile(p, p == state.palette, Modifier.weight(1f)) { change { it.copy(palette = p) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteTile(palette: Palette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .fillMaxHeight()
            .clip(shape)
            .background(paletteBrush(palette))
            .border(3.dp, if (selected) Color.White else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            palette.title,
            // Tall enough for the corners not to join into a pill.
            Modifier.background(Color(0x99000000), shape).padding(horizontal = 18.dp, vertical = 11.dp),
            fontSize = 18.sp, fontWeight = FontWeight.Medium,
        )
    }
}

/** Hue around, saturation outwards, always at full value: darker colors need the RGB sliders. */
@Composable
private fun ColorWheel(rgb: Int, onChange: (Int) -> Unit, modifier: Modifier) {
    val hues = remember { List(13) { Color.hsv(it * 30f % 360f, 1f, 1f) } }
    Canvas(
        modifier
            .clip(CircleShape)
            .semantics { contentDescription = "Color wheel" }
            .touchAnywhere { p, size ->
                val x = p.x - size.width / 2
                val y = p.y - size.height / 2
                val hue = (Math.toDegrees(atan2(y, x).toDouble()).toFloat() + 360f) % 360f
                onChange(Color.hsv(hue, (hypot(x, y) / (size.width / 2)).coerceIn(0f, 1f), 1f).toRgb())
            },
    ) {
        val radius = size.minDimension / 2
        drawCircle(Brush.sweepGradient(hues))
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), radius = radius))
        val hsv = FloatArray(3)
        RGBToHSV(rgb shr 16 and 0xFF, rgb shr 8 and 0xFF, rgb and 0xFF, hsv)
        val angle = Math.toRadians(hsv[0].toDouble())
        val distance = hsv[1] * (radius - 22.dp.toPx())
        val thumb = center + Offset(cos(angle).toFloat() * distance, sin(angle).toFloat() * distance)
        drawCircle(rgb(rgb), 20.dp.toPx(), thumb)
        drawCircle(Color.Black.copy(alpha = .35f), 22.dp.toPx(), thumb, style = Stroke(2.dp.toPx()))
        drawCircle(Color.White, 19.dp.toPx(), thumb, style = Stroke(4.dp.toPx()))
    }
}

// ---- Setup ------------------------------------------------------------------------------------

@Composable
private fun SetupTab(
    state: LedState, connected: LinkStatus.Connected?, change: Change, controller: LedController, modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.SpaceBetween) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Card(Modifier.weight(1f)) {
                CardTitle("White balance")
                CHANNELS.forEach { (name, shift, fill) ->
                    DashSlider(
                        name, state.correction.channel(shift), 0..255,
                        { v -> change { it.copy(correction = it.correction.withChannel(shift, v)) } }, fill = fill,
                    )
                }
            }
            Card(Modifier.weight(1f)) {
                CardTitle("Light settings")
                DashSlider(
                    "Brightness", state.brightness, 0..255,
                    { v -> change { it.copy(brightness = v) } }, format = ::percent,
                )
                DashSlider(
                    "Temperature", kelvinToPosition(state.kelvin), 0..SLIDER_STEPS,
                    { p -> change { it.copy(kelvin = positionToKelvin(p)) } },
                    format = { "${state.kelvin} K" },
                )
                DashSlider(
                    "Gamma", state.gamma10, 10..30, { v -> change { it.copy(gamma10 = v) } },
                    format = { if (it == 10) "Off" else "%.1f".format(it / 10f) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            TestButton(connected?.firmware?.ledCount ?: 0, controller, Modifier.weight(1f))
            FlashButton(connected != null && state.toBytes().toList() != connected.saved, controller::flash, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CardTitle(text: String) = Text(text, fontSize = 24.sp, fontWeight = FontWeight.Bold)

@Composable
private fun TestButton(ledCount: Int, controller: LedController, modifier: Modifier) {
    val tested by controller.testedLed.collectAsState()
    DisposableEffect(controller) { onDispose { controller.stopTest() } }
    val led = tested
    val progress by animateFloatAsState(if (led == null || ledCount == 0) 0f else (led + 1f) / ledCount, label = "test")
    DashButton(
        if (led == null) "Test individual LEDs" else "LED ${led + 1} of $ledCount · Tap to stop",
        { if (led == null) controller.startTest(ledCount) else controller.stopTest() },
        modifier, enabled = ledCount > 0, color = Dash.Grey, progress = progress,
    )
}

@Composable
private fun FlashButton(changed: Boolean, flash: suspend () -> Boolean, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    DashButton(result ?: "Flash current settings", {
        scope.launch {
            busy = true
            result = if (flash()) "Flashed" else "Not confirmed, try again"
            delay(2000)
            result = null
            busy = false
        }
    }, modifier, enabled = changed && !busy)
}

// The slider is linear in 1/kelvin, which gives the warm end, where the tint changes fastest, more room.
private const val SLIDER_STEPS = 1000
private val WARMEST = 1f / KELVIN_RANGE.first
private val COOLEST = 1f / KELVIN_RANGE.last

private fun kelvinToPosition(kelvin: Int) = ((WARMEST - 1f / kelvin) / (WARMEST - COOLEST) * SLIDER_STEPS).roundToInt()

private fun positionToKelvin(position: Int): Int {
    val kelvin = 1f / (WARMEST - (WARMEST - COOLEST) * position / SLIDER_STEPS)
    return ((kelvin / 100).roundToInt() * 100).coerceIn(KELVIN_RANGE)
}
