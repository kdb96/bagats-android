package il.org.bagats.app

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var rootContainer: View
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var errorContainer: LinearLayout
    private lateinit var errorMessage: TextView
    private lateinit var retryButton: MaterialButton

    private var lastFailedUrl: String? = null
    private var hasMainFrameError: Boolean = false

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (webView.canGoBack()) {
                hideErrorState()
                webView.goBack()
            } else {
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rootContainer = findViewById(R.id.rootContainer)
        swipeRefreshLayout = findViewById(R.id.swipeRefreshLayout)
        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        errorContainer = findViewById(R.id.errorContainer)
        errorMessage = findViewById(R.id.errorMessage)
        retryButton = findViewById(R.id.retryButton)

        applySystemBarInsets()
        setupSwipeRefresh()
        setupErrorOverlay()
        configureWebView()
        onBackPressedDispatcher.addCallback(this, backPressedCallback)

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
            updateBackNavigationState()
        } else {
            webView.loadUrl(BASE_URL)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        webView.setDownloadListener(null)
        swipeRefreshLayout.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(
                left = insets.left,
                top = insets.top,
                right = insets.right,
                bottom = insets.bottom
            )
            windowInsets
        }
    }

    private fun setupSwipeRefresh() {
        swipeRefreshLayout.setColorSchemeResources(R.color.bagats_primary)
        swipeRefreshLayout.setOnChildScrollUpCallback { _, _ -> webView.scrollY > 0 }
        swipeRefreshLayout.setOnRefreshListener {
            retryOrReload()
        }
    }

    private fun setupErrorOverlay() {
        retryButton.setOnClickListener {
            retryOrReload()
        }
    }

    private fun retryOrReload() {
        if (hasMainFrameError) {
            val targetUrl = lastFailedUrl ?: webView.url ?: BASE_URL
            hideErrorState()
            webView.loadUrl(targetUrl)
        } else {
            webView.reload()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        CookieManager.getInstance().setAcceptCookie(true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false
            safeBrowsingEnabled = true
        }

        webView.webViewClient = BagatsWebViewClient()
        webView.webChromeClient = BagatsWebChromeClient()
        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            handleFileDownload(url, userAgent, contentDisposition, mimetype)
        }
    }

    private fun isInternalHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        return host.equals(ALLOWED_DOMAIN, ignoreCase = true) ||
            host.endsWith(".$ALLOWED_DOMAIN", ignoreCase = true)
    }

    private fun openExternalUri(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_browser_found, Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleFileDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimetype: String
    ) {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase()

        if (scheme != "https" && scheme != "http") {
            openExternalUri(uri)
            return
        }

        val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
        val request = DownloadManager.Request(uri).apply {
            if (mimetype.isNotBlank()) {
                setMimeType(mimetype)
            }
            CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { cookies ->
                addRequestHeader("Cookie", cookies)
            }
            if (userAgent.isNotBlank()) {
                addRequestHeader("User-Agent", userAgent)
            }
            setTitle(fileName)
            setDescription(getString(R.string.downloading_file))
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }

        try {
            val downloadManager = getSystemService(DownloadManager::class.java)
            if (downloadManager != null) {
                downloadManager.enqueue(request)
                Toast.makeText(
                    this,
                    getString(R.string.download_started, fileName),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                openExternalUri(uri)
            }
        } catch (_: Exception) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
            openExternalUri(uri)
        }
    }

    private fun showErrorState(failedUrl: String?, details: String?) {
        hasMainFrameError = true
        lastFailedUrl = failedUrl
        swipeRefreshLayout.isRefreshing = false
        progressBar.visibility = View.GONE
        errorMessage.text = details?.takeIf { it.isNotBlank() }
            ?: getString(R.string.error_message_default)
        errorContainer.visibility = View.VISIBLE
        updateBackNavigationState()
    }

    private fun hideErrorState() {
        hasMainFrameError = false
        errorContainer.visibility = View.GONE
    }

    private fun updateBackNavigationState() {
        backPressedCallback.isEnabled = webView.canGoBack()
    }

    private inner class BagatsWebViewClient : WebViewClient() {

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            val uri = request.url
            val scheme = uri.scheme?.lowercase()

            if (isInternalHost(uri.host)) {
                return when (scheme) {
                    "https" -> false
                    "http" -> {
                        val httpsUrl = uri.buildUpon().scheme("https").build().toString()
                        view.loadUrl(httpsUrl)
                        true
                    }
                    else -> {
                        openExternalUri(uri)
                        true
                    }
                }
            }

            openExternalUri(uri)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            hasMainFrameError = false
            progressBar.visibility = View.VISIBLE
            updateBackNavigationState()
        }

        override fun onPageFinished(view: WebView, url: String?) {
            super.onPageFinished(view, url)
            swipeRefreshLayout.isRefreshing = false
            progressBar.visibility = View.GONE
            if (!hasMainFrameError) {
                errorContainer.visibility = View.GONE
            }
            updateBackNavigationState()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            updateBackNavigationState()
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            super.onReceivedError(view, request, error)
            if (!request.isForMainFrame) return

            val description = error.description?.toString()?.takeIf { it.isNotBlank() }
            val message = if (description != null) {
                "${getString(R.string.error_message_default)}\n($description)"
            } else {
                getString(R.string.error_message_default)
            }
            showErrorState(request.url.toString(), message)
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: SslErrorHandler,
            error: SslError
        ) {
            handler.cancel()
            val failedUrl = error.url
            if (failedUrl.isNullOrBlank() || failedUrl == view.url) {
                showErrorState(failedUrl, getString(R.string.error_ssl_message))
            }
        }
    }

    private inner class BagatsWebChromeClient : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            super.onProgressChanged(view, newProgress)
            progressBar.progress = newProgress
            progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            if (newProgress >= 100) {
                swipeRefreshLayout.isRefreshing = false
            }
        }
    }

    companion object {
        private const val BASE_URL = "https://bagats.org.il"
        private const val ALLOWED_DOMAIN = "bagats.org.il"
    }
}
