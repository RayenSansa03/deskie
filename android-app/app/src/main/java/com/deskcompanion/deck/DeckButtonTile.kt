package com.deskcompanion.deck

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import com.deskcompanion.core.theme.Motion
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun DeckButtonTile(
    button: DeckButton,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val status = button.status
    // Idle keys have no visible border; it appears only to report what happened.
    val borderColor by animateColorAsState(
        when (status) {
            ButtonStatus.Idle -> colors.surfaceContainer
            ButtonStatus.Pending -> colors.primary
            ButtonStatus.Success -> colors.tertiary
            ButtonStatus.Error -> colors.error
        },
        tween(Motion.FAST_MS),
        label = "tileBorder",
    )
    val statusText = when (status) {
        ButtonStatus.Idle -> null
        ButtonStatus.Pending -> "Running"
        ButtonStatus.Success -> "Done"
        ButtonStatus.Error -> "Failed"
    }
    Surface(
        onClick = onClick,
        enabled = enabled && status != ButtonStatus.Pending,
        shape = MaterialTheme.shapes.small,
        color = colors.surfaceContainer,
        border = BorderStroke(Sizes.Stroke, borderColor),
        modifier = modifier
            .heightIn(min = Sizes.Tile)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics(mergeDescendants = true) { if (statusText != null) stateDescription = statusText },
    ) {
        Column(modifier = Modifier.padding(horizontal = Space.M, vertical = Space.S), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            // Status is shown by icon as well as colour, so it never relies on colour alone.
            Box(Modifier.size(Sizes.IconLarge), contentAlignment = Alignment.Center) {
                when (status) {
                    ButtonStatus.Pending -> CircularProgressIndicator(Modifier.size(Sizes.Icon), strokeWidth = Sizes.Stroke)
                    ButtonStatus.Success -> Icon(Icons.Filled.Check, contentDescription = null, tint = colors.tertiary, modifier = Modifier.size(Sizes.IconLarge))
                    ButtonStatus.Error -> Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = colors.error, modifier = Modifier.size(Sizes.IconLarge))
                    ButtonStatus.Idle -> {
                        val brand = brandIconFor(button.info.icon)
                        val iconModifier = Modifier.size(Sizes.IconLarge)
                        if (brand != null) {
                            Icon(painterResource(brand), contentDescription = null, tint = colors.primary, modifier = iconModifier)
                        } else {
                            Icon(iconFor(button.info.icon), contentDescription = null, tint = colors.primary, modifier = iconModifier)
                        }
                    }
                }
            }
            Text(
                text = button.info.label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
