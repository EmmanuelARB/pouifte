package app.pouifte.ui.workout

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pouifte.domain.workout.StepKind
import app.pouifte.domain.workout.Workout
import app.pouifte.domain.workout.WorkoutCatalog
import app.pouifte.domain.workout.WorkoutStyle

/** Pick a duration and a style; a tap starts the ride in training mode (trainer held at target watts). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutPickerScreen(
    ftpW: Int,
    onBack: () -> Unit,
    onStart: (Workout) -> Unit,
) {
    var minutes by remember { mutableIntStateOf(30) }
    var ftpTestMode by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Entraînement") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ftpW <= 0) {
                Text(
                    "Renseigne ta FTP dans ton profil (crayon sur la liste des profils) : les puissances " +
                        "cibles en sont des pourcentages. Tu peux aussi la mesurer avec le test FTP ci-dessous.",
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Text("FTP $ftpW W · le home trainer tient les watts demandés, ta vitesse à l'écran suit tes watts réels et la pente du tracé.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkoutCatalog.DURATIONS_MIN.forEach { m ->
                    FilterChip(
                        selected = !ftpTestMode && m == minutes,
                        onClick = { minutes = m; ftpTestMode = false },
                        label = { Text("$m min") },
                    )
                }
                FilterChip(selected = ftpTestMode, onClick = { ftpTestMode = true }, label = { Text("Test FTP") })
            }
            if (!ftpTestMode) Text(
                if (minutes == 15) "15 min : pas d'échauffement ni de retour au calme."
                else "$minutes min en tout : 5 min d'échauffement, ${minutes - 10} min de travail, 5 min de retour au calme.",
                style = MaterialTheme.typography.bodySmall,
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ftpTestMode) item(key = "ftp-test") {
                    val test = remember { WorkoutCatalog.ftpTest() }
                    Card(Modifier.fillMaxWidth().clickable { onStart(test) }) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${WorkoutStyle.FTP_TEST.label} · ${test.totalMin} min", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(WorkoutStyle.FTP_TEST.description, style = MaterialTheme.typography.bodyMedium)
                            WorkoutChart(test)
                            Text(
                                "Fonctionne même sans FTP renseignée. À la fin, la FTP mesurée peut être enregistrée dans ton profil.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(if (ftpTestMode) emptyList() else WorkoutCatalog.GRID_STYLES, key = { it.key }) { style ->
                    val workout = remember(style, minutes) { WorkoutCatalog.build(style, minutes) }
                    val avgW = (workout.averageFraction * ftpW).toInt()
                    val kj = avgW * workout.durationS / 1000
                    Card(
                        Modifier.fillMaxWidth().then(if (ftpW > 0) Modifier.clickable { onStart(workout) } else Modifier),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(style.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(style.description, style = MaterialTheme.typography.bodyMedium)
                            WorkoutChart(workout)
                            val efforts = workout.steps.count { it.kind == StepKind.WORK }
                            Text(
                                if (ftpW > 0) "moyenne $avgW W · environ $kj kJ · $efforts bloc${if (efforts > 1) "s" else ""} de travail"
                                else "$efforts bloc${if (efforts > 1) "s" else ""} de travail",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
