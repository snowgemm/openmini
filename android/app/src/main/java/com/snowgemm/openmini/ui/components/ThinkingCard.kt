package com.snowgemm.openmini.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.glass.liquidGlassSurface
import com.snowgemm.openmini.ui.state.ChatAppearanceConfig
import com.snowgemm.openmini.ui.state.ThinkingCardStyle
import com.snowgemm.openmini.ui.state.ThinkingDisplayMode

@Composable
fun ThinkingCard(
    thoughtText: String,
    isLive: Boolean,
    glassConfig: LiquidGlassConfig,
    appearance: ChatAppearanceConfig = ChatAppearanceConfig(),
    modifier: Modifier = Modifier
) {
    if (thoughtText.isBlank()) return

    var expanded by rememberSaveable(appearance.thinkingDisplayMode) {
        mutableStateOf(isLive || appearance.thinkingDisplayMode == ThinkingDisplayMode.EXPANDED)
    }
    val shape = RoundedCornerShape(16.dp)
    val styledSurface = when (appearance.thinkingStyle) {
        ThinkingCardStyle.CARD -> Modifier.liquidGlassSurface(
            config = glassConfig.copy(
                tintAlpha = (glassConfig.tintAlpha * 0.82f).coerceAtLeast(0.12f)
            ),
            shape = shape,
            focusX = 0.2f,
            focusY = 0.2f
        )
        ThinkingCardStyle.TIMELINE -> Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.055f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), shape)
        ThinkingCardStyle.TERMINAL -> Modifier
            .clip(shape)
            .background(Color(0xFF0D121C))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f), shape)
        ThinkingCardStyle.MINIMAL -> Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(styledSurface)
            .clickable { expanded = !expanded }
            .padding(
                horizontal = if (appearance.thinkingDisplayMode == ThinkingDisplayMode.PILL && !expanded) 10.dp else 14.dp,
                vertical = 9.dp
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isLive) "Đang suy luận..." else "Đã hoàn tất suy luận",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = if (appearance.thinkingStyle == ThinkingCardStyle.TERMINAL) {
                        FontFamily.Monospace
                    } else {
                        MaterialTheme.typography.labelMedium.fontFamily
                    }
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Thu gọn" else "Mở rộng",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column {
                Spacer(Modifier.height(7.dp))
                Text(
                    text = "OpenMini chỉ hiển thị trạng thái xử lý, không hiển thị nội dung suy luận nội bộ của model.",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
