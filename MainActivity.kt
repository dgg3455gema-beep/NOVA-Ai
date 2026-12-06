package com.novaai.personal

import android.app.Activity
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.JavascriptInterface
import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL
import java.io.OutputStreamWriter
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("nova_local", Context.MODE_PRIVATE)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.webViewClient = WebViewClient()
        web.webChromeClient = WebChromeClient()
        web.addJavascriptInterface(NovaBridge(), "Nova")
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    inner class NovaBridge {
        @JavascriptInterface fun save(key: String, value: String) {
            prefs.edit().putString(key, value).apply()
        }
        @JavascriptInterface fun load(key: String): String = prefs.getString(key, "") ?: ""
        @JavascriptInterface fun ask(message: String, callbackName: String) {
            thread {
                val result = try {
                    val endpoint = prefs.getString("backend_url", "") ?: ""
                    if (endpoint.isBlank()) {
                        "لربط NOVA بمحرك ذكاء اصطناعي، أضف رابط الخادم الآمن من إعدادات النسخة."
                    } else {
                        val conn = (URL(endpoint.trimEnd('/') + "/api/chat").openConnection() as HttpURLConnection)
                        conn.requestMethod = "POST"
                        conn.connectTimeout = 20000
                        conn.readTimeout = 60000
                        conn.doOutput = true
                        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        val escaped = message.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                            it.write("{\"message\":\"$escaped\"}")
                        }
                        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                        val body = stream.bufferedReader().use { it.readText() }
                        conn.disconnect()
                        // Backend returns a JSON string field named "reply".
                        val match = Regex("\"reply\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"").find(body)
                        match?.groupValues?.get(1)?.replace("\\n", "\n")?.replace("\\\"", "\"")
                            ?: "حصلت مشكلة في الاتصال بالخادم. راجع رابط الخادم وحاول تاني."
                    }
                } catch (e: Exception) {
                    "مش قادر أوصل بمحرك الذكاء الاصطناعي حاليًا. اتأكد من الإنترنت ورابط الخادم."
                }
                runOnUiThread {
                    val safe = Base64.encodeToString(result.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    web.evaluateJavascript("window.onNovaReply && window.onNovaReply(atob('$safe'))", null)
                }
            }
        }
        @JavascriptInterface fun setBackend(url: String) {
            prefs.edit().putString("backend_url", url.trim()).apply()
        }
        @JavascriptInterface fun getBackend(): String = prefs.getString("backend_url", "") ?: ""
    }
}
