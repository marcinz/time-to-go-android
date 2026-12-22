// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date

val Pine = Color(0xFF104F3F)
val Mint = Color(0xFFB9F3D8)
val Sun = Color(0xFFFFD480)
val Soft = RoundedCornerShape(24.dp)

private val light = lightColorScheme(
    primary = Color(0xFF12634C), onPrimary = Color.White,
    primaryContainer = Color(0xFFC4F0DD), onPrimaryContainer = Color(0xFF074632),
    secondary = Color(0xFF485F56), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1EDDF), onSecondaryContainer = Color(0xFF124E3F),
    background = Color(0xFFF6F9F5), onBackground = Color(0xFF14271F),
    surface = Color(0xFFF6F9F5), onSurface = Color(0xFF14271F),
    surfaceVariant = Color(0xFFE7EFE8), onSurfaceVariant = Color(0xFF4A6258),
    surfaceContainer = Color(0xFFECF3EB), surfaceContainerHigh = Color(0xFFE7EFE8),
    surfaceContainerLow = Color.White, surfaceContainerLowest = Color.White,
    surfaceContainerHighest = Color(0xFFE1EBE4),
    outline = Color(0xFF6C8377), outlineVariant = Color(0xFFD4E0D8),
    tertiaryContainer = Color(0xFFFFEDC8), onTertiaryContainer = Color(0xFF634518)
)
private val night = darkColorScheme(
    primary = Mint, onPrimary = Color(0xFF003827),
    primaryContainer = Color(0xFF1F4F41), onPrimaryContainer = Color(0xFFC6F4DE),
    secondary = Color(0xFFB4CBBD), secondaryContainer = Color(0xFF274D3F),
    onSecondaryContainer = Color(0xFFD0F5DE),
    background = Color(0xFF101815), onBackground = Color(0xFFE0EEE5),
    surface = Color(0xFF101815), onSurface = Color(0xFFE0EEE5),
    surfaceVariant = Color(0xFF293D34), onSurfaceVariant = Color(0xFFB7CDC1),
    surfaceContainerLow = Color(0xFF19251F), surfaceContainerLowest = Color(0xFF121F19),
    surfaceContainer = Color(0xFF1F3027), surfaceContainerHigh = Color(0xFF25372E),
    surfaceContainerHighest = Color(0xFF304137), outline = Color(0xFF90A89A),
    outlineVariant = Color(0xFF344B40),
    tertiaryContainer = Color(0xFF4D3915), onTertiaryContainer = Color(0xFFFFE2A5)
)

@Composable
fun GoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val type = Typography()
    MaterialTheme(colorScheme = if (dark) night else light, typography = type.copy(
        titleLarge = type.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.55).sp),
        titleMedium = type.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = type.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.7).sp)
    ), content = content)
}

fun Context.clock(instant: Long): String = DateFormat.getTimeFormat(this).format(Date(instant))
fun localDate(instant: Long): LocalDate = Instant.ofEpochMilli(instant).atZone(ZoneId.systemDefault()).toLocalDate()
fun dayLabel(instant: Long, now: Long = System.currentTimeMillis()): String {
    val d = localDate(instant)
    return when (d) {
        localDate(now) -> "Today"
        localDate(now).plusDays(1) -> "Tomorrow"
        else -> d.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
    }
}
fun leadText(n: Int) = when {
    n == 0 -> "At start"
    n == 60 -> "1 hour early"
    n == 1440 -> "1 day early"
    n > 60 && n % 60 == 0 -> (n / 60).toString() + " hours early"
    else -> "$n min early"
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Detail(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun SheetCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, shape = Soft) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
fun Symbol(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
fun Advisory(text: String, onClick: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val inside: @Composable () -> Unit = {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (onClick != null) Icon(Icons.Rounded.ChevronRight, "Fix")
        }
    }
    if (onClick != null) Surface(onClick = onClick, shape = RoundedCornerShape(18.dp),
        color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer, content = inside)
    else Surface(shape = RoundedCornerShape(18.dp), color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer, content = inside)
}

// A small drawn horizon echoes the clock and arrow on the launcher icon.
@Composable
fun Horizon(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawCircle(Sun, w * .17f, Offset(w * .66f, h * .35f))
        drawPath(Path().apply {
            moveTo(0f, h)
            cubicTo(w * .26f, h * .68f, w * .55f, h * .04f, w, h * .55f)
            lineTo(w, h); lineTo(0f, h); close()
        }, Color(0xFF45987B))
        drawPath(Path().apply {
            moveTo(0f, h)
            cubicTo(w * .4f, h * .42f, w * .44f, h * .86f, w, h * .31f)
            lineTo(w, h); close()
        }, Color(0xFF87D5AE))
        drawPath(Path().apply {
            moveTo(w * .74f, h * 1.13f)
            cubicTo(w * .95f, h * .74f, w * .25f, h * .77f, w * .55f, h * .52f)
        }, Color(0xFFF4FBE1), style = Stroke(width = w * .046f, cap = StrokeCap.Round))
    }
}
