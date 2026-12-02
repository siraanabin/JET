package com.jet.downloader

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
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
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/**
 * Lightweight in-app browser (system WebView, no bundled engine) used by the
 * Home tab bar for YouTube / YT Music and the other quick sites.
 *
 * A native copy of the app's tab bar (SEARCH | YOUTUBE | YT MUSIC | MORE)
 * sits fixed above the browser toolbar, mirroring the Home tabs: SEARCH
 * hands control back to MainActivity's Home search, the site tabs load in
 * this same WebView, and MORE offers the same five sites as Home's menu.
 *
 * The toolbar Download button hands the current page URL to MainActivity
 * through the exact ACTION_SEND path shared links use, so it lands in
 * handleIncomingIntent -> onNativeSharedUrl like any pasted/shared link.
 * On YouTube / YT Music pages an injected script additionally puts a
 * download button on every video/song item and a big one on the watch
 * page; those call the JetBrowserDl interface, which uses the same
 * ACTION_SEND hand-off for the item's own URL.
 *
 * Chrome colors and the WebView's dark mode follow the app theme: the UI
 * passes its current dark/light state in via EXTRA_DARK_THEME.
 */
class BrowserActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_DARK_THEME = "extra_dark_theme"
        const val EXTRA_GO_HOME_SEARCH = "extra_go_home_search"

        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private const val YOUTUBE_URL = "https://www.youtube.com"
        private const val YT_MUSIC_URL = "https://music.youtube.com"

        private val MORE_SITES = listOf(
            "Facebook" to "https://www.facebook.com",
            "Instagram" to "https://www.instagram.com",
            "TikTok" to "https://www.tiktok.com",
            "X" to "https://x.com",
            "Google" to "https://www.google.com"
        )

        private const val TAB_SEARCH = 0
        private const val TAB_YOUTUBE = 1
        private const val TAB_YT_MUSIC = 2
        private const val TAB_MORE = 3

        /**
         * Per-item download buttons for YouTube / YT Music (the VidFlix
         * pattern). Installed once per document; a MutationObserver keeps
         * decorating items across YouTube's SPA navigation. Everything is
         * wrapped in try/catch so it can never break the page. Injected
         * nodes are marked (data-jet-dl / .jet-dl-btn / .jet-dl-watch) so
         * re-injection never duplicates a button.
         */
        private const val INJECT_DOWNLOAD_BUTTONS_JS = """
(function () {
  try {
    if (window.__jetDlInstalled) return;
    window.__jetDlInstalled = true;
    var ACCENT = '#2563EB';
    function isMusic() { return location.hostname === 'music.youtube.com'; }
    function videoIdFromHref(href) {
      if (!href) return null;
      var s = String(href);
      var m = s.match(/[?&]v=([\w-]{6,})/) || s.match(/youtu\.be\/([\w-]{6,})/) || s.match(/\/shorts\/([\w-]{6,})/);
      return m ? m[1] : null;
    }
    function watchUrlFrom(item) {
      var anchors = item.querySelectorAll('a[href]');
      for (var i = 0; i < anchors.length; i++) {
        var id = videoIdFromHref(anchors[i].getAttribute('href'));
        if (id) return (isMusic() ? 'https://music.youtube.com/watch?v=' : 'https://www.youtube.com/watch?v=') + id;
      }
      return null;
    }
    function wireDownload(el, url) {
      function handler(ev) {
        try { ev.preventDefault(); ev.stopPropagation(); } catch (e) {}
        try { if (window.JetBrowserDl) window.JetBrowserDl.download(url); } catch (e) {}
      }
      el.addEventListener('click', handler, true);
      el.addEventListener('pointerdown', function (ev) { try { ev.stopPropagation(); } catch (e) {} }, true);
    }
    function makeItemButton(url, compact) {
      var b = document.createElement('button');
      b.type = 'button';
      b.className = 'jet-dl-btn';
      b.textContent = '↓';
      b.setAttribute('aria-label', 'Download with JET');
      if (compact) {
        b.style.cssText = 'position:absolute;right:52px;top:50%;margin-top:-17px;z-index:999;width:34px;height:34px;border-radius:50%;border:none;background:' + ACCENT + ';color:#fff;font-size:17px;line-height:34px;text-align:center;box-shadow:0 2px 8px rgba(0,0,0,.45);cursor:pointer;padding:0;';
      } else {
        b.style.cssText = 'position:absolute;right:8px;bottom:8px;z-index:999;width:38px;height:38px;border-radius:50%;border:none;background:' + ACCENT + ';color:#fff;font-size:20px;line-height:38px;text-align:center;box-shadow:0 2px 8px rgba(0,0,0,.45);cursor:pointer;padding:0;';
      }
      wireDownload(b, url);
      return b;
    }
    var ITEM_SELECTOR = [
      'ytm-video-with-context-renderer',
      'ytm-compact-video-renderer',
      'ytm-rich-item-renderer',
      'ytm-playlist-video-renderer',
      'ytm-compact-playlist-renderer',
      'ytm-radio-renderer',
      'ytm-compact-radio-renderer',
      'ytmusic-responsive-list-item-renderer',
      'ytmusic-two-row-item-renderer'
    ].join(',');
    function decorateItems() {
      var items = document.querySelectorAll(ITEM_SELECTOR);
      for (var i = 0; i < items.length; i++) {
        var item = items[i];
        try {
          if (item.getAttribute('data-jet-dl') === '1') continue;
          if (item.querySelector('.jet-dl-btn')) { item.setAttribute('data-jet-dl', '1'); continue; }
          var url = watchUrlFrom(item);
          if (!url) continue;
          item.setAttribute('data-jet-dl', '1');
          var cs = window.getComputedStyle(item);
          if (cs && cs.position === 'static') item.style.position = 'relative';
          var compact = item.tagName === 'YTMUSIC-RESPONSIVE-LIST-ITEM-RENDERER';
          item.appendChild(makeItemButton(url, compact));
        } catch (e) {}
      }
    }
    function decorateWatch() {
      try {
        if (location.pathname.indexOf('/watch') !== 0) return;
        if (document.querySelector('.jet-dl-watch')) return;
        var anchor = document.querySelector('#player')
          || document.querySelector('ytmusic-player')
          || document.querySelector('#movie_player')
          || document.querySelector('ytm-player')
          || document.querySelector('.player-container');
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'jet-dl-watch';
        btn.textContent = '↓ Download';
        btn.setAttribute('aria-label', 'Download this video with JET');
        btn.style.cssText = 'display:block;width:calc(100% - 24px);margin:10px 12px;padding:13px 0;border:none;border-radius:12px;background:' + ACCENT + ';color:#fff;font-size:15px;font-weight:700;text-align:center;cursor:pointer;position:relative;z-index:999;';
        wireDownload(btn, location.href);
        if (anchor && anchor.parentNode) anchor.parentNode.insertBefore(btn, anchor.nextSibling);
        else if (document.body) document.body.insertBefore(btn, document.body.firstChild);
      } catch (e) {}
    }
    function decorate() { decorateItems(); decorateWatch(); }
    var pending = false;
    function schedule() {
      if (pending) return;
      pending = true;
      setTimeout(function () { pending = false; try { decorate(); } catch (e) {} }, 400);
    }
    var observer = new MutationObserver(schedule);
    function start() {
      try { decorate(); } catch (e) {}
      try { if (document.body) observer.observe(document.body, { childList: true, subtree: true }); } catch (e) {}
    }
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
    else start();
    window.addEventListener('yt-navigate-finish', schedule);
  } catch (e) {}
})();
"""
    }

    private lateinit var webView: WebView
    private lateinit var backButton: TextView
    private lateinit var forwardButton: TextView
    private lateinit var titleText: TextView
    private lateinit var progressBar: ProgressBar

    private var darkTheme: Boolean = false
    private var chromeBg: Int = Color.WHITE
    private var chromeText: Int = Color.BLACK
    private var chromeMuted: Int = Color.GRAY
    private var accentColor: Int = Color.parseColor("#2563EB")
    private var dividerColor: Int = Color.parseColor("#E2E8F0")

    private val tabLabels = mutableListOf<TextView>()
    private val tabUnderlines = mutableListOf<View>()

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** JS interface exposed ONLY in this browser's WebView (Part 3). */
    private inner class BrowserDownloadInterface {
        @JavascriptInterface
        fun download(url: String) {
            val target = url.trim()
            if (target.isEmpty()) return
            runOnUiThread { sendUrlToDownloader(target) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        darkTheme = if (intent.hasExtra(EXTRA_DARK_THEME)) {
            intent.getBooleanExtra(EXTRA_DARK_THEME, false)
        } else {
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
        if (darkTheme) {
            chromeBg = Color.parseColor("#0F172A")
            chromeText = Color.WHITE
            chromeMuted = Color.parseColor("#94A3B8")
            accentColor = Color.parseColor("#60A5FA")
            dividerColor = Color.parseColor("#1E293B")
        } else {
            chromeBg = Color.WHITE
            chromeText = Color.parseColor("#0F172A")
            chromeMuted = Color.parseColor("#64748B")
            accentColor = Color.parseColor("#2563EB")
            dividerColor = Color.parseColor("#E2E8F0")
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(chromeBg)
        }

        // ---- App tab bar (fixed above the toolbar) ----
        root.addView(buildTabBar())
        root.addView(divider())

        // ---- Toolbar ----
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(chromeBg)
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
                setTextColor(chromeText)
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
            setTextColor(chromeText)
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
        root.addView(divider())

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3))
            runCatching { progressDrawable?.setTint(accentColor) }
        }
        root.addView(progressBar)

        // ---- WebView ----
        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setBackgroundColor(if (darkTheme) Color.parseColor("#0F0F0F") else Color.WHITE)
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
        updateActiveTabForUrl(startUrl)
        updateToolbarState()
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(dividerColor)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
    }

    /**
     * The fixed tab row: four equal text tabs styled after the app's Home
     * tab bar (muted labels, active tab in accent with a 2.5px underline).
     */
    private fun buildTabBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(chromeBg)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(42)
            )
        }
        val labels = listOf("SEARCH", "YOUTUBE", "YT MUSIC", "MORE")
        labels.forEachIndexed { index, label ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                setOnClickListener { onTabClicked(index, this) }
            }
            val text = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                letterSpacing = 0.06f
                setTextColor(chromeMuted)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            val underline = View(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(3)
                )
            }
            tabLabels.add(text)
            tabUnderlines.add(underline)
            cell.addView(text)
            cell.addView(underline)
            bar.addView(cell)
        }
        return bar
    }

    private fun onTabClicked(index: Int, anchor: View) {
        when (index) {
            TAB_SEARCH -> goHomeSearch()
            TAB_YOUTUBE -> webView.loadUrl(YOUTUBE_URL)
            TAB_YT_MUSIC -> webView.loadUrl(YT_MUSIC_URL)
            TAB_MORE -> showMoreMenu(anchor)
        }
    }

    private fun showMoreMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        MORE_SITES.forEachIndexed { i, site -> popup.menu.add(0, i, i, site.first) }
        popup.setOnMenuItemClickListener { item ->
            MORE_SITES.getOrNull(item.itemId)?.let { webView.loadUrl(it.second) }
            true
        }
        popup.show()
    }

    private fun setActiveTab(index: Int) {
        tabLabels.forEachIndexed { i, label ->
            label.setTextColor(if (i == index) accentColor else chromeMuted)
        }
        tabUnderlines.forEachIndexed { i, underline ->
            underline.setBackgroundColor(if (i == index) accentColor else Color.TRANSPARENT)
        }
    }

    /** SEARCH is an action, never a page state, so it is never "active". */
    private fun tabIndexForUrl(url: String?): Int {
        val host = try {
            Uri.parse(url.orEmpty()).host?.lowercase().orEmpty()
        } catch (e: Exception) {
            ""
        }
        return when {
            host == "music.youtube.com" -> TAB_YT_MUSIC
            host.endsWith("youtube.com") || host == "youtu.be" -> TAB_YOUTUBE
            else -> TAB_MORE
        }
    }

    private fun updateActiveTabForUrl(url: String?) {
        if (tabLabels.isEmpty()) return
        setActiveTab(tabIndexForUrl(url))
    }

    /** Leave the browser and land on Home with the search input focused. */
    private fun goHomeSearch() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_GO_HOME_SEARCH, true)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
        finish()
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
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

        // Theme sync (Part 4): force the WebView's color scheme to follow
        // the app theme so YouTube renders its own dark theme in dark mode
        // (and other pages get algorithmic darkening); light mode disables
        // darkening entirely. setForceDark is deprecated on API 33+ but
        // remains the deterministic lever at targetSdk 34; the
        // algorithmic-darkening flag is set alongside where supported.
        @Suppress("DEPRECATION")
        settings.forceDark =
            if (darkTheme) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, darkTheme)
        }

        webView.addJavascriptInterface(BrowserDownloadInterface(), "JetBrowserDl")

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
                updateActiveTabForUrl(url)
                updateToolbarState(updateTitle = false)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                updateActiveTabForUrl(url)
                updateToolbarState()
                injectDownloadButtons(url)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                // SPA navigations (YouTube) surface here rather than in
                // onPageFinished; keep the active tab and the injected
                // download buttons in step.
                updateActiveTabForUrl(url)
                injectDownloadButtons(url)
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

    /** Inject the per-item download buttons on YouTube pages only. */
    private fun injectDownloadButtons(url: String?) {
        val host = try {
            Uri.parse(url.orEmpty()).host?.lowercase().orEmpty()
        } catch (e: Exception) {
            ""
        }
        if (host == "music.youtube.com" || host.endsWith("youtube.com")) {
            webView.evaluateJavascript(INJECT_DOWNLOAD_BUTTONS_JS, null)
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
     * Hands a URL to the downloader through MainActivity's shared link
     * entry (ACTION_SEND / text/plain), reusing handleIncomingIntent and
     * the onNativeSharedUrl delivery exactly as a system share would.
     */
    private fun sendUrlToDownloader(pageUrl: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, pageUrl)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
        finish()
    }

    private fun sendCurrentPageToDownloader() {
        val pageUrl = webView.url?.trim().orEmpty()
        if (pageUrl.isEmpty() || pageUrl.startsWith("about:", true)) return
        sendUrlToDownloader(pageUrl)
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
