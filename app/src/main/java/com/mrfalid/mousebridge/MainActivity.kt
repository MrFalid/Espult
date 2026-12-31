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

    // Both UUIDs were recovered from the original MouseBridge IPA.
    private val serviceUuid = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    private val writeUuid = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")

    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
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
            text = "Найти ESP32_MouseBridge"
            setOnClickListener { if (permissionsGranted()) startScan() else requestBlePermissions() }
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
        status.text = "Поиск BLE-устройств…"
        scanner = bluetooth.adapter.bluetoothLeScanner
        try { scanner?.startScan(scanCallback) }
        catch (_: SecurityException) { status.text = "Нет разрешения на Bluetooth Scan" }
    }

    private fun stopScan() {
        try { scanner?.stopScan(scanCallback) } catch (_: SecurityException) { }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            runOnUiThread {
                val name = result.scanRecord?.deviceName ?: try { device.name } catch (_: SecurityException) { null } ?: "BLE device"
                if (devices.findViewWithTag<Button>(device.address) == null) {
                    devices.addView(Button(this@MainActivity).apply {
                        tag = device.address
                        text = name + " (" + device.address + ")"
                        setOnClickListener { stopScan(); connect(device) }
                    })
                }
            }
        }
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread { status.text = "Ошибка сканирования: " + errorCode }
        }
    }

    private fun connect(device: BluetoothDevice) {
        disconnect()
        status.text = "Подключение…"
        try {
            gatt = if (Build.VERSION.SDK_INT >= 23)
                device.connectGatt(this, false, callback, BluetoothDevice.TRANSPORT_LE)
            else device.connectGatt(this, false, callback)
        } catch (_: SecurityException) { status.text = "Нет разрешения на Bluetooth Connect" }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && statusCode == BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread { status.text = "Подключено; обнаружение сервисов…" }
                try { g.requestMtu(185) } catch (_: SecurityException) { g.discoverServices() }
            } else {
                writeCharacteristic = null
                runOnUiThread { status.text = "Отключено (код " + statusCode + ")" }
                try { g.close() } catch (_: SecurityException) { }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, statusCode: Int) { g.discoverServices() }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread { status.text = "Ошибка обнаружения сервисов: " + statusCode }
                return
            }
            val service = g.getService(serviceUuid)
            val characteristic = service?.getCharacteristic(writeUuid)
            writeCharacteristic = characteristic?.takeIf {
                (it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0
            }
            runOnUiThread {
                status.text = if (writeCharacteristic != null)
                    "ESP32 подключена — BLE-канал записи готов"
                else "Подключено, но характеристика записи не найдена"
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, statusCode: Int) {
            if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread { status.text = "Ошибка отправки BLE-пакета: " + statusCode }
            }
        }
    }

    // BLE transport only. The original packet encoder is not yet known, so no fake mouse bytes are sent.
    private fun writeBlePayload(payload: ByteArray): Boolean {
        val g = gatt ?: return false
        val characteristic = writeCharacteristic ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(
                    characteristic,
                    payload,
                    if ((characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0)
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                ) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.writeType =
                    if ((characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0)
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                @Suppress("DEPRECATION")
                characteristic.value = payload
                @Suppress("DEPRECATION")
                g.writeCharacteristic(characteristic)
            }
        } catch (_: SecurityException) { false }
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
