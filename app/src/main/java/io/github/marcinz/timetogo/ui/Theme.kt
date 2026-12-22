// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.marcinz.timetogo.R

val Pine: Color @Composable get() = colorResource(R.color.pine)
val Mint: Color @Composable get() = colorResource(R.color.mint)

@Composable
private fun lightPalette() = lightColorScheme(
    primary = colorResource(R.color.light_primary),
    onPrimary = Color.White,
    primaryContainer = colorResource(R.color.light_primary_container),
    onPrimaryContainer = colorResource(R.color.light_on_primary_container),
    secondary = colorResource(R.color.light_secondary),
    onSecondary = Color.White,
    secondaryContainer = colorResource(R.color.light_secondary_container),
    onSecondaryContainer = colorResource(R.color.light_on_secondary_container),
    background = colorResource(R.color.light_background),
    onBackground = colorResource(R.color.light_on_background),
    surface = colorResource(R.color.light_background),
    onSurface = colorResource(R.color.light_on_background),
    surfaceVariant = colorResource(R.color.light_surface_variant),
    onSurfaceVariant = colorResource(R.color.light_on_surface_variant),
    surfaceContainer = colorResource(R.color.light_surface_container),
    surfaceContainerHigh = colorResource(R.color.light_surface_variant),
    surfaceContainerLow = Color.White, surfaceContainerLowest = Color.White,
    surfaceContainerHighest = colorResource(R.color.light_surface_container_highest),
    outline = colorResource(R.color.light_outline),
    outlineVariant = colorResource(R.color.light_outline_variant),
    tertiaryContainer = colorResource(R.color.light_tertiary_container),
    onTertiaryContainer = colorResource(R.color.light_on_tertiary_container)
)
@Composable
private fun darkPalette() = darkColorScheme(
    primary = Mint, onPrimary = colorResource(R.color.dark_on_primary),
    primaryContainer = colorResource(R.color.dark_primary_container),
    onPrimaryContainer = colorResource(R.color.dark_on_primary_container),
    secondary = colorResource(R.color.dark_secondary),
    secondaryContainer = colorResource(R.color.dark_secondary_container),
    onSecondaryContainer = colorResource(R.color.dark_on_secondary_container),
    background = colorResource(R.color.dark_background),
    onBackground = colorResource(R.color.dark_on_background),
    surface = colorResource(R.color.dark_background),
    onSurface = colorResource(R.color.dark_on_background),
    surfaceVariant = colorResource(R.color.dark_surface_variant),
    onSurfaceVariant = colorResource(R.color.dark_on_surface_variant),
    surfaceContainerLow = colorResource(R.color.dark_surface_container_low),
    surfaceContainerLowest = colorResource(R.color.dark_surface_container_lowest),
    surfaceContainer = colorResource(R.color.dark_surface_container),
    surfaceContainerHigh = colorResource(R.color.dark_surface_container_high),
    surfaceContainerHighest = colorResource(R.color.dark_surface_container_highest),
    outline = colorResource(R.color.dark_outline),
    outlineVariant = colorResource(R.color.dark_outline_variant),
    tertiaryContainer = colorResource(R.color.dark_tertiary_container),
    onTertiaryContainer = colorResource(R.color.dark_on_tertiary_container)
)

@Composable
fun GoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val type = Typography()
    MaterialTheme(colorScheme = if (dark) darkPalette() else lightPalette(), typography = type.copy(
        titleLarge = type.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.55).sp),
        titleMedium = type.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = type.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.7).sp)
    ), content = content)
}
