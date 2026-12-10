package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class FinGlyphKind {
    FIN_SPARK,
    WALLET_3D,
    CHART_LINE,
    INVENTORY_CUBE,
    POS_TERMINAL,
    SHIELD_GUMMY,
    USERS_OUTLINE,
    CHECK_DONE,
    FAIL_ALERT
}

/**
 * Custom vector glyph renderer combining Lucide/Feather crisp outline strokes,
 * Meta-style rounded geometry, and Soft 3D / Gummy glossy pill containers.
 */
@Composable
fun FinGummyGlyphBadge(
    kind: FinGlyphKind,
    tint: Color = MaterialTheme.colorScheme.primary,
    secondaryTint: Color = MaterialTheme.colorScheme.secondary,
    badgeSize: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier = modifier
            .size(badgeSize)
            .shadow(elevation = 4.dp, shape = shape, ambientColor = tint.copy(alpha = 0.28f), spotColor = tint.copy(alpha = 0.32f))
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.24f),
                        secondaryTint.copy(alpha = 0.14f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.65f), tint.copy(alpha = 0.25f))
                ),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        FinOutlineVectorGlyph(
            kind = kind,
            color = tint,
            accentColor = secondaryTint,
            size = badgeSize * 0.54f
        )
    }
}

@Composable
fun FinOutlineVectorGlyph(
    kind: FinGlyphKind,
    color: Color,
    accentColor: Color = color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (kind) {
            FinGlyphKind.FIN_SPARK -> {
                val path = Path().apply {
                    moveTo(w * 0.5f, h * 0.08f)
                    quadraticTo(w * 0.55f, h * 0.45f, w * 0.92f, h * 0.5f)
                    quadraticTo(w * 0.55f, h * 0.55f, w * 0.5f, h * 0.92f)
                    quadraticTo(w * 0.45f, h * 0.55f, w * 0.08f, h * 0.5f)
                    quadraticTo(w * 0.45f, h * 0.45f, w * 0.5f, h * 0.08f)
                    close()
                }
                drawPath(path, brush = Brush.linearGradient(listOf(color, accentColor)))
                drawCircle(color = accentColor, radius = w * 0.09f, center = Offset(w * 0.82f, h * 0.2f))
            }

            FinGlyphKind.WALLET_3D -> {
                drawRoundRect(
                    color = color.copy(alpha = 0.2f),
                    topLeft = Offset(w * 0.1f, h * 0.24f),
                    size = Size(w * 0.8f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.1f, h * 0.24f),
                    size = Size(w * 0.8f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke
                )
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(w * 0.58f, h * 0.44f),
                    size = Size(w * 0.34f, h * 0.2f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
                )
                drawCircle(Color.White, radius = w * 0.045f, center = Offset(w * 0.7f, h * 0.54f))
            }

            FinGlyphKind.CHART_LINE -> {
                val line = Path().apply {
                    moveTo(w * 0.12f, h * 0.72f)
                    lineTo(w * 0.36f, h * 0.48f)
                    lineTo(w * 0.58f, h * 0.6f)
                    lineTo(w * 0.88f, h * 0.24f)
                }
                drawPath(line, color = color, style = stroke)
                val arrow = Path().apply {
                    moveTo(w * 0.68f, h * 0.24f)
                    lineTo(w * 0.88f, h * 0.24f)
                    lineTo(w * 0.88f, h * 0.44f)
                }
                drawPath(arrow, color = accentColor, style = stroke)
                drawLine(color.copy(alpha = 0.45f), Offset(w * 0.12f, h * 0.86f), Offset(w * 0.88f, h * 0.86f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }

            FinGlyphKind.INVENTORY_CUBE -> {
                val cube = Path().apply {
                    moveTo(w * 0.5f, h * 0.1f)
                    lineTo(w * 0.86f, h * 0.28f)
                    lineTo(w * 0.86f, h * 0.72f)
                    lineTo(w * 0.5f, h * 0.9f)
                    lineTo(w * 0.14f, h * 0.72f)
                    lineTo(w * 0.14f, h * 0.28f)
                    close()
                }
                drawPath(cube, color = color.copy(alpha = 0.15f))
                drawPath(cube, color = color, style = stroke)
                drawLine(color, Offset(w * 0.14f, h * 0.28f), Offset(w * 0.5f, h * 0.46f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.86f, h * 0.28f), Offset(w * 0.5f, h * 0.46f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(accentColor, Offset(w * 0.5f, h * 0.46f), Offset(w * 0.5f, h * 0.9f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }

            FinGlyphKind.POS_TERMINAL -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.2f, h * 0.14f),
                    size = Size(w * 0.6f, h * 0.74f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke
                )
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.35f),
                    topLeft = Offset(w * 0.3f, h * 0.24f),
                    size = Size(w * 0.4f, h * 0.22f),
                    cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
                )
                drawCircle(color, radius = w * 0.06f, center = Offset(w * 0.36f, h * 0.64f))
                drawCircle(color, radius = w * 0.06f, center = Offset(w * 0.5f, h * 0.64f))
                drawCircle(accentColor, radius = w * 0.06f, center = Offset(w * 0.64f, h * 0.64f))
            }

            FinGlyphKind.SHIELD_GUMMY -> {
                val shield = Path().apply {
                    moveTo(w * 0.5f, h * 0.1f)
                    lineTo(w * 0.84f, h * 0.24f)
                    quadraticTo(w * 0.84f, h * 0.68f, w * 0.5f, h * 0.9f)
                    quadraticTo(w * 0.16f, h * 0.68f, w * 0.16f, h * 0.24f)
                    close()
                }
                drawPath(shield, color = color.copy(alpha = 0.18f))
                drawPath(shield, color = color, style = stroke)
                val check = Path().apply {
                    moveTo(w * 0.34f, h * 0.5f)
                    lineTo(w * 0.46f, h * 0.62f)
                    lineTo(w * 0.68f, h * 0.38f)
                }
                drawPath(check, color = accentColor, style = stroke)
            }

            FinGlyphKind.USERS_OUTLINE -> {
                drawCircle(color, radius = w * 0.16f, center = Offset(w * 0.38f, h * 0.34f), style = stroke)
                val arc = Path().apply {
                    moveTo(w * 0.14f, h * 0.82f)
                    quadraticTo(w * 0.38f, h * 0.56f, w * 0.62f, h * 0.82f)
                }
                drawPath(arc, color = color, style = stroke)
                drawCircle(accentColor, radius = w * 0.12f, center = Offset(w * 0.7f, h * 0.38f), style = stroke)
                val arc2 = Path().apply {
                    moveTo(w * 0.64f, h * 0.62f)
                    quadraticTo(w * 0.8f, h * 0.66f, w * 0.88f, h * 0.82f)
                }
                drawPath(arc2, color = accentColor, style = stroke)
            }

            FinGlyphKind.CHECK_DONE -> {
                drawCircle(color.copy(alpha = 0.2f), radius = w * 0.42f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(color, radius = w * 0.42f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                val check = Path().apply {
                    moveTo(w * 0.32f, h * 0.52f)
                    lineTo(w * 0.45f, h * 0.65f)
                    lineTo(w * 0.7f, h * 0.37f)
                }
                drawPath(check, color = color, style = stroke)
            }

            FinGlyphKind.FAIL_ALERT -> {
                drawCircle(color.copy(alpha = 0.18f), radius = w * 0.42f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(color, radius = w * 0.42f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawLine(color, Offset(w * 0.36f, h * 0.36f), Offset(w * 0.64f, h * 0.64f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.64f, h * 0.36f), Offset(w * 0.36f, h * 0.64f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
        }
    }
}
