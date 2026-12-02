package com.jet.downloader

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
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
 * is the only chrome at the top, with the loading progress bar directly
 * under it, mirroring the Home tabs: SEARCH hands control back to
 * MainActivity's Home search, the site tabs load in this same WebView,
 * and MORE offers the same five sites as Home's menu. There is no
 * toolbar row: system back walks the WebView history and finishes at
 * the start, and the SEARCH tab leaves the browser.
 *
 * At the bottom sits JET's own bottom navigation (Home highlighted,
 * Downloads, Library, Settings), mirroring the main UI's bar; tapping
 * an item hands off to MainActivity and finishes the browser. The
 * browsed sites' own bottom bars are hidden by the injected script.
 *
 * On YouTube / YT Music pages an injected script puts a download
 * button on every video/song item and a big one on the watch page;
 * those call the JetBrowserDl interface, which hands the item's URL
 * to MainActivity through the exact ACTION_SEND path shared links use,
 * landing in handleIncomingIntent -> onNativeSharedUrl like any
 * pasted/shared link.
 *
 * Chrome colors and the WebView's dark mode follow the app theme: the UI
 * passes its current dark/light state in via EXTRA_DARK_THEME.
 */
class BrowserActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_DARK_THEME = "extra_dark_theme"
        const val EXTRA_GO_HOME_SEARCH = "extra_go_home_search"
        const val EXTRA_GO_SCREEN = "extra_go_screen"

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
         * nodes are marked (data-jet-dl / .jet-dl-btn / #jet-watch-dl) so
         * re-injection never duplicates a button. The watch-page button is
         * a floating yellow pill that hides while scrolling down.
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
    var watchLastTop = 0;
    function setWatchBtnShown(btn, shown) {
      if (shown) {
        btn.style.transform = 'translateY(0)';
        btn.style.opacity = '1';
        btn.style.pointerEvents = 'auto';
      } else {
        btn.style.transform = 'translateY(90px)';
        btn.style.opacity = '0';
        btn.style.pointerEvents = 'none';
      }
    }
    function onWatchScroll() {
      try {
        var btn = document.getElementById('jet-watch-dl');
        if (!btn) return;
        var se = document.scrollingElement || document.documentElement;
        var top = se ? (se.scrollTop || 0) : (window.pageYOffset || 0);
        if (top < 120) { setWatchBtnShown(btn, true); watchLastTop = top; return; }
        if (top - watchLastTop > 8) { setWatchBtnShown(btn, false); watchLastTop = top; }
        else if (watchLastTop - top > 8) { setWatchBtnShown(btn, true); watchLastTop = top; }
      } catch (e) {}
    }
    document.addEventListener('scroll', onWatchScroll, true);
    function decorateWatch() {
      try {
        var legacy = document.querySelector('.jet-dl-watch');
        if (legacy && legacy.parentNode) legacy.parentNode.removeChild(legacy);
        var existing = document.getElementById('jet-watch-dl');
        if (location.pathname.indexOf('/watch') !== 0) {
          if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
          return;
        }
        if (existing) return;
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.id = 'jet-watch-dl';
        btn.textContent = '↓ Download';
        btn.setAttribute('aria-label', 'Download this video with JET');
        btn.style.cssText = 'position:fixed;left:16px;right:16px;bottom:18px;z-index:9999;height:52px;border-radius:999px;border:none;background:#FFD60A;color:#111;font-weight:800;font-size:17px;text-align:center;cursor:pointer;padding:0;box-shadow:0 6px 18px rgba(0,0,0,.45);transition:transform .22s ease,opacity .22s ease;transform:translateY(0);opacity:1;';
        btn.addEventListener('click', function (ev) {
          try { ev.preventDefault(); ev.stopPropagation(); } catch (e) {}
          try { if (window.JetBrowserDl) window.JetBrowserDl.download(location.href); } catch (e) {}
        }, true);
        btn.addEventListener('pointerdown', function (ev) { try { ev.stopPropagation(); } catch (e) {} }, true);
        (document.body || document.documentElement).appendChild(btn);
        try {
          var se0 = document.scrollingElement || document.documentElement;
          watchLastTop = se0 ? (se0.scrollTop || 0) : 0;
        } catch (e) { watchLastTop = 0; }
        setWatchBtnShown(btn, true);
      } catch (e) {}
    }
    function hidePivotBar() {
      try {
        if (document.getElementById('jet-pivot-style')) return;
        var st = document.createElement('style');
        st.id = 'jet-pivot-style';
        st.textContent = 'ytm-pivot-bar-renderer,ytmusic-pivot-bar-renderer{display:none !important} ytm-app,ytmusic-app,#page-manager{padding-bottom:0 !important}';
        (document.head || document.documentElement).appendChild(st);
      } catch (e) {}
    }
    function syncWatchHeader() {
      try {
        var onWatch = location.pathname.indexOf('/watch') === 0;
        var existing = document.getElementById('jet-watch-header-style');
        if (onWatch) {
          if (existing) return;
          var st = document.createElement('style');
          st.id = 'jet-watch-header-style';
          st.textContent = 'ytm-header,ytmusic-header-renderer,ytmusic-nav-bar,ytm-app-banner,[data-app-banner],.app-banner{display:none !important} ytm-app,ytmusic-app{padding-top:0 !important}';
          (document.head || document.documentElement).appendChild(st);
        } else if (existing && existing.parentNode) {
          existing.parentNode.removeChild(existing);
        }
      } catch (e) {}
    }
    function decorate() { hidePivotBar(); syncWatchHeader(); decorateItems(); decorateWatch(); }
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
    private lateinit var progressBar: ProgressBar

    private var darkTheme: Boolean = false
    private var chromeBg: Int = Color.WHITE
    private var chromeText: Int = Color.parseColor("#0F172A")
    private var chromeMuted: Int = Color.GRAY
    private var accentColor: Int = Color.parseColor("#2563EB")
    private var dividerColor: Int = Color.parseColor("#E2E8F0")

    private val tabLabels = mutableListOf<TextView>()
    private val tabUnderlines = mutableListOf<View>()

    /** The tab the current page belongs to (SEARCH is never a page state). */
    private var currentTab: Int = TAB_YOUTUBE

    // ---- Site-switch slide animation state machine ----
    // phase 0 = idle, 1 = sliding the old page out, 2 = sliding the new
    // page in. pendingSlideInFrom is +1 when the new page should enter
    // from the right (moving to a tab further right in the order), -1
    // from the left, 0 when no slide-in is owed.
    private var slidePhase: Int = 0
    private var pendingSlideInFrom: Int = 0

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
            chromeText = Color.parseColor("#F8FAFC")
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

        // ---- App tab bar (the only chrome at the top) ----
        root.addView(buildTabBar())
        root.addView(divider())

        // Loading progress sits directly under the tab row.
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3))
            runCatching { progressDrawable?.setTint(accentColor) }
        }
        root.addView(progressBar)

        // ---- WebView ----
        // No flash: the window and the WebView both wear the chrome
        // background, so a page load never flashes white/black behind
        // the incoming page.
        window.setBackgroundDrawable(ColorDrawable(chromeBg))
        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setBackgroundColor(chromeBg)
        }
        root.addView(webView)

        // ---- JET bottom navigation ----
        root.addView(divider())
        root.addView(buildBottomNav())
        setContentView(root)

        configureWebView()
        installSwipeListener()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                    slideBackTransition()
                }
            }
        })

        val startUrl = intent.getStringExtra(EXTRA_URL)?.trim().orEmpty()
        if (startUrl.isNotEmpty()) {
            webView.loadUrl(startUrl)
        }
        updateActiveTabForUrl(startUrl)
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
            TAB_YOUTUBE -> switchToSite(YOUTUBE_URL, TAB_YOUTUBE)
            TAB_YT_MUSIC -> switchToSite(YT_MUSIC_URL, TAB_YT_MUSIC)
            TAB_MORE -> showMoreMenu(anchor)
        }
    }

    private fun showMoreMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        MORE_SITES.forEachIndexed { i, site -> popup.menu.add(0, i, i, site.first) }
        popup.setOnMenuItemClickListener { item ->
            MORE_SITES.getOrNull(item.itemId)?.let { switchToSite(it.second, TAB_MORE) }
            true
        }
        popup.show()
    }

    private fun setActiveTab(index: Int) {
        currentTab = index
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

    /**
     * Switch the WebView to another tab's site with a sideways slide, so
     * tab changes feel like swiping between pages instead of a hard page
     * load. Direction follows the tab order: moving to a tab further
     * right slides the old page out to the left and brings the new one
     * in from the right (and vice versa). Tapping the current tab just
     * reloads it plainly.
     */
    private fun switchToSite(url: String, targetTab: Int) {
        if (targetTab == currentTab || slidePhase != 0) {
            // Plain load. If a slide was in flight, cancel it first so
            // its end action cannot fire a stale loadUrl afterwards
            // (the end action only loads while phase is still 1).
            if (slidePhase != 0) resetSlideState()
            webView.loadUrl(url)
            return
        }
        val direction = if (targetTab > currentTab) 1 else -1
        val width = webView.width.toFloat()
        if (width <= 0f) {
            webView.loadUrl(url)
            return
        }
        slidePhase = 1
        pendingSlideInFrom = direction
        webView.animate()
            .translationX(-direction * width)
            .setDuration(140)
            .withEndAction {
                // The old page is off-screen; start the new load. The
                // slide-in half runs from onPageStarted.
                if (slidePhase == 1) webView.loadUrl(url)
            }
            .start()
    }

    /** Slide-in half of a site switch, driven from onPageStarted. */
    private fun onSlidePageStarted() {
        if (slidePhase != 1 || pendingSlideInFrom == 0) return
        val width = webView.width.toFloat()
        if (width <= 0f) {
            resetSlideState()
            return
        }
        slidePhase = 2
        val from = pendingSlideInFrom
        pendingSlideInFrom = 0
        webView.translationX = from * width
        webView.animate()
            .translationX(0f)
            .setDuration(180)
            .withEndAction { if (slidePhase == 2) resetSlideState() }
            .start()
    }

    /** Safety net: whatever happened, the WebView ends up untranslated. */
    private fun resetSlideState() {
        slidePhase = 0
        pendingSlideInFrom = 0
        webView.animate().cancel()
        webView.translationX = 0f
    }

    /**
     * Left/right swipe between the browser tabs, in tab order
     * [SEARCH, YOUTUBE, YT MUSIC, MORE]. The listener only OBSERVES the
     * touch stream (it never consumes an event), and a swipe counts
     * only when it is fast and decisively horizontal: |dx| >= 72px,
     * |dx| > 2 * |dy|, under 600ms. Vertical scrolling, taps and
     * in-page carousels therefore behave exactly as before.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun installSwipeListener() {
        var downX = 0f
        var downY = 0f
        var downTime = 0L
        webView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    downTime = event.eventTime
                }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val elapsed = event.eventTime - downTime
                    val adx = kotlin.math.abs(dx)
                    val ady = kotlin.math.abs(dy)
                    if (elapsed > 0L && elapsed < 600L && adx >= 72f && adx > 2.0f * ady) {
                        if (dx < 0) onSwipeLeft() else onSwipeRight()
                    }
                }
            }
            false
        }
    }

    private fun onSwipeLeft() {
        when (currentTab) {
            TAB_YOUTUBE -> switchToSite(YT_MUSIC_URL, TAB_YT_MUSIC)
            TAB_YT_MUSIC -> {
                // Next over is MORE: open its menu, anchored to the tab.
                val anchor = tabLabels.getOrNull(TAB_MORE)?.parent as? View
                if (anchor != null) showMoreMenu(anchor)
            }
            // TAB_MORE is the last tab: nothing further left.
        }
    }

    private fun onSwipeRight() {
        when (currentTab) {
            TAB_YOUTUBE -> goHomeSearch()
            TAB_YT_MUSIC -> switchToSite(YOUTUBE_URL, TAB_YOUTUBE)
            TAB_MORE -> switchToSite(YT_MUSIC_URL, TAB_YT_MUSIC)
        }
    }

    /** Slide back toward MainActivity (reverse of the slide-in). */
    private fun slideBackTransition() {
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
    }

    /** Leave the browser and land on Home with the search input focused. */
    private fun goHomeSearch() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_GO_HOME_SEARCH, true)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
        finish()
        slideBackTransition()
    }

    /**
     * JET's own bottom navigation, replicating the main UI's bottom bar
     * (index.html .nav-btn): 66dp bar with 6dp vertical padding, each item
     * a 60x32dp pill holding a Lucide icon (20dp outline; the active item
     * swaps to the 22dp solid icon inside a rgba(59,130,246,0.22) pill)
     * above an 11sp label (medium, bold + primary color when active).
     * Home is the active item while browsing; every item hands off to
     * MainActivity and closes the browser.
     */
    private fun buildBottomNav(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(chromeBg)
            setPadding(0, dp(6), 0, dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(66)
            )
        }
        // (outline icon, solid icon for the active state or 0, label, screen)
        val items = listOf(
            NavItem(R.drawable.ic_nav_home, R.drawable.ic_nav_home_solid, "Home", "home"),
            NavItem(R.drawable.ic_nav_download, 0, "Downloads", "downloads"),
            NavItem(R.drawable.ic_nav_library, 0, "Library", "library"),
            NavItem(R.drawable.ic_nav_settings, 0, "Settings", "settings")
        )
        items.forEachIndexed { index, item ->
            val active = index == 0
            val color = if (active) chromeText else chromeMuted
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                contentDescription = item.label
                setOnClickListener { goToMainScreen(item.screen) }
            }
            val pill = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(60), dp(32))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(if (active) Color.argb(56, 59, 130, 246) else Color.TRANSPARENT)
                }
            }
            val icon = ImageView(this).apply {
                val size = if (active) dp(22) else dp(20)
                layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER)
                setImageResource(if (active && item.solidIcon != 0) item.solidIcon else item.icon)
                setColorFilter(color)
            }
            pill.addView(icon)
            val text = TextView(this).apply {
                text = item.label
                gravity = Gravity.CENTER
                textSize = 11f
                if (active) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(color)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            }
            cell.addView(pill)
            cell.addView(text)
            bar.addView(cell)
        }
        return bar
    }

    private data class NavItem(
        val icon: Int,
        val solidIcon: Int,
        val label: String,
        val screen: String
    )

    /** Bottom-nav hand-off: land on a main screen and close the browser. */
    private fun goToMainScreen(screen: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_GO_SCREEN, screen)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
        finish()
        slideBackTransition()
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
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progressBar.visibility = View.VISIBLE
                progressBar.progress = 0
                updateActiveTabForUrl(url)
                onSlidePageStarted()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progressBar.visibility = View.GONE
                updateActiveTabForUrl(url)
                injectDownloadButtons(url)
                // Safety: a finished load must never leave the WebView
                // translated off-screen. Phase 2 (slide-in animation)
                // resets itself from its own end action.
                if (slidePhase != 2) resetSlideState()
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

    /**
     * Hands a URL to the downloader through MainActivity's shared link
     * entry (ACTION_SEND / text/plain), reusing handleIncomingIntent and
     * the onNativeSharedUrl delivery exactly as a system share would.
     * Used by the injected per-item / watch-page download buttons
     * (JetBrowserDl).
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
        slideBackTransition()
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
