package com.mrfalid.mousebridge

import android.app.Activity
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

class MainActivity : Activity() {
    private lateinit var address: EditText
    private lateinit var web: WebView
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 20, 16, 12)
        }
        status = TextView(this).apply { text = "Введите адрес, который показан в окне Windows host." }
        address = EditText(this).apply {
            hint = "http://192.168.1.10:8765/?pin=..."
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
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            visibility = View.GONE
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        if (!savedInstanceState?.getString("url").isNullOrBlank()) openRemote()
    }

    private fun openRemote() {
        val url = address.text.toString().trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            status.text = "Нужен полный адрес из окна Windows host."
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
        web.destroy()
        super.onDestroy()
    }
}
