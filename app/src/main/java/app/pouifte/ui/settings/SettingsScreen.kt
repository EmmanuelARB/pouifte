package app.pouifte.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pouifte.data.SettingsStore

/** App-wide settings. For now: the distance between two street images. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    imageStepKm: Double,
    onImageStepChange: (Double) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Réglages") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Pas des images de rue", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsStore.IMAGE_STEP_CHOICES_KM.forEach { km ->
                    FilterChip(
                        selected = km == imageStepKm,
                        onClick = { onImageStepChange(km) },
                        label = { Text(if (km < 1.0) "%.0f m".format(km * 1000) else "%.0f km".format(km)) },
                    )
                }
            }
            Text(
                "Une image tous les ${if (imageStepKm < 1.0) "%.0f m".format(imageStepKm * 1000) else "%.0f km".format(imageStepKm)}. " +
                    "Pris en compte à la préparation d'un voyage : les voyages déjà prêts gardent leur pas.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
