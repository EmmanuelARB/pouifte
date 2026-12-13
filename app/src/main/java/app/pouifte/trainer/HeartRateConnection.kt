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
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import app.pouifte.R
import app.pouifte.session.LinkState
import app.pouifte.session.LinkStatus
import app.pouifte.domain.hr.parseHeartRateMeasurement
import java.util.UUID

private fun hrvSig(short: Int): UUID =
    UUID.fromString(String.format(java.util.Locale.ROOT, "0000%04x-0000-1000-8000-00805f9b34fb", short))

/**
 * Cardio strap link: standard BLE Heart Rate service (0x180D / 0x2A37), which every chest strap
 * exposes (Garmin HRM, Polar H10, Wahoo TICKR). Runs alongside the trainer link: BLE allows both.
 *
 * Kept separate from [TrainerConnection] on purpose: a strap that is absent or asleep must never
 * disturb the ride, so failures here only change a status string.
 */
@SuppressLint("MissingPermission")
class HeartRateConnection(
    private val context: Context,
    private val onHeartRate: (bpm: Int, tMs: Long) -> Unit,
    private val onLinkState: (LinkState) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private var gatt: BluetoothGatt? = null
    private var busy = false

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.device.name ?: result.scanRecord?.deviceName ?: ""
            val services = result.scanRecord?.serviceUuids?.map { it.uuid }.orEmpty()
            if (gatt == null && HR_SERVICE in services) {
                Log.i(TAG, "heart rate strap found: ${name.ifEmpty { "sans nom" }} [${result.device.address}]")
                stopScan()
                connect(result.device)
            }
        }

        override fun onScanFailed(errorCode: Int) = onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_hr_scan_failed, errorCode)))
    }

    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        // The Heart Rate service is advertised by straps even when bonded, unlike some trainers.
        scanner.startScan(null, settings, scanCallback)
        onLinkState(LinkState(LinkStatus.SEARCHING, context.getString(R.string.trainer_hr_searching)))
        main.postDelayed({
            if (gatt == null) {
                stopScan()
                onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_hr_absent)))
            }
        }, 20_000)
    }

    private fun stopScan() {
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    private fun connect(device: BluetoothDevice) {
        onLinkState(LinkState(LinkStatus.SEARCHING, context.getString(R.string.trainer_hr_connecting)))
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
        stopScan()
    }

    private fun subscribe(c: BluetoothGattCharacteristic) {
        val g = gatt ?: return
        val cccd = c.getDescriptor(CCCD) ?: return
        busy = true
        val ok = g.setCharacteristicNotification(c, true) &&
            g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
            BluetoothStatusCodes.SUCCESS
        if (!ok) busy = false
        main.postDelayed({ busy = false }, 3_000)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
            Log.i(TAG, "cardio state: status=$status newState=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_hr_disconnected, status)))
                runCatching { g.close() }
                gatt = null
            }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                val c = g.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT)
                if (c == null) {
                    onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_hr_no_service)))
                } else {
                    subscribe(c)
                    onLinkState(LinkState(LinkStatus.OK, context.getString(R.string.trainer_hr_ready)))
                }
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            main.post { busy = false }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (c.uuid != HR_MEASUREMENT) return
            val now = SystemClock.elapsedRealtime()
            val sample = parseHeartRateMeasurement(value)
            if (sample == null) {
                Log.w(TAG, "bad heart rate payload: ${value.size} bytes")
                return
            }
            main.post { onHeartRate(sample.bpm, now) }
        }
    }

    companion object {
        private const val TAG = "HeartRateConnection"
        private val HR_SERVICE = hrvSig(0x180D)
        private val HR_MEASUREMENT = hrvSig(0x2A37)
        private val CCCD = hrvSig(0x2902)
    }
}
