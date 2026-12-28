package com.sasri.downloader.ui

import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * SaSri Flow: design tokens, shared with the desktop app.
 * Grid   every size and gap is a multiple of 8 (4 only between a label and its own detail line)
 * Type   12/16 · 14/24 · 16/24 · 20/24 · 32/40 · 40/48
 * Glass  1 base (nav, bars) · 2 panel (lists, settings) · 3 raised (the paste box)
 * Light  one source, the S mark. It takes the hue of the section and brightens while files come in.
 */
object C {
    val Navy = Color(0xFF081012)
    val Navy2 = Color(0xFF0B1719)
    val Deep = Color(0xFF0A1416)
    val Panel = Color(0xFF14262A)
    val Cyan = Color(0xFF4FD1C5)
    val Blue = Color(0xFF63B3ED)
    val CyanText = Color(0xFF7FE3D9)
    val Muted = Color(0xFF93A9A7)
    val Text = Color(0xFFEDF5F4)
    val Soft = Color(0xFFC9D8D6)
    val Card = Color(0x1296CDCB)
    val Border = Color(0x1AD6F5F2)
    val EdgeLit = Color(0x4DD6F5F2)
    val Field = Color(0x8F030A0C)
    val Green = Color(0xFF86D3A4)
    val Mint = Color(0xFF86D3A4)
    val Violet = Color(0xFFC3A6F2)
    val Pink = Color(0xFFF09A78)
    val Saffron = Color(0xFFF3BE5A)
    val Copper = Color(0xFFF09A78)
    val Red = Color(0xFFFF8C8C)
    val OnCyan = Color(0xFF04181A)
    val grad = Brush.horizontalGradient(listOf(Cyan, Cyan))
}

@Composable
fun SaSriTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Cyan, onPrimary = C.OnCyan, background = C.Navy, surface = C.Panel,
            onSurface = C.Text, onBackground = C.Text, secondary = C.Violet, surfaceVariant = C.Panel,
        ),
        content = content
    )
}

private const val S_MARK = "M85 0C52 24 12 58 2 78C-1 85 0 92 4 98C14 110 28 126 34 134C38 141 39 148 39 153C46 128 38 117 29 97C25 88 26 80 30 71C40 51 62 28 85 0ZM51 58C58 82 72 97 82 110C90 121 89 130 84 139C72 157 36 184 14 200C32 177 50 155 58 141C64 128 63 117 58 106C49 86 46 76 51 58Z"

/**
 * The room every screen sits in. [hue] is the section colour, [lit] (0..1) is how bright the S is,
 * and [hero] puts the S at full size behind the Home headline.
 */
@Composable
fun Backdrop(modifier: Modifier = Modifier, hue: Color = C.Cyan, lit: Float = .5f, hero: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val mark = remember { PathParser().parsePathString(S_MARK).toPath() }
    val glow by animateFloatAsState(lit, tween(1200), label = "light")
    val presence by animateFloatAsState(if (hero) 1f else .16f, tween(600), label = "presence")
    val tint by animateColorAsState(hue, tween(600), label = "hue")
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(C.Navy2, C.Navy)))
            .drawBehind {
                val pool = Offset(size.width * .92f, size.height * .12f)
                val r = size.width * 1.1f
                drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = .12f + .26f * glow), Color.Transparent), center = pool, radius = r), radius = r, center = pool)
                val floor = Offset(0f, size.height)
                drawCircle(Brush.radialGradient(listOf(C.Copper.copy(alpha = .04f + .12f * glow), Color.Transparent), center = floor, radius = size.width), radius = size.width, center = floor)
                // The mark is drawn on an 88 x 200 board, bleeds off the top and right edges and fades before the lists begin.
                val k = size.height * .92f / 200f
                withTransform({
                    translate(size.width - 44f * k, -size.height * .16f)
                    scale(k, k, Offset.Zero)
                }) {
                    drawPath(mark, Brush.verticalGradient(0f to Color(0xFF8FF0E6), .4f to Color(0xFF2FA79F), .66f to Color(0x332FA79F), 1f to Color.Transparent, startY = 0f, endY = 200f),
                        alpha = (.36f + .5f * glow) * presence)
                }
            },
        content = content
    )
}

/** Glass panel. [raised] is the top layer: denser, with a shadow. The rim is brightest on the side facing the S. */
@Composable
fun Glass(modifier: Modifier = Modifier, border: Color = C.Border, bg: Color = C.Card, radius: Dp = 16.dp, pad: Dp = 16.dp, raised: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    val rim = Brush.linearGradient(listOf(C.EdgeLit, border, Color(0x0AD6F5F2)), start = Offset(Float.POSITIVE_INFINITY, 0f), end = Offset(0f, Float.POSITIVE_INFINITY))
    Column(
        (if (raised) modifier.shadow(24.dp, shape) else modifier).clip(shape).background(if (raised) Color(0xE6152A2E) else bg).border(1.dp, rim, shape).padding(pad),
        content = content
    )
}

/** A thin rule between rows inside one panel. */
@Composable
fun Rule() { Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14D6F5F2))) }

@Composable
fun GradButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, height: Dp = 56.dp, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) .96f else 1f, label = "press")
    Row(
        modifier.scale(s).height(height).clip(RoundedCornerShape(8.dp))
            .background(if (enabled) C.grad else Brush.horizontalGradient(listOf(Color(0x33FFFFFF), Color(0x22FFFFFF))))
            .clickable(src, null, enabled = enabled, onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, tint = C.OnCyan, modifier = Modifier.size(20.dp)); Box(Modifier.size(8.dp)) }
        Text(text, color = if (enabled) C.OnCyan else C.Muted, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, color: Color = C.Cyan, onClick: () -> Unit) {
    Box(
        modifier.height(40.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, C.EdgeLit, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, selected: Boolean = false, color: Color = C.Soft, dot: Color? = null, onClick: (() -> Unit)? = null) {
    Row(
        modifier.height(32.dp).clip(CircleShape)
            .background(if (selected) C.Cyan else Color(0x0FD6F5F2))
            .border(1.dp, if (selected) C.Cyan else C.Border, CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Box(Modifier.size(8.dp)) }
        Text(text, color = if (selected) C.OnCyan else color, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun Bar(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x1FFFFFFF))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(C.grad))
    }
}

val Hero = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, color = C.Text, letterSpacing = (-1.2).sp)
val Title = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, color = C.Text, letterSpacing = (-.6).sp)
val H2 = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
val Lead = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, color = C.Soft)
val Body = TextStyle(fontSize = 14.sp, lineHeight = 24.sp, color = C.Soft)
val Small = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, color = C.Muted)

@Composable
fun Toggle(label: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = Body)
            if (sub != null) Text(sub, style = Small)
        }
        Box(Modifier.size(48.dp, 24.dp).clip(CircleShape).background(if (checked) C.Cyan else Color(0x2EFFFFFF)).padding(4.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(if (checked) C.OnCyan else Color.White))
        }
    }
}

@Composable
fun Thumb(kind: String, modifier: Modifier = Modifier) {
    val (tint, icon) = when (kind) {
        "video" -> C.Copper to Icons.Outlined.Movie
        "music" -> C.Cyan to Icons.Outlined.MusicNote
        "document" -> C.Blue to Icons.Outlined.Description
        "app" -> C.Green to Icons.Outlined.Apps
        "archive" -> C.Saffron to Icons.Outlined.Archive
        "image" -> C.Violet to Icons.Outlined.Image
        else -> C.Soft to Icons.Outlined.Folder
    }
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(tint.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
    }
}
