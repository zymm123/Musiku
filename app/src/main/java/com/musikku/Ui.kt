@file:OptIn(ExperimentalFoundationApi::class)

package com.musikku

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Ink = Color.Black
internal val Panel = Color(0xFF141414)
internal val Dim = Color(0xFFA0A0A0)
internal val Fg = Color.White

internal fun Modifier.glow(
    radius: Dp = 12.dp,
    corner: Dp = 12.dp,
    alpha: Float = 0.25f,
    color: Color = Color.White
): Modifier = this.drawBehind {
    val r = radius.toPx()
    val steps = 8
    for (i in steps downTo 1) {
        val g = r * i / steps
        drawRoundRect(
            color = color.copy(alpha = alpha / steps),
            topLeft = Offset(-g, -g),
            size = Size(size.width + g * 2, size.height + g * 2),
            cornerRadius = CornerRadius(corner.toPx() + g)
        )
    }
}

internal fun Modifier.bounceClick(
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.94f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "bounce"
    )
    this.graphicsLayer { scaleX = scale; scaleY = scale }
        .combinedClickable(
            interactionSource = src,
            indication = null,
            onLongClick = onLongClick,
            onClick = onClick
        )
}

internal fun Modifier.appear(delayMs: Int = 0): Modifier = composed {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        p.animateTo(1f, tween(380, delayMillis = delayMs, easing = FastOutSlowInEasing))
    }
    this.graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 36f }
}

internal fun fmt(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
internal fun Logo(dp: Dp) {
    Canvas(Modifier.size(dp)) {
        val r = this.size.minDimension * 0.3f
        for (i in 8 downTo 1) {
            drawCircle(Color.White.copy(alpha = 0.04f), radius = r * (1f + 0.6f * i / 8f))
        }
        drawCircle(Color.White, radius = r)
        drawCircle(Color.Black, radius = r * 0.2f, center = Offset(center.x - r * 0.44f, center.y - r * 0.27f))
        drawCircle(Color.Black, radius = r * 0.2f, center = Offset(center.x + r * 0.44f, center.y - r * 0.27f))
    }
}

@Composable
internal fun Cover(url: String?, modifier: Modifier = Modifier, radius: Dp = 10.dp) {
    Box(
        modifier.clip(RoundedCornerShape(radius)).background(Color(0xFF1C1C1E)),
        contentAlignment = Alignment.Center
    ) {
        if (url != null) {
            val ctx = LocalContext.current
            val req = remember(url) { ImageRequest.Builder(ctx).data(url).crossfade(true).build() }
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(Icons.Default.MusicNote, null, tint = Color(0xFF777777))
        }
    }
}

@Composable
internal fun EqBars(playing: Boolean, color: Color = Color.White, modifier: Modifier = Modifier.size(16.dp)) {
    val t = rememberInfiniteTransition(label = "eq")
    val a by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(560, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(350, easing = LinearEasing), RepeatMode.Reverse), label = "c")
    Canvas(modifier) {
        val w = size.width / 5f
        val hs = if (playing) listOf(a, b, c) else listOf(0.3f, 0.3f, 0.3f)
        hs.forEachIndexed { i, h ->
            drawRoundRect(
                color,
                topLeft = Offset(i * 2f * w, size.height * (1f - h)),
                size = Size(w, size.height * h),
                cornerRadius = CornerRadius(w / 2f)
            )
        }
    }
}

@Composable
internal fun Pill(label: String, filled: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (filled) Fg else Panel, tween(250), label = "pillbg")
    val fg by animateColorAsState(if (filled) Ink else Fg, tween(250), label = "pillfg")
    Box(
        Modifier.bounceClick(onClick = onClick)
            .then(if (filled) Modifier.glow(8.dp, 50.dp, 0.3f) else Modifier)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(label, color = fg, fontSize = 14.sp)
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text, color = Fg, fontSize = 20.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@Composable
internal fun ToolBtn(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val col by animateColorAsState(if (on) Fg else Dim, tween(250), label = "tb")
    Column(
        Modifier.bounceClick(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = col)
        Text(label, color = col, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
internal fun SheetItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Fg)
        Spacer(Modifier.width(16.dp))
        Text(label, color = Fg, fontSize = 16.sp)
    }
}

@Composable
internal fun SwitchRow(label: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Fg, fontSize = 16.sp)
            Text(sub, color = Dim, fontSize = 12.sp)
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
internal fun HeartButton(fav: Boolean, onClick: () -> Unit) {
    val sc = remember { Animatable(1f) }
    LaunchedEffect(fav) {
        if (fav) {
            sc.snapTo(0.6f)
            sc.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    IconButton(onClick = onClick) {
        Icon(
            if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            null,
            tint = if (fav) Color(0xFFFF4D6D) else Fg,
            modifier = Modifier.graphicsLayer { scaleX = sc.value; scaleY = sc.value }
        )
    }
}

data class Genre(val name: String, val q: String, val c1: Color, val c2: Color)

internal val genres = listOf(
    Genre("DJ Viral", "dj viral tiktok", Color(0xFFFF512F), Color(0xFFDD2476)),
    Genre("Galau", "lagu galau indonesia", Color(0xFF4568DC), Color(0xFFB06AB3)),
    Genre("Santai", "lagu santai cafe akustik", Color(0xFF11998E), Color(0xFF38EF7D)),
    Genre("Semangat", "lagu semangat workout", Color(0xFFF7971E), Color(0xFFFFD200)),
    Genre("Pop Indo", "pop indonesia terbaru", Color(0xFFEE0979), Color(0xFFFF6A00)),
    Genre("Dangdut", "dangdut koplo terbaru", Color(0xFF8E2DE2), Color(0xFF4A00E0)),
    Genre("K-Pop", "kpop hits", Color(0xFFFC5C7D), Color(0xFF6A82FB)),
    Genre("Lo-fi", "lofi chill beats", Color(0xFF2C3E50), Color(0xFF4CA1AF)),
    Genre("Religi", "sholawat terbaru", Color(0xFF134E5E), Color(0xFF71B280)),
    Genre("Rock", "rock klasik terbaik", Color(0xFF232526), Color(0xFFE52D27)),
    Genre("Hip-Hop", "hip hop indonesia", Color(0xFFFF9966), Color(0xFFFF5E62)),
    Genre("Jazz", "jazz santai", Color(0xFF1D976C), Color(0xFF2C5364))
)

@Composable
internal fun GenreCard(g: Genre, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(84.dp).appear().bounceClick(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(g.c1, g.c2)))
            .padding(14.dp)
    ) {
        Text(g.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Icon(
            Icons.Default.MusicNote, null,
            tint = Color.White.copy(alpha = 0.35f),
            modifier = Modifier.align(Alignment.BottomEnd).size(40.dp).graphicsLayer { rotationZ = -18f }
        )
    }
}

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Fg,
    unfocusedBorderColor = Color(0xFF444444),
    cursorColor = Fg,
    focusedTextColor = Fg,
    unfocusedTextColor = Fg,
    focusedPlaceholderColor = Dim,
    unfocusedPlaceholderColor = Dim
)

internal suspend fun extractAccent(ctx: Context, url: String): Color? {
    return try {
        val req = ImageRequest.Builder(ctx).data(url).allowHardware(false).size(96).build()
        val res = ctx.imageLoader.execute(req)
        val bmp = (res as? SuccessResult)?.drawable?.toBitmap() ?: return null
        val p = withContext(Dispatchers.Default) { Palette.from(bmp).generate() }
        val sw = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.dominantSwatch ?: p.mutedSwatch
        sw?.let { Color(it.rgb) }
    } catch (e: Exception) {
        null
    }
}
