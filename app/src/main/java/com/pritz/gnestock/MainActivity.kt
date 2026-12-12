package com.pritz.gnestock

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintJob
import android.print.PrintManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    private lateinit var web: WebView
    private var pendingSaveId: String? = null
    private var pendingSaveText: String? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val createDoc = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val id = pendingSaveId ?: return@registerForActivityResult
        val text = pendingSaveText ?: ""
        pendingSaveId = null
        pendingSaveText = null
        val uri = res.data?.data
        var ok = false
        if (res.resultCode == Activity.RESULT_OK && uri != null) {
            ok = try {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                true
            } catch (e: Exception) {
                Toast.makeText(this, "Could not save the file", Toast.LENGTH_LONG).show()
                false
            }
        }
        done(id, ok)
    }

    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data))
        fileCallback = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#30622D"))
        root.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = true
            databaseEnabled = true
        }
        web.addJavascriptInterface(Bridge(), "GNEAndroid")

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.host == HOST) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, url))
                } catch (_: Exception) {
                }
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    pickFile.launch(i)
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("(window.GNE_hooks&&GNE_hooks.back())?'1':'0'") { r ->
                    when {
                        r == "\"1\"" -> {}
                        web.canGoBack() -> web.goBack()
                        else -> finish()
                    }
                }
            }
        })

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://$HOST/assets/web/index.html")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    private fun done(id: String, ok: Boolean) {
        web.post {
            web.evaluateJavascript("window.__gneDone&&__gneDone(${JSONObject.quote(id)},$ok)", null)
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun saveFile(id: String, name: String, text: String, mime: String) {
            runOnUiThread {
                if (pendingSaveId != null) done(pendingSaveId!!, false)
                pendingSaveId = id
                pendingSaveText = text
                val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = mime.ifBlank { "text/plain" }
                    putExtra(Intent.EXTRA_TITLE, name)
                }
                try {
                    createDoc.launch(i)
                } catch (e: Exception) {
                    pendingSaveId = null
                    pendingSaveText = null
                    done(id, false)
                }
            }
        }

        @JavascriptInterface
        fun print(id: String, title: String) {
            runOnUiThread {
                val pm = getSystemService(PRINT_SERVICE) as PrintManager
                val inner = web.createPrintDocumentAdapter(title)
                var job: PrintJob? = null
                val adapter = object : PrintDocumentAdapter() {
                    override fun onStart() = inner.onStart()
                    override fun onLayout(
                        oldAttributes: PrintAttributes?, newAttributes: PrintAttributes,
                        cancellationSignal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?
                    ) = inner.onLayout(oldAttributes, newAttributes, cancellationSignal, callback, extras)

                    override fun onWrite(
                        pages: Array<out PageRange>, destination: ParcelFileDescriptor,
                        cancellationSignal: CancellationSignal?, callback: WriteResultCallback
                    ) = inner.onWrite(pages, destination, cancellationSignal, callback)

                    override fun onFinish() {
                        inner.onFinish()
                        web.postDelayed({
                            val j = job
                            done(id, j != null && !j.isCancelled && !j.isFailed)
                        }, 400)
                    }
                }
                job = try {
                    pm.print(title, adapter, PrintAttributes.Builder().build())
                } catch (e: Exception) {
                    done(id, false)
                    null
                }
            }
        }

        @JavascriptInterface
        fun copy(text: String) {
            runOnUiThread {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Garden of North East", text))
            }
        }
    }

    companion object {
        const val HOST = "appassets.androidplatform.net"
    }
}
