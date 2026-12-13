package app.pouifte.trainer

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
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
import app.pouifte.domain.cadence.CadenceCalculator
import app.pouifte.domain.cadence.parseCscMeasurement
import java.util.UUID

private fun sig(short: Int): UUID =
    UUID.fromString(String.format(java.util.Locale.ROOT, "0000%04x-0000-1000-8000-00805f9b34fb", short))

/**
 * Cadence sensor link: standard BLE Cycling Speed and Cadence service (0x1816 / 0x2A5B), what
 * Garmin, Wahoo, Magene or Coospo cadence sensors expose over Bluetooth. Same contract as
 * [HeartRateConnection]: a missing sensor only changes a status string.
 *
 * Everything seen is logged under [TAG] (every advertiser once, every notification of the
 * sensor), so a new sensor can be sniffed with `adb logcat -s CadenceSensor`.
 */
@SuppressLint("MissingPermission")
class CadenceConnection(
    private val context: Context,
    private val onCadence: (rpm: Int, tMs: Long) -> Unit,
    private val onLinkState: (LinkState) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    private var gatt: BluetoothGatt? = null
    private val calculator = CadenceCalculator()
    private var lastEventMs = 0L
    private val seen = HashSet<String>()

    /** Silence means "not pedalling": the sensor stops sending new crank events. */
    private val stillCheck = object : Runnable {
        override fun run() {
            if (gatt != null && lastEventMs != 0L &&
                SystemClock.elapsedRealtime() - lastEventMs > CadenceCalculator.STILL_AFTER_MS
            ) {
                onCadence(0, SystemClock.elapsedRealtime())
            }
            main.postDelayed(this, 1_000)
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord
            val services = record?.serviceUuids?.map { it.uuid }.orEmpty()
            val name = result.device.name ?: record?.deviceName ?: ""
            if (seen.add(result.device.address)) {
                val manufacturer = record?.manufacturerSpecificData?.let { m ->
                    (0 until m.size()).joinToString { "0x%04x=%s".format(m.keyAt(it), m.valueAt(it).toHex()) }
                }
                Log.i(TAG, "advertiser ${result.device.address} '$name' rssi=${result.rssi} services=$services manufacturer=$manufacturer")
            }
            if (gatt == null && CSC_SERVICE in services) {
                Log.i(TAG, "cadence sensor found: ${name.ifEmpty { "sans nom" }} [${result.device.address}]")
                stopScan()
                connect(result.device)
            }
        }

        override fun onScanFailed(errorCode: Int) = onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_cadence_scan_failed, errorCode)))
    }

    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback)
        onLinkState(LinkState(LinkStatus.SEARCHING, context.getString(R.string.trainer_cadence_searching)))
        main.postDelayed({
            if (gatt == null) {
                stopScan()
                onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_cadence_absent)))
            }
        }, 30_000)
    }

    private fun stopScan() {
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
    }

    private fun connect(device: BluetoothDevice) {
        onLinkState(LinkState(LinkStatus.SEARCHING, context.getString(R.string.trainer_cadence_connecting)))
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        main.removeCallbacks(stillCheck)
        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
        stopScan()
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                Log.i(TAG, "state: status=$status newState=$newState")
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    g.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_cadence_disconnected, status)))
                    runCatching { g.close() }
                    gatt = null
                    main.removeCallbacks(stillCheck)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                g.services.forEach { s ->
                    Log.i(TAG, "service ${s.uuid}: " + s.characteristics.joinToString { "${it.uuid} props=0x%x".format(it.properties) })
                }
                val c = g.getService(CSC_SERVICE)?.getCharacteristic(CSC_MEASUREMENT)
                val cccd = c?.getDescriptor(CCCD)
                if (c == null || cccd == null) {
                    onLinkState(LinkState(LinkStatus.OFF, context.getString(R.string.trainer_cadence_no_service)))
                    return@post
                }
                g.setCharacteristicNotification(c, true)
                g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                onLinkState(LinkState(LinkStatus.OK, context.getString(R.string.trainer_cadence_ready)))
                calculator.reset()
                lastEventMs = SystemClock.elapsedRealtime()
                main.removeCallbacks(stillCheck)
                main.postDelayed(stillCheck, 1_000)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            Log.i(TAG, "notify ${c.uuid}: ${value.toHex()}")
            if (c.uuid != CSC_MEASUREMENT) return
            val sample = parseCscMeasurement(value) ?: return Unit.also { Log.w(TAG, "bad CSC payload") }
            val crank = sample.crank ?: return // a wheel-only sensor has no cadence
            val now = SystemClock.elapsedRealtime()
            val rpm = calculator.update(crank) ?: return
            lastEventMs = now
            main.post {
                onLinkState(LinkState(LinkStatus.OK, context.getString(R.string.trainer_cadence_rpm, rpm)))
                onCadence(rpm, now)
            }
        }
    }

    companion object {
        private const val TAG = "CadenceSensor"
        private val CSC_SERVICE = sig(0x1816)
        private val CSC_MEASUREMENT = sig(0x2A5B)
        private val CCCD = sig(0x2902)
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
