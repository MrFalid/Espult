package com.mrfalid.mousebridge

import android.Manifest
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.*
import java.util.ArrayDeque
import java.util.UUID
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val bluetooth by lazy { getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager }
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private lateinit var status: TextView
    private lateinit var devices: LinearLayout
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingWrites = ArrayDeque<ByteArray>()
    private var writeInFlight = false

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
        buildUi()
        if (!permissionsGranted()) requestBlePermissions()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 20)
        }
        status = TextView(this).apply { textSize = 16f; text = "MouseBridge — не подключено" }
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

        val padLabel = TextView(this).apply {
            text = "Сенсорная панель: движение одним пальцем, прокрутка двумя"
            textSize = 14f
            setPadding(0, 18, 0, 8)
        }
        root.addView(padLabel)
        root.addView(TouchPad(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(300)
            )
        })

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(mouseButton("ЛЕВАЯ", "L", "P:L", "U:L"), LinearLayout.LayoutParams(0, dp(64), 1f))
        buttons.addView(mouseButton("ПРАВАЯ", "R", "P:R", "U:R"), LinearLayout.LayoutParams(0, dp(64), 1f))
        root.addView(buttons)
        root.addView(TextView(this).apply {
            text = "Удерживайте кнопку для drag-and-drop. Короткое нажатие — клик."
            textSize = 12f
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun mouseButton(label: String, click: String, down: String, up: String): Button =
        Button(this).apply {
            text = label
            setOnClickListener { send(click) }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { send(down); true }
                    MotionEvent.ACTION_UP -> {
                        send(up)
                        if (event.eventTime - event.downTime < 220) send(click)
                        view.performClick()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> { send(up); true }
                    else -> true
                }
            }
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
                        text = "$name (${device.address})"
                        setOnClickListener { stopScan(); connect(device) }
                    })
                }
            }
        }
        override fun onScanFailed(errorCode: Int) {
            runOnUiThread { status.text = "Ошибка сканирования: $errorCode" }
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
                synchronized(pendingWrites) { pendingWrites.clear(); writeInFlight = false }
                runOnUiThread { status.text = "Отключено (код $statusCode)" }
                try { g.close() } catch (_: SecurityException) { }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, statusCode: Int) { g.discoverServices() }

        override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
            if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread { status.text = "Ошибка обнаружения сервисов: $statusCode" }
                return
            }
            val service = g.getService(serviceUuid)
            writeCharacteristic = service?.getCharacteristic(writeUuid)?.takeIf {
                (it.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0
            }
            runOnUiThread {
                status.text = if (writeCharacteristic != null) "ESP32 подключена — управление готово"
                else "Подключено, но характеристика записи не найдена"
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, statusCode: Int) {
            synchronized(pendingWrites) { writeInFlight = false }
            if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread { status.text = "Ошибка отправки BLE-команды: $statusCode" }
            }
            drainWrites()
        }
    }

    private fun send(command: String) {
        val bytes = (command + "\n").toByteArray(Charsets.UTF_8)
        synchronized(pendingWrites) { pendingWrites.addLast(bytes) }
        drainWrites()
    }

    private fun drainWrites() {
        val g = gatt ?: return
        val characteristic = writeCharacteristic ?: return
        val payload: ByteArray
        synchronized(pendingWrites) {
            if (writeInFlight || pendingWrites.isEmpty()) return
            payload = pendingWrites.removeFirst()
            writeInFlight = true
        }
        try {
            val accepted = if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(
                    characteristic, payload,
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
            if (!accepted) {
                synchronized(pendingWrites) { writeInFlight = false }
                mainHandler.postDelayed({ drainWrites() }, 12)
            }
        } catch (_: SecurityException) {
            synchronized(pendingWrites) { writeInFlight = false }
            runOnUiThread { status.text = "Нет разрешения на Bluetooth Connect" }
        }
    }

    private inner class TouchPad(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var lastX = 0f
        private var lastY = 0f
        private var lastCount = 0

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            paint.color = 0xFF202A36.toInt()
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), dp(18).toFloat(), dp(18).toFloat(), paint)
            paint.color = 0xFFCBD5E1.toInt()
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = dp(16).toFloat()
            canvas.drawText("TOUCHPAD", width / 2f, height / 2f, paint)
            paint.textSize = dp(12).toFloat()
            canvas.drawText("1 палец — курсор   •   2 пальца — прокрутка", width / 2f, height / 2f + dp(28), paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    lastX = event.x
                    lastY = event.y
                    lastCount = event.pointerCount
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val count = event.pointerCount
                    val x = event.getX(0)
                    val y = event.getY(0)
                    val dx = (x - lastX).roundToInt()
                    val dy = (y - lastY).roundToInt()
                    if (count >= 2 && lastCount >= 2) {
                        val scroll = (-dy / dp(5)).coerceIn(-127, 127)
                        if (scroll != 0) send("S:0,$scroll")
                    } else if (count == 1 && lastCount == 1 && (dx != 0 || dy != 0)) {
                        send("M:$dx,$dy")
                    }
                    lastX = x
                    lastY = y
                    lastCount = count
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    lastCount = event.pointerCount - 1
                    val index = if (event.actionIndex == 0 && event.pointerCount > 1) 1 else 0
                    lastX = event.getX(index)
                    lastY = event.getY(index)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    lastCount = 0
                    performClick()
                    return true
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

    private fun disconnect() {
        stopScan()
        try { gatt?.disconnect(); gatt?.close() } catch (_: SecurityException) { }
        gatt = null
        writeCharacteristic = null
        synchronized(pendingWrites) { pendingWrites.clear(); writeInFlight = false }
        if (::status.isInitialized) status.text = "Отключено"
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }
}
