// Adapted from ybblab/Jiumi (SPDX-License-Identifier: Apache-2.0)

package com.clean.twitterdownload.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.clean.twitterdownload.ui.icons.AppIcons
import com.clean.twitterdownload.ui.theme.AppIconSize
import com.clean.twitterdownload.ui.theme.AppShapes
import com.clean.twitterdownload.ui.theme.Ink
import com.clean.twitterdownload.ui.theme.LocalAppIsDark
import com.clean.twitterdownload.ui.theme.StatusSuccess
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

const val LEADING_SIZE = 32
val PageTopGap: Dp = 8.dp
private val BAR_TITLE_HEIGHT: Dp = 52.dp

@Composable
fun HidingTopBar(
    title: String,
    scrolled: Boolean,
    trailing: (@Composable () -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
    pinned: Boolean = false,
    content: @Composable (top: Dp) -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var height by remember { mutableIntStateOf(0) }
    var offset by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val awayFromTop by rememberUpdatedState(scrolled)

    fun settle(to: Float) {
        settling?.cancel()
        settling = scope.launch {
            animate(offset, to, animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f)) { v, _ ->
                offset = v
            }
        }
    }

    LaunchedEffect(scrolled) {
        if (!scrolled) {
            settling?.cancel()
            offset = 0f
        }
    }

    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (height > 0 && available.y != 0f) {
                    settling?.cancel()
                    offset = (offset + available.y).coerceIn(-height.toFloat(), 0f)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!awayFromTop) settle(0f)
                else if (offset != 0f && offset != -height.toFloat()) {
                    settle(if (offset < -height / 2f) -height.toFloat() else 0f)
                }
                return Velocity.Zero
            }
        }
    }

    val topDp = with(density) { height.toDp() }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .clipToBounds()
            .then(if (pinned) Modifier else Modifier.nestedScroll(connection))
    ) {
        content(topDp)
        Column(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { height = it.height }
                .graphicsLayer { translationY = if (scrolled) offset else 0f }
                .background(MaterialTheme.colorScheme.background)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = BAR_TITLE_HEIGHT)
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                trailing?.invoke()
            }
            extra?.invoke(this)
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (scrolled) 1f else 0f)
            )
        }
        if (scrolled && offset < 0f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { settle(0f) }
            )
        }
    }
}

@Composable
fun GroupTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Ink.secondary,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

@Composable
fun FlatCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(vertical = 4.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun InsetDivider(start: Dp = 60.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = start, end = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
fun IconTile(icon: ImageVector) {
    Surface(
        modifier = Modifier.size(LEADING_SIZE.dp),
        shape = AppShapes.Control,
        color = Ink.fill
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(AppIconSize.Leading)
            )
        }
    }
}

@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = 50.dp,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = minHeight)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        trailing()
    }
}

@Composable
fun Chevron() {
    Spacer(Modifier.width(6.dp))
    Icon(
        imageVector = AppIcons.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(AppIconSize.Inline)
    )
}

@Composable
fun TrailingValue(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .widthIn(max = 144.dp)
            .padding(start = 8.dp)
    )
}

@Composable
fun StatusBadge(text: String, color: Color) {
    Surface(shape = AppShapes.Small, color = color.copy(alpha = 0.12f)) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
fun CompactSwitch(checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Box(Modifier.size(width = 40.dp, height = 24.dp), contentAlignment = Alignment.Center) {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                modifier = Modifier
                    .requiredSize(width = 52.dp, height = 32.dp)
                    .scale(0.75f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.surface,
                    checkedTrackColor = MaterialTheme.colorScheme.onSurface,
                    uncheckedThumbColor = MaterialTheme.colorScheme.surface,
                    uncheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@Composable
fun SegmentedControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = LocalAppIsDark.current
    val thumb = if (dark) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceBright
    Box(
        modifier
            .clip(SegmentTrack)
            .background(Ink.track)
            .padding(3.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth / options.size.coerceAtLeast(1)
            val x by animateDpAsState(
                targetValue = width * selected,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
                label = "segment"
            )
            Box(
                Modifier
                    .offset(x = x)
                    .width(width)
                    .height(SEGMENT_HEIGHT)
                    .shadow(
                        elevation = if (dark) 0.dp else 3.dp,
                        shape = SegmentThumb,
                        ambientColor = Color.Black.copy(alpha = 0.10f),
                        spotColor = Color.Black.copy(alpha = 0.14f)
                    )
                    .background(thumb, SegmentThumb)
            )
            Row(Modifier.fillMaxWidth().height(SEGMENT_HEIGHT)) {
                options.forEachIndexed { index, label ->
                    val chosen = index == selected
                    val color by animateColorAsState(if (chosen) Ink.primary else Ink.secondary, label = "segmentLabel")
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(SegmentThumb)
                            .selectable(
                                selected = chosen,
                                role = Role.Tab,
                                interactionSource = null,
                                indication = null
                            ) { onSelect(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                            color = color,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

private val SEGMENT_HEIGHT = 28.dp
private val SegmentTrack = RoundedCornerShape(10.dp)
private val SegmentThumb = RoundedCornerShape(8.dp)

@Composable
fun PrimaryGraphiteButton(
    text: String,
    busy: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        shape = AppShapes.Large,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onSurface,
            contentColor = MaterialTheme.colorScheme.surface,
            disabledContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
            disabledContentColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.surface
            )
        } else {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun PillButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Ink.fill
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun ChoiceCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
    trailingText: String? = null
) {
    val edge by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
        label = "choiceEdge"
    )
    Surface(
        shape = AppShapes.Control,
        color = Ink.fill,
        border = BorderStroke(1.5.dp, edge),
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.Control)
            .selectable(selected = selected, role = Role.Checkbox, onClick = onSelect)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(if (selected) StatusSuccess else Ink.tertiary.copy(alpha = 0.35f), CircleShape)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.primary)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Ink.secondary,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            if (trailingText != null) {
                Text(trailingText, style = MaterialTheme.typography.labelMedium, color = Ink.secondary)
            }
        }
    }
}
