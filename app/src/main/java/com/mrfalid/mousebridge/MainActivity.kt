package com.mrfalid.mousebridge

import android.Manifest
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.*
import java.util.UUID

class MainActivity : Activity() {
    private val bluetooth by lazy { getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager }
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private lateinit var status: TextView
    private lateinit var devices: LinearLayout

    // Nordic UART Service profile; verify these UUIDs against the ESP32 firmware before protocol use.
    private val serviceUuid = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    private val rxUuid = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
    private val txUuid = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
    private val cccdUuid = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun permissionsGranted(): Boolean =
        if (Build.VERSION.SDK_INT >= 31) has(Manifest.permission.BLUETOOTH_SCAN) && has(Manifest.permission.BLUETOOTH_CONNECT)
        else has(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun requestBlePermissions() {
        val requested = if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        requestPermissions(requested, 41)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
        }
        status = TextView(this).apply { textSize = 18f; text = "MouseBridge — не подключено" }
        devices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Найти BLE-устройства"
            setOnClickListener {
                if (permissionsGranted()) startScan() else requestBlePermissions()
            }
        })
        root.addView(Button(this).apply {
            text = "Отключиться"
            setOnClickListener { disconnect() }
        })
        root.addView(devices)
        setContentView(ScrollView(this).apply { addView(root) })
        if (!permissionsGranted()) requestBlePermissions()
    }

    private fun startScan() {
        if (!bluetooth.adapter.isEnabled) {
            status.text = "Включите Bluetooth"
            return
        }
        devices.removeAllViews()
        status.text = "Поиск устройств…"
        scanner = bluetooth.adapter.bluetoothLeScanner
        try {
            scanner?.startScan(scanCallback)
        } catch (_: SecurityException) {
            status.text = "Нет разрешения на Bluetooth Scan"
        }
    }

    private fun stopScan() {
        try { scanner?.stopScan(scanCallback) } catch (_: SecurityException) { }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            runOnUiThread {
                val name = result.scanRecord?.deviceName ?: try { device.name } catch (_: SecurityException) { null } ?: "BLE device"
                val button = Button(this@MainActivity)
                button.text = name + " (" + device.address + ")"
                button.setOnClickListener { stopScan(); connect(device) }
                if (devices.findViewWithTag<Button>(device.address) == null) {
                    button.tag = device.address
                    devices.addView(button)
                }
            }
        }
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread { status.text = "Ошибка сканирования: " + errorCode }
        }
    }

    private fun connect(device: BluetoothDevice) {
        status.text = "Подключение…"
        try {
            gatt = if (Build.VERSION.SDK_INT >= 23)
                device.connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE)
            else device.connectGatt(this, false, callback)
        } catch (_: SecurityException) {
            status.text = "Нет разрешения на Bluetooth Connect"
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                runOnUiThread { status.text = "Подключено; обнаружение сервисов…" }
                g.discoverServices()
            } else {
                writeCharacteristic = null
                runOnUiThread { status.text = "Отключено (код " + statusCode + ")" }
                g.close()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread { status.text = "Ошибка обнаружения сервисов: " + statusCode }
                return
            }
            val service = g.getService(serviceUuid)
            val tx = service?.getCharacteristic(txUuid)
            writeCharacteristic = service?.getCharacteristic(rxUuid)
            if (tx != null) {
                g.setCharacteristicNotification(tx, true)
                val descriptor = tx.getDescriptor(cccdUuid)
                if (descriptor != null) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(descriptor)
                    }
                }
            }
            runOnUiThread {
                status.text = if (writeCharacteristic != null) "Подключено — UART-профиль найден" else
                    "Подключено, но ожидаемый UART-профиль не найден"
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            runOnUiThread { status.text = "Получено " + value.size + " байт от ESP32" }
        }

        @Deprecated("Android 13 callback")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            onCharacteristicChanged(g, characteristic, characteristic.value ?: byteArrayOf())
        }
    }

    private fun disconnect() {
        stopScan()
        try { gatt?.disconnect(); gatt?.close() } catch (_: SecurityException) { }
        gatt = null
        writeCharacteristic = null
        status.text = "Отключено"
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }
}
