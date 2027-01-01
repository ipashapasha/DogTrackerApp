package com.example.dogtracker.ui.theme

import androidx.compose.ui.graphics.Color

// Tokens from docs/design-handoff.md ("Дизайн-токены"). Light / dark pairs.

val BackgroundLight = Color(0xFFF5F5F2)
val BackgroundDark = Color(0xFF111214)

val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceDark = Color(0xFF1B1D21)

val SurfaceVariantLight = Color(0xFFE9E9E3)
val SurfaceVariantDark = Color(0xFF26292E)

val OnSurfaceLight = Color(0xFF15171A)
val OnSurfaceDark = Color(0xFFECEDEF)

val OnSurfaceVariantLight = Color(0xFF5B6068)
val OnSurfaceVariantDark = Color(0xFFA3A8B0)

val PrimaryLight = Color(0xFF3451D1)
val PrimaryDark = Color(0xFF8FA2FF)
val OnPrimaryLight = Color(0xFFFFFFFF)
val OnPrimaryDark = Color(0xFF111214)

val PrimaryContainerLight = Color(0xFFE6EAFB)
val PrimaryContainerDark = Color(0xFF26305E)

// "error" in the handoff means overdue.
val ErrorLight = Color(0xFFB4490E)
val ErrorDark = Color(0xFFF0955C)
val ErrorContainerLight = Color(0xFFFBEDE3)
val ErrorContainerDark = Color(0xFF4A2A17)

// Not part of the M3 scheme, exposed through ExtendedColors.
val PositiveLight = Color(0xFF2F7D4E)
val PositiveDark = Color(0xFF7FD39F)
val PositiveContainerLight = Color(0xFFE3F1E8)
val PositiveContainerDark = Color(0xFF1D3A28) // not in the handoff, picked to match

val OutlineVariantLight = Color(0xFFEDEDE8)
val OutlineVariantDark = Color(0xFF2E3137)

// Not in the handoff: border of round check buttons (screen 1).
val OutlineLight = Color(0xFFD3D3CD)
val OutlineDark = Color(0xFF4A4E55)

// Today calendar: a color per care category (docs/calendar.md), and the week/month toggle's track.
val CategoryMedsLight = Color(0xFF3451D1)
val CategoryMedsDark = Color(0xFF8FA2FF)
val CategoryCareLight = Color(0xFF1F7A6D)
val CategoryCareDark = Color(0xFF5CC2B1)
val CategoryVetLight = Color(0xFFB7791F)
val CategoryVetDark = Color(0xFFE3B25A)
val CategoryWeightLight = Color(0xFF7A4FC4)
val CategoryWeightDark = Color(0xFFB79BF0)
val SegmentedTrackLight = Color(0xFFF0F0EB)
