package com.snowgemm.openmini.ui.glass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

data class BottomTabItem(
    val id: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Interactive floating Liquid Glass pill navigation bar with drag-to-slide lens indicator,
 * spring magnification, haptic slot ticks, and zero-recompilation AGSL chromatic rim.
 */
@Composable
fun LiquidBottomBar(
    items: List<BottomTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    glassConfig: LiquidGlassConfig,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var lastHapticSlot by remember { mutableIntStateOf(selectedIndex) }

    val targetIndex = if (isDragging) dragFraction else selectedIndex.toFloat()
    val animatedIndex by animateFloatAsState(
        targetValue = targetIndex,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pillIndex"
    )
    val lensScale by animateFloatAsState(
        targetValue = if (isDragging) 1.08f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "lensScale"
    )

    val focusX = if (items.size > 1) {
        (animatedIndex + 0.5f) / items.size.toFloat()
    } else {
        0.5f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .liquidGlassSurface(
                    config = glassConfig,
                    shape = RoundedCornerShape(33.dp),
                    focusX = focusX,
                    focusY = 0.5f,
                    borderWidth = 1.2.dp
                )
                .pointerInput(items.size) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val slotWidth = size.width / items.size.toFloat()
                            dragFraction = ((offset.x / slotWidth) - 0.5f)
                                .coerceIn(0f, (items.size - 1).toFloat())
                            lastHapticSlot = dragFraction.roundToInt()
                        },
                        onDragEnd = {
                            isDragging = false
                            val snapped = dragFraction.roundToInt().coerceIn(0, items.lastIndex)
                            onSelect(snapped)
                        },
                        onDragCancel = {
                            isDragging = false
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val slotWidth = size.width / items.size.toFloat()
                            dragFraction = (dragFraction + dragAmount / slotWidth)
                                .coerceIn(0f, (items.size - 1).toFloat())
                            val slot = dragFraction.roundToInt().coerceIn(0, items.lastIndex)
                            if (slot != lastHapticSlot) {
                                lastHapticSlot = slot
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    )
                }
                .padding(5.dp)
        ) {
            val density = LocalDensity.current
            val slotWidthDp = maxWidth / items.size
            val slotWidthPx = with(density) { slotWidthDp.toPx() }
            val indicatorOffsetX = (animatedIndex * slotWidthPx).roundToInt()

            // Sliding Liquid Glass lens capsule
            Box(
                modifier = Modifier
                    .offset { IntOffset(indicatorOffsetX, 0) }
                    .width(slotWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScale
                        scaleY = if (isDragging) 1.10f else 1.0f
                    }
                    .liquidGlassSurface(
                        config = glassConfig.copy(
                            tintAlpha = (glassConfig.tintAlpha + 0.08f).coerceAtMost(0.65f),
                            refraction = (glassConfig.refraction + 0.08f).coerceAtMost(1.0f),
                            rimGlow = (glassConfig.rimGlow + 0.05f).coerceAtMost(1.0f)
                        ),
                        shape = RoundedCornerShape(28.dp),
                        focusX = 0.5f,
                        focusY = 0.35f,
                        borderWidth = 1.4.dp
                    )
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val accent = Color(glassConfig.accentHex)
                val inactive = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onSelect(index)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (selected) accent else inactive,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = item.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else inactive
                        )
                    }
                }
            }
        }
    }
}
