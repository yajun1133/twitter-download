package com.clean.twitterdownload.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object AppShapes {
    val CardRadius = 16.dp
    val Small = RoundedCornerShape(8.dp)
    val Control = RoundedCornerShape(10.dp)
    val Card = RoundedCornerShape(CardRadius)
    val Large = RoundedCornerShape(16.dp)
    val Sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
}

val AppMaterialShapes = Shapes(
    extraSmall = AppShapes.Control,
    small = AppShapes.Control,
    medium = AppShapes.Card,
    large = AppShapes.Large,
    extraLarge = RoundedCornerShape(24.dp)
)

object AppIconSize {
    val Leading = 18.dp
    val Action = 18.dp
    val Inline = 14.dp
}
