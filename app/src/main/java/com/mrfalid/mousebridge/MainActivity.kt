package com.mrfalid.mousebridge

import android.app.Activity
import android.net.wifi.WifiManager
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.SocketTimeoutException

class MainActivity : Activity() {
    private lateinit var address: EditText
    private lateinit var web: WebView
    private lateinit var status: TextView
    @Volatile private var discoveryRunning = false
    @Volatile private var discoverySocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile private var autoOpened = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 20, 16, 12)
        }
        status = TextView(this).apply { text = "Ищем компьютер Espult в локальной сети…" }
        address = EditText(this).apply {
            hint = "http://192.168.1.10:8765/"
            setSingleLine(true)
            setText(savedInstanceState?.getString("url") ?: "")
        }
        val connect = Button(this).apply {
            text = "ПОДКЛЮЧИТЬСЯ"
            setOnClickListener { openRemote() }
        }
        root.addView(status)
        root.addView(address)
        root.addView(connect)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            visibility = View.GONE
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        val saved = savedInstanceState?.getString("url").orEmpty()
        if (saved.isNotBlank()) {
            address.setText(saved)
            autoOpened = true
            openRemote()
        }
        startDiscovery()
    }

    private fun startDiscovery() {
        discoveryRunning = true
        try {
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("EspultDiscovery").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) { }

        Thread({
            try {
                val socket = DatagramSocket(8766).apply { soTimeout = 1500 }
                discoverySocket = socket
                val buffer = ByteArray(512)
                while (discoveryRunning) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        val message = String(packet.data, packet.offset, packet.length, Charsets.UTF_8).trim()
                        if (message.startsWith("ESPULT|")) {
                            val foundUrl = message.substringAfter("ESPULT|").trim()
                            if (foundUrl.startsWith("http://") || foundUrl.startsWith("https://")) {
                                runOnUiThread {
                                    address.setText(foundUrl)
                                    status.text = "Компьютер найден: " + packet.address.hostAddress
                                    if (!autoOpened) {
                                        autoOpened = true
                                        openRemote()
                                    }
                                }
                            }
                        }
                    } catch (_: SocketTimeoutException) { }
                }
                socket.close()
            } catch (e: Exception) {
                if (discoveryRunning) runOnUiThread {
                    status.text = "Поиск устройств недоступен: " + (e.message ?: "ошибка сети")
                }
            }
        }, "EspultDiscovery").apply { isDaemon = true; start() }
    }

    private fun openRemote() {
        val url = address.text.toString().trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            status.text = "Введите адрес компьютера."
            return
        }
        status.text = "Подключение к ПК…"
        web.visibility = View.VISIBLE
        web.loadUrl(url)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("url", address.text.toString())
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        discoveryRunning = false
        discoverySocket?.close()
        try { multicastLock?.release() } catch (_: Exception) { }
        web.destroy()
        super.onDestroy()
    }
}
