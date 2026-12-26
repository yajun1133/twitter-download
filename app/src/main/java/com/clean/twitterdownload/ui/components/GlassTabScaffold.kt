// Adapted from ybblab/Jiumi (SPDX-License-Identifier: Apache-2.0)

package com.clean.twitterdownload.ui.components

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.Ink
import com.clean.twitterdownload.ui.theme.LocalAppIsDark
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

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

    var isBarPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selected.ordinal) }
    LaunchedEffect(selected, isDragging) {
        if (!isDragging) hoveredIndex = selected.ordinal
    }

    val sink by animateFloatAsState(
        targetValue = when {
            isDragging -> 0.985f
            isBarPressed -> 0.97f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "barPress"
    )
    val haptics = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)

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
        val tabs = AppTab.entries
        val tabCount = tabs.size
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val tabWidthPx = totalWidthPx / tabCount
        val maxLeftPx = (totalWidthPx - tabWidthPx).coerceAtLeast(0f)

        val pillLeft = remember { Animatable(selected.ordinal * tabWidthPx) }
        val pillRight = remember { Animatable((selected.ordinal + 1) * tabWidthPx) }
        var initialized by remember { mutableStateOf(false) }
        var lastSettledIndex by remember { mutableIntStateOf(selected.ordinal) }

        LaunchedEffect(tabWidthPx) {
            if (!initialized && tabWidthPx > 0f) {
                pillLeft.snapTo(selected.ordinal * tabWidthPx)
                pillRight.snapTo((selected.ordinal + 1) * tabWidthPx)
                initialized = true
            }
        }

        // 非拖动状态（轻点切换或松手吸附）使用水滴前沿/后沿弹性动画
        LaunchedEffect(selected, isDragging, tabWidthPx) {
            if (!initialized || isDragging || tabWidthPx <= 0f) return@LaunchedEffect
            val targetLeft = selected.ordinal * tabWidthPx
            val targetRight = (selected.ordinal + 1) * tabWidthPx
            val forward = selected.ordinal >= lastSettledIndex
            lastSettledIndex = selected.ordinal

            val lead = spring<Float>(dampingRatio = 0.82f, stiffness = 700f)
            val trail = spring<Float>(dampingRatio = 0.72f, stiffness = 230f)
            launch { pillLeft.animateTo(targetLeft, if (forward) trail else lead) }
            launch { pillRight.animateTo(targetRight, if (forward) lead else trail) }
        }

        val pillScaleX by animateFloatAsState(
            targetValue = if (isDragging) 1.03f else 1f,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
            label = "pillScaleX"
        )
        val pillScaleY by animateFloatAsState(
            targetValue = if (isDragging) 1.07f else 1f,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
            label = "pillScaleY"
        )
        val pillFillAlpha by animateFloatAsState(
            targetValue = when {
                dark && isDragging -> 0.21f
                dark -> 0.14f
                isDragging -> 0.095f
                else -> 0.055f
            },
            animationSpec = tween(140),
            label = "pillAlpha"
        )

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(tabCount, totalWidthPx) {
                    if (tabWidthPx <= 0f) return@pointerInput
                    val dragThresholdPx = (viewConfig.touchSlop * 0.5f).coerceAtLeast(10f)
                    val longPressTimeoutMs = 180L
                    val overscrollLimitPx = tabWidthPx * 0.08f

                    fun applyRubberBand(rawLeft: Float): Float = when {
                        rawLeft < 0f -> (rawLeft * 0.14f).coerceAtLeast(-overscrollLimitPx)
                        rawLeft > maxLeftPx -> (maxLeftPx + (rawLeft - maxLeftPx) * 0.14f)
                            .coerceAtMost(maxLeftPx + overscrollLimitPx)
                        else -> rawLeft
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        isBarPressed = true
                        val downX = down.position.x
                        val downTime = System.currentTimeMillis()

                        // 若手指落在当前选中胶囊内，保持相对抓握偏移以实现 1:1 零跳变拖动；
                        // 若落在其他 Tab 上，长按或开始拖动时让胶囊顺滑居中跟手。
                        val currentLeft = pillLeft.value
                        val currentRight = pillRight.value
                        val grabOffset = if (downX in currentLeft..currentRight) {
                            downX - currentLeft
                        } else {
                            tabWidthPx * 0.5f
                        }

                        var dragging = false
                        var currentHover = currentSelected.ordinal

                        fun updateDraggedPill(fingerX: Float, smoothGlide: Boolean) {
                            val targetLeft = applyRubberBand(fingerX - grabOffset)
                            val targetRight = targetLeft + tabWidthPx
                            val center = targetLeft + tabWidthPx * 0.5f
                            val nextIndex = (center / tabWidthPx).toInt().coerceIn(0, tabCount - 1)
                            if (nextIndex != currentHover) {
                                currentHover = nextIndex
                                hoveredIndex = nextIndex
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            scope.launch {
                                if (smoothGlide) {
                                    val glide = spring<Float>(dampingRatio = 0.85f, stiffness = 1400f)
                                    launch { pillLeft.animateTo(targetLeft, glide) }
                                    launch { pillRight.animateTo(targetRight, glide) }
                                } else {
                                    pillLeft.snapTo(targetLeft)
                                    pillRight.snapTo(targetRight)
                                }
                            }
                        }

                        try {
                            while (true) {
                                if (!dragging) {
                                    val elapsed = System.currentTimeMillis() - downTime
                                    val remaining = (longPressTimeoutMs - elapsed).coerceAtLeast(1L)
                                    val event = withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                    if (event == null) {
                                        // 长按达到阈值，进入跟手拖动状态并给出微震动提示
                                        dragging = true
                                        isDragging = true
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        updateDraggedPill(downX, smoothGlide = true)
                                        continue
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: break
                                    if (!change.pressed) {
                                        // 普通轻点切换 Tab
                                        val tappedIndex = (change.position.x / tabWidthPx)
                                            .toInt()
                                            .coerceIn(0, tabCount - 1)
                                        val targetTab = tabs[tappedIndex]
                                        if (targetTab != currentSelected) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            currentOnSelect(targetTab)
                                        }
                                        break
                                    }
                                    if (abs(change.position.x - downX) >= dragThresholdPx) {
                                        // 横向滑动超过阈值，直接进入跟手拖动状态
                                        dragging = true
                                        isDragging = true
                                        change.consume()
                                        updateDraggedPill(change.position.x, smoothGlide = false)
                                    }
                                } else {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: break
                                    if (!change.pressed) {
                                        // 松手：切换到当前悬浮所在的 Tab，由 LaunchedEffect 弹性吸附
                                        val finalTab = tabs[currentHover]
                                        if (finalTab != currentSelected) {
                                            currentOnSelect(finalTab)
                                        }
                                        break
                                    }
                                    if (change.positionChange() != Offset.Zero) {
                                        change.consume()
                                        updateDraggedPill(change.position.x, smoothGlide = false)
                                    }
                                }
                            }
                        } finally {
                            isBarPressed = false
                            isDragging = false
                        }
                    }
                }
        ) {
            val pillLeftPx = pillLeft.value
            val pillWidthDp = with(density) { (pillRight.value - pillLeftPx).coerceAtLeast(0f).toDp() }

            Box(
                Modifier
                    .offset { IntOffset(pillLeftPx.roundToInt(), 0) }
                    .width(pillWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = pillScaleX
                        scaleY = pillScaleY
                    }
                    .clip(CircleShape)
                    .background(if (dark) Color.White.copy(alpha = pillFillAlpha) else Color.Black.copy(alpha = pillFillAlpha))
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
                tabs.forEach { tab ->
                    val activeIndex = if (isDragging) hoveredIndex else selected.ordinal
                    val highlighted = tab.ordinal == activeIndex
                    val chosen = tab == selected
                    val color by animateColorAsState(
                        if (highlighted) Ink.primary else Ink.secondary,
                        label = "tabColor"
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .semantics {
                                role = Role.Tab
                                this.selected = chosen
                                onClick {
                                    if (!chosen) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    onSelect(tab)
                                    true
                                }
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
                            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                            color = color,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

private val BAR_HEIGHT: Dp = 48.dp
private val BAR_GAP: Dp = 12.dp
private val BAR_PADDING: Dp = 4.dp
private val TAB_WIDTH: Dp = 74.dp
