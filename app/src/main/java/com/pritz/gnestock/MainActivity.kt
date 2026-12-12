package com.pritz.gnestock

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintManager
import android.util.Base64
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONObject

/**
 * Opens the live Garden of North East ledger on claude.ai, so the phone shows
 * the same data as the web and desktop versions. Sign in once with your
 * Claude account; the app keeps you signed in.
 */
class MainActivity : ComponentActivity() {

    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private var pendingBytes: ByteArray? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var printView: WebView? = null

    private val createDoc = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val bytes = pendingBytes ?: return@registerForActivityResult
        pendingBytes = null
        val uri = res.data?.data
        if (res.resultCode == Activity.RESULT_OK && uri != null) {
            try {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                toast("Saved")
            } catch (e: Exception) {
                toast("Could not save the file")
            }
        }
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
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#E9C868"))
        }
        root.addView(progress, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 10))
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            allowFileAccess = false
            mediaPlaybackRequiresUserGesture = true
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        web.addJavascriptInterface(Bridge(), "GNEAndroid")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                val scheme = url.scheme ?: return true
                if (scheme == "http" || scheme == "https") return false
                // mailto:, tel:, intent: and similar go to other apps
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, url))
                } catch (_: Exception) {
                }
                return true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) view.loadUrl("file:///android_asset/offline.html")
            }

            override fun onPageFinished(view: WebView, url: String) {
                CookieManager.getInstance().flush()
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100) View.GONE else View.VISIBLE
            }

            override fun onShowFileChooser(
                webView: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    pickFile.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    })
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }
        }

        // Label sheets, invoices and backups the ledger saves arrive here.
        web.setDownloadListener { url, userAgent, contentDisposition, mime, _ ->
            val name = URLUtil.guessFileName(url, contentDisposition, mime)
            when {
                url.startsWith("blob:") -> web.evaluateJavascript(
                    """(function(){fetch(${JSONObject.quote(url)}).then(function(r){return r.blob()}).then(function(b){
                       var f=new FileReader();f.onload=function(){GNEAndroid.saveData(${JSONObject.quote(name)},f.result)};f.readAsDataURL(b)})
                       .catch(function(e){GNEAndroid.saveFailed(String(e))})})()""".trimIndent(), null
                )
                url.startsWith("data:") -> handleData(name, url)
                else -> try {
                    val req = DownloadManager.Request(Uri.parse(url)).apply {
                        addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                        addRequestHeader("User-Agent", userAgent)
                        setMimeType(mime)
                        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                    }
                    (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                    toast("Downloading $name")
                } catch (e: Exception) {
                    toast("Could not download the file")
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl(LEDGER_URL)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun handleData(name: String, dataUrl: String) {
        val comma = dataUrl.indexOf(',')
        if (comma < 0) return toast("Could not save the file")
        val header = dataUrl.substring(5, comma)
        val mime = header.substringBefore(';').ifBlank { "application/octet-stream" }
        val body = dataUrl.substring(comma + 1)
        val bytes = try {
            if (header.contains(";base64")) Base64.decode(body, Base64.DEFAULT) else Uri.decode(body).toByteArray()
        } catch (e: Exception) {
            return toast("Could not save the file")
        }
        if (mime.contains("html") || name.endsWith(".html")) {
            AlertDialog.Builder(this)
                .setTitle(name)
                .setMessage("Print it now or save the file?")
                .setPositiveButton("Print") { _, _ -> printHtml(name, String(bytes, Charsets.UTF_8)) }
                .setNegativeButton("Save file") { _, _ -> saveBytes(name, mime, bytes) }
                .setNeutralButton("Cancel", null)
                .show()
        } else saveBytes(name, mime, bytes)
    }

    private fun saveBytes(name: String, mime: String, bytes: ByteArray) {
        pendingBytes = bytes
        try {
            createDoc.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mime
                putExtra(Intent.EXTRA_TITLE, name)
            })
        } catch (e: Exception) {
            pendingBytes = null
            toast("Could not save the file")
        }
    }

    /** Lays the label sheet or invoice out off screen and opens Android's print screen. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun printHtml(name: String, html: String) {
        val pv = WebView(this)
        printView = pv
        pv.settings.javaScriptEnabled = false
        pv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                // Give the web fonts a moment to arrive before printing.
                view.postDelayed({
                    val inner = view.createPrintDocumentAdapter(name)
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
                            printView = null
                        }
                    }
                    try {
                        (getSystemService(PRINT_SERVICE) as PrintManager)
                            .print(name, adapter, PrintAttributes.Builder().build())
                    } catch (e: Exception) {
                        toast("Could not open printing")
                    }
                }, 1200)
            }
        }
        pv.loadDataWithBaseURL("https://claude.ai/", html, "text/html", "utf-8", null)
    }

    inner class Bridge {
        @JavascriptInterface
        fun saveData(name: String, dataUrl: String) = runOnUiThread { handleData(name, dataUrl) }

        @JavascriptInterface
        fun saveFailed(reason: String) = runOnUiThread { toast("Could not save the file") }

        @JavascriptInterface
        fun retry() = runOnUiThread { web.loadUrl(LEDGER_URL) }
    }

    companion object {
        const val LEDGER_URL = "https://claude.ai/artifact/LSJNL8BFGcgz2pV15YKzWB"
    }
}
