package app.pouifte.ui.session

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pouifte.R
import app.pouifte.session.SessionUiState
import app.pouifte.ui.components.CenteredContent
import app.pouifte.ui.theme.DarkSurface
import app.pouifte.ui.theme.PouifteTheme
import app.pouifte.ui.theme.Spacing

/**
 * Shown after "Rouler": the three Bluetooth links are being opened while the rider wakes the
 * devices (pedal for the trainer and the cadence sensor, wear the strap). Only the trainer is
 * required to start; the strap and the cadence sensor are optional.
 */
@Composable
fun WakeUpScreen(
    state: SessionUiState,
    onBegin: () -> Unit,
    onRescan: () -> Unit,
    onCancel: () -> Unit,
) {
    DarkSurface {
        CenteredContent(Modifier.safeDrawingPadding(), maxWidth = 1100.dp) {
            Column(
                Modifier.fillMaxSize().padding(Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                Text(stringResource(R.string.wake_title), style = MaterialTheme.typography.headlineLarge)
                Text(
                    stringResource(R.string.wake_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.l),
                ) {
                    DeviceCard(
                        Icons.Default.PedalBike, stringResource(R.string.wake_device_trainer), state.trainerConnected, state.linkState,
                        required = true, Modifier.weight(1f).fillMaxHeight(),
                    )
                    DeviceCard(
                        Icons.Default.Favorite, stringResource(R.string.wake_device_hr), state.hrConnected,
                        state.hrLinkState.substringAfter(": ", state.hrLinkState), required = false, Modifier.weight(1f).fillMaxHeight(),
                    )
                    DeviceCard(
                        Icons.Default.Sync, stringResource(R.string.wake_device_cadence), state.cadenceConnected,
                        state.cadenceLinkState.substringAfter(": ", state.cadenceLinkState), required = false, Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (!state.trainerConnected) {
                    Text(
                        stringResource(R.string.wake_trainer_needed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = onCancel, Modifier.height(56.dp)) { Text(stringResource(R.string.wake_cancel)) }
                    OutlinedButton(onClick = onRescan, Modifier.height(56.dp)) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(20.dp))
                        Text(stringResource(R.string.wake_rescan), Modifier.padding(start = Spacing.s))
                    }
                    Button(
                        onClick = onBegin,
                        enabled = state.trainerConnected,
                        modifier = Modifier.weight(1f).height(64.dp),
                    ) {
                        Text(
                            stringResource(
                                if (state.hrConnected && state.cadenceConnected) R.string.wake_begin else R.string.wake_begin_anyway,
                            ),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }
            }
        }
    }
}

/** One device: big icon in a ring that spins while searching, name, and what the link says. */
@Composable
private fun DeviceCard(
    icon: ImageVector,
    name: String,
    connected: Boolean,
    detail: String,
    required: Boolean,
    modifier: Modifier,
) {
    val colors = PouifteTheme.colors
    val status = linkStatus(connected, detail)
    val tint by animateColorAsState(
        when (status) {
            LinkStatus.OK -> colors.success
            LinkStatus.SEARCHING -> colors.warning
            LinkStatus.OFF -> if (required) colors.danger else MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "device colour",
    )
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.extraLarge)
            .border(BorderStroke(2.dp, tint.copy(alpha = 0.55f)), MaterialTheme.shapes.extraLarge)
            .padding(Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(96.dp).background(tint.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(48.dp), tint = tint)
            }
            if (status == LinkStatus.SEARCHING) {
                CircularProgressIndicator(Modifier.size(112.dp), color = tint, strokeWidth = 3.dp)
            }
        }
        Text(
            name, Modifier.padding(top = Spacing.l),
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        if (!required) {
            Text(stringResource(R.string.wake_optional), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            Modifier.padding(top = Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            when (status) {
                LinkStatus.OK -> Icon(Icons.Default.CheckCircle, null, Modifier.size(22.dp), tint = tint)
                LinkStatus.OFF -> Icon(Icons.Default.ErrorOutline, null, Modifier.size(22.dp), tint = tint)
                LinkStatus.SEARCHING -> Unit
            }
            Text(
                detail,
                Modifier.widthIn(max = 260.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = tint,
                textAlign = TextAlign.Center,
            )
        }
    }
}
