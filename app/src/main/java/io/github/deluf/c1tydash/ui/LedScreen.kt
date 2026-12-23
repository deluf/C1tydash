package io.github.deluf.c1tydash.ui

import android.graphics.Color.RGBToHSV
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.deluf.c1tydash.led.Correction
import io.github.deluf.c1tydash.led.Effect
import io.github.deluf.c1tydash.led.LedController
import io.github.deluf.c1tydash.led.LedState
import io.github.deluf.c1tydash.led.LinkStatus
import io.github.deluf.c1tydash.led.Palette
import io.github.deluf.c1tydash.led.Param
import io.github.deluf.c1tydash.led.Temperature
import io.github.deluf.c1tydash.ui.theme.Dash
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class LedTab(val title: String) { EFFECTS("Effects"), COLOUR("Colour"), STRIP("Strip setup") }

private typealias Change = ((LedState) -> LedState) -> Unit

private fun rgb(value: Int) = Color(0xFF000000.toInt() or value)
private fun Color.toRgb() = toArgb() and 0xFFFFFF
private fun percent(v: Int) = "${(v * 100 / 255f).roundToInt()}%"

@Composable
fun LedScreen(controller: LedController) {
    val state by controller.state.collectAsState()
    val status by controller.status.collectAsState()
    var tab by rememberSaveable { mutableStateOf(LedTab.EFFECTS) }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.width(300.dp)) {
                Text("Ambient light", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                StatusLine(status, controller::retryPermission)
            }
            Segmented(LedTab.entries, tab, { it.title }, { tab = it }, Modifier.weight(1f))
            DashSwitch(state.power, "LED power", { on -> controller.update { it.copy(power = on) } })
        }
        val change: Change = controller::update
        val content = Modifier.weight(1f).alpha(if (state.power) 1f else .45f)
        when (tab) {
            LedTab.EFFECTS -> EffectsTab(state, status, change, { tab = LedTab.COLOUR }, content)
            LedTab.COLOUR -> ColourTab(state, change, content)
            LedTab.STRIP -> StripTab(state, status, change, controller::saveAsPowerOnDefault, content)
        }
    }
}

@Composable
private fun StatusLine(status: LinkStatus, retryPermission: () -> Unit) {
    val (color, text) = when (status) {
        LinkStatus.Disconnected -> Dash.Red to "Controller not found"
        LinkStatus.NoPermission -> Dash.Orange to "Tap to allow USB access"
        is LinkStatus.Connecting -> Dash.Orange to "Waiting for ${status.device}…"
        is LinkStatus.Incompatible -> Dash.Red to "Unsupported protocol v${status.protocol}"
        is LinkStatus.Connected -> status.rejected?.let {
            Dash.Orange to "Refused: ${it.name.lowercase().replace('_', ' ')}"
        } ?: (Dash.Green to "Connected · firmware ${status.firmware.version}")
    }
    Row(
        Modifier.clickable(status == LinkStatus.NoPermission, onClick = retryPermission),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(text, fontSize = 17.sp, color = Dash.TextDim, maxLines = 1)
    }
}

// ---- Effects ----------------------------------------------------------------------------------

@Composable
private fun EffectsTab(state: LedState, status: LinkStatus, change: Change, editColours: () -> Unit, modifier: Modifier) {
    val firmware = (status as? LinkStatus.Connected)?.firmware
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Effect.entries.chunked(4).forEach { row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { effect ->
                        EffectTile(
                            effect, state,
                            selected = effect == state.effect,
                            supported = firmware?.supports(effect) != false,
                            onClick = { change { it.copy(effect = effect) } },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
        Card(Modifier.width(380.dp).fillMaxHeight()) {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val uses = state.effect.params
                BrightnessSlider(state, change)
                if (Param.SPEED in uses) {
                    DashSlider("Speed", state.speed, 1..255, { v -> change { it.copy(speed = v) } }, format = { "$it / min" })
                }
                if (Param.INTENSITY in uses) {
                    DashSlider(
                        state.effect.intensityLabel, state.intensity, 0..255,
                        { v -> change { it.copy(intensity = v) } }, format = ::percent,
                    )
                }
                if (Param.DIRECTION in uses) {
                    Segmented(
                        listOf(false, true), state.reverse, { if (it) "Reverse" else "Forward" },
                        { v -> change { it.copy(reverse = v) } }, Modifier.background(Dash.CardHigh, RoundedCornerShape(16.dp)),
                    )
                }
                val colours = buildList {
                    if (Param.COLOR1 in uses) add(state.color1)
                    if (Param.COLOR2 in uses) add(state.color2)
                }
                if (colours.isNotEmpty() || Param.PALETTE in uses) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Dash.CardHigh)
                            .clickable(role = Role.Button, onClick = editColours)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            if (colours.isEmpty()) "Palette" else if (colours.size == 1) "Colour" else "Colours",
                            Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium,
                        )
                        if (colours.isEmpty()) {
                            Text(state.palette.title, fontSize = 18.sp, color = Dash.TextDim)
                            Box(Modifier.size(72.dp, 36.dp).background(paletteBrush(state.palette, state), RoundedCornerShape(10.dp)))
                        }
                        colours.forEach { Box(Modifier.size(40.dp).background(rgb(it), CircleShape)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrightnessSlider(state: LedState, change: Change) = DashSlider(
    "Brightness", state.brightness, 0..255, { v -> change { it.copy(brightness = v) } }, format = ::percent,
)

@Composable
private fun EffectTile(
    effect: Effect, state: LedState, selected: Boolean, supported: Boolean, onClick: () -> Unit, modifier: Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .alpha(if (supported) 1f else .35f)
            .clip(shape)
            .background(if (selected) Dash.Track else Dash.Card)
            .border(3.dp, if (selected) Dash.Blue else Color.Transparent, shape)
            .selectable(selected, enabled = supported, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // A still picture of what the strip looks like.
        Canvas(Modifier.fillMaxWidth().height(28.dp)) {
            val radius = size.width / (SAMPLE_LEDS * 2.6f)
            for (i in 0 until SAMPLE_LEDS) {
                val center = Offset((i + .5f) * size.width / SAMPLE_LEDS, size.height / 2)
                val color = sampleLed(effect, state, i)
                drawCircle(Dash.CardHigh, radius, center)
                drawCircle(color.copy(alpha = color.alpha * .25f), radius * 1.5f, center)
                drawCircle(color, radius, center)
            }
        }
        Text(effect.title, fontSize = 19.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

private const val SAMPLE_LEDS = 9

private fun sampleLed(effect: Effect, s: LedState, i: Int): Color {
    val c1 = rgb(s.color1)
    val c2 = rgb(s.color2)
    val t = i / (SAMPLE_LEDS - 1f)
    fun palette(position: Float) = paletteColors(s.palette, s).let {
        val x = position.coerceIn(0f, 1f) * (it.size - 1)
        lerp(it[x.toInt()], it[min(x.toInt() + 1, it.size - 1)], x % 1f)
    }
    return when (effect) {
        Effect.STATIC -> c1
        Effect.PULSE -> c1.copy(alpha = .15f + .85f * sin(t * PI).toFloat())
        Effect.CYCLE_RGB -> listOf(Color.Red, Color.Green, Color(0xFF2060FF))[i / 3]
        Effect.RAINBOW -> Color.hsv(t * 320, 1f, 1f)
        Effect.PALETTE_FLOW -> palette(t)
        Effect.GRADIENT -> lerp(c1, c2, t)
        Effect.WIPE -> if (i < 5) c1 else c2
        Effect.CHASE -> if (i % 3 == 0) c1 else c2
        Effect.SCANNER -> c1.copy(alpha = floatArrayOf(0f, 0f, .15f, .45f, 1f, .45f, .15f, 0f, 0f)[i])
        Effect.COMET -> c1.copy(alpha = if (i > 7) 0f else (i / 7f) * (i / 7f))
        Effect.TWINKLE -> if (i == 1 || i == 4 || i == 7) c1 else c2
        Effect.FIRE -> lerp(Color(0xFFFFE060), Color(0xFFB01000), t).copy(alpha = 1f - t * .7f)
        Effect.WAVES -> palette(.5f + .5f * sin(t * 2 * PI).toFloat())
        Effect.CONFETTI -> palette((i * 5 % SAMPLE_LEDS) / 8f).copy(alpha = if (i % 2 == 0) 1f else .15f)
        Effect.JUGGLE -> palette(t).copy(alpha = floatArrayOf(.3f, 1f, 0f, .3f, 1f, 0f, 0f, .3f, 1f)[i])
        Effect.STROBE -> if (i % 4 == 0) c1 else Color.Transparent
    }
}

private fun paletteColors(palette: Palette, s: LedState) =
    if (palette == Palette.CUSTOM) listOf(rgb(s.color1), rgb(s.color2)) else palette.swatch.map(::rgb)

private fun paletteBrush(palette: Palette, s: LedState) = Brush.horizontalGradient(paletteColors(palette, s))

// ---- Colour -----------------------------------------------------------------------------------

private val PRESETS = listOf(
    0xFFFFFF, 0xFF8C32, 0xFF0000, 0xFF4000, 0xFFB000, 0xFFFF00,
    0x00FF00, 0x00FF90, 0x00FFFF, 0x0050FF, 0x8000FF, 0xFF0080,
)

@Composable
private fun ColourTab(state: LedState, change: Change, modifier: Modifier) {
    var second by rememberSaveable { mutableStateOf(false) }
    val current = if (second) state.color2 else state.color1
    val setColour = { c: Int -> change { if (second) it.copy(color2 = c) else it.copy(color1 = c) } }

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Card(Modifier.width(430.dp).fillMaxHeight()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Chip("Colour 1", !second, { second = false }, Modifier.weight(1f), rgb(state.color1))
                Chip("Colour 2", second, { second = true }, Modifier.weight(1f), rgb(state.color2))
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                ColourWheel(current, setColour, Modifier.size(390.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Card(Modifier.fillMaxWidth()) {
                PRESETS.chunked(6).forEach { row ->
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        row.forEach { c ->
                            Box(
                                Modifier
                                    .size(64.dp)
                                    .border(3.dp, if (c == current) Dash.Blue else Color.Transparent, CircleShape)
                                    .padding(7.dp)
                                    .clip(CircleShape)
                                    .background(rgb(c))
                                    .clickable(role = Role.Button) { setColour(c) }
                                    .semantics { contentDescription = "#%06X".format(c) },
                            )
                        }
                    }
                }
            }
            Card(Modifier.fillMaxWidth().weight(1f)) {
                Label("Palette", value = if (Param.PALETTE in state.effect.params) "" else "Not used by ${state.effect.title}")
                Palette.entries.chunked(3).forEach { row ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { p -> PaletteTile(p, state, Modifier.weight(1f)) { change { it.copy(palette = p) } } }
                    }
                }
                SwitchRow("Smooth blending", "Fade between palette colours", state.blend) { v ->
                    change { it.copy(blend = v) }
                }
            }
        }
    }
}

@Composable
private fun PaletteTile(palette: Palette, state: LedState, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val selected = palette == state.palette
    Box(
        modifier
            .fillMaxHeight()
            .clip(shape)
            .background(paletteBrush(palette, state))
            .border(3.dp, if (selected) Color.White else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            palette.title,
            Modifier.background(Color(0x99000000), CircleShape).padding(horizontal = 12.dp, vertical = 2.dp),
            fontSize = 16.sp, fontWeight = FontWeight.Medium,
        )
    }
}

/** Hue around, saturation outwards. Brightness has its own slider, so colours are always at full value. */
@Composable
private fun ColourWheel(rgb: Int, onChange: (Int) -> Unit, modifier: Modifier) {
    val hues = remember { List(13) { Color.hsv(it * 30f % 360f, 1f, 1f) } }
    Canvas(
        modifier
            .clip(CircleShape)
            .semantics { contentDescription = "Colour wheel" }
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

// ---- Strip setup ------------------------------------------------------------------------------

@Composable
private fun StripTab(
    state: LedState, status: LinkStatus, change: Change, save: suspend () -> Boolean, modifier: Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Label("White balance", value = "#%06X".format(state.correction))
                Correction.entries.forEach { c ->
                    Chip(c.title, c.rgb == state.correction, { change { it.copy(correction = c.rgb) } }, Modifier.fillMaxWidth(), rgb(c.rgb))
                }
                ChannelSlider("Red", 16, Dash.Red, state, change)
                ChannelSlider("Green", 8, Dash.Green, state, change)
                ChannelSlider("Blue", 0, Dash.Blue, state, change)
            }
            Card(Modifier.fillMaxWidth()) {
                Label("Colour temperature")
                Temperature.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { t ->
                            Chip(
                                t.title, t.rgb == state.temperature,
                                { change { it.copy(temperature = t.rgb) } }, Modifier.weight(1f), rgb(t.rgb),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                BrightnessSlider(state, change)
                DashSlider(
                    "Current limit (5 V)", state.maxMilliamps, 0..10_000,
                    { v -> change { it.copy(maxMilliamps = v) } }, step = 100,
                    format = { if (it == 0) "Unlimited" else "%.1f A".format(it / 1000f) },
                )
                DashSlider(
                    "Gamma", state.gamma10, 10..30, { v -> change { it.copy(gamma10 = v) } },
                    format = { if (it == 10) "Off" else "%.1f".format(it / 10f) },
                )
                DashSlider(
                    "Max refresh rate", state.maxRefreshHz, 0..400, { v -> change { it.copy(maxRefreshHz = v) } }, step = 10,
                    format = { if (it == 0) "Unlimited" else "$it Hz" },
                )
                SwitchRow("Dithering", "Smoother colours at low brightness", state.dither) { v ->
                    change { it.copy(dither = v) }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                val scope = rememberCoroutineScope()
                var result by remember { mutableStateOf("Used by the controller before Android has started") }
                var saving by remember { mutableStateOf(false) }
                Label("Power-on default")
                Text(result, fontSize = 16.sp, color = Dash.TextDim)
                DashButton("Save current settings", {
                    scope.launch {
                        saving = true
                        result = if (save()) "Saved on the controller" else "The controller did not confirm, try again"
                        saving = false
                    }
                }, Modifier.fillMaxWidth(), enabled = status is LinkStatus.Connected && !saving)
            }
        }
    }
}

@Composable
private fun ChannelSlider(name: String, shift: Int, color: Color, state: LedState, change: Change) = DashSlider(
    name, state.correction shr shift and 0xFF, 0..255,
    { v -> change { it.copy(correction = it.correction and (0xFF shl shift).inv() or (v shl shift)) } },
    fill = color,
)
