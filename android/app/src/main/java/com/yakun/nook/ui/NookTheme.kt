package com.yakun.nook.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yakun.nook.R

@Immutable
internal data class NookStyle(
    val id: String,
    val name: String,
    val background: Color,
    val surface: Color,
    val line: Color,
    val download: Color,
    val upload: Color,
    val quota: Color,
    val quotaText: Color,
    val segmentedBar: Boolean,
    val showGuides: Boolean,
    @DrawableRes val wallpaper: Int? = null,
) {
    val colors = darkColorScheme(
        primary = line,
        primaryContainer = line.copy(alpha = 0.15f),
        onPrimaryContainer = line,
        surfaceContainer = if (showGuides) Color(0xFF192426) else Color(0xFF132753),
        outlineVariant = line.copy(alpha = 0.26f),
        error = Color(0xFFFFA39E),
        onPrimary = background,
        background = background,
        surface = surface,
        onSurface = Color(0xFFF9F9FB),
        onSurfaceVariant = if (showGuides) Color(0xFFCACACF) else Color(0xFFE0EAFF),
        outline = Color.White.copy(alpha = 0.24f),
    )
}

private val mint = Color(0xFF70F6A3)
private val apricot = Color(0xFFFFC996)
internal val themes = listOf(
    NookStyle(
        id = "midnight",
        name = "暗夜",
        background = Color(0xFF0C0C0E),
        surface = Color(0xFF1B1B1F),
        line = mint,
        download = mint,
        upload = Color(0xFFB3BAFF),
        quota = mint,
        quotaText = Color(0xFFF9F9FB),
        segmentedBar = true,
        showGuides = true,
    ),
    NookStyle(
        id = "twilight",
        name = "暮色",
        background = Color(0xFF10204C),
        surface = Color(0xFF1C305D),
        line = Color(0xFFAAE7FF),
        download = Color(0xFFB7BFFF),
        upload = apricot,
        quota = apricot,
        quotaText = Color(0xFFFFE3C1),
        segmentedBar = false,
        showGuides = false,
        wallpaper = R.drawable.nook_twilight,
    ),
)

internal val LocalStyle = staticCompositionLocalOf<NookStyle> { error("NookTheme is missing") }

@Composable
internal fun NookTheme(id: String, content: @Composable () -> Unit) {
    val style = themes.single { it.id == id }
    CompositionLocalProvider(LocalStyle provides style) {
        MaterialTheme(colorScheme = style.colors) {
            CompositionLocalProvider(LocalIndication provides ripple(color = style.line)) {
                Backdrop(style, Modifier.fillMaxSize(), content)
            }
        }
    }
}

@Composable
internal fun Backdrop(style: NookStyle, modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier.background(style.background)) {
        style.wallpaper?.let { Image(painterResource(it), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        content()
    }
}

internal val numberStyle = TextStyle(
    fontFeatureSettings = "tnum",
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

@Composable
internal fun Label(
    text: String,
    size: Int,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Text(
        text = text,
        modifier = modifier,
        fontSize = size.sp,
        color = color,
        fontWeight = weight,
        style = numberStyle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun Symbol(
    @DrawableRes drawable: Int,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    description: String? = null,
) {
    Icon(painterResource(drawable), description, modifier.size(size), tint = color)
}
