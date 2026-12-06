package app.pouifte.ui.profiles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import app.pouifte.R
import app.pouifte.data.ProfileEntity

/** Profile picker: who is riding? One tap to select, edit to change body or bike. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesScreen(
    state: ProfilesUiState,
    onSelect: (ProfileEntity) -> Unit,
    onSave: suspend (ProfileEntity) -> String?,
    onDelete: (ProfileEntity) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var editing by remember { mutableStateOf<ProfileEntity?>(null) }
    var deleting by remember { mutableStateOf<ProfileEntity?>(null) }
    editing?.let { profile ->
        ProfileDialog(profile, onSave) { editing = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Réglages")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = ProfileEntity(name = "", riderMassKg = 75.0, riderHeightM = 1.75, createdAtMs = System.currentTimeMillis()) }) {
                Icon(Icons.Default.Add, contentDescription = "Nouveau profil")
            }
        },
    ) { padding ->
        if (state.profiles.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding).padding(24.dp)) {
                Text(
                    "Aucun profil. Crée le premier cycliste de la famille avec le bouton +.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(state.profiles, key = { it.id }) { profile ->
                    Card(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                            .clickable { onSelect(profile) },
                        colors = if (profile.id == state.selectedId) {
                            CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                            )
                        } else {
                            CardDefaults.cardColors()
                        },
                    ) {
                        ListItem(
                            headlineContent = { Text(profile.name) },
                            supportingContent = {
                                Text(
                                    buildString {
                                        append("%.0f kg · %.2f m · vélo %.0f kg · difficulté %d %%".format(
                                            profile.riderMassKg, profile.riderHeightM,
                                            profile.bikeMassKg, profile.difficultyPercent,
                                        ))
                                        if (profile.maxHeartRateBpm > 0) append(" · FC max ${profile.maxHeartRateBpm}")
                                        if (profile.ftpW > 0) append(" · FTP ${profile.ftpW} W")
                                    }
                                )
                            },
                            trailingContent = {
                                Row {
                                    IconButton(onClick = { editing = profile }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Modifier")
                                    }
                                    IconButton(onClick = { deleting = profile }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Supprimer")
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    deleting?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer ${profile.name} ?") },
            text = { Text("Ses voyages seront supprimés. Ses séances passées seront conservées.") },
            confirmButton = {
                TextButton(onClick = { onDelete(profile); deleting = null }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } },
        )
    }
}

/** Create or edit one profile; the returned [ProfileEntity] carries the dialog's values. */
@Composable
private fun ProfileDialog(
    initial: ProfileEntity,
    onSave: suspend (ProfileEntity) -> String?,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var mass by remember { mutableStateOf(initial.riderMassKg.toString()) }
    var height by remember { mutableStateOf(initial.riderHeightM.toString()) }
    var bikeMass by remember { mutableStateOf(initial.bikeMassKg.toString()) }
    var difficulty by remember { mutableStateOf(initial.difficultyPercent.toString()) }
    var maxHr by remember { mutableStateOf(initial.maxHeartRateBpm.takeIf { it > 0 }?.toString() ?: "") }
    var ftp by remember { mutableStateOf(initial.ftpW.takeIf { it > 0 }?.toString() ?: "") }
    var female by remember { mutableStateOf(initial.riderFemale) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun commit() {
        if (saving) return
        val profile = initial.copy(
            name = name,
            riderMassKg = mass.toDoubleOrNull() ?: -1.0,
            riderHeightM = height.toDoubleOrNull() ?: -1.0,
            bikeMassKg = bikeMass.toDoubleOrNull() ?: -1.0,
            difficultyPercent = difficulty.toIntOrNull() ?: -1,
            maxHeartRateBpm = maxHr.trim().toIntOrNull() ?: 0,
            riderFemale = female,
            ftpW = ftp.trim().toIntOrNull() ?: 0,
        )
        if (profile.name.isBlank()) {
            error = "Nom obligatoire"
            return
        }
        saving = true
        scope.launch {
            val message = onSave(profile)
            saving = false
            if (message == null) onClose() else error = message
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (initial.id == 0L) "Nouveau profil" else "Modifier ${initial.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it; }, label = { Text("Nom") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        mass, { mass = it }, label = { Text("Poids (kg)") }, singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        height, { height = it }, label = { Text("Taille (m)") }, singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    bikeMass, { bikeMass = it }, label = { Text("Vélo (kg)") }, singleLine = true,
                )
                OutlinedTextField(
                    difficulty, { difficulty = it }, label = { Text("Difficulté (%)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    maxHr, { maxHr = it },
                    label = { Text("FC max (bpm, pour les zones cardio)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    ftp, { ftp = it },
                    label = { Text("FTP (W, pour les entraînements)") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cycliste 3D", Modifier.padding(top = 10.dp))
                    FilterChip(selected = !female, onClick = { female = false }, label = { Text("Homme") })
                    FilterChip(selected = female, onClick = { female = true }, label = { Text("Femme") })
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = { commit() }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } },
    )
}
