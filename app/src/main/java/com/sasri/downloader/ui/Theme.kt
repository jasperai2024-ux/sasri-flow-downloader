package com.sasri.downloader.ui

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

object C {
    val Navy = Color(0xFF0C0F33)
    val Navy2 = Color(0xFF0B1236)
    val Deep = Color(0xFF170F44)
    val Panel = Color(0xFF121849)
    val Cyan = Color(0xFF22D3EE)
    val Blue = Color(0xFF3B82F6)
    val CyanText = Color(0xFF5EEAF7)
    val Muted = Color(0xFFAEB7E0)
    val Text = Color(0xFFFFFFFF)
    val Soft = Color(0xFFDCE2FF)
    val Card = Color(0x0DFFFFFF)
    val Border = Color(0x428CA0FF)
    val Green = Color(0xFF34D399)
    val Mint = Color(0xFF6EE7B7)
    val Violet = Color(0xFFA78BFA)
    val Pink = Color(0xFFF0ABFC)
    val Red = Color(0xFFFB7185)
    val OnCyan = Color(0xFF06122E)
    val grad = Brush.horizontalGradient(listOf(Cyan, Blue))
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

/** Deep navy with the cyan and purple glows from the design. */
@Composable
fun Backdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(C.Navy2, C.Navy, C.Deep)))
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(Color(0x3322D3EE), Color.Transparent), center = Offset(size.width * .15f, 0f), radius = size.width * .9f), radius = size.width * .9f, center = Offset(size.width * .15f, 0f))
                drawCircle(Brush.radialGradient(listOf(Color(0x55C026D3), Color.Transparent), center = Offset(size.width, size.height), radius = size.width), radius = size.width, center = Offset(size.width, size.height))
            },
        content = content
    )
}

@Composable
fun Glass(modifier: Modifier = Modifier, border: Color = C.Border, bg: Color = C.Card, radius: Dp = 18.dp, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(radius)).background(bg).border(1.dp, border, RoundedCornerShape(radius)).padding(pad),
        content = content
    )
}

@Composable
fun GradButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, height: Dp = 52.dp, enabled: Boolean = true, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) .96f else 1f, label = "press")
    Row(
        modifier.scale(s).height(height).clip(RoundedCornerShape(14.dp))
            .background(if (enabled) C.grad else Brush.horizontalGradient(listOf(Color(0x33FFFFFF), Color(0x22FFFFFF))))
            .clickable(src, null, enabled = enabled, onClick = onClick).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, tint = C.OnCyan, modifier = Modifier.size(20.dp)); Box(Modifier.size(8.dp)) }
        Text(text, color = if (enabled) C.OnCyan else C.Muted, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, color: Color = C.Cyan, onClick: () -> Unit) {
    Box(
        modifier.height(40.dp).clip(RoundedCornerShape(12.dp)).border(1.5.dp, color, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, selected: Boolean = false, color: Color = C.Soft, dot: Color? = null, onClick: (() -> Unit)? = null) {
    Row(
        modifier.height(34.dp).clip(CircleShape)
            .background(if (selected) C.Cyan else Color(0x12FFFFFF))
            .border(1.dp, if (selected) C.Cyan else Color(0x388CA0FF), CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Box(Modifier.size(7.dp)) }
        Text(text, color = if (selected) C.OnCyan else color, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun Bar(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0x1FFFFFFF))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(6.dp).clip(CircleShape).background(C.grad))
    }
}

val Title = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = C.Text, letterSpacing = (-0.5).sp, lineHeight = 32.sp)
val H2 = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.Text)
val Eyebrow = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = C.CyanText, letterSpacing = 1.6.sp)
val Body = TextStyle(fontSize = 14.sp, color = C.Soft)
val Small = TextStyle(fontSize = 12.sp, color = C.Muted)

@Composable
fun Toggle(label: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = Body)
            if (sub != null) Text(sub, style = Small)
        }
        Box(Modifier.size(44.dp, 26.dp).clip(CircleShape).background(if (checked) C.Cyan else Color(0x2EFFFFFF)).padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
fun Thumb(kind: String, modifier: Modifier = Modifier) {
    val g = when (kind) {
        "video" -> listOf(Color(0xFFF59E0B), Color(0xFFEC4899), Color(0xFF6D28D9))
        "music" -> listOf(Color(0xFF0EA5E9), C.Cyan, Color(0xFF10B981))
        "document" -> listOf(Color(0xFF334155), Color(0xFF1E293B))
        "app" -> listOf(Color(0xFF34D399), Color(0xFF0E7490))
        "archive" -> listOf(Color(0xFF6D28D9), Color(0xFFC026D3))
        "image" -> listOf(Color(0xFF7DD3FC), Color(0xFFC7D2FE), Color(0xFFFBCFE8))
        else -> listOf(Color(0xFFEA580C), Color(0xFFF59E0B))
    }
    Surface(modifier, shape = RoundedCornerShape(10.dp), color = Color.Transparent, border = BorderStroke(0.dp, Color.Transparent)) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(g)))
    }
}
