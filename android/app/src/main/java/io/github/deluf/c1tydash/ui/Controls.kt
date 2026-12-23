package io.github.deluf.c1tydash.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.deluf.c1tydash.ui.theme.Dash
import kotlin.math.roundToInt

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(Dash.Card).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, value: String = "") {
    Row(modifier.fillMaxWidth()) {
        Text(text, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Text(value, fontSize = 20.sp, color = Dash.TextDim)
    }
}

/** Thick slider in the style of iOS Control Center: easy to hit while the car is moving. */
@Composable
fun DashSlider(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = Color.White,
    step: Int = 1,
    format: (Int) -> String = { "$it" },
) {
    val change by rememberUpdatedState(onChange)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(label, value = format(value))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo =
                        ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
                    setProgress { change(it.roundToInt().coerceIn(range)); true }
                }
                .pointerInput(range, step) {
                    fun report(x: Float) {
                        val raw = range.first + (x / size.width).coerceIn(0f, 1f) * (range.last - range.first)
                        change(((raw / step).roundToInt() * step).coerceIn(range))
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        // Vertical drags are left to the scrolling parent.
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume(); report(c.position.x) }
                        if (drag != null) {
                            horizontalDrag(drag.id) { it.consume(); report(it.position.x) }
                        } else if (currentEvent.changes.none { it.pressed || it.isConsumed }) {
                            report(down.position.x)
                        }
                    }
                },
        ) {
            drawRect(Dash.Track)
            val fraction = (value - range.first).toFloat() / (range.last - range.first)
            drawRect(fill, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height))
            val x = (size.width * fraction - 10.dp.toPx()).coerceAtLeast(10.dp.toPx())
            drawLine(Color(0x66000000), Offset(x, size.height * .3f), Offset(x, size.height * .7f), 4.dp.toPx())
        }
    }
}

@Composable
fun DashSwitch(checked: Boolean, label: String, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val track by animateColorAsState(if (checked) Dash.Green else Dash.Track, label = "track")
    val x by animateDpAsState(if (checked) 36.dp else 4.dp, label = "thumb")
    Box(
        modifier
            .size(84.dp, 52.dp)
            .clip(CircleShape)
            .background(track)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(44.dp).background(Color.White, CircleShape))
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 16.sp, lineHeight = 20.sp, color = Dash.TextDim)
        }
        DashSwitch(checked, title, onChange)
    }
}

@Composable
fun <T> Segmented(options: List<T>, selected: T, title: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.height(56.dp).clip(RoundedCornerShape(16.dp)).background(Dash.Card).padding(4.dp)) {
        options.forEach { option ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (option == selected) Dash.Track else Color.Transparent)
                    .selectable(option == selected, role = Role.Tab) { onSelect(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(title(option), fontSize = 19.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** Selectable tile with an optional colour sample. */
@Composable
fun Chip(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, sample: Color? = null) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .height(56.dp)
            .clip(shape)
            .background(Dash.CardHigh)
            .border(3.dp, if (selected) Dash.Blue else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (sample != null) Box(Modifier.size(22.dp).background(sample, CircleShape))
        Text(title, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DashButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) Dash.Blue else Dash.CardHigh)
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = if (enabled) Color.White else Dash.TextDim)
    }
}

/** Runs [onMove] for the initial touch and every movement until release. */
fun Modifier.touchAnywhere(onMove: (Offset, Size) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        var change = awaitFirstDown()
        while (change.pressed) {
            change.consume()
            onMove(change.position, Size(size.width.toFloat(), size.height.toFloat()))
            change = awaitPointerEvent().changes.firstOrNull { it.id == change.id } ?: break
        }
    }
}
