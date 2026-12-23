package io.github.deluf.c1tydash.ui

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.deluf.c1tydash.DashApp
import io.github.deluf.c1tydash.R
import io.github.deluf.c1tydash.ui.theme.Dash
import kotlinx.coroutines.delay
import java.util.Date

/** One app in the dashboard. To add a tool, append it to [TOOLS]. */
class Tool(
    val id: String,
    val title: String,
    @param:DrawableRes val icon: Int,
    val top: Color,
    val bottom: Color,
    val content: @Composable (DashApp) -> Unit,
)

val TOOLS = listOf(
    Tool("led", "Lights", R.drawable.ic_bulb, Color(0xFFFFB340), Color(0xFFFF6A00)) { LedScreen(it.leds) },
    Tool("settings", "Settings", R.drawable.ic_gear, Color(0xFF9A9AA0), Color(0xFF55555B)) { SettingsScreen(it.settings) },
)

@Composable
fun Dashboard(app: DashApp) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(openId != null) { openId = null }
    // The dashboard is the bottom of the stack: back never leaves it.
    BackHandler(openId == null) {}

    Row(Modifier.fillMaxSize().background(Dash.Background)) {
        Dock(openId) { openId = it }
        Crossfade(openId, Modifier.weight(1f).fillMaxHeight(), label = "tool") { id ->
            when (val tool = TOOLS.firstOrNull { it.id == id }) {
                null -> Home { openId = it }
                else -> tool.content(app)
            }
        }
    }
}

@Composable
private fun Dock(openId: String?, open: (String?) -> Unit) {
    Column(
        Modifier.width(104.dp).fillMaxHeight().background(Color(0xFF101012)).padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Clock()
        Spacer(Modifier.weight(1f))
        TOOLS.take(4).forEach { tool ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(5.dp, 28.dp).background(if (tool.id == openId) Color.White else Color.Transparent, CircleShape))
                ToolIcon(tool, 68.dp, Modifier.padding(start = 8.dp, end = 13.dp)) { open(tool.id) }
            }
        }
        Spacer(Modifier.weight(1f))
        Canvas(
            Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable(role = Role.Button) { open(null) }
                .semantics { contentDescription = "Home" }
                .padding(18.dp),
        ) {
            val cell = size.width * .42f
            for (x in 0..1) for (y in 0..1) {
                drawRoundRect(
                    Color.White, Offset(x * (size.width - cell), y * (size.height - cell)), Size(cell, cell),
                    CornerRadius(cell * .28f),
                )
            }
        }
    }
}

@Composable
private fun Clock() {
    val format = DateFormat.getTimeFormat(LocalContext.current)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    // The AM/PM suffix does not fit in the dock.
    Text(format.format(Date(now)).substringBefore(' ').substringBefore('\u202F'), fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Home(open: (String) -> Unit) {
    val wallpaper = remember {
        Brush.linearGradient(listOf(Color(0xFF1B2A6B), Color(0xFF5B2A78), Color(0xFFB0413E)))
    }
    LazyVerticalGrid(
        GridCells.Fixed(4),
        Modifier.fillMaxSize().background(wallpaper).padding(horizontal = 48.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 56.dp),
        verticalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        items(TOOLS, key = { it.id }) { tool ->
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ToolIcon(tool, 136.dp) { open(tool.id) }
                Text(tool.title, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ToolIcon(tool: Tool, size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * .235f))
            .background(Brush.verticalGradient(listOf(tool.top, tool.bottom)))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(tool.icon), tool.title, Modifier.size(size * .62f))
    }
}
