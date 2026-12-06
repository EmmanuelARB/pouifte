package app.pouifte.ui.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.pouifte.ui.components.EmptyState
import app.pouifte.ui.components.InfoChip
import app.pouifte.ui.components.InitialAvatar
import app.pouifte.ui.components.PouifteTopBar
import app.pouifte.ui.theme.Spacing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.DialogProperties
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
            PouifteTopBar(
                title = stringResource(R.string.app_name),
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
            EmptyState(
                icon = Icons.Default.Person,
                title = "Aucun profil",
                message = "Crée le premier cycliste de la famille avec le bouton +.",
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 380.dp),
                contentPadding = PaddingValues(Spacing.l),
                horizontalArrangement = Arrangement.spacedBy(Spacing.l),
                verticalArrangement = Arrangement.spacedBy(Spacing.l),
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                items(state.profiles, key = { it.id }) { profile ->
                    ProfileCard(
                        profile = profile,
                        selected = profile.id == state.selectedId,
                        onClick = { onSelect(profile) },
                        onEdit = { editing = profile },
                        onDelete = { deleting = profile },
                    )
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

/** One rider: avatar, name and body/bike values as chips. The last used profile is highlighted. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(
    profile: ProfileEntity,
    selected: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialAvatar(profile.name, size = 64.dp)
                Column(Modifier.weight(1f).padding(horizontal = Spacing.l)) {
                    Text(
                        profile.name,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (selected) {
                        Text(
                            "Dernier utilisé",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Modifier")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Supprimer")
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                InfoChip("Poids", "%.0f kg".format(profile.riderMassKg))
                InfoChip("Taille", "%.2f m".format(profile.riderHeightM))
                InfoChip("Vélo", "%.0f kg".format(profile.bikeMassKg))
                InfoChip("Difficulté", "%d %%".format(profile.difficultyPercent))
                if (profile.maxHeartRateBpm > 0) InfoChip("FC max", "${profile.maxHeartRateBpm} bpm")
                if (profile.ftpW > 0) InfoChip("FTP", "${profile.ftpW} W")
            }
        }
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
        // Wider than the platform default so the fields can sit in two aligned columns.
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(0.92f),
        title = { Text(if (initial.id == 0L) "Nouveau profil" else "Modifier ${initial.name}") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                OutlinedTextField(
                    name, { name = it }, label = { Text("Nom") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FieldRow(
                    { UnitField(mass, { mass = it }, "Poids", "kg", it) },
                    { UnitField(height, { height = it }, "Taille", "m", it) },
                )
                FieldRow(
                    { UnitField(bikeMass, { bikeMass = it }, "Vélo", "kg", it) },
                    { UnitField(difficulty, { difficulty = it }, "Difficulté", "%", it) },
                )
                FieldRow(
                    { UnitField(maxHr, { maxHr = it }, "FC max", "bpm", it, hint = "Pour les zones cardio") },
                    { UnitField(ftp, { ftp = it }, "FTP", "W", it, hint = "Pour les entraînements") },
                )
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    Text("Cycliste 3D", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !female,
                            onClick = { female = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text("Homme") }
                        SegmentedButton(
                            selected = female,
                            onClick = { female = true },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text("Femme") }
                    }
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = { commit() }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } },
    )
}

/** Two form fields of equal width side by side. */
@Composable
private fun FieldRow(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
        left(Modifier.weight(1f))
        right(Modifier.weight(1f))
    }
}

/** Text field with its unit as a suffix and an optional one-line hint underneath. */
@Composable
private fun UnitField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    unit: String,
    modifier: Modifier,
    hint: String? = null,
) {
    OutlinedTextField(
        value, onValueChange,
        label = { Text(label) },
        suffix = { Text(unit) },
        supportingText = hint?.let { { Text(it) } },
        singleLine = true,
        modifier = modifier,
    )
}
