package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.radar.RadarTarget
import com.example.radar.SignalSource
import com.example.ui.theme.RadarBleRed
import com.example.ui.theme.RadarBleRedGlow
import com.example.ui.theme.RadarGreen
import com.example.ui.theme.RadarGreenDim
import com.example.ui.theme.RadarGreenGrid
import com.example.ui.theme.RadarGreenSubtle
import com.example.ui.theme.RadarOutline
import com.example.ui.theme.RadarScopeCenter
import com.example.ui.theme.RadarScopeEdge
import com.example.ui.theme.RadarSurfacePanel
import com.example.ui.theme.RadarTextMuted
import com.example.ui.theme.RadarTextSecondary
import com.example.ui.theme.RadarWifiYellow
import com.example.ui.theme.RadarWifiYellowGlow
import com.example.ui.theme.TacticalMonoFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RadarScope(
    targets: List<RadarTarget>,
    selectedTargetId: String?,
    isScanning: Boolean,
    onTargetSelected: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val radarCd = stringResource(R.string.radar_scope_cd)

    val sweepTransition = rememberInfiniteTransition(label = "radar_sweep")
    val animatedAngle by sweepTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )
    val pulsePhase by sweepTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_phase"
    )

    var idleAngle by remember { mutableFloatStateOf(42f) }
    val sweepAngle = if (isScanning) {
        idleAngle = animatedAngle
        animatedAngle
    } else {
        idleAngle
    }

    val ringLabels = remember { listOf("-35", "-55", "-75", "-95") }
    val ringStyle = remember {
        TextStyle(
            color = RadarGreen.copy(alpha = 0.55f),
            fontFamily = TacticalMonoFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium
        )
    }
    val cardinalStyle = remember {
        TextStyle(
            color = RadarGreen.copy(alpha = 0.85f),
            fontFamily = TacticalMonoFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
    val blipLabelStyle = remember {
        TextStyle(
            color = Color(0xFFEAFBF0),
            fontFamily = TacticalMonoFamily,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = radarCd }
            .testTag("radar_scope"),
        contentAlignment = Alignment.Center
    ) {
        val scopeSize = min(maxWidth, maxHeight)

        // Subtle corner HUD overlays
        HudBadge(
            text = "RNG -30..-100 dBm",
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 6.dp, start = 6.dp)
        )
        HudBadge(
            text = "AZM ${((sweepAngle.roundToInt() % 360) + 360) % 360}°".padStart(8, ' '),
            accentColor = if (isScanning) RadarGreen else RadarTextSecondary,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 6.dp)
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 6.dp, start = 6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(RadarSurfacePanel.copy(alpha = 0.78f))
                .border(1.dp, RadarOutline, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendDot(color = RadarBleRed, label = stringResource(R.string.radar_legend_ble))
            LegendDot(color = RadarWifiYellow, label = stringResource(R.string.radar_legend_wifi))
        }
        HudBadge(
            text = "${targets.size} TRK",
            accentColor = if (targets.isNotEmpty()) RadarGreen else RadarTextMuted,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 6.dp, end = 6.dp)
        )

        Box(
            modifier = Modifier.size(scopeSize),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(targets) {
                        detectTapGestures { tapOffset ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val outerRadius = (minOf(size.width, size.height) / 2f) * 0.84f
                            val hitRadiusPx = 28.dp.toPx()

                            val nearest = targets.minByOrNull { target ->
                                val rad = (target.azimuthDegrees - 90f) * (PI / 180.0)
                                val dist = outerRadius * target.normalizedDistance
                                val tx = cx + (cos(rad) * dist).toFloat()
                                val ty = cy + (sin(rad) * dist).toFloat()
                                hypot(tapOffset.x - tx, tapOffset.y - ty)
                            }

                            if (nearest != null) {
                                val rad = (nearest.azimuthDegrees - 90f) * (PI / 180.0)
                                val dist = outerRadius * nearest.normalizedDistance
                                val tx = cx + (cos(rad) * dist).toFloat()
                                val ty = cy + (sin(rad) * dist).toFloat()
                                if (hypot(tapOffset.x - tx, tapOffset.y - ty) <= hitRadiusPx) {
                                    onTargetSelected(nearest.id)
                                } else {
                                    onTargetSelected(null)
                                }
                            } else {
                                onTargetSelected(null)
                            }
                        }
                    }
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = minOf(size.width, size.height) / 2f
                val scopeRadius = maxR * 0.84f
                val bezelRadius = maxR * 0.90f

                // Outer ambient green halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            RadarGreen.copy(alpha = if (isScanning) 0.14f else 0.05f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR
                    ),
                    radius = maxR,
                    center = center
                )

                // Dark phosphor scope interior
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            RadarScopeCenter,
                            Color(0xFF03100C),
                            RadarScopeEdge
                        ),
                        center = center,
                        radius = scopeRadius
                    ),
                    radius = scopeRadius,
                    center = center
                )

                // Subtle CRT concentric glow rings background fill
                drawCircle(
                    color = RadarGreenSubtle.copy(alpha = 0.25f),
                    radius = scopeRadius * 0.5f,
                    center = center
                )

                // Bezel ring
                drawCircle(
                    color = RadarGreenDim.copy(alpha = 0.7f),
                    radius = bezelRadius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Outer perimeter ring (brighter when scanning)
                drawCircle(
                    color = RadarGreen.copy(alpha = if (isScanning) 0.78f else 0.42f),
                    radius = scopeRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )

                // Compass degree ticks around perimeter
                for (deg in 0 until 360 step 5) {
                    val isMajor = deg % 30 == 0
                    val isMid = deg % 15 == 0
                    val tickInner = scopeRadius
                    val tickOuter = when {
                        isMajor -> scopeRadius + 8.dp.toPx()
                        isMid -> scopeRadius + 5.dp.toPx()
                        else -> scopeRadius + 2.8.dp.toPx()
                    }
                    val rad = (deg - 90) * (PI / 180.0)
                    val start = Offset(
                        center.x + (cos(rad) * tickInner).toFloat(),
                        center.y + (sin(rad) * tickInner).toFloat()
                    )
                    val end = Offset(
                        center.x + (cos(rad) * tickOuter).toFloat(),
                        center.y + (sin(rad) * tickOuter).toFloat()
                    )
                    drawLine(
                        color = RadarGreen.copy(alpha = if (isMajor) 0.85f else 0.35f),
                        start = start,
                        end = end,
                        strokeWidth = if (isMajor) 1.6.dp.toPx() else 0.9.dp.toPx()
                    )
                }

                // Cardinal degree labels outside bezel
                val cardinals = listOf(0 to "000°", 90 to "090°", 180 to "180°", 270 to "270°")
                val labelRadius = bezelRadius + 11.dp.toPx()
                for ((deg, text) in cardinals) {
                    val measured = textMeasurer.measure(text, cardinalStyle)
                    val rad = (deg - 90) * (PI / 180.0)
                    val lx = center.x + (cos(rad) * labelRadius).toFloat() - measured.size.width / 2f
                    val ly = center.y + (sin(rad) * labelRadius).toFloat() - measured.size.height / 2f
                    if (lx >= 0f && ly >= 0f && lx + measured.size.width <= size.width && ly + measured.size.height <= size.height) {
                        drawText(measured, topLeft = Offset(lx, ly))
                    }
                }

                // 4 Concentric range rings
                for (i in 1..4) {
                    val ringR = scopeRadius * (i / 4f)
                    drawCircle(
                        color = RadarGreenGrid.copy(alpha = if (i == 4) 0.95f else 0.75f),
                        radius = ringR,
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    if (i <= ringLabels.size && i < 4) {
                        val measured = textMeasurer.measure(ringLabels[i - 1], ringStyle)
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(
                                center.x + 4.dp.toPx(),
                                center.y - ringR + 2.dp.toPx()
                            )
                        )
                    }
                }

                // Crosshair axes (horizontal & vertical)
                drawLine(
                    color = RadarGreenGrid.copy(alpha = 0.85f),
                    start = Offset(center.x - scopeRadius, center.y),
                    end = Offset(center.x + scopeRadius, center.y),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = RadarGreenGrid.copy(alpha = 0.85f),
                    start = Offset(center.x, center.y - scopeRadius),
                    end = Offset(center.x, center.y + scopeRadius),
                    strokeWidth = 1.dp.toPx()
                )

                // Diagonal 45-degree dashed reference lines
                val diagOffset = (scopeRadius * 0.7071f)
                drawLine(
                    color = RadarGreenGrid.copy(alpha = 0.45f),
                    start = Offset(center.x - diagOffset, center.y - diagOffset),
                    end = Offset(center.x + diagOffset, center.y + diagOffset),
                    strokeWidth = 0.9.dp.toPx(),
                    pathEffect = dashEffect
                )
                drawLine(
                    color = RadarGreenGrid.copy(alpha = 0.45f),
                    start = Offset(center.x - diagOffset, center.y + diagOffset),
                    end = Offset(center.x + diagOffset, center.y - diagOffset),
                    strokeWidth = 0.9.dp.toPx(),
                    pathEffect = dashEffect
                )

                // Smooth 360-degree trailing sweep gradient wedge
                val sweepTrailAlpha = if (isScanning) 1f else 0.22f
                rotate(degrees = sweepAngle - 90f, pivot = center) {
                    val sweepBrush = Brush.sweepGradient(
                        0.00f to Color.Transparent,
                        0.72f to Color.Transparent,
                        0.88f to RadarGreen.copy(alpha = 0.08f * sweepTrailAlpha),
                        0.96f to RadarGreen.copy(alpha = 0.26f * sweepTrailAlpha),
                        0.995f to RadarGreen.copy(alpha = 0.56f * sweepTrailAlpha),
                        1.00f to Color.Transparent,
                        center = center
                    )
                    drawCircle(
                        brush = sweepBrush,
                        radius = scopeRadius,
                        center = center
                    )
                    // Leading crisp laser sweep line
                    drawLine(
                        color = RadarGreen.copy(alpha = if (isScanning) 0.95f else 0.35f),
                        start = center,
                        end = Offset(center.x + scopeRadius, center.y),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Expanding sonar wave ring when actively scanning
                if (isScanning) {
                    val waveR = scopeRadius * pulsePhase
                    drawCircle(
                        color = RadarGreen.copy(alpha = (1f - pulsePhase) * 0.22f),
                        radius = waveR,
                        center = center,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }

                // Center transmitter dot
                drawCircle(
                    color = RadarGreen.copy(alpha = 0.32f),
                    radius = 9.dp.toPx(),
                    center = center
                )
                drawCircle(
                    color = RadarGreen,
                    radius = 3.5.dp.toPx(),
                    center = center
                )

                // Draw ONLY real detected BLE (RED) and Wi-Fi (YELLOW) targets
                val labeledIds = buildSet {
                    selectedTargetId?.let { add(it) }
                    targets.take(3).forEach { add(it.id) }
                }

                for (target in targets) {
                    val rad = (target.azimuthDegrees - 90f) * (PI / 180.0)
                    val dist = scopeRadius * target.normalizedDistance
                    val pos = Offset(
                        center.x + (cos(rad) * dist).toFloat(),
                        center.y + (sin(rad) * dist).toFloat()
                    )

                    val baseColor = when (target.source) {
                        SignalSource.BLE -> RadarBleRed
                        SignalSource.WIFI -> RadarWifiYellow
                    }
                    val coreColor = when (target.source) {
                        SignalSource.BLE -> RadarBleRedGlow
                        SignalSource.WIFI -> RadarWifiYellowGlow
                    }

                    // Calculate angular delta behind the sweep line to trigger glow persistence
                    val deltaBehind = ((sweepAngle - target.azimuthDegrees) % 360f + 360f) % 360f
                    val sweepBoost = if (isScanning && deltaBehind < 70f) {
                        1f - (deltaBehind / 70f)
                    } else {
                        0f
                    }
                    val isSelected = target.id == selectedTargetId

                    // Expanding ping ring right after sweep crosses this real target
                    if (isScanning && deltaBehind < 55f) {
                        val pingProgress = deltaBehind / 55f
                        drawCircle(
                            color = baseColor.copy(alpha = (1f - pingProgress) * 0.72f),
                            radius = (6f + pingProgress * 18f).dp.toPx(),
                            center = pos,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }

                    // Outer radial glow halo
                    val haloRadius = (if (isSelected) 22f else 14f + sweepBoost * 7f).dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                baseColor.copy(alpha = (0.58f + sweepBoost * 0.32f).coerceAtMost(0.95f)),
                                baseColor.copy(alpha = 0.16f),
                                Color.Transparent
                            ),
                            center = pos,
                            radius = haloRadius
                        ),
                        radius = haloRadius,
                        center = pos
                    )

                    // Solid target dot
                    val dotRadius = (if (isSelected) 6.5f else 5.0f + sweepBoost * 1.4f).dp.toPx()
                    if (target.isRadarPeer) {
                        drawCircle(
                            color = com.example.ui.theme.RadarCyan,
                            radius = dotRadius + 3.5.dp.toPx(),
                            center = pos,
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                    drawCircle(
                        color = baseColor,
                        radius = dotRadius,
                        center = pos
                    )
                    // Hot inner specular dot
                    drawCircle(
                        color = coreColor,
                        radius = dotRadius * 0.48f,
                        center = pos
                    )

                    // Tactical lock-on reticle brackets around selected target
                    if (isSelected) {
                        val boxHalf = 13.dp.toPx()
                        val bracket = 5.dp.toPx()
                        val reticleStroke = 1.8.dp.toPx()
                        val reticleColor = Color.White.copy(alpha = 0.92f)
                        drawLine(reticleColor, Offset(pos.x - boxHalf, pos.y - boxHalf), Offset(pos.x - boxHalf + bracket, pos.y - boxHalf), reticleStroke)
                        drawLine(reticleColor, Offset(pos.x - boxHalf, pos.y - boxHalf), Offset(pos.x - boxHalf, pos.y - boxHalf + bracket), reticleStroke)
                        drawLine(reticleColor, Offset(pos.x + boxHalf, pos.y - boxHalf), Offset(pos.x + boxHalf - bracket, pos.y - boxHalf), reticleStroke)
                        drawLine(reticleColor, Offset(pos.x + boxHalf, pos.y - boxHalf), Offset(pos.x + boxHalf, pos.y - boxHalf + bracket), reticleStroke)
                        drawLine(reticleColor, Offset(pos.x - boxHalf, pos.y + boxHalf), Offset(pos.x - boxHalf + bracket, pos.y + boxHalf), reticleStroke)
                        drawLine(reticleColor, Offset(pos.x - boxHalf, pos.y + boxHalf), Offset(pos.x - boxHalf, pos.y + boxHalf - bracket), reticleStroke)
                        drawLine(reticleColor, Offset(pos.x + boxHalf, pos.y + boxHalf), Offset(pos.x + boxHalf - bracket, pos.y + boxHalf), reticleStroke)
                        drawLine(reticleColor, Offset(pos.x + boxHalf, pos.y + boxHalf), Offset(pos.x + boxHalf, pos.y + boxHalf - bracket), reticleStroke)

                        // Connecting vector line from center to locked target
                        drawLine(
                            color = baseColor.copy(alpha = 0.45f),
                            start = center,
                            end = pos,
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }

                    // Compact label on canvas for selected, peer, or top 3 strongest real targets
                    if (target.id in labeledIds || target.isRadarPeer) {
                        val shortLabel = when {
                            target.rawName.isNotBlank() -> target.rawName.take(14)
                            target.manufacturerName != null -> target.manufacturerName.take(12)
                            target.deviceTypeLabel != null -> target.deviceTypeLabel.take(12)
                            target.source == SignalSource.BLE -> "BLE"
                            else -> "HIDDEN"
                        }
                        val fullTag = "$shortLabel ${target.rssi}"
                        val measured = textMeasurer.measure(fullTag, blipLabelStyle)
                        val padX = 4.dp.toPx()
                        val padY = 1.5.dp.toPx()
                        val tagW = measured.size.width + padX * 2
                        val tagH = measured.size.height + padY * 2
                        val rawX = pos.x + 10.dp.toPx()
                        val clampedX = if (rawX + tagW > size.width - 4.dp.toPx()) {
                            (pos.x - 10.dp.toPx() - tagW).coerceAtLeast(4.dp.toPx())
                        } else {
                            rawX
                        }
                        val clampedY = (pos.y - tagH / 2f).coerceIn(4.dp.toPx(), size.height - tagH - 4.dp.toPx())

                        drawRoundRect(
                            color = Color(0xCC041016),
                            topLeft = Offset(clampedX, clampedY),
                            size = Size(tagW, tagH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
                        )
                        drawRoundRect(
                            color = baseColor.copy(alpha = if (isSelected) 0.9f else 0.55f),
                            topLeft = Offset(clampedX, clampedY),
                            size = Size(tagW, tagH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                            style = Stroke(width = 0.8.dp.toPx())
                        )
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(clampedX + padX, clampedY + padY)
                        )
                    }
                }
            }

            // Center scope status pill when empty (no fake blips!)
            if (targets.isEmpty()) {
                val statusLabel = if (isScanning) {
                    stringResource(R.string.radar_scope_awaiting)
                } else {
                    stringResource(R.string.radar_scope_idle)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = scopeSize * 0.24f)
                        .clip(RoundedCornerShape(4.dp))
                        .background(RadarSurfacePanel.copy(alpha = 0.82f))
                        .border(
                            width = 1.dp,
                            color = if (isScanning) RadarGreen.copy(alpha = 0.45f) else RadarOutline,
                            shape = RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isScanning) RadarGreen else RadarTextSecondary,
                        letterSpacing = 1.2.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun HudBadge(
    text: String,
    accentColor: Color = RadarTextSecondary,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(RadarSurfacePanel.copy(alpha = 0.78f))
            .border(1.dp, RadarOutline, RoundedCornerShape(5.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor
        )
    }
}

@Composable
private fun LegendDot(
    color: Color,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}
