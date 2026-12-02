package com.jet.downloader

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/**
 * Lightweight in-app browser (system WebView, no bundled engine) used by the
 * Home tab bar for YouTube / YT Music and the other quick sites. The toolbar
 * Download button hands the current page URL to MainActivity through the
 * exact ACTION_SEND path shared links use, so it lands in
 * handleIncomingIntent -> onNativeSharedUrl like any pasted/shared link.
 */
class BrowserActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URL = "extra_url"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }

    private lateinit var webView: WebView
    private lateinit var backButton: TextView
    private lateinit var forwardButton: TextView
    private lateinit var titleText: TextView
    private lateinit var progressBar: ProgressBar

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.WHITE)
        }

        // ---- Toolbar ----
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(4), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52)
            )
        }

        fun navButton(glyph: String, description: String): TextView =
            TextView(this).apply {
                text = glyph
                contentDescription = description
                setTextColor(Color.WHITE)
                textSize = 24f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(44))
            }

        backButton = navButton("‹", "Back").apply {
            setOnClickListener { if (webView.canGoBack()) webView.goBack() }
        }
        forwardButton = navButton("›", "Forward").apply {
            setOnClickListener { if (webView.canGoForward()) webView.goForward() }
        }
        val reloadButton = navButton("⟳", "Reload").apply {
            textSize = 17f
            setOnClickListener { webView.reload() }
        }

        titleText = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(6), 0, dp(8), 0)
        }

        val downloadButton = TextView(this).apply {
            text = "Download"
            contentDescription = "Download this page with JET"
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#2563EB"))
            }
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener { sendCurrentPageToDownloader() }
        }

        val closeButton = navButton("✕", "Close browser").apply {
            textSize = 16f
            setOnClickListener { finish() }
        }

        toolbar.addView(backButton)
        toolbar.addView(forwardButton)
        toolbar.addView(reloadButton)
        toolbar.addView(titleText)
        toolbar.addView(downloadButton)
        toolbar.addView(closeButton)
        root.addView(toolbar)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3))
        }
        root.addView(progressBar)

        // ---- WebView ----
        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(webView)
        setContentView(root)

        configureWebView()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack() else finish()
            }
        })

        val startUrl = intent.getStringExtra(EXTRA_URL)?.trim().orEmpty()
        if (startUrl.isNotEmpty()) {
            webView.loadUrl(startUrl)
        }
        updateToolbarState()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        @Suppress("DEPRECATION")
        settings.databaseEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.userAgentString = USER_AGENT

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) titleText.text = title
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
                progressBar.progress = 0
                if (!url.isNullOrBlank()) titleText.text = url
                updateToolbarState(updateTitle = false)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                updateToolbarState()
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                if (url.startsWith("http://", true) ||
                    url.startsWith("https://", true) ||
                    url.startsWith("about:", true)
                ) {
                    return false
                }
                // App deep links (intent://, vnd.youtube:, market:, ...): use the
                // declared browser fallback when present, else try an external
                // viewer; either way never show a WebView error page for them.
                if (url.startsWith("intent://", true)) {
                    val fallback = Regex("browser_fallback_url=([^;]+)").find(url)
                        ?.let { it.groupValues[1] }
                    if (!fallback.isNullOrBlank()) {
                        view?.loadUrl(Uri.decode(fallback))
                        return true
                    }
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    true
                } catch (e: Exception) {
                    true
                }
            }
        }
    }

    private fun updateToolbarState(updateTitle: Boolean = true) {
        if (!::webView.isInitialized) return
        val canBack = webView.canGoBack()
        val canForward = webView.canGoForward()
        backButton.isEnabled = canBack
        backButton.alpha = if (canBack) 1f else 0.35f
        forwardButton.isEnabled = canForward
        forwardButton.alpha = if (canForward) 1f else 0.35f
        if (updateTitle) {
            val title = webView.title?.takeIf { it.isNotBlank() }
            titleText.text = title ?: webView.url.orEmpty()
        }
    }

    /**
     * Hands the current page to the downloader through MainActivity's shared
     * link entry (ACTION_SEND / text/plain), reusing handleIncomingIntent and
     * the onNativeSharedUrl delivery exactly as a system share would.
     */
    private fun sendCurrentPageToDownloader() {
        val pageUrl = webView.url?.trim().orEmpty()
        if (pageUrl.isEmpty() || pageUrl.startsWith("about:", true)) return
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, pageUrl)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
        finish()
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
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }
}
