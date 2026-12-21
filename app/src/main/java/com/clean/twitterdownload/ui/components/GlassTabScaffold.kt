// Adapted from ybblab/Jiumi (SPDX-License-Identifier: Apache-2.0)

package com.clean.twitterdownload.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.Ink
import com.clean.twitterdownload.ui.theme.LocalAppIsDark

enum class AppTab(val title: String, val icon: ImageVector) {
    DOWNLOAD("下载", AppIcons.Download),
    GALLERY("画廊", AppIcons.Gallery),
    SETTINGS("设置", AppIcons.Settings)
}

val LocalTabBarInset = compositionLocalOf { 0.dp }

@Composable
fun GlassTabScaffold(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    content: @Composable (AppTab) -> Unit
) {
    val backdrop = rememberGraphicsLayer()
    val density = LocalDensity.current
    val navBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CompositionLocalProvider(LocalTabBarInset provides BAR_HEIGHT + BAR_GAP * 2 + navBottom) {
            Box(
                Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(WindowInsets.navigationBars)
                    .drawWithContent {
                        backdrop.record { this@drawWithContent.drawContent() }
                        drawLayer(backdrop)
                    }
            ) {
                content(selected)
            }
        }
        GlassTabBar(
            selected = selected,
            onSelect = onSelect,
            backdrop = backdrop,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(vertical = BAR_GAP)
        )
    }
}

@Composable
private fun GlassTabBar(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    backdrop: GraphicsLayer,
    modifier: Modifier = Modifier
) {
    val dark = LocalAppIsDark.current
    val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val density = LocalDensity.current

    val blurPx = with(density) { 5.dp.toPx() }
    val bandPx = with(density) { 16.dp.toPx() }
    val bendPx = with(density) { 20.dp.toPx() }
    val marginPx = with(density) { 24.dp.toPx() }
    val frosted = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }

    val cachedGlass = remember {
        object {
            var width = -1f
            var height = -1f
            var margin = -1f
            var band = -1f
            var bend = -1f
            var blur = -1f
            var effect: RenderEffect? = null
        }
    }

    val tint = when {
        !blurs -> MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
        dark -> Color(0xFF1C1C1F).copy(alpha = 0.38f)
        else -> Color(0xFFF5F5F8).copy(alpha = 0.42f)
    }
    val vivid = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.6f) }) }

    val sheen = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.12f else 0.55f),
        0.45f to Color.White.copy(alpha = 0f),
        0.80f to Color.White.copy(alpha = 0f),
        1f to Color.White.copy(alpha = if (dark) 0.07f else 0.30f)
    )
    val rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = if (dark) 0.42f else 1f),
        0.35f to Color.White.copy(alpha = if (dark) 0.06f else 0.25f),
        0.65f to Color.White.copy(alpha = if (dark) 0.04f else 0.20f),
        1f to Color.White.copy(alpha = if (dark) 0.26f else 0.85f)
    )

    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val sink by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "barPress"
    )
    val haptics = LocalHapticFeedback.current

    BoxWithConstraints(
        modifier
            .graphicsLayer { scaleX = sink; scaleY = sink }
            .width(TAB_WIDTH * AppTab.entries.size + BAR_PADDING * 2)
            .height(BAR_HEIGHT)
            .shadow(
                elevation = if (dark) 14.dp else 22.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.6f else 0.10f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.7f else 0.20f)
            )
            .shadow(
                elevation = if (dark) 0.dp else 2.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.08f),
                spotColor = Color.Black.copy(alpha = 0.12f)
            )
            .border(0.5.dp, Color.Black.copy(alpha = if (dark) 0.55f else 0.08f), CircleShape)
            .padding(0.5.dp)
            .clip(CircleShape)
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawBehind {
                if (blurs) {
                    val m = marginPx
                    val effect = if (
                        cachedGlass.effect != null &&
                        cachedGlass.width == size.width &&
                        cachedGlass.height == size.height &&
                        cachedGlass.margin == m &&
                        cachedGlass.band == bandPx &&
                        cachedGlass.bend == bendPx &&
                        cachedGlass.blur == blurPx
                    ) {
                        cachedGlass.effect!!
                    } else {
                        (liquidGlassEffect(size.width, size.height, m, bandPx, bendPx, blurPx)
                            ?: BlurEffect(blurPx * 3, blurPx * 3, TileMode.Clamp)).also {
                            cachedGlass.width = size.width
                            cachedGlass.height = size.height
                            cachedGlass.margin = m
                            cachedGlass.band = bandPx
                            cachedGlass.bend = bendPx
                            cachedGlass.blur = blurPx
                            cachedGlass.effect = it
                        }
                    }
                    frosted.renderEffect = effect
                    frosted.colorFilter = vivid
                    frosted.topLeft = IntOffset(-m.toInt(), -m.toInt())
                    frosted.record(IntSize((size.width + 2 * m).toInt(), (size.height + 2 * m).toInt())) {
                        translate(m - origin.x, m - origin.y) { drawLayer(backdrop) }
                    }
                    drawLayer(frosted)
                }
                drawRect(tint)
                drawRect(sheen)
            }
            .border(1.dp, rim, CircleShape)
            .padding(BAR_PADDING)
            .selectableGroup()
    ) {
        val width = maxWidth / AppTab.entries.size
        var from by remember { mutableIntStateOf(selected.ordinal) }
        val forward = selected.ordinal >= from
        LaunchedEffect(selected) { from = selected.ordinal }

        val lead = spring<Dp>(dampingRatio = 0.82f, stiffness = 700f)
        val trail = spring<Dp>(dampingRatio = 0.72f, stiffness = 230f)
        val left by animateDpAsState(width * selected.ordinal, if (forward) trail else lead, label = "pillLeft")
        val right by animateDpAsState(width * (selected.ordinal + 1), if (forward) lead else trail, label = "pillRight")

        Box(
            Modifier
                .offset(x = left)
                .width((right - left).coerceAtLeast(0.dp))
                .fillMaxHeight()
                .clip(CircleShape)
                .background(if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.055f))
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.22f else 0.9f),
                            Color.White.copy(alpha = if (dark) 0.04f else 0.3f)
                        )
                    ),
                    shape = CircleShape
                )
        )

        Row(Modifier.fillMaxSize()) {
            AppTab.entries.forEach { tab ->
                val chosen = tab == selected
                val color by animateColorAsState(if (chosen) Ink.primary else Ink.secondary, label = "tabColor")
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .selectable(
                            selected = chosen,
                            role = Role.Tab,
                            interactionSource = press,
                            indication = null
                        ) {
                            if (!chosen) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(tab)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    val pop = remember { Animatable(1f) }
                    LaunchedEffect(chosen) {
                        if (chosen) {
                            pop.animateTo(1.16f, tween(90))
                            pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f))
                        }
                    }
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.title,
                        tint = color,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    )
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 11.sp),
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                        color = color,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

private val BAR_HEIGHT: Dp = 48.dp
private val BAR_GAP: Dp = 12.dp
private val BAR_PADDING: Dp = 4.dp
private val TAB_WIDTH: Dp = 74.dp
