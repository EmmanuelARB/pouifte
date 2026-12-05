package app.pouifte.spike.ble

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

class MainActivity : ComponentActivity() {
    private lateinit var session: BleSession

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The spike runs screen-on only; the foreground service comes with the real app.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        session = BleSession(this)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { SpikeScreen(session) } } }
    }

    override fun onDestroy() {
        session.disconnect()
        super.onDestroy()
    }

    private fun granted() = PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    @Composable
    private fun SpikeScreen(s: BleSession) {
        var allowed by remember { mutableStateOf(granted()) }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            allowed = granted()
        }
        val mono = Modifier.padding(vertical = 2.dp)

        Column(
            Modifier.safeDrawingPadding().padding(12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Pouifte — BLE spike (Noza S)", style = MaterialTheme.typography.titleLarge)
            Text("Status: ${s.status}")

            if (!allowed) {
                Button(onClick = { launcher.launch(PERMISSIONS) }) { Text("Grant Bluetooth permissions") }
                return@Column
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = s::startScan) { Text("Scan") }
                OutlinedButton(onClick = s::stopScan) { Text("Stop scan") }
                OutlinedButton(onClick = s::disconnect) { Text("Disconnect") }
            }
            s.devices.forEach { (device, label) ->
                Text("▶ $label", Modifier.clickable { s.connect(device) }.padding(vertical = 6.dp))
            }

            Text(
                "Power: ${s.power ?: "-"} W   Cadence: ${s.cadence?.let { "%.0f".format(it) } ?: "-"} rpm   " +
                    "Speed: ${s.speedKmh?.let { "%.1f".format(it) } ?: "-"} km/h",
                style = MaterialTheme.typography.titleMedium,
            )
            Text("Power source: ${s.powerSource}")

            Text("Trainer: ${s.trainerState}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("FE-C channel byte: 0x%02X".format(s.fecChannel))
                OutlinedButton(onClick = { s.fecChannel = if (s.fecChannel == 0x05) 0x00 else 0x05 }) { Text("Toggle 0x05/0x00") }
            }
            Text("Simulated grade (FE-C page 51, or FTMS 0x11 if present):")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-5.0, 0.0, 5.0, 10.0).forEach { g ->
                    Button(onClick = { s.setGrade(g) }) { Text("${g.toInt()} %") }
                }
            }
            Text("Last control point response: ${s.lastControlResponse}")

            Text("GATT table", style = MaterialTheme.typography.titleMedium)
            Text(s.gattTable.ifEmpty { "-" }, mono, fontFamily = FontFamily.Monospace, fontSize = 11.sp)

            Text("Log (${s.logPath})", style = MaterialTheme.typography.titleMedium)
            s.logTail.forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 10.sp) }
        }
    }
}
