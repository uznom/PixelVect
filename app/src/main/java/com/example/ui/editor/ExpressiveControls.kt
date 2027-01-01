package com.example.ui.editor

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * OpenUI-inspired recessed segmented control track with crisp hairline framing,
 * elevated animated active pill, full 48.dp touch targets, and preserved accessibility semantics.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ExpressiveConnectedToggleGroup(
    options: List<T>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    iconProvider: ((T) -> ImageVector?)? = null,
    testTagPrefix: String? = null
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = androidx.compose.foundation.shape.CircleShape,
        color = cs.surfaceVariant,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { option ->
                val checked = option == selectedOption
                val pillBg by animateColorAsState(
                    targetValue = if (checked) cs.surfaceContainerLowest else Color.Transparent,
                    animationSpec = com.example.ui.theme.HyperMotion.colorSpec,
                    label = "seg_pill_bg"
                )
                val contentCol by animateColorAsState(
                    targetValue = if (checked) cs.primary else cs.onSurfaceVariant,
                    animationSpec = com.example.ui.theme.HyperMotion.colorSpec,
                    label = "seg_pill_fg"
                )
                val tagMod = if (testTagPrefix != null) {
                    Modifier.testTag("${testTagPrefix}_${labelProvider(option).lowercase().replace(" ", "_")}")
                } else {
                    Modifier
                }
                Surface(
                    onClick = { onSelect(option) },
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = pillBg,
                    contentColor = contentCol,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics {
                            selected = checked
                            role = Role.RadioButton
                        }
                        .then(tagMod)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            val icon = iconProvider?.invoke(option)
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = labelProvider(option),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
