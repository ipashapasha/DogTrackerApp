package com.example.dogtracker.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Corner radii from the handoff: 12 icons and chips, 16 fields, 20 cards,
// 28 bottom sheets (top corners only), buttons fully rounded.
object DogShapes {
    val icon = RoundedCornerShape(12.dp)
    val chip = RoundedCornerShape(12.dp)
    val field = RoundedCornerShape(16.dp)
    val card = RoundedCornerShape(20.dp)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val button = CircleShape
}

// Mapped so M3 components pick the right radius by default:
// text fields use extraSmall, chips small, cards medium, bottom sheets extraLarge.
val Shapes = Shapes(
    extraSmall = DogShapes.field,
    small = DogShapes.chip,
    medium = DogShapes.card,
    large = DogShapes.card,
    extraLarge = RoundedCornerShape(28.dp),
)
