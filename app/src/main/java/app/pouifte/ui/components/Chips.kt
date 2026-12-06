package app.pouifte.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pouifte.ui.theme.Numerals
import app.pouifte.ui.theme.Spacing

/** Round avatar with the first letter of [name]; the colour is stable for a given name. */
@Composable
fun InitialAvatar(name: String, size: Dp = 56.dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val palette = listOf(
        scheme.primaryContainer to scheme.onPrimaryContainer,
        scheme.secondaryContainer to scheme.onSecondaryContainer,
        scheme.tertiaryContainer to scheme.onTertiaryContainer,
    )
    val (container, content) = palette[(name.hashCode() and 0x7fffffff) % palette.size]
    Box(modifier.size(size).background(container, CircleShape), contentAlignment = Alignment.Center) {
        Text(
            name.trim().take(1).uppercase().ifEmpty { "?" },
            style = Numerals.m.copy(fontSize = (size.value * 0.48f).sp),
            color = content,
        )
    }
}

/** Small rounded label/value pair, e.g. "FTP 180 W". [value] is shown in tabular figures. */
@Composable
fun InfoChip(label: String, value: String? = null, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small)
            .padding(horizontal = Spacing.m, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value != null) Text(value, style = Numerals.xs.copy(fontSize = 16.sp), color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Coloured status pill ("prêt", "en cours"…). */
@Composable
fun StatusBadge(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.background(container, CircleShape).padding(horizontal = Spacing.m, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = content,
    )
}
