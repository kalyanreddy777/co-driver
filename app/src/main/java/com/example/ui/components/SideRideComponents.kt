package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RideLogEntity
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkCard
import com.example.ui.theme.DarkCardElevated
import com.example.ui.theme.InterFamily
import com.example.ui.theme.LimePrimary
import com.example.ui.theme.LimeSoftTint
import com.example.ui.theme.SoftPillBg
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorText
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningText
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextOnDarkMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

enum class RideStatusKind(val label: String) {
    BELOW_MINIMUM("BELOW MINIMUM"),
    WOULD_ACCEPT("WOULD ACCEPT"),
    TAP_ATTEMPTED("TAP ATTEMPTED"),
    ACCEPTED("ACCEPTED"),
    FAILED("FAILED"),
    EXPIRED("EXPIRED")
}

data class RideStatusStyle(
    val kind: RideStatusKind,
    val containerColor: Color,
    val textColor: Color
)

object RideStatusMapper {
    fun resolve(log: RideLogEntity): RideStatusStyle {
        val code = log.statusCode.trim().uppercase()
        val kind = when {
            log.accepted || code == "RIDE_CONFIRMED" || code == "AUTO_ACCEPTED" || code == "ACCEPTED" ->
                RideStatusKind.ACCEPTED
            code == "ACCEPT_ACTION_SENT" || code == "TAP_ATTEMPTED" ->
                RideStatusKind.TAP_ATTEMPTED
            code == "ELIGIBLE" || code == "DIAGNOSTIC_ELIGIBLE" || code == "WOULD_ACCEPT" || code == "SAFE_ALERT_MATCH" ->
                RideStatusKind.WOULD_ACCEPT
            code == "OFFER_EXPIRED" || code == "EXPIRED" ->
                RideStatusKind.EXPIRED
            code == "ACCEPT_FAILED" || code == "TAP_FAILED" || code == "FAILED" ->
                RideStatusKind.FAILED
            else ->
                RideStatusKind.BELOW_MINIMUM
        }
        return when (kind) {
            RideStatusKind.ACCEPTED -> RideStatusStyle(kind, LimePrimary, TextPrimary)
            RideStatusKind.WOULD_ACCEPT -> RideStatusStyle(kind, LimeSoftTint, TextPrimary)
            RideStatusKind.TAP_ATTEMPTED -> RideStatusStyle(kind, SoftPillBg, TextPrimary)
            RideStatusKind.FAILED -> RideStatusStyle(kind, StatusErrorBg, StatusErrorText)
            RideStatusKind.EXPIRED -> RideStatusStyle(kind, StatusWarningBg, StatusWarningText)
            RideStatusKind.BELOW_MINIMUM -> RideStatusStyle(kind, DarkCardElevated, TextOnDarkMuted)
        }
    }
}

@Composable
fun LivePulseDot(
    active: Boolean,
    modifier: Modifier = Modifier,
    activeColor: Color = LimePrimary,
    inactiveColor: Color = TextSecondary
) {
    val pulseScale = if (active) {
        val transition = rememberInfiniteTransition(label = "live_pulse")
        val animated by transition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.22f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_scale"
        )
        animated
    } else {
        1f
    }
    val color by animateColorAsState(
        targetValue = if (active) activeColor else inactiveColor,
        animationSpec = tween(220),
        label = "dot_color"
    )
    Box(
        modifier = modifier
            .size(9.dp)
            .scale(pulseScale)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun AnimatedCounterText(
    valueText: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = valueText,
        transitionSpec = {
            (fadeIn(animationSpec = tween(180)) + slideInVertically { it / 4 })
                .togetherWith(fadeOut(animationSpec = tween(140)) + slideOutVertically { -it / 4 })
                .using(SizeTransform(clip = false))
        },
        label = "animated_counter",
        modifier = modifier
    ) { target ->
        Text(
            text = target,
            fontFamily = InterFamily,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            lineHeight = fontSize * 1.15f,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun pressScaleModifier(
    onClick: () -> Unit
): Pair<Modifier, MutableInteractionSource> {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = tween(100),
        label = "press_scale"
    )
    return Pair(
        Modifier
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        interactionSource
    )
}

@Composable
fun MetricPillCard(
    valueText: String,
    label: String,
    subtitle: String? = null,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val container = if (isDark) DarkCard else CardWhite
    val border = if (isDark) DarkBorder else SubtleBorder
    val valueColor = if (isDark) LimePrimary else TextPrimary
    val labelColor = if (isDark) CardWhite.copy(alpha = 0.84f) else TextPrimary
    val subColor = if (isDark) TextOnDarkMuted else TextSecondary

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(1.dp, border),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDark) 2.dp else 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AnimatedCounterText(
                valueText = valueText,
                color = valueColor,
                fontSize = 26.sp
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 11.sp,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Dark circular scanner card connected strictly to live Accessibility/Engine running state.
 * Smoothly rotates when [engineRunning] is true; remains static and dim when stopped so it never wastes CPU.
 */
@Composable
fun DarkCircularScannerCard(
    engineRunning: Boolean,
    accessibilityGranted: Boolean,
    modifier: Modifier = Modifier
) {
    val sweepAngle = if (engineRunning) {
        val infiniteTransition = rememberInfiniteTransition(label = "scanner_rotation")
        val angle by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "scanner_angle"
        )
        angle
    } else {
        -45f
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = DarkCard),
        border = BorderStroke(1.dp, DarkBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(144.dp)
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val diameter = size.minDimension
                    val radius = diameter / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    val ringBaseColor = if (engineRunning) {
                        LimePrimary.copy(alpha = 0.16f)
                    } else {
                        Color(0xFF282E29)
                    }
                    val outerArcColor = if (engineRunning) {
                        LimePrimary
                    } else {
                        LimePrimary.copy(alpha = 0.22f)
                    }

                    // Four thin concentric rings with generous inset margin
                    listOf(0.96f, 0.74f, 0.52f, 0.30f).forEachIndexed { index, factor ->
                        drawCircle(
                            color = if (index == 0 && engineRunning) {
                                LimePrimary.copy(alpha = 0.24f)
                            } else {
                                ringBaseColor
                            },
                            radius = radius * factor,
                            center = center,
                            style = Stroke(width = 1.25.dp.toPx())
                        )
                    }

                    // Subtle rotating sweep sector when engine is active
                    if (engineRunning) {
                        rotate(degrees = sweepAngle, pivot = center) {
                            drawCircle(
                                brush = Brush.sweepGradient(
                                    0.0f to Color.Transparent,
                                    0.72f to Color.Transparent,
                                    0.92f to LimePrimary.copy(alpha = 0.14f),
                                    1.0f to LimePrimary.copy(alpha = 0.32f),
                                    center = center
                                ),
                                radius = radius * 0.94f,
                                center = center
                            )
                        }
                    }

                    // Prominent lime scanning arc
                    val arcInset = radius * 0.04f
                    val arcDiameter = (radius * 2f) - (arcInset * 2f)
                    drawArc(
                        color = outerArcColor,
                        startAngle = sweepAngle - 70f,
                        sweepAngle = 70f,
                        useCenter = false,
                        topLeft = Offset(center.x - arcDiameter / 2f, center.y - arcDiameter / 2f),
                        size = Size(arcDiameter, arcDiameter),
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    )

                    // Glowing center dot
                    if (engineRunning) {
                        drawCircle(
                            color = LimePrimary.copy(alpha = 0.28f),
                            radius = 12.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = LimePrimary,
                            radius = 5.5.dp.toPx(),
                            center = center
                        )
                    } else {
                        drawCircle(
                            color = Color(0xFF4F564E),
                            radius = 4.5.dp.toPx(),
                            center = center
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LivePulseDot(
                        active = engineRunning,
                        activeColor = LimePrimary,
                        inactiveColor = TextOnDarkMuted
                    )
                    Text(
                        text = "LIVE SCANNER",
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = if (engineRunning) LimePrimary else TextOnDarkMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Text(
                    text = if (!accessibilityGranted) {
                        "Enable Accessibility • Rapido · Uber · Ola"
                    } else {
                        "Rapido · Uber · Ola"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 12.sp,
                    color = TextOnDarkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
