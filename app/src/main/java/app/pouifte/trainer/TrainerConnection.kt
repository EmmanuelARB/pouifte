package app.pouifte.trainer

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
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.pouifte.R
import app.pouifte.session.LinkState
import app.pouifte.session.LinkStatus
import app.pouifte.domain.trainer.Fec
import app.pouifte.domain.trainer.FecPage
import java.util.UUID

private fun sig(short: Int): UUID =
    UUID.fromString(String.format(java.util.Locale.ROOT, "0000%04x-0000-1000-8000-00805f9b34fb", short))

/**
 * BLE link to the trainer, as validated in spike 01: the Xplova Noza S has no FTMS, it speaks
 * FE-C over BLE (Tacx-style tunnel). Power comes from FE-C page 25, grade goes out as page 51 on
 * channel 0x05, and the trainer never confirms commands, so callers must resend them.
 *
 * GATT operations are serialized: Android drops overlapping ones silently. All callbacks are
 * re-posted on the main thread; state is read from there.
 */
@SuppressLint("MissingPermission")
class TrainerConnection(
    private val context: Context,
    private val onPower: (watts: Int, cadenceRpm: Int?, tMs: Long) -> Unit,
    private val onLinkState: (LinkState) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter

    private var gatt: BluetoothGatt? = null
    private val ops = ArrayDeque<Pair<String, () -> Boolean>>()
    private var busy = false
    private var lastGrade: Double? = null
    private var connectAttempts = 0
    private var fecFrames = 0
    private val pages = HashMap<Int, Int>()
    private var stopping = false

    val isConnected: Boolean get() = gatt != null

    // ---- scan ----

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.device.name ?: result.scanRecord?.deviceName ?: return
            Log.i(TAG, "scan: $name [${result.device.address}]")
            if (gatt == null && (name.contains("NOZA", ignoreCase = true) || advertisesFec(result))) {
                stopScan()
                connect(result.device)
            }
        }

        override fun onScanFailed(errorCode: Int) = onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_scan_failed, errorCode)))
    }

    private fun advertisesFec(result: ScanResult): Boolean =
        result.scanRecord?.serviceUuids?.any { it.uuid == FEC_SERVICE } == true

    /** Filtered scan: the Noza S advertises its FE-C service, and matching names cover the rest. */
    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: run {
            onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_bluetooth_off)))
            return
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        // Unfiltered on purpose: spike 01 showed the Noza S advertising 1818+fec1, but a bonded
        // trainer can stop advertising service UUIDs, which would make a service filter blind.
        scanner.startScan(null, settings, scanCallback)
        onLinkState(LinkState(LinkStatus.SEARCHING, context.getString(R.string.trainer_searching)))
        main.postDelayed({ if (gatt == null) { stopScan(); onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_not_found))) } }, 20_000)
    }

    private fun stopScan() {
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    // ---- connect ----

    private fun connect(device: BluetoothDevice) {
        onLinkState(LinkState(LinkStatus.SEARCHING, context.getString(R.string.trainer_connecting)))
        Log.i(TAG, "connecting to ${device.address}")
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        stopping = true
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
        ops.clear()
        busy = false
        lastGrade = null
    }

    // ---- operations ----

    private fun enqueue(label: String, op: () -> Boolean) {
        ops.addLast(label to op)
        if (!busy) next()
    }

    private val timeout = Runnable {
        Log.w(TAG, "GATT op timeout")
        busy = false
        next()
    }

    private fun next() {
        val (label, op) = ops.removeFirstOrNull() ?: return
        busy = true
        if (!op()) {
            Log.w(TAG, "op failed to start: $label")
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

    /** Simulated grade in % (already scaled by the difficulty setting). Page 51, channel 0x05. */
    fun setGrade(percent: Double) {
        val g = gatt ?: return
        val c = g.getService(FEC_SERVICE)?.getCharacteristic(FEC_OVER_BLE_TX) ?: return
        if (lastGrade != null && kotlin.math.abs(lastGrade!! - percent) < 1e-9 && ops.isEmpty()) {
            // Resend is deliberate (no acknowledgement at all from this trainer).
        }
        lastGrade = percent
        val bytes = Fec.encode(Fec.trackResistance(percent), channel = FEC_CHANNEL)
        enqueue("grade $percent") {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothStatusCodes.SUCCESS
        }
    }

    /** ERG mode: the trainer holds [watts] whatever the rider's cadence. Page 49, channel 0x05. */
    fun setTargetPower(watts: Int) {
        val g = gatt ?: return
        val c = g.getService(FEC_SERVICE)?.getCharacteristic(FEC_OVER_BLE_TX) ?: return
        val bytes = Fec.encode(Fec.targetPower(watts), channel = FEC_CHANNEL)
        enqueue("target power $watts") {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                BluetoothStatusCodes.SUCCESS
        }
    }

    private fun subscribe(c: BluetoothGattCharacteristic) {
        val g = gatt ?: return
        val cccd = c.getDescriptor(CCCD) ?: return
        val indication = c.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
        val value = if (indication) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        enqueue("subscribe ${c.uuid}") {
            g.setCharacteristicNotification(c, true) &&
                g.writeDescriptor(cccd, value) == BluetoothStatusCodes.SUCCESS
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) = main.post {
            Log.i(TAG, "connection state: status=$status newState=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                onLinkState(LinkState(LinkStatus.SEARCHING, context.getString(R.string.trainer_connected_discovering)))
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_disconnected, status)))
                runCatching { g.close() }
                gatt = null
                busy = false
                ops.clear()
                // status 133 is the usual "link lost / stale GATT" case: one clean retry helps.
                if (connectAttempts < MAX_CONNECT_ATTEMPTS && !stopping) {
                    connectAttempts++
                    Log.i(TAG, "retrying connection (attempt ${connectAttempts + 1})")
                    main.postDelayed({ if (gatt == null) startScan() }, 1_500)
                }
            }
        }.let {}

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = main.post {
            Log.i(TAG, "services discovered: status=$status, count=${g.services.size}")
            val fec = g.getService(FEC_SERVICE) != null
            val ftms = g.getService(FTMS_SERVICE) != null
            when {
                fec -> {
                    g.getService(FEC_SERVICE)?.getCharacteristic(FEC_OVER_BLE_RX)?.let(::subscribe)
                    onLinkState(LinkState(LinkStatus.OK, context.getString(R.string.trainer_ready_fec)))
                }
                ftms -> {
                    g.getService(FTMS_SERVICE)?.getCharacteristic(sig(0x2AD2))?.let(::subscribe)
                    onLinkState(LinkState(LinkStatus.OK, context.getString(R.string.trainer_ready_ftms)))
                }
                else -> onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_no_fec_ftms)))
            }
            // Cycling Power as a fallback power source; FE-C page 25 wins when both speak.
            g.getService(sig(0x1818))?.getCharacteristic(sig(0x2A63))?.let(::subscribe)
        }.let {}

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = main.post { done() }.let {}

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = main.post { done() }.let {}

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val now = android.os.SystemClock.elapsedRealtime()
            main.post { onValue(c.uuid, value, now) }
        }
    }

    private fun onValue(uuid: UUID, value: ByteArray, nowMs: Long) {
        when (uuid) {
            FEC_OVER_BLE_RX -> {
                fecFrames++
                val pageNumber = value.getOrNull(4)?.toInt()?.and(0xFF) ?: -1
                pages[pageNumber] = (pages[pageNumber] ?: 0) + 1
                if (fecFrames % 40 == 1) {
                    // Page census: page 25 (0x19) carries power; its absence here would explain
                    // a session that stays at 0 W while the trainer is linked.
                    Log.i(TAG, "FE-C frames=$fecFrames pages=${pages.entries.sortedBy { it.key }.joinToString { "0x%02X:%d".format(it.key, it.value) }}")
                }
                val frame = Fec.decode(value) ?: run {
                    Log.w(TAG, "bad FE-C frame: ${value.joinToString(" ") { "%02X".format(it) }}")
                    return
                }
                val page = app.pouifte.domain.trainer.parseFecPage(frame.page)
                if (page is FecPage.SpecificTrainerData) {
                    page.powerW?.let { onPower(it, page.cadenceRpm, nowMs) }
                }
            }
            sig(0x2A63) -> app.pouifte.domain.trainer.parseCyclingPowerMeasurement(value)?.let { m ->
                onPower(m.power, null, nowMs)
            }
        }
    }

    companion object {
        private const val TAG = "TrainerConnection"
        private val FEC_SERVICE = UUID.fromString("6e40fec1-b5a3-f393-e0a9-e50e24dcca9e")
        private val FEC_OVER_BLE_RX = UUID.fromString("6e40fec2-b5a3-f393-e0a9-e50e24dcca9e")
        private val FEC_OVER_BLE_TX = UUID.fromString("6e40fec3-b5a3-f393-e0a9-e50e24dcca9e")
        private val FTMS_SERVICE = sig(0x1826)
        private val CCCD = sig(0x2902)
        private const val FEC_CHANNEL = 0x05
        private const val MAX_CONNECT_ATTEMPTS = 2
    }
}
