package app.pouifte.ui.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import app.pouifte.ui.components.PouifteTopBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pouifte.R
import app.pouifte.domain.workout.StepKind
import app.pouifte.domain.workout.Workout
import app.pouifte.domain.workout.WorkoutCatalog
import app.pouifte.domain.workout.WorkoutDifficulty
import app.pouifte.domain.workout.WorkoutStyle
import app.pouifte.ui.rememberLang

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
    var difficulty by remember { mutableStateOf(WorkoutDifficulty.NORMAL) }
    val lang = rememberLang()
    Scaffold(
        topBar = {
            PouifteTopBar(title = stringResource(R.string.workout_title), onBack = onBack)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ftpW <= 0) {
                Text(
                    stringResource(R.string.workout_need_ftp),
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                Text(stringResource(R.string.workout_ftp_info, ftpW))
            }
            Text(
                stringResource(R.string.workout_difficulty_power, (difficulty.powerFactor * 100).toInt()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkoutCatalog.DURATIONS_MIN.forEach { m ->
                    FilterChip(
                        selected = !ftpTestMode && m == minutes,
                        onClick = { minutes = m; ftpTestMode = false },
                        label = { Text(stringResource(R.string.workout_duration_chip, m)) },
                    )
                }
                FilterChip(selected = ftpTestMode, onClick = { ftpTestMode = true }, label = { Text(stringResource(R.string.workout_ftp_test_chip)) })
                Spacer(Modifier.weight(1f))
                WorkoutDifficulty.entries.forEach { level ->
                    FilterChip(
                        selected = difficulty == level,
                        onClick = { difficulty = level },
                        label = { Text(workoutDifficultyLabel(level)) },
                    )
                }
            }
            if (!ftpTestMode) Text(
                if (minutes == 15) stringResource(R.string.workout_duration_15)
                else stringResource(R.string.workout_duration_full, minutes, minutes - 10),
                style = MaterialTheme.typography.bodySmall,
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ftpTestMode) item(key = "ftp-test") {
                    val test = remember(lang, difficulty) { WorkoutCatalog.ftpTest(lang).withDifficulty(difficulty) }
                    Card(Modifier.fillMaxWidth().clickable { onStart(test) }) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${WorkoutStyle.FTP_TEST.label(lang)} · ${test.totalMin} min", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(WorkoutStyle.FTP_TEST.description(lang), style = MaterialTheme.typography.bodyMedium)
                            WorkoutChart(test)
                            Text(
                                stringResource(R.string.workout_ftp_test_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(if (ftpTestMode) emptyList() else WorkoutCatalog.GRID_STYLES, key = { it.key }) { style ->
                    val workout = remember(style, minutes, lang, difficulty) {
                        WorkoutCatalog.build(style, minutes, lang).withDifficulty(difficulty)
                    }
                    val avgW = (workout.averageFraction * ftpW).toInt()
                    val kj = avgW * workout.durationS / 1000
                    Card(
                        Modifier.fillMaxWidth().then(if (ftpW > 0) Modifier.clickable { onStart(workout) } else Modifier),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(style.label(lang), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(
                                style.description(lang, difficulty),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            WorkoutChart(workout)
                            val efforts = workout.steps.count { it.kind == StepKind.WORK }
                            val effortsText = pluralStringResource(R.plurals.workout_effort_blocks, efforts, efforts)
                            Text(
                                if (ftpW > 0) stringResource(R.string.workout_efforts_summary, avgW, kj, effortsText)
                                else effortsText,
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

@Composable
private fun workoutDifficultyLabel(difficulty: WorkoutDifficulty): String = stringResource(
    when (difficulty) {
        WorkoutDifficulty.EASY -> R.string.workout_difficulty_easy
        WorkoutDifficulty.NORMAL -> R.string.workout_difficulty_normal
        WorkoutDifficulty.HARD -> R.string.workout_difficulty_hard
    },
)
