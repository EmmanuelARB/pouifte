package app.pouifte.spike.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pouifte.spike.ble.protocol.ControlPointResponse
import app.pouifte.spike.ble.protocol.Fec
import app.pouifte.spike.ble.protocol.FecPage
import app.pouifte.spike.ble.protocol.parseFecPage
import app.pouifte.spike.ble.protocol.FtmsControlPoint
import app.pouifte.spike.ble.protocol.cadenceRpm
import app.pouifte.spike.ble.protocol.parseControlPointResponse
import app.pouifte.spike.ble.protocol.parseCyclingPowerMeasurement
import app.pouifte.spike.ble.protocol.parseFitnessMachineStatus
import app.pouifte.spike.ble.protocol.parseIndoorBikeData
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** 16-bit Bluetooth SIG UUID expanded on the base UUID. */
private fun sig(short: Int): UUID =
    UUID.fromString(String.format(Locale.ROOT, "0000%04x-0000-1000-8000-00805f9b34fb", short))

private val FTMS_SERVICE = sig(0x1826)
private val INDOOR_BIKE_DATA = sig(0x2AD2)
private val FTMS_CONTROL_POINT = sig(0x2AD9)
private val FTMS_STATUS = sig(0x2ADA)
private val CYCLING_POWER_MEASUREMENT = sig(0x2A63)
private val CCCD = sig(0x2902)

/** Proprietary trainer-control channels, only logged to identify the protocol in use. */
private val WAHOO_TRAINER = UUID.fromString("a026e005-0a7d-4ab3-97fa-f1500f9feb8b")
private val FEC_SERVICE = UUID.fromString("6e40fec1-b5a3-f393-e0a9-e50e24dcca9e")
private val FEC_OVER_BLE_RX = UUID.fromString("6e40fec2-b5a3-f393-e0a9-e50e24dcca9e")
private val FEC_OVER_BLE_TX = UUID.fromString("6e40fec3-b5a3-f393-e0a9-e50e24dcca9e")

/** Human-readable names for the UUIDs we expect to meet; anything else is shown raw. */
private val KNOWN = mapOf(
    sig(0x1800) to "Generic Access",
    sig(0x1801) to "Generic Attribute",
    sig(0x180A) to "Device Information",
    sig(0x180F) to "Battery",
    sig(0x1816) to "Cycling Speed and Cadence",
    sig(0x1818) to "Cycling Power",
    FTMS_SERVICE to "Fitness Machine (FTMS)",
    CYCLING_POWER_MEASUREMENT to "CP Measurement",
    sig(0x2A65) to "CP Feature",
    sig(0x2A66) to "CP Control Point",
    sig(0x2ACC) to "FTMS Feature",
    INDOOR_BIKE_DATA to "Indoor Bike Data",
    sig(0x2AD3) to "Training Status",
    sig(0x2AD6) to "Supported Resistance Range",
    sig(0x2AD8) to "Supported Power Range",
    FTMS_CONTROL_POINT to "FTMS Control Point",
    FTMS_STATUS to "FTMS Status",
    WAHOO_TRAINER to "Wahoo trainer extension (?)",
    FEC_SERVICE to "FE-C over BLE",
    FEC_OVER_BLE_RX to "FE-C rx",
    FEC_OVER_BLE_TX to "FE-C tx",
)

private fun ByteArray.hex() = joinToString(" ") { "%02X".format(it) }

private fun props(p: Int) = buildList {
    if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("R")
    if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("W")
    if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("Wnr")
    if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("N")
    if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("I")
}.joinToString("")

/**
 * One BLE session with the trainer. Everything runs on the main thread: GATT callbacks
 * arrive on a binder thread and are re-posted, so the state needs no locking.
 *
 * Android executes one GATT operation at a time and silently drops overlapping ones,
 * hence [ops]: each operation starts only after the previous one's callback (or a timeout).
 * Permissions are checked by the UI before any call, hence the MissingPermission suppression.
 */
@SuppressLint("MissingPermission")
class BleSession(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private val logFile = File(
        context.filesDir,
        "ble-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) + ".log",
    )
    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT)

    var status by mutableStateOf("Idle")
        private set
    val devices = mutableStateListOf<Pair<BluetoothDevice, String>>()
    var gattTable by mutableStateOf("")
        private set
    var power by mutableStateOf<Int?>(null)
        private set
    var cadence by mutableStateOf<Double?>(null)
        private set
    var speedKmh by mutableStateOf<Double?>(null)
        private set
    var powerSource by mutableStateOf("-")
        private set
    var lastControlResponse by mutableStateOf("-")
        private set
    var trainerState by mutableStateOf("-")
        private set

    /** ANT channel byte of the FE-C commands we send: 0x05 in Tacx-oriented code, 0x00 in the trainer's own frames. */
    var fecChannel by mutableStateOf(Fec.DEFAULT_CHANNEL)
    val logTail = mutableStateListOf<String>()

    val logPath: String get() = logFile.absolutePath

    private var gatt: BluetoothGatt? = null
    private val ops = ArrayDeque<Pair<String, () -> Boolean>>()
    private var busy = false
    private var hasControl = false
    private var prevCrank: Pair<Int, Int>? = null

    fun log(line: String) {
        val stamped = "${clock.format(Date())} $line"
        logFile.appendText(stamped + "\n")
        logTail.add(0, stamped)
        if (logTail.size > 40) logTail.removeAt(logTail.lastIndex)
    }

    // ---- Scan ----

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.device.name ?: result.scanRecord?.deviceName ?: return
            if (devices.none { it.first.address == result.device.address }) {
                val uuids = result.scanRecord?.serviceUuids?.joinToString { it.uuid.toString().substring(4, 8) }
                devices.add(result.device to "$name  [${result.device.address}]  adv: $uuids  rssi ${result.rssi}")
                log("SCAN $name ${result.device.address} adv=$uuids")
            }
        }

        override fun onScanFailed(errorCode: Int) {
            status = "Scan failed ($errorCode)"
            log("SCAN FAILED $errorCode")
        }
    }

    /** Unfiltered scan: the Noza S may not advertise FTMS/CPS in its advertising packet. */
    fun startScan() {
        devices.clear()
        val scanner = adapter?.bluetoothLeScanner ?: run { status = "Bluetooth is off"; return }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCallback)
        status = "Scanning (15 s)…"
        main.postDelayed({ stopScan() }, 15_000)
    }

    fun stopScan() {
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        if (status.startsWith("Scanning")) status = "Scan stopped"
    }

    // ---- Connection ----

    fun connect(device: BluetoothDevice) {
        stopScan()
        disconnect()
        status = "Connecting to ${device.name}…"
        log("CONNECT ${device.name} ${device.address}")
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        gatt?.let {
            log("DISCONNECT")
            it.disconnect()
            it.close()
        }
        gatt = null
        ops.clear()
        busy = false
        hasControl = false
        prevCrank = null
    }

    // ---- Operation queue ----

    private fun enqueue(label: String, op: () -> Boolean) {
        ops.addLast(label to op)
        if (!busy) next()
    }

    private val timeout = Runnable {
        log("TIMEOUT waiting for previous GATT op")
        busy = false
        next()
    }

    private fun next() {
        val (label, op) = ops.removeFirstOrNull() ?: return
        busy = true
        log("OP $label")
        if (!op()) {
            log("OP FAILED to start: $label")
            busy = false
            next()
            return
        }
        main.postDelayed(timeout, 3_000)
    }

    private fun done() {
        main.removeCallbacks(timeout)
        busy = false
        next()
    }

    private fun subscribe(c: BluetoothGattCharacteristic) {
        val indicate = c.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
        val value = if (indicate) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        val g = gatt ?: return
        val cccd = c.getDescriptor(CCCD) ?: run { log("NO CCCD on ${c.uuid}"); return }
        enqueue("subscribe ${KNOWN[c.uuid] ?: c.uuid} (${if (indicate) "indicate" else "notify"})") {
            g.setCharacteristicNotification(c, true) &&
                g.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
        }
    }

    private fun writeControlPoint(label: String, bytes: ByteArray) {
        val g = gatt ?: return
        val c = g.getService(FTMS_SERVICE)?.getCharacteristic(FTMS_CONTROL_POINT)
        if (c == null) {
            log("NO FTMS Control Point: cannot send $label")
            lastControlResponse = "No FTMS Control Point on this device"
            return
        }
        enqueue("write CP $label [${bytes.hex()}]") {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothStatusCodes.SUCCESS
        }
    }

    private fun writeFec(label: String, page: ByteArray) {
        val g = gatt ?: return
        val c = g.getService(FEC_SERVICE)?.getCharacteristic(FEC_OVER_BLE_TX) ?: return
        val bytes = Fec.encode(page, channel = fecChannel)
        enqueue("write FE-C $label [${bytes.hex()}]") {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothStatusCodes.SUCCESS
        }
    }

    /**
     * Sets the simulated grade. The Noza S has no FTMS, only FE-C over BLE: page 51 (track
     * resistance), then a page 70 request for page 71 (command status) to learn whether the
     * trainer accepted it, instead of relying on the rider's feeling alone.
     */
    fun setGrade(percent: Double) {
        if (gatt?.getService(FEC_SERVICE) != null && gatt?.getService(FTMS_SERVICE) == null) {
            writeFec("grade $percent %", Fec.trackResistance(percent))
            main.postDelayed({ writeFec("request page 71", Fec.requestDataPage(0x47)) }, 500)
            return
        }
        if (!hasControl) {
            writeControlPoint("requestControl", FtmsControlPoint.requestControl())
            writeControlPoint("startOrResume", FtmsControlPoint.startOrResume())
        }
        writeControlPoint("grade $percent %", FtmsControlPoint.setIndoorBikeSimulation(percent))
    }

    // ---- GATT callbacks (binder thread -> main thread) ----

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, newState: Int) = main.post {
            log("STATE status=$st newState=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                status = "Connected, discovering services…"
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                status = "Disconnected (status $st)"
                busy = false
                ops.clear()
                hasControl = false
            }
        }.let {}

        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) = main.post {
            gattTable = g.services.joinToString("\n") { s ->
                "■ ${KNOWN[s.uuid] ?: ""} ${s.uuid}\n" + s.characteristics.joinToString("\n") { c ->
                    "   · ${KNOWN[c.uuid] ?: ""} ${c.uuid} [${props(c.properties)}]"
                }
            }
            log("GATT TABLE\n$gattTable")
            status = "Ready (${g.services.size} services)"
            val wanted = setOf(INDOOR_BIKE_DATA, FTMS_STATUS, FTMS_CONTROL_POINT, CYCLING_POWER_MEASUREMENT, WAHOO_TRAINER, FEC_OVER_BLE_RX)
            g.services.flatMap { it.characteristics }.filter { it.uuid in wanted }.forEach(::subscribe)
        }.let {}

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, st: Int) = main.post {
            log("DESC WRITE ${KNOWN[d.characteristic.uuid] ?: d.characteristic.uuid} status=$st")
            done()
        }.let {}

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, st: Int) = main.post {
            log("CHAR WRITE ${KNOWN[c.uuid] ?: c.uuid} status=$st")
            done()
        }.let {}

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            main.post { onValue(c.uuid, value) }
        }
    }

    private fun onValue(uuid: UUID, v: ByteArray) {
        log("RX ${KNOWN[uuid] ?: uuid} [${v.hex()}]")
        when (uuid) {
            INDOOR_BIKE_DATA -> parseIndoorBikeData(v)?.let { d ->
                d.powerWatts?.let { power = it; powerSource = "FTMS Indoor Bike Data" }
                d.cadenceRpm?.let { cadence = it }
                d.speedKmh?.let { speedKmh = it }
            } ?: log("PARSE FAILED Indoor Bike Data")

            CYCLING_POWER_MEASUREMENT -> parseCyclingPowerMeasurement(v)?.let { m ->
                // FTMS power wins when both are present: same trainer, one source of truth.
                if (powerSource == "-" || powerSource == "Cycling Power") {
                    power = m.power
                    powerSource = "Cycling Power"
                }
                val revs = m.crankRevs
                val time = m.crankEventTime
                if (revs != null && time != null) {
                    prevCrank?.let { (pr, pt) -> cadenceRpm(pr, pt, revs, time)?.let { cadence = it } }
                    prevCrank = revs to time
                }
            } ?: log("PARSE FAILED Cycling Power Measurement")

            FTMS_CONTROL_POINT -> parseControlPointResponse(v)?.let { r ->
                lastControlResponse = "op 0x%02X → %s".format(r.requestOpCode, r::class.simpleName)
                if (r.requestOpCode == 0x00 && r is ControlPointResponse.Success) hasControl = true
            }

            FTMS_STATUS -> log("STATUS ${parseFitnessMachineStatus(v)}")

            FEC_OVER_BLE_RX -> onFec(v)
        }
    }

    private fun onFec(v: ByteArray) {
        val frame = Fec.decode(v) ?: run { log("FE-C BAD FRAME"); return }
        when (val p = parseFecPage(frame.page)) {
            is FecPage.SpecificTrainerData -> {
                p.powerW?.let { power = it; powerSource = "FE-C page 25" }
                p.cadenceRpm?.let { cadence = it.toDouble() }
                trainerState = "FE state ${p.feState}, trainer status bits 0b${p.trainerStatus.toString(2)}"
            }
            is FecPage.GeneralFeData -> p.speedMps?.let { speedKmh = it * 3.6 }
            is FecPage.CommandStatus -> {
                lastControlResponse = "FE-C page 71: last cmd 0x%02X seq %d status %d data [%s]"
                    .format(p.lastCommand, p.sequence, p.status, p.data.hex())
                log("CMD STATUS $lastControlResponse")
            }
            is FecPage.TrackResistance -> log("TRACK RESISTANCE echo ${p.gradePercent} % crr ${p.crr}")
            is FecPage.Other, null -> Unit
        }
    }
}
