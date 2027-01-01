package com.example.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * OpenUI-inspired semantic layout, border, and surface ladder tokens mapped
 * onto MaterialTheme.colorScheme so light & dark themes stay cohesive everywhere.
 */
object StudioRadius {
    val xs = 6.dp
    val sm = 10.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val sheet = 28.dp
}

object StudioSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
}

object StudioSurfaces {
    /** Recessed input / track / preview well ("sunk") */
    @Composable
    fun sunk(cs: ColorScheme = MaterialTheme.colorScheme): Color =
        cs.surfaceContainerLow

    /** Elevated primary card surface ("foreground") */
    @Composable
    fun card(cs: ColorScheme = MaterialTheme.colorScheme): Color =
        cs.surfaceContainerLowest

    /** Raised popover, dock, or floating toolbar ("elevated") */
    @Composable
    fun elevated(cs: ColorScheme = MaterialTheme.colorScheme): Color =
        cs.surfaceContainerHigh
}

object StudioBorders {
    @Composable
    fun hairline(
        alpha: Float = 0.65f,
        width: Dp = 0.75.dp,
        color: Color = MaterialTheme.colorScheme.outlineVariant
    ): BorderStroke = BorderStroke(width, color.copy(alpha = alpha))

    @Composable
    fun active(
        alpha: Float = 0.72f,
        width: Dp = 1.dp,
        color: Color = MaterialTheme.colorScheme.primary
    ): BorderStroke = BorderStroke(width, color.copy(alpha = alpha))
}

/**
 * Clean OpenUI-style card header with subtle icon badge, title, optional subtitle,
 * trailing action slot, and hairline separator.
 */
@Composable
fun StudioCardHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    showDivider: Boolean = false,
    trailing: @Composable () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (icon != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            color = cs.primaryContainer.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(StudioRadius.sm)
                        )
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            trailing()
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(top = 12.dp),
                color = cs.outlineVariant.copy(alpha = 0.5f)
            )
        }
    }
}

/**
 * Subtle OpenUI Callout strip for contextual tips, compatibility notices, or status updates.
 */
@Composable
fun StudioCallout(
    icon: ImageVector,
    title: String,
    message: String? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(StudioRadius.md),
        color = containerColor,
        border = StudioBorders.hairline(alpha = 0.45f, color = tint),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface
                )
                if (!message.isNullOrBlank()) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
            trailing()
        }
    }
}
