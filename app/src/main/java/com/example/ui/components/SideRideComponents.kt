package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.RideLogEntity
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DarkBorder
import com.example.ui.theme.DarkCard
import com.example.ui.theme.DarkCardElevated
import com.example.ui.theme.JetBrainsMonoFamily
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
            log.accepted || code == "AUTO_ACCEPTED" || code == "ACCEPTED" ->
                RideStatusKind.ACCEPTED
            code == "DIAGNOSTIC_ELIGIBLE" || code == "WOULD_ACCEPT" || code == "SAFE_ALERT_MATCH" ->
                RideStatusKind.WOULD_ACCEPT
            code == "TAP_ATTEMPTED" ->
                RideStatusKind.TAP_ATTEMPTED
            code == "OFFER_EXPIRED" || code == "EXPIRED" ->
                RideStatusKind.EXPIRED
            code == "TAP_FAILED" || code == "FAILED" ->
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
    val transition = rememberInfiniteTransition(label = "live_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val color by animateColorAsState(
        targetValue = if (active) activeColor else inactiveColor,
        animationSpec = tween(220),
        label = "dot_color"
    )
    Box(
        modifier = modifier
            .size(10.dp)
            .scale(if (active) pulseScale else 1f)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun AnimatedCounterText(
    valueText: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    useMonospace: Boolean = false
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
            fontFamily = if (useMonospace) JetBrainsMonoFamily else MaterialTheme.typography.headlineMedium.fontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = fontSize,
            color = color,
            maxLines = 1,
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
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(110),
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
    modifier: Modifier = Modifier,
    valueTag: String? = null
) {
    val container = if (isDark) DarkCard else SoftPillBg
    val border = if (isDark) DarkBorder else SubtleBorder
    val valueColor = if (isDark) LimePrimary else TextPrimary
    val labelColor = if (isDark) CardWhite.copy(alpha = 0.72f) else TextSecondary

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(1.dp, border),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDark) 2.dp else 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AnimatedCounterText(
                valueText = valueText,
                color = valueColor,
                fontSize = 26.sp,
                modifier = Modifier.let { if (valueTag != null) it else it }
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
                    style = MaterialTheme.typography.bodyMedium,
                    fontSize = 11.sp,
                    color = if (isDark) TextOnDarkMuted else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun FloatingDarkStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlightLime: Boolean = true
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = DarkCardElevated.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontSize = 10.sp,
                color = TextOnDarkMuted,
                maxLines = 1
            )
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = if (highlightLime) LimePrimary else CardWhite,
                maxLines = 1
            )
        }
    }
}

/**
 * Dark rounded route-style status card inspired by the visual reference.
 * Purely declarative vector background representing live SIdeRIde status — does not use fake GPS or Maps SDKs.
 */
@Composable
fun DarkRouteHeroCard(
    engineRunning: Boolean,
    accessibilityGranted: Boolean,
    activePlatformLabel: String,
    todayAcceptedCount: Int,
    todayProfitRupees: Int,
    minFareRupees: Int,
    actionButtonText: String,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(236.dp),
        shape = RoundedCornerShape(28.dp),
        color = DarkCard,
        shadowElevation = 4.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Minimalist monochrome street-grid vector texture + lime route motif
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val majorRoadColor = Color(0xFF1E2420)
                val minorGridColor = Color(0xFF171C18)

                // Minor urban grid blocks
                val cols = 9
                val rows = 6
                for (c in 1 until cols) {
                    val x = (w / cols) * c
                    drawLine(
                        color = minorGridColor,
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                for (r in 1 until rows) {
                    val y = (h / rows) * r
                    drawLine(
                        color = minorGridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Subtle diagonal/cross arterial lines like a dark city map
                drawLine(
                    color = majorRoadColor,
                    start = Offset(w * 0.08f, h * 0.15f),
                    end = Offset(w * 0.88f, h * 0.88f),
                    strokeWidth = 2.5.dp.toPx()
                )
                drawLine(
                    color = majorRoadColor,
                    start = Offset(w * 0.18f, h * 0.92f),
                    end = Offset(w * 0.92f, h * 0.22f),
                    strokeWidth = 2.5.dp.toPx()
                )
                drawLine(
                    color = majorRoadColor,
                    start = Offset(0f, h * 0.56f),
                    end = Offset(w, h * 0.56f),
                    strokeWidth = 3.dp.toPx()
                )

                // Lime route path mirroring the reference card's clean L-bend polyline
                val startPt = Offset(w * 0.22f, h * 0.58f)
                val cornerPt = Offset(w * 0.68f, h * 0.58f)
                val endPt = Offset(w * 0.72f, h * 0.36f)
                val routePath = Path().apply {
                    moveTo(startPt.x, startPt.y)
                    lineTo(cornerPt.x - 18f, cornerPt.y)
                    quadraticTo(cornerPt.x + 8f, cornerPt.y, endPt.x, cornerPt.y - 18f)
                    lineTo(endPt.x, endPt.y)
                }

                // Soft glow under the lime route
                drawPath(
                    path = routePath,
                    color = LimePrimary.copy(alpha = if (engineRunning) 0.22f else 0.10f),
                    style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = routePath,
                    color = if (engineRunning) LimePrimary else LimePrimary.copy(alpha = 0.65f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Origin white dot
                drawCircle(
                    color = CardWhite,
                    radius = 4.dp.toPx(),
                    center = startPt
                )

                // Target lime marker pin with dark center
                drawCircle(
                    color = LimePrimary.copy(alpha = 0.24f),
                    radius = 20.dp.toPx(),
                    center = endPt
                )
                drawCircle(
                    color = LimePrimary,
                    radius = 12.dp.toPx(),
                    center = endPt
                )
                drawCircle(
                    color = DarkCard,
                    radius = 4.5.dp.toPx(),
                    center = endPt
                )
            }

            // Top row: Live engine chip + floating dark stat chips with lime numbers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
                    .align(Alignment.TopStart),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = DarkCardElevated.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, DarkBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        LivePulseDot(active = engineRunning)
                        Text(
                            text = when {
                                !accessibilityGranted -> "SETUP NEEDED"
                                engineRunning -> "LIVE • $activePlatformLabel"
                                else -> "STANDBY • $activePlatformLabel"
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = CardWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                FloatingDarkStatChip(
                    label = "MIN FARE",
                    value = "₹$minFareRupees"
                )
            }

            // Middle-left origin label & marker status
            Text(
                text = if (engineRunning) "Scanning offers" else "Engine paused",
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 11.sp,
                color = CardWhite.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 26.dp, top = 8.dp)
            )

            // Bottom floating dark stat chips + crisp white pill button matching reference
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
                    .align(Alignment.BottomStart),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FloatingDarkStatChip(
                        label = "ACCEPTED",
                        value = "$todayAcceptedCount"
                    )
                    FloatingDarkStatChip(
                        label = "EARNINGS",
                        value = "₹$todayProfitRupees"
                    )
                }

                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onActionClick),
                    shape = RoundedCornerShape(50),
                    color = CardWhite,
                    shadowElevation = 3.dp
                ) {
                    Text(
                        text = actionButtonText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 11.dp)
                    )
                }
            }
        }
    }
}
