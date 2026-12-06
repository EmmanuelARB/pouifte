package app.pouifte.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.foundation.layout.ColumnScope
import app.pouifte.ui.components.CenteredContent
import app.pouifte.ui.theme.Spacing
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import app.pouifte.ui.components.PouifteTopBar
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pouifte.data.SettingsStore
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import app.pouifte.data.KeysStore
import kotlinx.coroutines.launch


/** App-wide settings. For now: the distance between two street images. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    imageStepKm: Double,
    onImageStepChange: (Double) -> Unit,
    initialKeys: KeysStore.Keys,
    onSaveKeys: (orsApiKey: String, mapillaryToken: String) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            PouifteTopBar(title = "Réglages", onBack = onBack)
        },
    ) { padding ->
        CenteredContent(Modifier.padding(padding)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(Spacing.l),
                verticalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                SettingsCard("Pas des images de rue") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val choices = SettingsStore.IMAGE_STEP_CHOICES_KM
                        choices.forEachIndexed { index, km ->
                            SegmentedButton(
                                selected = km == imageStepKm,
                                onClick = { onImageStepChange(km) },
                                shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                            ) { Text(stepLabel(km)) }
                        }
                    }
                    Text(
                        "Une image tous les ${stepLabel(imageStepKm)}. " +
                            "Pris en compte à la préparation d'un voyage : les voyages déjà prêts gardent leur pas.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                SettingsCard("Clés API") {
                    Text(
                        "Nécessaires pour préparer un voyage (itinéraire et images de rue). " +
                            "Stockées uniquement sur cette tablette.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    var ors by remember { mutableStateOf(initialKeys.orsApiKey) }
                    var mapillary by remember { mutableStateOf(initialKeys.mapillaryToken) }
                    var saved by remember { mutableStateOf(false) }
                    KeyField(
                        label = "OpenRouteService (clé API)",
                        value = ors,
                        onValueChange = { ors = it; saved = false },
                        helpTitle = "Obtenir une clé OpenRouteService",
                        help = "1. Crée un compte gratuit sur openrouteservice.org.\n" +
                            "2. Ouvre le Dashboard, puis « Request a token ».\n" +
                            "3. Choisis le type « Free » et donne-lui un nom (ex. Pouifte).\n" +
                            "4. Copie la clé affichée et colle-la ici.\n" +
                            "Quota gratuit : environ 2 000 requêtes par jour.",
                        url = "https://openrouteservice.org/dev/#/signup",
                    )
                    KeyField(
                        label = "Mapillary (client token)",
                        value = mapillary,
                        onValueChange = { mapillary = it; saved = false },
                        helpTitle = "Obtenir un token Mapillary",
                        help = "1. Crée un compte gratuit sur mapillary.com.\n" +
                            "2. Va dans Paramètres → Développeurs, puis « Register application ».\n" +
                            "3. Donne un nom à l'application et coche l'accès en lecture (read).\n" +
                            "4. Copie le « Client Token » (il commence par MLY|) et colle-le ici.",
                        url = "https://www.mapillary.com/dashboard/developers",
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        Button(
                            onClick = { onSaveKeys(ors, mapillary); saved = true },
                            enabled = ors.isNotBlank() && mapillary.isNotBlank(),
                        ) { Text("Enregistrer") }
                        if (saved) Text("Clés enregistrées", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private fun stepLabel(km: Double) = if (km < 1.0) "%.0f m".format(km * 1000) else "%.0f km".format(km)

/** A titled card grouping one family of settings. */
@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

/** A masked text field with an (i) button that opens a rich tooltip explaining how to get the key. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeyField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    helpTitle: String,
    help: String,
    url: String,
) {
    var visible by remember { mutableStateOf(false) }
    val tooltip = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            Row {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (visible) "Masquer" else "Afficher",
                    )
                }
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberRichTooltipPositionProvider(),
                    tooltip = {
                        RichTooltip(
                            title = { Text(helpTitle) },
                            action = {
                                TextButton(onClick = { uriHandler.openUri(url) }) { Text("Ouvrir le site") }
                            },
                        ) { Text(help) }
                    },
                    state = tooltip,
                ) {
                    IconButton(onClick = { scope.launch { tooltip.show() } }) {
                        Icon(Icons.Outlined.Info, contentDescription = "Comment l'obtenir ?")
                    }
                }
            }
        },
    )
}
