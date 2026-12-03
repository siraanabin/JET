package com.jet.downloader

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.ConcurrentLinkedQueue
import com.jet.downloader.network.MAX_RETRIES
import com.jet.downloader.network.DISK_BUFFER_BYTES
import com.jet.downloader.network.CHUNK_SIZE_BYTES
import com.jet.downloader.network.DEFAULT_MAX_CONNECTIONS
import com.jet.downloader.player.PlayerPrefsManager
import android.net.wifi.WifiManager
import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ContentUris
import android.content.ContentValues
import android.content.IntentSender
import android.content.res.Configuration
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.ThumbnailUtils
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.provider.MediaStore
import android.os.StatFs
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.palette.graphics.Palette
import android.util.Log
import android.util.LruCache
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import com.google.android.material.bottomsheet.BottomSheetDialog
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import android.provider.OpenableColumns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.view.WindowCompat
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.widget.ImageView
import android.widget.OverScroller
import android.widget.ProgressBar
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.jet.downloader.data.DownloadDao
import com.jet.downloader.data.DownloadEntity
import com.jet.downloader.data.PreferencesManager
import com.jet.downloader.model.DownloadCompletePayload
import com.jet.downloader.model.DownloadErrorPayload
import com.jet.downloader.model.DownloadHistoryPayload
import com.jet.downloader.model.LibraryItemPayload
import com.jet.downloader.model.MediaInfoPayload
import com.jet.downloader.model.StreamSizePayload
import com.jet.downloader.model.OpenSourceLicenseItem
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.json.JSONArray
import org.koin.android.ext.android.inject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.stream.StreamInfo
import com.jet.downloader.network.JetOkHttpDownloader
import java.io.File
import java.io.FileInputStream
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.zip.ZipFile
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

// ---- In-app browser panes (moved from the retired BrowserActivity) ----
// The injected script descends from the one the old browser activity
// used: per-item download buttons on YouTube / YT Music, an in-flow
// SnapTube-style yellow Download button under the watch-page title,
// pivot-bar hiding and watch-header hiding. It must never contain a
// '$' (Kotlin raw-string interpolation hazard).
private const val INJECT_DOWNLOAD_BUTTONS_JS_PART1 = """
(function () {
  try {
    if (window.__jetDlInstalled) return;
    window.__jetDlInstalled = true;
    var ACCENT = '#2563EB';
    var DL_ICON = 'data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjEzMiA4OSAzNDkgMzc5Ij48cGF0aCBmaWxsPSIjRkY3QTFBIiBkPSJNMjM5Ljk5LDQ1Ny44OEMyMzYuMDIsNDU4LjA5IDIzMi4wMCw0NTguMDMgMjI4LjAzLDQ1Ny43MkMyMjQuMDYsNDU3LjQxIDIyMC4wNyw0NTYuODUgMjE2LjE3LDQ1Ni4wM0MyMTIuMjgsNDU1LjIxIDIwOC40Miw0NTQuMTAgMjA0LjY3LDQ1Mi43OEMyMDAuOTEsNDUxLjQ3IDE5Ny4yMCw0NDkuODggMTkzLjY0LDQ0OC4xMUMxOTAuMDcsNDQ2LjM0IDE4Ni41OCw0NDQuMzYgMTgzLjI3LDQ0Mi4xNkMxNzkuOTUsNDM5Ljk1IDE3Ni43NSw0MzcuNTEgMTczLjc1LDQzNC45MEMxNzAuNzUsNDMyLjI5IDE2Ny45MCw0MjkuNDUgMTY1LjI2LDQyNi40N0MxNjIuNjIsNDIzLjQ5IDE2MC4xNiw0MjAuMzEgMTU3LjkxLDQxNy4wMkMxNTUuNjcsNDEzLjczIDE1My41OCw0MTAuMjkgMTUxLjc5LDQwNi43NEMxNDkuOTksNDAzLjE5IDE0OC40MywzOTkuNDggMTQ3LjE1LDM5NS43MkMxNDUuODYsMzkxLjk1IDE0NC44NywzODguMDUgMTQ0LjA4LDM4NC4xNUMxNDMuMjksMzgwLjI0IDE0Mi43NiwzNzYuMjcgMTQyLjQwLDM3Mi4zMEMxNDIuMDQsMzY4LjMzIDE0Mi4wMSwzNjQuMzIgMTQxLjkzLDM2MC4zM0MxNDEuODUsMzU2LjMzIDE0MS45MiwzNTIuMzMgMTQxLjkyLDM0OC4zM0MxNDEuOTIsMzQ0LjMzIDE0MS45MiwzNDAuMzMgMTQxLjkyLDMzNi4zM0MxNDEuOTMsMzMyLjMzIDE0MS45MywzMjguMzMgMTQxLjkzLDMyNC4zM0MxNDEuOTMsMzIwLjMyIDE0MS45NCwzMTYuMzIgMTQxLjk0LDMxMi4zMkMxNDEuOTQsMzA4LjMyIDE0MS45NCwzMDQuMzIgMTQxLjk1LDMwMC4zMkMxNDEuOTUsMjk2LjMyIDE0MS45NSwyOTIuMzIgMTQxLjk1LDI4OC4zMkMxNDEuOTYsMjg0LjMyIDE0MS45NiwyODAuMzIgMTQxLjk2LDI3Ni4zMkMxNDEuOTYsMjcyLjMyIDE0MS45NywyNjguMzIgMTQxLjk3LDI2NC4zMkMxNDEuOTcsMjYwLjMyIDE0MS45NywyNTYuMzIgMTQxLjk4LDI1Mi4zMkMxNDEuOTgsMjQ4LjMyIDE0MS45OCwyNDQuMzIgMTQxLjk4LDI0MC4zMkMxNDEuOTksMjM2LjMxIDE0MS45OSwyMzIuMzEgMTQxLjk5LDIyOC4zMUMxNDEuOTksMjI0LjMxIDE0Mi4wMCwyMjAuMzEgMTQyLjAwLDIxNi4zMUMxNDIuMDAsMjEyLjMxIDE0MS45OSwyMDguMzEgMTQyLjAxLDIwNC4zMUMxNDIuMDIsMjAwLjMxIDE0MS45MywxOTYuMzAgMTQyLjA4LDE5Mi4zMUMxNDIuMjIsMTg4LjMyIDE0Mi4zNiwxODQuMzEgMTQyLjg3LDE4MC4zNkMxNDMuMzgsMTc2LjQxIDE0NC4xNiwxNzIuNDcgMTQ1LjEzLDE2OC42MUMxNDYuMTAsMTY0Ljc0IDE0Ny4yNCwxNjAuODggMTQ4LjcwLDE1Ny4xOEMxNTAuMTUsMTUzLjQ4IDE1MS44OCwxNDkuODUgMTUzLjg0LDE0Ni4zOUMxNTUuODAsMTQyLjkzIDE1OC4wNCwxMzkuNTggMTYwLjQzLDEzNi40MEMxNjIuODMsMTMzLjIyIDE2NS40MiwxMzAuMTQgMTY4LjIxLDEyNy4zMEMxNzAuOTksMTI0LjQ2IDE3NC4wMCwxMjEuODAgMTc3LjE0LDExOS4zNUMxODAuMjcsMTE2Ljg5IDE4My42MCwxMTQuNjMgMTg3LjAxLDExMi41N0MxOTAuNDIsMTEwLjUwIDE5My45NiwxMDguNTkgMTk3LjU5LDEwNi45NkMyMDEuMjIsMTA1LjMzIDIwNC45OCwxMDMuOTAgMjA4LjgwLDEwMi43OUMyMTIuNjEsMTAxLjY4IDIxNi41NiwxMDAuODkgMjIwLjQ5LDEwMC4yOEMyMjQuNDMsOTkuNjcgMjI4LjQzLDk5LjI0IDIzMi40MSw5OS4xM0MyMzYuMzksOTkuMDEgMjQwLjQwLDk5LjIwIDI0NC4zNiw5OS41OUMyNDguMzIsOTkuOTggMjUyLjMwLDEwMC41OSAyNTYuMTcsMTAxLjQ5QzI2MC4wNSwxMDIuNDAgMjYzLjg4LDEwMy42MSAyNjcuNjAsMTA1LjAzQzI3MS4zMiwxMDYuNDUgMjc0Ljk0LDEwOC4xOCAyNzguNDksMTEwLjAxQzI4Mi4wMywxMTEuODQgMjg1LjQyLDExMy45OSAyODguODYsMTE2LjAzQzI5Mi4yOSwxMTguMDcgMjk1LjcwLDEyMC4xOCAyOTkuMTIsMTIyLjI1QzMwMi41NCwxMjQuMzMgMzA1Ljk2LDEyNi40MSAzMDkuMzgsMTI4LjQ4QzMxMi44MCwxMzAuNTYgMzE2LjIyLDEzMi42MyAzMTkuNjQsMTM0LjcxQzMyMy4wNiwxMzYuNzkgMzI2LjQ4LDEzOC44NiAzMjkuOTAsMTQwLjk0QzMzMy4zMiwxNDMuMDEgMzM2Ljc0LDE0NS4wOSAzNDAuMTYsMTQ3LjE2QzM0My41OCwxNDkuMjQgMzQ3LjAwLDE1MS4zMiAzNTAuNDIsMTUzLjM5QzM1My44NCwxNTUuNDcgMzU3LjI1LDE1Ny41NCAzNjAuNjcsMTU5LjYyQzM2NC4wOSwxNjEuNjkgMzY3LjUxLDE2My43NyAzNzAuOTMsMTY1Ljg1QzM3NC4zNSwxNjcuOTIgMzc3Ljc3LDE3MC4wMCAzODEuMTksMTcyLjA3QzM4NC42MSwxNzQuMTUgMzg4LjAzLDE3Ni4yMyAzOTEuNDUsMTc4LjMwQzM5NC44NywxODAuMzcgMzk4LjMwLDE4Mi40NCA0MDEuNzIsMTg0LjUyQzQwNS4xNCwxODYuNTkgNDA4LjU4LDE4OC42NCA0MTEuOTksMTkwLjczQzQxNS40MCwxOTIuODIgNDE4LjgxLDE5NC45MSA0MjIuMTgsMTk3LjA3QzQyNS41NCwxOTkuMjMgNDI4Ljk1LDIwMS4zNCA0MzIuMTYsMjAzLjcxQzQzNS4zNywyMDYuMDcgNDM4LjUzLDIwOC41NSA0NDEuNDUsMjExLjI2QzQ0NC4zNywyMTMuOTYgNDQ3LjE1LDIxNi44NyA0NDkuNjgsMjE5LjkzQzQ1Mi4yMSwyMjMuMDAgNDU0LjUzLDIyNi4yOSA0NTYuNjUsMjI5LjY2QzQ1OC43NywyMzMuMDQgNDYwLjczLDIzNi41NSA0NjIuNDAsMjQwLjE2QzQ2NC4wOCwyNDMuNzcgNDY1LjUxLDI0Ny41MyA0NjYuNjksMjUxLjMzQzQ2Ny44NywyNTUuMTMgNDY4LjgwLDI1OS4wNSA0NjkuNDgsMjYyLjk3QzQ3MC4xNSwyNjYuODkgNDcwLjU3LDI3MC44OSA0NzAuNzMsMjc0Ljg3QzQ3MC44OCwyNzguODQgNDcwLjc4LDI4Mi44NyA0NzAuNDIsMjg2LjgzQzQ3MC4wNywyOTAuODAgNDY5LjQ4LDI5NC43OCA0NjguNjEsMjk4LjY2QzQ2Ny43NCwzMDIuNTQgNDY2LjYwLDMwNi40MCA0NjUuMjIsMzEwLjEzQzQ2My44NCwzMTMuODcgNDYyLjE3LDMxNy41MyA0NjAuMzMsMzIxLjA2QzQ1OC40OSwzMjQuNTkgNDU2LjQ0LDMyOC4wNSA0NTQuMTUsMzMxLjMxQzQ1MS44NiwzMzQuNTYgNDQ5LjI5LDMzNy42NSA0NDYuNTksMzQwLjU3QzQ0My44OSwzNDMuNTAgNDQwLjk5LDM0Ni4yOSA0MzcuOTQsMzQ4Ljg1QzQzNC45MCwzNTEuNDIgNDMxLjYyLDM1My43MCA0MjguMzIsMzU1Ljk2QzQyNS4wMywzNTguMjEgNDIxLjU4LDM2MC4yNSA0MTguMTksMzYyLjM3QzQxNC44MCwzNjQuNDkgNDExLjM5LDM2Ni41OSA0MDcuOTgsMzY4LjY4QzQwNC41NiwzNzAuNzcgNDAxLjEzLDM3Mi44MSAzOTcuNzAsMzc0Ljg4QzM5NC4yOCwzNzYuOTUgMzkwLjg2LDM3OS4wMyAzODcuNDQsMzgxLjEwQzM4NC4wMiwzODMuMTggMzgwLjYwLDM4NS4yNiAzNzcuMTgsMzg3LjM0QzM3My43NywzODkuNDIgMzcwLjM1LDM5MS40OSAzNjYuOTMsMzkzLjU3QzM2My41MSwzOTUuNjUgMzYwLjA5LDM5Ny43MyAzNTYuNjcsMzk5LjgxQzM1My4yNiw0MDEuODkgMzQ5Ljg0LDQwMy45NiAzNDYuNDIsNDA2LjA0QzM0My4wMCw0MDguMTIgMzM5LjU4LDQxMC4yMCAzMzYuMTYsNDEyLjI4QzMzMi43NSw0MTQuMzUgMzI5LjMzLDQxNi40MyAzMjUuOTEsNDE4LjUxQzMyMi40OSw0MjAuNTkgMzE5LjA3LDQyMi42NyAzMTUuNjUsNDI0Ljc1QzMxMi4yNCw0MjYuODIgMzA4LjgyLDQyOC45MCAzMDUuNDAsNDMwLjk4QzMwMS45OCw0MzMuMDYgMjk4LjU2LDQzNS4xNCAyOTUuMTQsNDM3LjIxQzI5MS43Myw0MzkuMjkgMjg4LjMzLDQ0MS40NCAyODQuODksNDQzLjQ0QzI4MS40NCw0NDUuNDQgMjc4LjA2LDQ0Ny41MyAyNzQuNDksNDQ5LjIwQzI3MC45Miw0NTAuODcgMjY3LjIyLDQ1Mi4yNiAyNjMuNDUsNDUzLjQ2QzI1OS42OCw0NTQuNjcgMjU1Ljc4LDQ1NS43MCAyNTEuODcsNDU2LjQzQzI0Ny45Niw0NTcuMTcgMjQzLjk2LDQ1Ny42NiAyMzkuOTksNDU3Ljg4WiIvPjxwYXRoIGZpbGw9IiNGRkZGRkYiIGQ9Ik0yOTAuMTEsMzg4LjI3QzI5MS43NiwzODcuNjggMjkzLjY1LDM4Ni42MiAyOTUuMjQsMzg1LjQ5QzI5Ni44MiwzODQuMzYgMjk4LjIxLDM4Mi44NyAyOTkuNjMsMzgxLjQ4QzMwMS4wNiwzODAuMDkgMzAyLjQxLDM3OC42MCAzMDMuNzksMzc3LjE1QzMwNS4xNywzNzUuNzAgMzA2LjU0LDM3NC4yNCAzMDcuOTAsMzcyLjc3QzMwOS4yNywzNzEuMzEgMzEwLjYyLDM2OS44MyAzMTEuOTgsMzY4LjM2QzMxMy4zNCwzNjYuOTAgMzE0LjcwLDM2NS40MyAzMTYuMDYsMzYzLjk2QzMxNy40MiwzNjIuNDkgMzE4Ljc4LDM2MS4wMiAzMjAuMTQsMzU5LjU1QzMyMS41MCwzNTguMDggMzIyLjg2LDM1Ni42MSAzMjQuMjIsMzU1LjE0QzMyNS41OCwzNTMuNjcgMzI2Ljk0LDM1Mi4yMCAzMjguMzAsMzUwLjczQzMyOS42NiwzNDkuMjYgMzMxLjAyLDM0Ny43OSAzMzIuMzgsMzQ2LjMyQzMzMy43NCwzNDQuODUgMzM1LjEwLDM0My4zOCAzMzYuNDYsMzQxLjkxQzMzNy44MiwzNDAuNDQgMzM5LjE4LDMzOC45NyAzNDAuNTQsMzM3LjUwQzM0MS45MCwzMzYuMDMgMzQzLjI2LDMzNC41NiAzNDQuNjIsMzMzLjA5QzM0NS45OCwzMzEuNjIgMzQ3LjM0LDMzMC4xNSAzNDguNzAsMzI4LjY4QzM1MC4wNiwzMjcuMjEgMzUxLjQxLDMyNS43MyAzNTIuNzcsMzI0LjI2QzM1NC4xMywzMjIuNzkgMzU1LjUxLDMyMS4zNCAzNTYuODUsMzE5Ljg2QzM1OC4yMCwzMTguMzggMzU5LjU3LDMxNi45MSAzNjAuODYsMzE1LjM5QzM2Mi4xNSwzMTMuODYgMzYzLjUwLDMxMi4zNSAzNjQuNTksMzEwLjcxQzM2NS42OSwzMDkuMDcgMzY2Ljc5LDMwNy4zNiAzNjcuNDQsMzA1LjU1QzM2OC4wOSwzMDMuNzQgMzY4LjUzLDMwMS43NCAzNjguNTEsMjk5Ljg2QzM2OC40OCwyOTcuOTggMzY4LjA1LDI5NS45NiAzNjcuMjgsMjk0LjI2QzM2Ni41MSwyOTIuNTUgMzY1LjI4LDI5MC44OSAzNjMuODgsMjg5LjYzQzM2Mi40OSwyODguMzYgMzYwLjcxLDI4Ny4zNiAzNTguOTIsMjg2LjY2QzM1Ny4xNCwyODUuOTYgMzU1LjEyLDI4NS42OCAzNTMuMTYsMjg1LjQzQzM1MS4yMSwyODUuMTkgMzQ5LjE4LDI4NS4yMyAzNDcuMTgsMjg1LjE4QzM0NS4xOCwyODUuMTQgMzQzLjE4LDI4NS4xOCAzNDEuMTgsMjg1LjE3QzMzOS4xNywyODUuMTYgMzM3LjE2LDI4NS4yMiAzMzUuMTcsMjg1LjE1QzMzMy4xOSwyODUuMDggMzMxLjA2LDI4NS4yMCAzMjkuMjcsMjg0Ljc3QzMyNy40OCwyODQuMzQgMzI1LjU5LDI4My43NCAzMjQuNDEsMjgyLjU3QzMyMy4yMywyODEuNDAgMzIyLjYzLDI3OS41MiAzMjIuMjAsMjc3LjczQzMyMS43NywyNzUuOTQgMzIxLjkwLDI3My44MSAzMjEuODQsMjcxLjgzQzMyMS43OCwyNjkuODUgMzIxLjg0LDI2Ny44MyAzMjEuODQsMjY1LjgzQzMyMS44NCwyNjMuODIgMzIxLjg0LDI2MS44MiAzMjEuODUsMjU5LjgyQzMyMS44NSwyNTcuODIgMzIxLjg1LDI1NS44MSAzMjEuODUsMjUzLjgxQzMyMS44NSwyNTEuODEgMzIxLjg1LDI0OS44MSAzMjEuODYsMjQ3LjgwQzMyMS44NiwyNDUuODAgMzIxLjg2LDI0My44MCAzMjEuODYsMjQxLjgwQzMyMS44NiwyMzkuNzkgMzIxLjg2LDIzNy43OSAzMjEuODcsMjM1Ljc5QzMyMS44NywyMzMuNzkgMzIxLjg3LDIzMS43OSAzMjEuODcsMjI5Ljc4QzMyMS44NywyMjcuNzggMzIxLjg3LDIyNS43OCAzMjEuODgsMjIzLjc4QzMyMS44OCwyMjEuNzcgMzIxLjg4LDIxOS43NyAzMjEuODgsMjE3Ljc3QzMyMS44OCwyMTUuNzcgMzIxLjg4LDIxMy43NiAzMjEuODksMjExLjc2QzMyMS44OSwyMDkuNzYgMzIxLjg5LDIwNy43NiAzMjEuODksMjA1Ljc1QzMyMS44OSwyMDMuNzUgMzIxLjg5LDIwMS43NSAzMjEuODgsMTk5Ljc1QzMyMS44NywxOTcuNzQgMzIxLjg2LDE5NS43NCAzMjEuODQsMTkzLjc0QzMyMS44MSwxOTEuNzQgMzIxLjg1LDE4OS43MiAzMjEuNzQsMTg3Ljc0QzMyMS42MywxODUuNzUgMzIxLjY1LDE4My42NyAzMjEuMTgsMTgxLjgzQzMyMC43MSwxODAuMDAgMzIwLjA2LDE3OC4wNyAzMTguOTIsMTc2LjcwQzMxNy43OCwxNzUuMzMgMzE2LjA2LDE3NC4zMSAzMTQuMzQsMTczLjYyQzMxMi42MSwxNzIuOTQgMzEwLjUzLDE3Mi44MCAzMDguNTcsMTcyLjYxQzMwNi42MSwxNzIuNDIgMzA0LjU4LDE3Mi40NyAzMDIuNTgsMTcyLjQ2QzMwMC41OCwxNzIuNDUgMjk4LjU3LDE3Mi40OCAyOTYuNTcsMTcyLjU1QzI5NC41NywxNzIuNjEgMjkyLjU3LDE3Mi42OCAyOTAuNTgsMTcyLjg2QzI4OC41OSwxNzMuMDQgMjg2LjU5LDE3My4yNSAyODQuNjQsMTczLjYyQzI4Mi42OCwxNzMuOTggMjgwLjcyLDE3NC40MyAyNzguODIsMTc1LjAzQzI3Ni45MywxNzUuNjMgMjc1LjA2LDE3Ni4zNiAyNzMuMjcsMTc3LjIzQzI3MS40OCwxNzguMDkgMjY5Ljc1LDE3OS4xMCAyNjguMDksMTgwLjIxQzI2Ni40NCwxODEuMzIgMjY0Ljg2LDE4Mi41NiAyNjMuMzcsMTgzLjg3QzI2MS44OCwxODUuMTkgMjYwLjQ2LDE4Ni42MiAyNTkuMTYsMTg4LjEyQzI1Ny44NywxODkuNjMgMjU2LjY3LDE5MS4yNCAyNTUuNjAsMTkyLjkyQzI1NC41NCwxOTQuNjAgMjUzLjYwLDE5Ni4zOCAyNTIuNzgsMTk4LjE5QzI1MS45NSwyMDAuMDAgMjUxLjI0LDIwMS44OCAyNTAuNjUsMjAzLjc4QzI1MC4wNSwyMDUuNjggMjQ5LjU3LDIwNy42MyAyNDkuMjIsMjA5LjU5QzI0OC44NywyMTEuNTQgMjQ4LjY5LDIxMy41NCAyNDguNTYsMjE1LjUzQzI0OC40MiwyMTcuNTIgMjQ4LjQ0LDIxOS41MyAyNDguNDEsMjIxLjUzQzI0OC4zOSwyMjMuNTMgMjQ4LjQyLDIyNS41NCAyNDguNDIsMjI3LjU0QzI0OC40MiwyMjkuNTQgMjQ4LjQzLDIzMS41NCAyNDguNDMsMjMzLjU0QzI0OC40MywyMzUuNTUgMjQ4LjQzLDIzNy41NSAyNDguNDMsMjM5LjU1QzI0OC40MywyNDEuNTUgMjQ4LjQzLDI0My41NiAyNDguNDMsMjQ1LjU2QzI0OC40MywyNDcuNTYgMjQ4LjQ0LDI0OS41NiAyNDguNDQsMjUxLjU3QzI0OC40NCwyNTMuNTcgMjQ4LjQ0LDI1NS41NyAyNDguNDQsMjU3LjU3QzI0OC40NCwyNTkuNTggMjQ4LjQ0LDI2MS41OCAyNDguNDQsMjYzLjU4QzI0OC40NSwyNjUuNTggMjQ4LjQ4LDI2Ny41OSAyNDguNDUsMjY5LjU5QzI0OC40MywyNzEuNTggMjQ4LjU0LDI3My42NiAyNDguMjgsMjc1LjU2QzI0OC4wMiwyNzcuNDYgMjQ3Ljc5LDI3OS41NCAyNDYuODgsMjgwLjk5QzI0NS45NywyODIuNDMgMjQ0LjQ2LDI4My41NCAyNDIuODQsMjg0LjIyQzI0MS4yMSwyODQuOTAgMjM5LjA3LDI4NC45MSAyMzcuMTIsMjg1LjA2QzIzNS4xNywyODUuMjIgMjMzLjEzLDI4NS4xMyAyMzEuMTMsMjg1LjE0QzIyOS4xMywyODUuMTUgMjI3LjEyLDI4NS4wOSAyMjUuMTIsMjg1LjExQzIyMy4xMiwyODUuMTMgMjIxLjEwLDI4NS4wNyAyMTkuMTMsMjg1LjI1QzIxNy4xNSwyODUuNDMgMjE1LjEyLDI4NS42MSAyMTMuMjgsMjg2LjE5QzIxMS40NCwyODYuNzcgMjA5LjU3LDI4Ny41OSAyMDguMDksMjg4Ljc0QzIwNi42MCwyODkuODkgMjA1LjI2LDI5MS40NiAyMDQuMzYsMjkzLjEwQzIwMy40NSwyOTQuNzQgMjAyLjg2LDI5Ni43MiAyMDIuNjYsMjk4LjYwQzIwMi40NiwzMDAuNDggMjAyLjY3LDMwMi41MiAyMDMuMTYsMzA0LjM3QzIwMy42NCwzMDYuMjMgMjA0LjU2LDMwOC4wNCAyMDUuNTYsMzA5LjcyQzIwNi41NywzMTEuNDAgMjA3LjkxLDMxMi45MyAyMDkuMTgsMzE0LjQ2QzIxMC40NiwzMTUuOTkgMjExLjg3LDMxNy40MiAyMTMuMjEsMzE4LjkwQzIxNC41NiwzMjAuMzggMjE1LjkyLDMyMS44NSAyMTcuMjgsMzIzLjMzQzIxOC42MywzMjQuODAgMjE5Ljk4LDMyNi4yOCAyMjEuMzMsMzI3Ljc2QzIyMi42OSwzMjkuMjMgMjI0LjA1LDMzMC43MCAyMjUuNDEsMzMyLjE3QzIyNi43NywzMzMuNjQgMjI4LjEzLDMzNS4xMSAyMjkuNDksMzM2LjU3QzIzMC44NSwzMzguMDQgMjMyLjIxLDMzOS41MSAyMzMuNTgsMzQwLjk4QzIzNC45NCwzNDIuNDUgMjM2LjMwLDM0My45MiAyMzcuNjYsMzQ1LjM5QzIzOS4wMiwzNDYuODYgMjQwLjM4LDM0OC4zMyAyNDEuNzQsMzQ5LjgwQzI0My4xMCwzNTEuMjcgMjQ0LjQ2LDM1Mi43MyAyNDUuODIsMzU0LjIwQzI0Ny4xOCwzNTUuNjcgMjQ4LjU0LDM1Ny4xNCAyNDkuOTAsMzU4LjYxQzI1MS4yNiwzNjAuMDggMjUyLjYyLDM2MS41NSAyNTMuOTksMzYzLjAyQzI1NS4zNSwzNjQuNDkgMjU2LjcxLDM2NS45NiAyNTguMDcsMzY3LjQzQzI1OS40MywzNjguODkgMjYwLjc5LDM3MC4zNyAyNjIuMTUsMzcxLjgzQzI2My41MiwzNzMuMzAgMjY0Ljg4LDM3NC43NiAyNjYuMjYsMzc2LjIxQzI2Ny42NCwzNzcuNjYgMjY5LjAxLDM3OS4xMyAyNzAuNDIsMzgwLjUzQzI3MS44NCwzODEuOTQgMjczLjIxLDM4My40NCAyNzQuNzYsMzg0LjY0QzI3Ni4zMSwzODUuODUgMjc3Ljk1LDM4Ny4wNCAyNzkuNzIsMzg3Ljc3QzI4MS40OSwzODguNDkgMjgzLjYzLDM4OC45MSAyODUuMzYsMzg5LjAwQzI4Ny4wOSwzODkuMDggMjg4LjQ3LDM4OC44NSAyOTAuMTEsMzg4LjI3WiIvPjwvc3ZnPg==';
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
    function playlistUrlFrom(item) {
      // Item 7 (v0.9.74): YT Music playlist (and album) items carry
      // a list= link instead of a watch link. Hand the playlist URL
      // to the same download flow a pasted playlist link gets.
      var anchors = item.querySelectorAll('a[href]');
      for (var i = 0; i < anchors.length; i++) {
        var href = anchors[i].getAttribute('href') || '';
        var m = href.match(/[?&]list=([\w-]+)/);
        if (m) return 'https://music.youtube.com/playlist?list=' + m[1];
      }
      return null;
    }
    function itemDownloadUrl(item) {
      if (isMusic()) {
        var tag = item.tagName || '';
        // Playlist-shaped renderers point at the playlist itself;
        // everything else prefers its watch URL and falls back to
        // a playlist link (two-row playlist/album items).
        if (tag.indexOf('PLAYLIST') !== -1) return playlistUrlFrom(item) || watchUrlFrom(item);
        return watchUrlFrom(item) || playlistUrlFrom(item);
      }
      return watchUrlFrom(item);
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
      b.setAttribute('aria-label', 'Download with JET');
      if (compact) {
        b.style.cssText = 'position:absolute;right:52px;top:50%;margin-top:-18px;z-index:3;width:33px;height:36px;border:none;background-color:transparent;background-image:url("' + DL_ICON + '");background-size:contain;background-repeat:no-repeat;background-position:center;filter:drop-shadow(0 2px 3px rgba(0,0,0,.35));cursor:pointer;padding:0;';
      } else {
        b.style.cssText = 'position:absolute;right:8px;bottom:8px;z-index:3;width:44px;height:44px;border:none;background-color:transparent;background-image:url("' + DL_ICON + '");background-size:contain;background-repeat:no-repeat;background-position:center;filter:drop-shadow(0 2px 3px rgba(0,0,0,.35));cursor:pointer;padding:0;';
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
      var playerBox = document.querySelector('#player-container-id');
      for (var i = 0; i < items.length; i++) {
        var item = items[i];
        try {
          if (item.getAttribute('data-jet-dl') === '1') continue;
          // Never decorate a renderer that lives inside the player
          // itself (end-screen / overlay items): its button would
          // paint over the video.
          if (playerBox && item !== playerBox && isDescendantOf(item, playerBox)) continue;
          if (item.querySelector('.jet-dl-btn')) { item.setAttribute('data-jet-dl', '1'); continue; }
          var url = itemDownloadUrl(item);
          if (!url) continue;
          item.setAttribute('data-jet-dl', '1');
          var cs = window.getComputedStyle(item);
          if (cs && cs.position === 'static') item.style.position = 'relative';
          var compact = item.tagName === 'YTMUSIC-RESPONSIVE-LIST-ITEM-RENDERER';
          item.appendChild(makeItemButton(url, compact));
        } catch (e) {}
      }
    }
    function playerRect() {
      var el = document.querySelector('#player-container-id') || document.querySelector(WATCH_PLAYER_SELECTOR);
      if (!el) return null;
      try {
        var r = el.getBoundingClientRect();
        return (r && r.height > 0 && r.width > 0) ? r : null;
      } catch (e) { return null; }
    }
    function topBarRect() {
      // Item 1 (v0.9.77): the sticky site top bar is a second
      // no-paint zone for item buttons. On the feed / search pages
      // the bar stays visible (position:fixed, z-index 4) and an
      // item scrolling underneath it carried its button — z-index
      // 999 inside the item — straight over the YouTube logo /
      // search bar (measured on the real page: 56 of 400 sampled
      // scroll frames had a visible button inside the bar's rect).
      // The watch-page header is display:none via WATCH_HEADER_CSS
      // and the YT Music nav bar via MUSIC_NAV_CSS, so on those
      // pages this returns null and nothing changes there.
      var sels = ['ytm-mobile-topbar-renderer', '#header-bar', 'ytmusic-nav-bar', 'ytm-header'];
      for (var i = 0; i < sels.length; i++) {
        var el = document.querySelector(sels[i]);
        if (!el) continue;
        try {
          var cs = window.getComputedStyle(el);
          if (!cs || cs.display === 'none' || cs.visibility === 'hidden') continue;
          var r = el.getBoundingClientRect();
          if (r && r.height > 0 && r.width > 0 && r.top <= 1) return r;
        } catch (e) {}
      }
      return null;
    }
    function rectsOverlap(a, b) {
      return a.bottom > b.top && a.top < b.bottom && a.right > b.left && a.left < b.right;
    }
    var ZONE_BAND_PX = 26;
    function zoneExpanded(r, band) {
      return { top: r.top - band, bottom: r.bottom + band, left: r.left - band, right: r.right + band };
    }
    function syncItemButtonVisibility() {
      // A related item that scrolls UNDER the sticky player keeps
      // its button in the item's stacking context, which paints
      // above the player — the button appears to float on top of
      // the video. Hide any item button whose own rect intersects
      // the player container's rect; it reappears once scrolled
      // clear. On pages without a player nothing is hidden.
      //
      // Item 4 (v0.9.74) added a second layer — hide ALL buttons
      // while a scroll is active — because per-frame rect checks
      // lost frames on watch pages, and Item 1 (v0.9.77) extended
      // the same layers to the sticky top bar. Item 7 (v0.9.78)
      // REMOVES the hide-all layer on the user's order: on the
      // feed the buttons vanished for every scroll and popped back
      // on stop, which he experiences as flicker. Protection is
      // now exactly two layers:
      //  1. this per-frame rect sync (it runs on every animation
      //     frame while scrolling is active, see scheduleVisSync),
      //     hiding only the buttons actually entering a zone;
      //  2. paint order — WATCH_HEADER_CSS raises the player
      //     container's z-index (999999) above any item button,
      //     and the buttons' own z-index is 3, below the top bar's
      //     z-index 4: the bar is position:fixed with a solid
      //     background, so a button sliding under it between two
      //     script frames is occluded by the bar itself rather
      //     than painted over it.
      //
      // Item 2 (v0.9.79): the plain rect test BLINKED at the top
      // bar. The mechanism, reproduced on the real page (143
      // visibility flips in ~2.4s of boundary hover): the moment
      // a button is display:none its rect collapses to a zero box
      // at the page origin, the old test read that as "clear of
      // the zone" and showed it again; shown, its real rect
      // overlapped the bar once more and it hid — a hide/show
      // loop at frame rate for as long as the button sat in the
      // zone. Three stabilisers, per-button state on the element:
      //  - a button that is currently hidden is judged by its
      //    ITEM's rect, never its own: the renderer is never
      //    display:none, so its geometry stays truthful, and the
      //    button can only return once the whole item is clear;
      //  - hysteresis: reappearing requires clearing the zone
      //    EXPANDED by ZONE_BAND_PX, so hovering on the boundary
      //    cannot re-trigger either state;
      //  - a stable-frame rule: a state change must be requested
      //    on two consecutive syncs before it is applied, so a
      //    single-frame measurement wobble can never flip a
      //    button either way.
      var pr = playerRect();
      var hr = topBarRect();
      var zones = [];
      if (pr) zones.push(pr);
      if (hr) zones.push(hr);
      var btns = document.querySelectorAll('.jet-dl-btn');
      for (var i = 0; i < btns.length; i++) {
        var b = btns[i];
        var hidden = b.__jetZoneHidden === true;
        var want = hidden;
        if (!zones.length) {
          want = false;
        } else if (!hidden) {
          var r = null;
          try { r = b.getBoundingClientRect(); } catch (e) {}
          if (r) {
            want = false;
            for (var z = 0; z < zones.length; z++) {
              if (rectsOverlap(r, zones[z])) { want = true; break; }
            }
          }
        } else {
          var host = null;
          try { host = b.closest ? b.closest(ITEM_SELECTOR) : null; } catch (e) {}
          var hostRect = null;
          try { hostRect = (host || b).getBoundingClientRect(); } catch (e) {}
          if (hostRect && hostRect.height > 0) {
            want = true;
            var clear = true;
            for (var z2 = 0; z2 < zones.length; z2++) {
              if (rectsOverlap(hostRect, zoneExpanded(zones[z2], ZONE_BAND_PX))) { clear = false; break; }
            }
            if (clear) want = false;
          } else {
            // No measurable host (a recycled node): fail visible
            // rather than stranding the button hidden.
            want = false;
          }
        }
        if (want === hidden) {
          b.__jetZonePend = null;
          b.__jetZonePendN = 0;
        } else {
          if (b.__jetZonePend === want) b.__jetZonePendN = (b.__jetZonePendN || 0) + 1;
          else { b.__jetZonePend = want; b.__jetZonePendN = 1; }
          if (b.__jetZonePendN >= 2) {
            b.__jetZoneHidden = want;
            b.__jetZonePend = null;
            b.__jetZonePendN = 0;
            var disp = want ? 'none' : '';
            if (b.style.display !== disp) b.style.display = disp;
          }
        }
      }
    }
    // Item 4 (v0.9.74): the old 120ms setTimeout throttle let item
    // buttons ride over the sticky player during fast scrolls —
    // measured on the real page, 41% of sampled frames had a
    // visible button overlapping the player mid-fling. The sync
    // now runs on every animation frame while scrolling is active
    // and settles with a final precise sync shortly after the last
    // scroll event.
    var visSyncActive = false;
    var visSyncLastScrollAt = 0;
    function scheduleVisSync() {
      visSyncLastScrollAt = Date.now();
      closeWatchMenu();
      if (visSyncActive) return;
      visSyncActive = true;
      var step = function () {
        var scrolling = Date.now() - visSyncLastScrollAt < 180;
        try { syncItemButtonVisibility(); } catch (e) {}
        if (scrolling) {
          requestAnimationFrame(step);
        } else {
          visSyncActive = false;
          try { syncItemButtonVisibility(); } catch (e) {}
        }
      };
      requestAnimationFrame(step);
    }
    var WATCH_META_SELECTORS = [
      'ytm-slim-video-metadata-section-renderer',
      'ytm-slim-video-metadata-renderer',
      'ytm-video-metadata-renderer',
      'ytm-slim-video-information-renderer',
      'ytm-watch-metadata',
      'ytmusic-slim-metadata-renderer'
    ];
    var WATCH_PLAYER_SELECTOR = '#movie_player,ytm-player,#player-container-id,.html5-video-player';
    // The channel/actions block inside the slim metadata section:
    // on the current m.youtube DOM the metadata section has exactly
    // two children — the title view model, then this action bar
    // (channel avatar, Subscribe, like/dislike/share). The Download
    // row belongs BETWEEN them (SnapTube order).
    var WATCH_ACTION_SELECTORS = [
      'ytm-slim-video-action-bar-renderer',
      'ytm-slim-owner-renderer',
      'ytm-video-engagement-bar-renderer'
    ];
    var WATCH_COMMENTS_SELECTORS = [
      'ytm-comments',
      '#comments',
      'ytm-comment-section-renderer',
      'ytm-comments-entry-point-header-renderer',
      'comments-entry-point-teaser-view-model',
      'yt-comment-teaser-carousel-item-view-model'
    ];
    function playerBottomEdge() {
      // The selector list matches nested elements (container and the
      // player inside it); the video area ends at the lowest bottom.
      var nodes = document.querySelectorAll(WATCH_PLAYER_SELECTOR);
      var bottom = null;
      for (var i = 0; i < nodes.length; i++) {
        try {
          var r = nodes[i].getBoundingClientRect();
          if (r && typeof r.bottom === 'number' && (bottom === null || r.bottom > bottom)) bottom = r.bottom;
        } catch (e) {}
      }
      return bottom;
    }
    function rectChecksActive(pb) {
      // Rect comparisons are only meaningful while the below-player
      // content actually sits below the (sticky) player — near the
      // top of the page. Once the user scrolls, in-flow rects slide
      // under the sticky player and every comparison inverts, so the
      // checks must switch off and DOM order alone decides. They are
      // active iff some metadata/comments candidate currently begins
      // at or below the player's bottom edge.
      if (pb === null) return false;
      var lists = [WATCH_COMMENTS_SELECTORS, WATCH_META_SELECTORS];
      for (var i = 0; i < lists.length; i++) {
        for (var j = 0; j < lists[i].length; j++) {
          var nodes = document.querySelectorAll(lists[i][j]);
          for (var k = 0; k < nodes.length; k++) {
            try {
              var r = nodes[k].getBoundingClientRect();
              if (r && typeof r.top === 'number' && r.top >= pb - 4) return true;
            } catch (e) {}
          }
        }
      }
      return false;
    }
    function startsBelowPlayer(el, pb, checksOn) {
      // Without a measurable player there is nothing to be above.
      // Otherwise (while rect checks are active) the candidate anchor
      // must begin at or below the player's bottom edge, with a small
      // tolerance for layout overlap: a same-named element sitting
      // above the video must never win.
      if (pb === null || !checksOn) return true;
      if (!el) return false;
      try {
        var r = el.getBoundingClientRect();
        if (!r || typeof r.top !== 'number') return true;
        return r.top >= pb - 4;
      } catch (e) { return true; }
    }
    function placedBelowPlayer(btn, pb, checksOn) {
      // Post-insert verification, same gating as startsBelowPlayer:
      // the button itself must not measure above the player's bottom
      // edge (the body-level sticky-player trap puts it at the very
      // top of the page even though the DOM spot looked plausible).
      if (pb === null || !checksOn) return true;
      try {
        var r = btn.getBoundingClientRect();
        if (!r || typeof r.top !== 'number') return true;
        return r.top >= pb - 4;
      } catch (e) { return true; }
    }
    var ICON_BTN_CSS = 'flex:0 0 auto;width:48px;height:48px;border-radius:50%;border:none;background:rgba(128,128,128,0.18);color:#888;cursor:pointer;padding:0;display:flex;align-items:center;justify-content:center;';
    function makeSvgIcon(kind) {
      // Built with DOM APIs only: YouTube enforces Trusted Types, so
      // assigning an SVG string to innerHTML throws and no icon (in
      // fact no row) would ever appear.
      var NS = 'http://www.w3.org/2000/svg';
      var svg = document.createElementNS(NS, 'svg');
      svg.setAttribute('width', '22');
      svg.setAttribute('height', '22');
      svg.setAttribute('viewBox', '0 0 24 24');
      svg.setAttribute('aria-hidden', 'true');
      if (kind === 'audio') {
        svg.setAttribute('fill', 'none');
        svg.setAttribute('stroke', 'currentColor');
        svg.setAttribute('stroke-width', '2');
        svg.setAttribute('stroke-linecap', 'round');
        svg.setAttribute('stroke-linejoin', 'round');
        var band = document.createElementNS(NS, 'path');
        band.setAttribute('d', 'M4 15v-2a8 8 0 0 1 16 0v2');
        svg.appendChild(band);
        var xs = [3, 17];
        for (var i = 0; i < xs.length; i++) {
          var pad = document.createElementNS(NS, 'rect');
          pad.setAttribute('x', String(xs[i]));
          pad.setAttribute('y', '14');
          pad.setAttribute('width', '4');
          pad.setAttribute('height', '7');
          pad.setAttribute('rx', '1.5');
          svg.appendChild(pad);
        }
      } else {
        svg.setAttribute('fill', 'currentColor');
        var ys = [5, 12, 19];
        for (var j = 0; j < ys.length; j++) {
          var dot = document.createElementNS(NS, 'circle');
          dot.setAttribute('cx', '12');
          dot.setAttribute('cy', String(ys[j]));
          dot.setAttribute('r', '1.8');
          svg.appendChild(dot);
        }
      }
      return svg;
    }
    function stopEvent(ev) { try { ev.preventDefault(); ev.stopPropagation(); } catch (e) {} }
    function wireWatchClick(el, audio) {
      el.addEventListener('click', function (ev) {
        stopEvent(ev);
        try {
          if (!window.JetBrowserDl) return;
          if (audio && window.JetBrowserDl.downloadAudio) window.JetBrowserDl.downloadAudio(location.href);
          else window.JetBrowserDl.download(location.href);
        } catch (e) {}
      }, true);
      el.addEventListener('pointerdown', function (ev) { try { ev.stopPropagation(); } catch (e) {} }, true);
    }
    function watchPageTitle() {
      var t = '';
      try {
        var h = document.querySelector('yt-video-metadata-view-model h2, ytm-slim-video-metadata-section-renderer h2, ytm-slim-video-information-renderer h2');
        if (h && h.textContent) t = h.textContent.trim();
      } catch (e) {}
      if (!t) {
        try {
          var m = document.querySelector('meta[name="title"]');
          if (m) t = (m.getAttribute('content') || '').trim();
        } catch (e) {}
      }
      if (!t) t = document.title || '';
      if (t.slice(-10) === ' - YouTube') t = t.slice(0, -10);
      return t.trim();
    }
    // Headphone = BACKGROUND-PLAY TOGGLE. ON: nothing about the
    // page changes — the video keeps playing in the pane as usual;
    // native arms a session so that leaving the pane (or the app)
    // hands the audio to the music service, and coming back hands
    // it back to the page. OFF tears the session down. The bridge
    // is the source of truth on (re)install: bgIsArmed re-lights
    // the button after a full page reload inside an armed session.
    var bgOn = false;
    var bgVideoId = null;
    function syncBgButton() {
      var b = document.getElementById('jet-watch-audio');
      if (!b) return;
      if (bgOn) {
        b.style.background = ACCENT;
        b.style.color = '#fff';
      } else {
        b.style.background = 'rgba(128,128,128,0.18)';
        b.style.color = '#888';
      }
    }
    function armBg() {
      bgOn = true;
      bgVideoId = videoIdFromHref(location.href);
      syncBgButton();
      try {
        if (window.JetBrowserDl && window.JetBrowserDl.bgArm) window.JetBrowserDl.bgArm(location.href, watchPageTitle());
      } catch (e) {}
      toastMsg('Background play on');
    }
    function disarmBg(notifyNative) {
      bgOn = false;
      syncBgButton();
      if (notifyNative === false) return;
      try {
        if (window.JetBrowserDl && window.JetBrowserDl.bgDisarm) window.JetBrowserDl.bgDisarm();
      } catch (e) {}
      toastMsg('Background play off');
    }
    // Native ends the session from outside the page (notification
    // Stop): reset the button without calling back into native.
    window.__jetBgSync = function (on) {
      if (!on) { bgOn = false; bgVideoId = null; syncBgButton(); }
    };
    function bgFollowVideo() {
      // SPA navigation to a different video while armed: the
      // session follows the new video (native re-arms its URL /
      // title; any background stream for the old video stops).
      if (!bgOn) return;
      var vid = videoIdFromHref(location.href);
      if (vid && bgVideoId && vid !== bgVideoId) {
        bgVideoId = vid;
        try {
          if (window.JetBrowserDl && window.JetBrowserDl.bgRearm) window.JetBrowserDl.bgRearm(location.href, watchPageTitle());
        } catch (e) {}
      }
      syncBgButton();
    }
    function wireListenClick(el) {
      el.addEventListener('click', function (ev) {
        stopEvent(ev);
        try {
          if (!window.JetBrowserDl) return;
          if (window.JetBrowserDl.bgArm) {
            if (bgOn) disarmBg(true); else armBg();
            return;
          }
          // Older native without the toggle bridge: previous
          // listen behaviour (pause the page video, hand the URL
          // to the music service / audio sheet).
          var v = document.querySelector('#movie_player video, video');
          if (v) { try { v.pause(); } catch (e) {} }
          if (window.JetBrowserDl.listen) window.JetBrowserDl.listen(location.href, watchPageTitle());
          else if (window.JetBrowserDl.downloadAudio) window.JetBrowserDl.downloadAudio(location.href);
          else window.JetBrowserDl.download(location.href);
        } catch (e) {}
      }, true);
      el.addEventListener('pointerdown', function (ev) { try { ev.stopPropagation(); } catch (e) {} }, true);
    }
    function toastMsg(text) {
      try {
        var old = document.getElementById('jet-watch-toast');
        if (old && old.parentNode) old.parentNode.removeChild(old);
        var t = document.createElement('div');
        t.id = 'jet-watch-toast';
        t.textContent = text;
        t.style.cssText = 'position:fixed;left:50%;bottom:96px;transform:translateX(-50%);z-index:2147483647;background:rgba(20,20,20,0.92);color:#fff;font-size:14px;padding:10px 18px;border-radius:999px;pointer-events:none;';
        document.body.appendChild(t);
        setTimeout(function () { if (t.parentNode) t.parentNode.removeChild(t); }, 1600);
      } catch (e) {}
    }
    function copyWatchLink() {
      var url = location.href;
      function done(ok) { toastMsg(ok ? 'Link copied' : 'Copy failed'); }
      function fallback() {
        try {
          var ta = document.createElement('textarea');
          ta.value = url;
          ta.setAttribute('readonly', '');
          ta.style.cssText = 'position:fixed;left:-9999px;top:0;opacity:0;';
          document.body.appendChild(ta);
          ta.select();
          var ok = false;
          try { ok = document.execCommand('copy'); } catch (e) {}
          if (ta.parentNode) ta.parentNode.removeChild(ta);
          done(!!ok);
        } catch (e) { done(false); }
      }
      try {
        if (navigator.clipboard && navigator.clipboard.writeText) {
          navigator.clipboard.writeText(url).then(function () { done(true); }, function () { fallback(); });
        } else fallback();
      } catch (e) { fallback(); }
    }
    var openWatchMenuEl = null;
    function closeWatchMenu() {
      if (openWatchMenuEl) {
        try { openWatchMenuEl.style.display = 'none'; } catch (e) {}
        openWatchMenuEl = null;
      }
    }
"""

private const val INJECT_DOWNLOAD_BUTTONS_JS_PART2 = """    function buildWatchMenu(row) {
      // Small popup under the row (DOM APIs only — Trusted Types).
      // Fixed light card with dark text so it reads on both the
      // light and dark page themes.
      var menu = document.createElement('div');
      menu.id = 'jet-watch-menu';
      menu.style.cssText = 'position:absolute;top:56px;right:0;z-index:1000;min-width:196px;background:#fff;color:#111;border-radius:12px;box-shadow:0 10px 30px rgba(0,0,0,0.35);padding:6px;display:none;box-sizing:border-box;';
      function item(label, action) {
        var b = document.createElement('button');
        b.type = 'button';
        b.textContent = label;
        b.style.cssText = 'display:block;width:100%;text-align:left;background:transparent;border:none;color:inherit;font-size:15px;padding:12px 14px;cursor:pointer;border-radius:8px;';
        b.addEventListener('click', function (ev) {
          stopEvent(ev);
          closeWatchMenu();
          try { action(); } catch (e) {}
        }, true);
        b.addEventListener('pointerdown', function (ev) { try { ev.stopPropagation(); } catch (e) {} }, true);
        return b;
      }
      menu.appendChild(item('Download video', function () {
        if (window.JetBrowserDl) window.JetBrowserDl.download(location.href);
      }));
      menu.appendChild(item('Download MP3', function () {
        if (!window.JetBrowserDl) return;
        if (window.JetBrowserDl.downloadAudio) window.JetBrowserDl.downloadAudio(location.href);
        else window.JetBrowserDl.download(location.href);
      }));
      menu.appendChild(item('Copy link', function () { copyWatchLink(); }));
      row.appendChild(menu);
      return menu;
    }
    function wireMoreClick(el, row) {
      el.addEventListener('click', function (ev) {
        stopEvent(ev);
        try {
          var menu = document.getElementById('jet-watch-menu');
          if (!menu || menu.parentNode !== row) menu = buildWatchMenu(row);
          if (openWatchMenuEl === menu && menu.style.display !== 'none') { closeWatchMenu(); return; }
          closeWatchMenu();
          menu.style.display = 'block';
          openWatchMenuEl = menu;
        } catch (e) {}
      }, true);
      el.addEventListener('pointerdown', function (ev) { try { ev.stopPropagation(); } catch (e) {} }, true);
    }
    function makeWatchRow() {
      // SnapTube-style row: a flexible Download pill, then
      // circular headphone (listen to the audio) and more-options
      // buttons. The row anchors the more-menu popup.
      var row = document.createElement('div');
      row.id = 'jet-watch-row';
      row.style.cssText = 'position:relative;display:flex;align-items:center;gap:10px;margin:12px;box-sizing:border-box;';
      var btn = document.createElement('button');
      btn.type = 'button';
      btn.id = 'jet-watch-dl';
      btn.textContent = 'Download';
      btn.setAttribute('aria-label', 'Download this video with JET');
      // Item 2 (v0.9.78): the SnapTube yellow (#FFD60A) hurt the
      // user's eyes; the pill now wears the same orange as his
      // per-item download icon (#FF7A1A, the DL_ICON artwork).
      btn.style.cssText = 'flex:1 1 auto;min-width:0;height:48px;border-radius:999px;border:none;background:#FF7A1A;color:#000;font-weight:700;font-size:16px;text-align:center;cursor:pointer;padding:0;';
      wireWatchClick(btn, false);
      row.appendChild(btn);
      var audio = document.createElement('button');
      audio.type = 'button';
      audio.id = 'jet-watch-audio';
      audio.setAttribute('aria-label', 'Listen to this video as audio with JET');
      audio.style.cssText = ICON_BTN_CSS;
      audio.appendChild(makeSvgIcon('audio'));
      wireListenClick(audio);
      row.appendChild(audio);
      var more = document.createElement('button');
      more.type = 'button';
      more.id = 'jet-watch-more';
      more.setAttribute('aria-label', 'More options');
      more.style.cssText = ICON_BTN_CSS;
      more.appendChild(makeSvgIcon('more'));
      wireMoreClick(more, row);
      row.appendChild(more);
      return row;
    }
    function isDescendantOf(el, ancestor) {
      var n = el;
      while (n) { if (n === ancestor) return true; n = n.parentNode; }
      return false;
    }
    function subtreeHasOutside(root, exclude, selector) {
      // True when root holds a match for selector that lives outside
      // the exclude subtree — i.e. root is a shared page container,
      // not part of the comments block itself.
      try {
        var nodes = root.querySelectorAll(selector);
        for (var i = 0; i < nodes.length; i++) {
          if (nodes[i] !== exclude && !isDescendantOf(nodes[i], exclude)) return true;
        }
      } catch (e) {}
      return false;
    }
    function commentsSectionOf(el) {
      // The comments teaser/entry elements live INSIDE the comments
      // card; the download row must sit above the whole card, so
      // climb from the entry element to the section-level ancestor
      // that wraps the entire comments block (an item-section
      // renderer, or the comments container itself). Climbing stops
      // at any container that also holds the player or the metadata
      // block — that container is page flow, not comments.
      var node = el;
      var depth = 0;
      while (node && node.parentNode && depth < 8) {
        if (node.tagName === 'YTM-ITEM-SECTION-RENDERER' || node.tagName === 'YTM-COMMENTS' || node.id === 'comments') break;
        var p = node.parentNode;
        if (p === document.body || p === document.documentElement) break;
        if (subtreeHasOutside(p, node, WATCH_PLAYER_SELECTOR)) break;
        if (subtreeHasOutside(p, node, WATCH_META_SELECTORS.join(','))) break;
        node = p;
        depth++;
      }
      return node;
    }
    function followsPlayer(el) {
      // Document order is scroll-invariant: a genuine below-player
      // block always FOLLOWS the player element in the document,
      // while stray same-named elements above the video precede it.
      var p = document.querySelector(WATCH_PLAYER_SELECTOR);
      if (!p || !el || p === el) return true;
      try {
        if (typeof el.compareDocumentPosition === 'function' && typeof p.compareDocumentPosition === 'function') {
          return (p.compareDocumentPosition(el) & 4) !== 0;
        }
      } catch (e) {}
      return true;
    }
    function firstBelowPlayer(selectors, pb, checksOn) {
      // Scan every match of each selector in document order: an
      // element above the player (e.g. a stray metadata renderer)
      // must not shadow the real block below the video.
      for (var i = 0; i < selectors.length; i++) {
        var nodes = document.querySelectorAll(selectors[i]);
        for (var j = 0; j < nodes.length; j++) {
          if (nodes[j] && nodes[j].parentNode && followsPlayer(nodes[j]) && startsBelowPlayer(nodes[j], pb, checksOn)) return nodes[j];
        }
      }
      return null;
    }
    function commentsSectionBelowPlayer(pb, checksOn) {
      var candidate = firstBelowPlayer(WATCH_COMMENTS_SELECTORS, pb, checksOn);
      if (!candidate) return null;
      var section = commentsSectionOf(candidate);
      if (section && section.parentNode && followsPlayer(section) && startsBelowPlayer(section, pb, checksOn)) return section;
      return null;
    }
    function findMetaBoundary(pb, checksOn) {
      // The SnapTube spot: inside the slim metadata section, the
      // boundary between the title/info block and the channel/
      // actions block. Returns the section plus the direct child
      // that holds the actions block (the row goes before it), or
      // null when this page's metadata has no such split.
      for (var i = 0; i < WATCH_META_SELECTORS.length; i++) {
        var sections = document.querySelectorAll(WATCH_META_SELECTORS[i]);
        for (var j = 0; j < sections.length; j++) {
          var section = sections[j];
          if (!section.parentNode || !followsPlayer(section)) continue;
          var block = null;
          for (var k = 0; k < WATCH_ACTION_SELECTORS.length && !block; k++) {
            block = section.querySelector(WATCH_ACTION_SELECTORS[k]);
          }
          if (!block) continue;
          var child = block;
          while (child.parentNode && child.parentNode !== section) child = child.parentNode;
          if (child.parentNode !== section) continue;
          if (!startsBelowPlayer(block, pb, checksOn)) continue;
          return { section: section, child: child };
        }
      }
      return null;
    }
    function placeWatchRow(row, pb, checksOn) {
      // Primary (SnapTube order): INSIDE the metadata section,
      // between the title block and the channel/actions block —
      // player, title, Download row, channel/Subscribe/actions,
      // then Comments, then related videos.
      var boundary = findMetaBoundary(pb, checksOn);
      if (boundary) {
        boundary.section.insertBefore(row, boundary.child);
        var cs = commentsSectionBelowPlayer(pb, checksOn);
        if (placedBelowPlayer(row, pb, checksOn) && !(cs && isDescendantOf(row, cs))) return true;
        if (row.parentNode) row.parentNode.removeChild(row);
      }
      // Reserved-space step (Item 1, v0.9.79): the metadata
      // section is already in the DOM but its channel/actions
      // block has not rendered yet, so the primary spot cannot
      // be computed. Park the row as the section's last child:
      // its exact in-flow space then exists from the moment the
      // title block lands, instead of the row popping in late
      // and shoving the page down. decorateWatch's self-heal
      // relocates it to the boundary as soon as the actions
      // block appears.
      var metaSection = firstBelowPlayer(WATCH_META_SELECTORS, pb, checksOn);
      if (metaSection) {
        metaSection.appendChild(row);
        var csx = commentsSectionBelowPlayer(pb, checksOn);
        if (placedBelowPlayer(row, pb, checksOn) && !(csx && isDescendantOf(row, csx))) return true;
        if (row.parentNode) row.parentNode.removeChild(row);
      }
      // Fallback: directly above the whole Comments block (never
      // inside its card) — player, title/channel/actions, the
      // Download row, then Comments, then related videos.
      var section = commentsSectionBelowPlayer(pb, checksOn);
      if (section) {
        section.parentNode.insertBefore(row, section);
        if (placedBelowPlayer(row, pb, checksOn) && !isDescendantOf(row, section)) return true;
        if (row.parentNode) row.parentNode.removeChild(row);
      }
      // Fallback: directly under the title/channel metadata block,
      // but only when that block genuinely sits below the player.
      var anchor = firstBelowPlayer(WATCH_META_SELECTORS, pb, checksOn);
      if (anchor) {
        anchor.parentNode.insertBefore(row, anchor.nextSibling);
        if (placedBelowPlayer(row, pb, checksOn)) return true;
        if (row.parentNode) row.parentNode.removeChild(row);
      }
      // Last resort: right after the player element itself (the
      // outermost match is the player container), i.e. at the very
      // top of the below-player content — never above the video.
      // Guard: on m.youtube the player container is hoisted to body
      // level as a sticky element; inserting after it there strands
      // the row at the very top of the page, so a body-level
      // player is not a usable anchor — wait for a real one instead.
      var player = document.querySelector(WATCH_PLAYER_SELECTOR);
      if (player && player.parentNode && player.parentNode !== document.body && player.parentNode !== document.documentElement) {
        player.parentNode.insertBefore(row, player.nextSibling);
        if (placedBelowPlayer(row, pb, checksOn)) return true;
        if (row.parentNode) row.parentNode.removeChild(row);
      }
      return false;
    }
    function decorateWatch() {
      try {
        var legacy = document.querySelector('.jet-dl-watch');
        if (legacy && legacy.parentNode) legacy.parentNode.removeChild(legacy);
        var existing = document.getElementById('jet-watch-row');
        // A lone pill from an older build (not wrapped in the row)
        // is residue: drop it, the row replaces it.
        var lone = document.getElementById('jet-watch-dl');
        if (lone && (!existing || lone.parentNode !== existing) && lone.parentNode) lone.parentNode.removeChild(lone);
        if (location.pathname.indexOf('/watch') !== 0) {
          if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
          return;
        }
        var pb = playerBottomEdge();
        var checksOn = rectChecksActive(pb);
        if (!existing) {
          // Fresh row on this document: if native still holds an
          // armed background-play session for this video (page was
          // reloaded mid-session), light the headphone back up.
          try {
            if (window.JetBrowserDl && window.JetBrowserDl.bgIsArmed && window.JetBrowserDl.bgIsArmed(location.href)) {
              bgOn = true;
              bgVideoId = videoIdFromHref(location.href);
            }
          } catch (e) {}
        }
        if (existing) {
          // Self-heal: a YouTube re-render (or an older build) can
          // leave the row stranded above the player or inside the
          // comments card; relocate it instead of leaving it there.
          // The rect check runs only while rect checks are active —
          // a correctly placed row that has merely scrolled under
          // the sticky player is fine.
          var bad = false;
          if (pb !== null && checksOn) {
            try { bad = existing.getBoundingClientRect().top < pb - 4; } catch (e) {}
          }
          if (!bad) {
            var section = commentsSectionBelowPlayer(pb, checksOn);
            if (section && isDescendantOf(existing, section)) bad = true;
          }
          if (!bad) {
            // Wrong spot when the metadata boundary is available:
            // the row must sit directly before the actions block
            // inside the metadata section (older builds left it
            // down by the Comments card instead).
            var boundary = findMetaBoundary(pb, checksOn);
            if (boundary && !(existing.parentNode === boundary.section && existing.nextElementSibling === boundary.child)) bad = true;
          }
          if (!bad) { bgFollowVideo(); return; }
          if (existing.parentNode) existing.parentNode.removeChild(existing);
        }
        // SnapTube-style: an in-flow row between the title block
        // and the channel/actions block, scrolling with the page.
        // If no safe anchor exists yet, the next pass retries.
        if (!placeWatchRow(makeWatchRow(), pb, checksOn)) return;
        bgFollowVideo();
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
    // Hiding the in-flow 48px topbar collapses the watch flow up by
    // 48px, but the player is position:fixed with top:48px (set by
    // YouTube's stylesheet, expecting the topbar above it) and does
    // not move — it then covers the first 48px of content below it,
    // which is exactly the video title block. Pinning the player to
    // top:0 restores the alignment: player bottom == metadata top.
    var WATCH_HEADER_CSS = 'ytm-header,header,#header-bar,ytmusic-header-renderer,ytmusic-nav-bar,ytm-app-banner,[data-app-banner],.app-banner{display:none !important;visibility:hidden !important;height:0 !important;min-height:0 !important;max-height:0 !important;margin:0 !important;padding:0 !important;overflow:hidden !important} ytm-app,ytmusic-app,#page-manager,ytm-watch{padding-top:0 !important;margin-top:0 !important} #player-container-id{top:0 !important;z-index:999999 !important}';
    function syncWatchHeader() {
      try {
        var onWatch = location.pathname.indexOf('/watch') === 0;
        var existing = document.getElementById('jet-watch-header-style');
        if (onWatch) {
          // Re-assert on every pass: YouTube SPA re-renders can drop
          // the style element (or swap in a fresh head), and a stale
          // copy with older rules must be replaced, not kept.
          if (existing && existing.textContent === WATCH_HEADER_CSS) return;
          if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
          var st = document.createElement('style');
          st.id = 'jet-watch-header-style';
          st.textContent = WATCH_HEADER_CSS;
          (document.head || document.documentElement).appendChild(st);
        } else if (existing && existing.parentNode) {
          existing.parentNode.removeChild(existing);
        }
      } catch (e) {}
    }
    // YouTube home feed: hide the topic filter chip bar (All /
    // News / Music / ...). Measured on the real page: the bar is
    // ytm-feed-filter-chip-bar-renderer, position:fixed under the
    // 48px topbar, 48px tall — and the feed reserves exactly 50px
    // of in-flow space for it (the first item sits at 98 = 48
    // topbar + 50 reserved). Hiding the bar alone leaves that as a
    // blank gap, so the page container is pulled up by the same
    // 50px; the first item then lands flush under the topbar.
    // Scoped to browse pages ('/' and /feed/...): watch pages run
    // their own header rules and search results carry no chip bar
    // in the current build (verified on the real /results page).
    var FEED_CHIPS_CSS = 'ytm-feed-filter-chip-bar-renderer{display:none !important} .page-container{margin-top:-50px !important}';
    var FEED_CHIPS_CSS_NO_BAR = 'ytm-feed-filter-chip-bar-renderer{display:none !important}';
    function syncFeedChips() {
      try {
        if (isMusic()) { removeStyle('jet-feed-chips-style'); return; }
        var onBrowse = location.pathname === '/' || location.pathname.indexOf('/feed/') === 0;
        if (!onBrowse) { removeStyle('jet-feed-chips-style'); return; }
        // The -50px compensation is only correct while the chip
        // bar (and its in-flow reservation) is actually in the
        // DOM; on layouts without the bar it would tuck the first
        // item under the topbar. Passes re-run as the SPA renders,
        // so the full rule lands as soon as the bar appears.
        var hasBar = !!document.querySelector('ytm-feed-filter-chip-bar-renderer');
        assertStyle('jet-feed-chips-style', hasBar ? FEED_CHIPS_CSS : FEED_CHIPS_CSS_NO_BAR);
      } catch (e) {}
    }
    // YT Music: hide the site's own top bar (menu / Music logo /
    // search / Sign in / more) on EVERY page so content starts at
    // the very top. The bar is position:fixed, 64px, and the app
    // shell reserves its height through the --ytmusic-nav-bar-
    // height custom property — zeroing it alongside the hide is
    // what removes the leftover gap (measured on the real page:
    // first shelf top 160 -> 96, flush at the top).
    var MUSIC_NAV_CSS = 'ytmusic-nav-bar{display:none !important} ytmusic-app{--ytmusic-nav-bar-height:0px !important}';
    function syncMusicNav() {
      try {
        if (isMusic()) assertStyle('jet-music-nav-style', MUSIC_NAV_CSS);
        else removeStyle('jet-music-nav-style');
      } catch (e) {}
    }
    // Item 3 (v0.9.78): YouTube's "Open App" banner is never
    // wanted inside JET, on any page — keep it hidden permanently
    // instead of only while WATCH_HEADER_CSS happens to be up on
    // watch pages, so it cannot show in the first painted frames
    // of a navigation either.
    var BANNER_CSS = 'ytm-app-banner,[data-app-banner],.app-banner{display:none !important}';
    function syncAppBanner() { assertStyle('jet-banner-style', BANNER_CSS); }
    function assertStyle(id, css) {
      var existing = document.getElementById(id);
      if (existing && existing.textContent === css) return;
      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
      var st = document.createElement('style');
      st.id = id;
      st.textContent = css;
      (document.head || document.documentElement).appendChild(st);
    }
    function removeStyle(id) {
      var existing = document.getElementById(id);
      if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
    }
    // ---- Watch transition cover + fast row passes (Item 1, v0.9.79) ----
    // His frame sequence of a video-to-video tap: (1) the whole
    // page flashes BLACK, (2) the player sits on the raw default
    // play glyph (the bare video element's paused overlay) with
    // black below it, (3) the title lands but the Download row is
    // not there yet, (4) the row pops in, (5) playback starts.
    // Two countermeasures:
    //  - the cover: the incoming video's own thumbnail, parked
    //    over the player rect from the moment of navigation until
    //    playback actually starts, so stages (1)-(2) read as a
    //    normal app loading the next video instead of a broken
    //    black player. It is pointer-events:none (taps reach the
    //    player through it), tracks the player rect every frame,
    //    fades out on the first playing frame, and removes itself
    //    after 6s no matter what. While it waits, a paused video
    //    that already has data gets a play() nudge (muted
    //    autoplay is what the page itself intends; a rejection
    //    just leaves the cover up).
    //  - fast row passes: the regular decorate pass is debounced
    //    400ms, which is exactly why the row popped in after the
    //    title. After a watch navigation, a short burst of extra
    //    decorateWatch attempts places the row (or, via the
    //    reserved-space step in placeWatchRow, its exact space)
    //    within ~100ms of the metadata section appearing.
    var JET_COVER_CSS = '#jet-player-cover{position:fixed;z-index:1000001;background:#0b0b0b;pointer-events:none;opacity:1;transition:opacity 160ms ease;}#jet-player-cover img{width:100%;height:100%;object-fit:cover;display:block;border:none;}#jet-player-cover .jet-cover-spin{position:absolute;left:50%;top:50%;width:44px;height:44px;margin:-22px 0 0 -22px;border-radius:50%;border:3px solid rgba(255,255,255,0.25);border-top-color:rgba(255,255,255,0.9);animation:jetCoverSpin 0.9s linear infinite;}@keyframes jetCoverSpin{to{transform:rotate(360deg)}}';
    var jetCoverEl = null;
    var jetCoverShownAt = 0;
    var jetCoverDeadline = 0;
    var jetCoverVideoEl = null;
    function jetCoverRect() {
      var el = document.querySelector('#player-container-id');
      if (el) {
        try {
          var r = el.getBoundingClientRect();
          if (r && r.width > 40 && r.height > 40) return r;
        } catch (e) {}
      }
      var w = window.innerWidth || 360;
      var h = Math.round(w * 9 / 16);
      return { top: 0, left: 0, width: w, height: h, bottom: h, right: w };
    }
    function jetRemoveCover(fade) {
      var el = jetCoverEl;
      jetCoverEl = null;
      jetCoverVideoEl = null;
      if (!el) return;
      if (fade) {
        try { el.style.opacity = '0'; } catch (e) {}
        setTimeout(function () { if (el.parentNode) el.parentNode.removeChild(el); }, 220);
      } else if (el.parentNode) {
        el.parentNode.removeChild(el);
      }
    }
    function jetCoverTick() {
      if (!jetCoverEl) return;
      if (!jetIsWatch() || isMusic() || Date.now() > jetCoverDeadline) { jetRemoveCover(false); return; }
      var r = jetCoverRect();
      jetCoverEl.style.left = r.left + 'px';
      jetCoverEl.style.top = r.top + 'px';
      jetCoverEl.style.width = r.width + 'px';
      jetCoverEl.style.height = r.height + 'px';
      var v = document.querySelector('#movie_player video, video');
      if (v) {
        if (v !== jetCoverVideoEl) { jetCoverVideoEl = v; jetCoverEl.__jetNudged = false; }
        // The first ~400ms the OLD video element can still be
        // mid-teardown and report itself playing; only accept
        // playback as the handoff after that grace window.
        if (Date.now() - jetCoverShownAt > 400 && !v.paused && v.readyState >= 2) {
          jetRemoveCover(true);
          return;
        }
        if (v.paused && v.readyState >= 2 && !jetCoverEl.__jetNudged) {
          jetCoverEl.__jetNudged = true;
          try { var p = v.play(); if (p && p.catch) p.catch(function () {}); } catch (e) {}
        }
      }
      requestAnimationFrame(jetCoverTick);
    }
    function jetShowCover() {
      if (!jetIsWatch() || isMusic()) { jetRemoveCover(false); return; }
      var id = videoIdFromHref(location.href);
      if (!id) return;
      jetRemoveCover(false);
      try { assertStyle('jet-cover-style', JET_COVER_CSS); } catch (e) {}
      var cover = document.createElement('div');
      cover.id = 'jet-player-cover';
      var img = document.createElement('img');
      img.setAttribute('alt', '');
      img.setAttribute('src', 'https://i.ytimg.com/vi/' + id + '/hqdefault.jpg');
      img.addEventListener('error', function () { try { img.style.display = 'none'; } catch (e) {} });
      cover.appendChild(img);
      var spin = document.createElement('div');
      spin.className = 'jet-cover-spin';
      cover.appendChild(spin);
      var r = jetCoverRect();
      cover.style.left = r.left + 'px';
      cover.style.top = r.top + 'px';
      cover.style.width = r.width + 'px';
      cover.style.height = r.height + 'px';
      (document.body || document.documentElement).appendChild(cover);
      jetCoverEl = cover;
      jetCoverShownAt = Date.now();
      jetCoverDeadline = Date.now() + 6000;
      requestAnimationFrame(jetCoverTick);
    }
    function jetFastWatchPasses() {
      var delays = [60, 180, 380, 700, 1200, 2000];
      for (var i = 0; i < delays.length; i++) {
        setTimeout(function () { try { decorateWatch(); } catch (e) {} }, delays[i]);
      }
    }
    // ---- SPA navigation tracking (v0.9.74) ----
    // On the real m.youtube app, yt-navigate-start / yt-navigate-
    // finish do NOT reach window listeners (verified against the
    // live page), so JET tracks navigations itself: wrapped
    // history calls, popstate and a slow URL poller as backstop.
    // This drives two features:
    //  - item 5: the watch-depth count behind __jetHandleBack;
    //  - item 6: per-video playback defaults.
    // (The v0.9.74 per-pane loading overlay also consumed these
    // signals via the navStarted / pageReady bridge calls; the
    // overlay was removed in v0.9.75 on the user's order and the
    // bridge calls went with it.)
    var jetLastUrl = location.href;
    var jetLastWasWatch = location.pathname.indexOf('/watch') === 0;
    var jetWatchDepth = jetLastWasWatch ? 1 : 0;
    var jetSawNonWatch = !jetLastWasWatch;
    var jetLastBackGoAt = 0;
    var jetLastBackGoUrl = '';
    var jetLastUserTapAt = 0;
    function jetIsWatch() { return location.pathname.indexOf('/watch') === 0; }
    function jetOnUrlChanged(viaPopstate) {
      var isWatch = jetIsWatch();
      if (isWatch) {
        if (viaPopstate) jetWatchDepth = Math.max(1, jetWatchDepth - 1);
        else jetWatchDepth = jetLastWasWatch ? jetWatchDepth + 1 : 1;
      } else {
        jetWatchDepth = 0;
        jetSawNonWatch = true;
      }
      jetLastWasWatch = isWatch;
      jetDefaultsVideoKey = null;
      // Item 3 (v0.9.78): the watch-header CSS used to wait for
      // the debounced decorate pass (400ms) — long enough for a
      // freshly navigated watch page to paint its raw header and
      // "Open App" banner over a black player for a beat. (The
      // YT Music load flash was fixed in v0.9.77; this YouTube SPA
      // flash was not, because no skeleton covers SPA navigations.)
      // This funnel runs synchronously inside the wrapped
      // pushState / replaceState call — after the URL changes but
      // before the router renders the new page — so apply (or
      // remove) the header CSS right here: the style element is
      // then already in the head for every element the page is
      // about to paint. The debounced pass still re-asserts it.
      try { syncWatchHeader(); } catch (e) {}
      // Item 1 (v0.9.79): cover the player handoff and place the
      // Download row fast on watch navigations; drop the cover
      // when the navigation leaves the watch page.
      try {
        if (isWatch) { jetShowCover(); jetFastWatchPasses(); }
        else jetRemoveCover(false);
      } catch (e) {}
      schedule();
    }
    function jetCheckUrl() {
      if (location.href !== jetLastUrl) {
        var viaPop = jetPendingPopstate;
        jetPendingPopstate = false;
        jetLastUrl = location.href;
        try { jetOnUrlChanged(viaPop); } catch (e) {}
      }
    }
    var jetPendingPopstate = false;
    try {
      var jetOrigPushState = history.pushState;
      var jetOrigReplaceState = history.replaceState;
      history.pushState = function () { var r = jetOrigPushState.apply(this, arguments); jetCheckUrl(); return r; };
      history.replaceState = function () { var r = jetOrigReplaceState.apply(this, arguments); jetCheckUrl(); return r; };
    } catch (e) {}
    window.addEventListener('popstate', function () { jetPendingPopstate = true; jetCheckUrl(); });
    setInterval(jetCheckUrl, 400);
    document.addEventListener('pointerdown', function (ev) {
      jetLastUserTapAt = Date.now();
    }, true);
    // Item 5 (v0.9.74): Back on ANY YouTube watch page returns
    // straight to the last non-watch page, skipping intermediate
    // watch pages. Native asks this function first when Back is
    // pressed in the YouTube pane; true = handled here. While a
    // background-play session is armed, native keeps its existing
    // behaviour (the session owns the page's playback).
    window.__jetHandleBack = function () {
      try {
        if (isMusic()) return false;
        if (bgOn) return false;
        if (!jetIsWatch()) return false;
        // Failsafe: if a previous history.go did not actually
        // navigate (no in-range entry), let native take over
        // instead of swallowing Back forever.
        if (jetLastBackGoUrl === location.href && Date.now() - jetLastBackGoAt < 3000) return false;
        if (!jetSawNonWatch && history.length <= 1) return false;
        var depth = jetWatchDepth >= 1 ? jetWatchDepth : 1;
        jetLastBackGoAt = Date.now();
        jetLastBackGoUrl = location.href;
        history.go(-depth);
        return true;
      } catch (e) { return false; }
    };
    // ---- Item 6 (v0.9.74): playback defaults on YouTube ----
    // Every video starts muted with captions off — until the user
    // changes either himself; from then on his choice is kept
    // (persisted in this origin's localStorage) and JET never
    // forces it back. The CC button itself stays untouched.
    var jetApplyingDefaults = false;
    var jetDefaultsVideoKey = null;
    var jetDefaultsAppliedAt = 0;
    function jetPrefGet(k) { try { return localStorage.getItem(k) === '1'; } catch (e) { return false; } }
    function jetPrefSet(k) { try { localStorage.setItem(k, '1'); } catch (e) {} }
    function jetCaptionsOn(p) {
      try {
        var t = p.getOption('captions', 'track');
        return !!(t && t.languageCode);
      } catch (e) { return false; }
    }
    function jetApplyPlaybackDefaults() {
      if (isMusic() || !jetIsWatch()) return;
      var key = videoIdFromHref(location.href) || location.href;
      if (jetDefaultsVideoKey === key) {
        // Defaults already applied for this video: watch for the
        // user turning captions on himself (a player tap shortly
        // before captions appear) and adopt his choice.
        if (!jetPrefGet('jetPrefCcUser') && jetDefaultsAppliedAt > 0 &&
            Date.now() - jetDefaultsAppliedAt > 1500 && Date.now() - jetLastUserTapAt < 2500) {
          var p0 = document.querySelector('#movie_player');
          if (p0 && jetCaptionsOn(p0)) jetPrefSet('jetPrefCcUser');
        }
        return;
      }
      var p = document.querySelector('#movie_player');
      var v = document.querySelector('#movie_player video, video');
      if (!p || !v || typeof p.mute !== 'function' || typeof p.setOption !== 'function') return;
      jetDefaultsVideoKey = key;
      jetDefaultsAppliedAt = Date.now();
      jetApplyingDefaults = true;
      try {
        if (!jetPrefGet('jetPrefVolUser')) {
          try { p.mute(); } catch (e) {}
          try { v.muted = true; } catch (e) {}
        }
        if (!jetPrefGet('jetPrefCcUser')) {
          try { p.setOption('captions', 'track', {}); } catch (e) {}
        }
      } catch (e) {}
      setTimeout(function () { jetApplyingDefaults = false; }, 600);
    }
    document.addEventListener('volumechange', function (ev) {
      // A volume/mute change counts as the user's own choice when
      // it follows a tap on the player (his unmute) — YouTube's
      // automatic start-of-video changes land within ~0.5s of our
      // enforcement and are not preceded by a fresh tap, so the
      // default itself is never mistaken for a choice.
      if (jetApplyingDefaults) return;
      if (!ev.target || ev.target.tagName !== 'VIDEO') return;
      if (Date.now() - jetLastUserTapAt > 2500) return;
      if (jetDefaultsAppliedAt > 0 && Date.now() - jetDefaultsAppliedAt < 500) return;
      jetPrefSet('jetPrefVolUser');
    }, true);
    // The player API can lag the DOM; retry defaults briefly for
    // each new video (jetDefaultsVideoKey gates the work).
    setInterval(function () { try { jetApplyPlaybackDefaults(); } catch (e) {} }, 800);
    function decoratePlaylistPage() {
      // Item 7 (v0.9.74): a Download pill on the YT Music playlist
      // page itself, under the playlist header. Hands the playlist
      // URL to the standard download flow.
      try {
        var pill = document.getElementById('jet-playlist-dl');
        if (!isMusic() || location.pathname !== '/playlist') {
          if (pill && pill.parentNode) pill.parentNode.removeChild(pill);
          return;
        }
        if (pill) return;
        // Anchor under the playlist header (the mobile page uses
        // ytmusic-responsive-header-renderer; desktop uses the
        // detail/immersive headers). The track shelf itself is NOT
        // an anchor — an early version used it and the pill landed
        // below the whole track list.
        var header = document.querySelector('ytmusic-responsive-header-renderer, ytmusic-detail-header-renderer, ytmusic-immersive-header-renderer, ytmusic-header-renderer, ytmusic-description-shelf-renderer');
        if (!header || !header.parentNode) return;
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.id = 'jet-playlist-dl';
        btn.textContent = 'Download playlist';
        btn.setAttribute('aria-label', 'Download this playlist with JET');
        btn.style.cssText = 'display:block;width:calc(100% - 24px);margin:12px;height:44px;border-radius:999px;border:none;background:#FFD60A;color:#000;font-weight:700;font-size:15px;text-align:center;cursor:pointer;padding:0;box-sizing:border-box;';
        wireDownload(btn, location.href);
        header.parentNode.insertBefore(btn, header.nextSibling);
      } catch (e) {}
    }
    function decorate() { ensureObserver(); hidePivotBar(); syncAppBanner(); syncWatchHeader(); syncFeedChips(); syncMusicNav(); decorateItems(); decorateWatch(); decoratePlaylistPage(); syncItemButtonVisibility(); jetApplyPlaybackDefaults(); }
    var pending = false;
    function schedule() {
      if (pending) return;
      pending = true;
      setTimeout(function () { pending = false; try { decorate(); } catch (e) {} }, 400);
    }
    var observer = new MutationObserver(schedule);
    var observedBody = null;
    function ensureObserver() {
      // YouTube SPA re-renders can replace document.body wholesale;
      // an observer left watching the detached old body never fires
      // again, so re-attach whenever the live body differs.
      try {
        if (document.body && document.body !== observedBody) {
          observer.disconnect();
          observer.observe(document.body, { childList: true, subtree: true });
          observedBody = document.body;
        }
      } catch (e) {}
    }
    // ---- Pane-ready signal (Item 2, v0.9.77) ----
    // The v0.9.76 skeleton hid at onPageFinished, but this script
    // is only injected AT onPageFinished and the page keeps
    // settling after it (the nav-bar CSS lands with the first
    // decorate pass, shelves/images paint later) — on YT Music a
    // pull-to-refresh flashed the raw page, Sign in bar and all,
    // for a beat. The skeleton now stays up until this signal:
    // fired ONCE per document, after the first decorate pass has
    // applied the hiding CSS and the page has produced actual
    // content (an item renderer, a shelf, or the player), with a
    // 1.5s cap so a sparse page can never hold the skeleton hostage.
    // The signal is strictly one-way — it can only HIDE the
    // skeleton; showing stays with the native onPageStarted, so
    // the v0.9.74 scroll-flash bug cannot return through it.
    var jetPaneReadySent = false;
    var jetReadyDeadline = 0;
    function jetSignalPaneReady() {
      if (jetPaneReadySent) return;
      jetPaneReadySent = true;
      try { if (window.JetBrowserDl && window.JetBrowserDl.paneReady) window.JetBrowserDl.paneReady(); } catch (e) {}
    }
    function jetMaybePaneReady() {
      if (jetPaneReadySent) return;
      var hasContent = false;
      try {
        hasContent = !!document.querySelector(ITEM_SELECTOR + ',ytmusic-shelf-renderer,ytmusic-section-list-renderer,ytm-section-list-renderer,#player-container-id,ytm-watch');
      } catch (e) {}
      if (hasContent || Date.now() >= jetReadyDeadline) { jetSignalPaneReady(); return; }
      setTimeout(jetMaybePaneReady, 150);
    }
    function start() {
      try { decorate(); } catch (e) {}
      ensureObserver();
      // Item 1 (v0.9.79): a document that loads straight onto a
      // watch page gets the same covered handoff + fast row
      // passes as an SPA navigation.
      try { if (jetIsWatch()) { jetShowCover(); jetFastWatchPasses(); } } catch (e) {}
      jetReadyDeadline = Date.now() + 1500;
      setTimeout(jetMaybePaneReady, 60);
    }
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
    else start();
    window.addEventListener('yt-navigate-finish', schedule);
    // Scrolling re-checks which item buttons slide under the
    // sticky player (and closes the watch menu); a tap anywhere
    // outside the watch row closes the menu.
    window.addEventListener('scroll', scheduleVisSync, true);
    document.addEventListener('pointerdown', function (ev) {
      if (!openWatchMenuEl) return;
      try {
        var row = document.getElementById('jet-watch-row');
        if (row && ev.target && isDescendantOf(ev.target, row)) return;
      } catch (e) {}
      closeWatchMenu();
    }, true);
    // ---- Pager lock for player seek drags (Item 3, v0.9.77) ----
    // A seek drag is a near-perfect horizontal drag — exactly the
    // gesture the native PanePagerView intercepts (|dx| > slop and
    // |dx| > 1.2|dy|). On the real YT Music page the pager's
    // interception starves the paper-slider after ~3% of travel
    // and cancels its stream, so the song never seeks (verified in
    // the harness: a clean drag seeks 5.6s -> 138s; the same drag
    // truncated by an early cancel stays at 2s). While a pointer
    // is down on a player control — the YT Music paper-sliders and
    // player bar, or the YouTube watch progress bar — the page
    // asks native to lock the pager; the lock releases on
    // pointerup / pointercancel / window blur. Taps are unaffected
    // (the pager only ever intercepts drags), and a swipe starting
    // anywhere else still switches panes.
    var jetPagerLockHeld = false;
    function jetSetPagerLock(on) {
      if (jetPagerLockHeld === on) return;
      jetPagerLockHeld = on;
      try { if (window.JetBrowserDl && window.JetBrowserDl.setPagerLock) window.JetBrowserDl.setPagerLock(on); } catch (e) {}
    }
    function jetIsPlayerControlTarget(t, ev) {
      try {
        if (t && t.closest && t.closest('tp-yt-paper-slider,ytmusic-player-bar,yt-progress-bar')) return true;
      } catch (e) {}
      try {
        // YouTube watch: a real touch on the progress bar lands on
        // the anonymous divs of #player-control-overlay, never
        // inside yt-progress-bar itself (verified on the real
        // page — elementFromPoint and the pointerdown target chain
        // both confirm it), so the element test above can never
        // fire there. Match the seek strip geometrically instead:
        // the point falls inside the progress bar's rect (a few px
        // of slack for the playhead's touch halo).
        if (ev && typeof ev.clientX === 'number') {
          var pb = document.querySelector('yt-progress-bar');
          if (pb) {
            var r = pb.getBoundingClientRect();
            if (r.width > 60 && ev.clientX >= r.left - 4 && ev.clientX <= r.right + 4 && ev.clientY >= r.top - 8 && ev.clientY <= r.bottom + 8) return true;
          }
        }
      } catch (e) {}
      return false;
    }
    document.addEventListener('pointerdown', function (ev) {
      if (jetIsPlayerControlTarget(ev.target, ev)) jetSetPagerLock(true);
    }, true);
    window.addEventListener('pointerup', function () { jetSetPagerLock(false); }, true);
    window.addEventListener('pointercancel', function () { jetSetPagerLock(false); }, true);
    window.addEventListener('blur', function () { jetSetPagerLock(false); });
  } catch (e) {}
})();
"""

// v0.9.77: the injected script outgrew the JVM's 65,535-byte
// per-constant UTF-8 limit (67,183 bytes as one string — the ASM
// writer threw "UTF8 string too large" and the release build
// failed), so it is stored in two halves. Their concatenation is
// Byte-identical to the single string it replaces; call sites keep
// using INJECT_DOWNLOAD_BUTTONS_JS. Deliberately a runtime val, NOT a
// const val: const folding would merge the parts back into one
// 67 KB constant and break the 65,535-byte UTF-8 limit again.
private val INJECT_DOWNLOAD_BUTTONS_JS =
    INJECT_DOWNLOAD_BUTTONS_JS_PART1 + INJECT_DOWNLOAD_BUTTONS_JS_PART2

private const val BROWSER_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

private const val BROWSER_YOUTUBE_URL = "https://www.youtube.com"
private const val BROWSER_YT_MUSIC_URL = "https://music.youtube.com"

private const val PAGER_TAB_SEARCH = 0
private const val PAGER_TAB_YOUTUBE = 1
private const val PAGER_TAB_YT_MUSIC = 2
private const val PAGER_TAB_MORE = 3
private const val CHROME_COLORS_PREFS = "jet_chrome_colors"

private data class RealDownloadSpec(
    val id: String, val url: String, val title: String, val isAudio: Boolean,
    val audioBitrate: String, val audioExt: String, val maxHeight: Int, val selectedItag: Int,
    val includeSubtitles: Boolean, val thumbnailUrl: String, val selectedResolution: String
)

private class RangeUnsupportedException(message: String) : IOException(message)

class MainActivity : AppCompatActivity() {

    private val okHttpClient: OkHttpClient by inject()
    private val newPipeDownloader: JetOkHttpDownloader by inject()
    private val newPipeInitLock = Any()
    private val downloadDao: DownloadDao by inject()
    private val preferencesManager: PreferencesManager by inject()
    private val diagnosticRecorder by lazy { DiagnosticRecorder(applicationContext, preferencesManager, okHttpClient) }
    private val json: Json by inject()
    private val realDownloadSpecs = ConcurrentHashMap<String, RealDownloadSpec>()
    @Volatile private var pendingVerifiedAppUpdateFile: File? = null
    @Volatile private var pendingVerifiedAppUpdateSha256: String? = null
    private data class PrefetchedStreamChunk(val bytes: ByteArray, val totalBytes: Long, val cachedAtMs: Long)
    private val prefetchedStreamChunks = object : LruCache<String, PrefetchedStreamChunk>(1024) {
        override fun sizeOf(key: String, value: PrefetchedStreamChunk): Int = ((value.bytes.size + 1023) / 1024).coerceAtLeast(1)
    }
    private val prefetchedStreamChunkTtlMs = 15L * 60L * 1000L
    private val firstStreamChunkBytes = 256 * 1024
    private val downloadRangeChunkBytes = 5L * 1024L * 1024L
    private val activeNewPipeProcesses = ConcurrentHashMap<String, Process>()
    @Volatile private var cachedLibraryItems: List<LibraryItemPayload>? = null
    private val libraryCacheFile by lazy { File(cacheDir, "jet-library-cache.json") }
    private val libraryThumbnailCacheDir by lazy { File(cacheDir, "jet-library-thumbnails").apply { mkdirs() } }
    private val libraryVideoThumbnailCacheDir by lazy { File(cacheDir, "library-thumbnails").apply { mkdirs() } }
    private val libraryThumbnailActiveCount = AtomicInteger(0)
    private val libraryThumbnailSemaphore = Semaphore(5)
    private val libraryThumbnailRequestLock = Any()
    private val libraryThumbnailInFlight = mutableMapOf<String, Job>()
    private val libraryThumbnailStarted = mutableSetOf<String>()
    private val libraryThumbnailWaiters = mutableMapOf<String, MutableSet<String>>()

    private fun libraryThumbnailIdentity(path: String, uriText: String): String {
        val file = path.takeIf { it.isNotBlank() }?.let(::File)
        return if (file != null && file.isFile) "${path}|${file.lastModified()}|${file.length()}" else uriText
    }

    private fun libraryThumbnailCacheFile(identity: String): File {
        val name = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) } + ".jpg.txt"
        return File(libraryVideoThumbnailCacheDir, name)
    }
    private val mediaRefreshHandler = Handler(Looper.getMainLooper())
    private var mediaStoreObserver: android.database.ContentObserver? = null
    private val mediaRefreshRunnable = Runnable {
        // Item 10 (v0.9.74): a delete/rename JET just performed also
        // trips this observer — skip the refresh then; the item was
        // already removed in place on the JS side.
        if (SystemClock.elapsedRealtime() - lastLibraryMutationAtMs < 3000L) return@Runnable
        if (hasVideoReadPermission() || hasAudioReadPermission()) pushScannedLibraryToWeb(force = true)
    }
    private data class PendingLibraryMutation(val action: String, val filePath: String, val newName: String? = null, val mediaUri: Uri? = null)
    @Volatile private var pendingLibraryMutation: PendingLibraryMutation? = null

    /**
     * Item 10 (v0.9.74): the All Files Access explanation dialog is
     * shown at most once per mutation session — after that, a
     * mutation attempted without access fails with a toast instead
     * of nagging again (and never via per-file system consent).
     */
    private var libraryAccessPromptShownThisSession: Boolean = false

    /**
     * Item 10 (v0.9.74): timestamp of the last successful library
     * delete/rename. The MediaStore observer skips its refresh for
     * a few seconds after one — the JS side has already removed the
     * item in place, so the observer's forced rescan would only
     * rebuild the whole grid for nothing.
     */
    @Volatile private var lastLibraryMutationAtMs: Long = 0L
    private val libraryMutationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val pending = pendingLibraryMutation ?: return@registerForActivityResult
        if (hasLibraryMutationReadPermission(pending.filePath)) continuePendingLibraryMutation()
        else { pendingLibraryMutation = null; Toast.makeText(this, "Media permission is required to modify this file.", Toast.LENGTH_LONG).show() }
    }
    private val libraryMutationConsentLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val pending = pendingLibraryMutation ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK) continuePendingLibraryMutation(skipConsentRequest = true)
        else { pendingLibraryMutation = null; Toast.makeText(this, "Permission was not granted. File unchanged.", Toast.LENGTH_SHORT).show() }
    }
    // Returning from the All Files Access settings screen: if the user
    // granted it, the stashed mutation resumes and runs with direct file
    // operations; if not, the file is left unchanged.
    private val libraryAllFilesAccessLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val pending = pendingLibraryMutation ?: return@registerForActivityResult
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
            continuePendingLibraryMutation()
        } else {
            pendingLibraryMutation = null
            Toast.makeText(this, "All Files Access is needed to delete or rename files outside the JET folder. File unchanged.", Toast.LENGTH_LONG).show()
        }
    }

    private val pauseRequestedDownloads = ConcurrentHashMap.newKeySet<String>()
    private val downloadAdmissionMutex = kotlinx.coroutines.sync.Mutex()
    private var activeDownloadCount = 0

    private suspend fun acquireDownloadSlot(maxTasks: Int) {
        while (true) {
            val admitted = downloadAdmissionMutex.withLock {
                if (activeDownloadCount < maxTasks.coerceIn(1, 5)) {
                    activeDownloadCount++
                    true
                } else false
            }
            if (admitted) return
            kotlinx.coroutines.delay(300L)
        }
    }

    private suspend fun releaseDownloadSlot() {
        downloadAdmissionMutex.withLock {
            activeDownloadCount = (activeDownloadCount - 1).coerceAtLeast(0)
        }
    }
    private val pausedDownloads = ConcurrentHashMap.newKeySet<String>()

    private lateinit var rootContainer: FrameLayout
    private lateinit var webView: WebView
    private var pendingSharedUrl: String? = null
    private var pendingAudioHint: Boolean = false

    // ---- Background-play sessions (watch-page headphone toggle) ----
    // Armed from a browser pane: while the user stays on the pane
    // the page video is the player and nothing changes; leaving the
    // pane (or the app) hands the audio to PlayerPlaybackService at
    // the page's position, returning hands it back. The service
    // owns the (quiet) media notification for the whole session and
    // reports notification Stop / on-pane toggle requests back here
    // through bgSessionReceiver.
    private class BgPlaySession(val paneIndex: Int, var pageUrl: String, var title: String) {
        /** The service currently owns playback (hand-off done). */
        var serviceActive: Boolean = false
        /** A hand-off capture/resolve is in flight. */
        var handoffInFlight: Boolean = false
        /** Last known page-video playing state (notification icon). */
        var pagePlaying: Boolean = true
    }

    private var bgPlaySession: BgPlaySession? = null
    private var bgReceiverRegistered: Boolean = false
    private val bgSessionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                PlayerPlaybackService.ACTION_BG_TOGGLE_REQUEST -> handleBgToggleRequest()
                PlayerPlaybackService.ACTION_BG_SESSION_ENDED -> onBgSessionEndedFromService()
            }
        }
    }

    // ---- SnapTube-style in-app pager + shared native chrome ----
    // Layout (top to bottom): native tab bar / progress bar / pager /
    // native bottom nav. Pane 0 of the pager is the main UI WebView;
    // panes 1..3 are browser WebViews (YouTube, YT Music, More sites)
    // created lazily. The old separate BrowserActivity is retired.
    private lateinit var chromeRoot: LinearLayout
    private lateinit var chromeTabBar: FrameLayout

    /** Item 8 (v0.9.74): the sliding tab underline + last pager position. */
    private lateinit var pagerTabIndicator: View
    private var lastPagerScrollPosition: Float = 0f
    private lateinit var chromeBottomNav: LinearLayout
    private lateinit var chromeTabDivider: View
    private lateinit var chromeBottomDivider: View
    private lateinit var pagerView: PanePagerView
    private lateinit var browserProgressBar: ProgressBar
    // Chrome visibility is decided in exactly one place
    // (updateChromeVisibility) from two signals: chromeModalHidden
    // (splash / sheets / modals up in the UI WebView, reported via
    // JetAndroid.setChromeHidden) and uiScreen (the tab bar is
    // Home-only chrome). chromeSignalReceived backs the startup
    // fallback that forces the bars visible if the page never reports.
    private var chromeModalHidden: Boolean = false
    private var chromeSignalReceived: Boolean = false
    private val browserPanes = arrayOfNulls<WebView>(4)
    private val browserPlaceholders = arrayOfNulls<View>(4)
    private val browserPullRefresh = arrayOfNulls<PanePullToRefresh>(4)
    private val chromeDividers = mutableListOf<View>()
    private val pagerTabLabels = mutableListOf<TextView>()
    private val bottomNavItemViews = mutableListOf<BottomNavItemViews>()
    private var browserDarkTheme: Boolean = false
    private var chromeBg: Int = Color.WHITE
    private var chromeText: Int = Color.parseColor("#0F172A")
    private var chromeMuted: Int = Color.GRAY
    private var chromeAccent: Int = Color.parseColor("#2563EB")
    private var chromeDividerColor: Int = Color.parseColor("#E2E8F0")
    private var pagerPage: Int = 0
    private var lastSettledPagerPage: Int = 0
    private var highlightedPagerTab: Int = 0
    private var uiScreen: String = "home"

    // Pager locking has two independent owners (v0.9.77): the UI
    // WebView (uiPagerLocked — off-Home screens and open overlays)
    // and the browser panes (browserGestureLocks — a pointer held
    // down on a player seek control, Item 3). The pager's effective
    // lock is the OR of both, applied in one place so the two
    // writers can no longer stomp each other.
    private var uiPagerLocked: Boolean = false
    private val browserGestureLocks = mutableSetOf<Int>()

    private fun applyPagerLock() {
        if (!::pagerView.isInitialized) return
        pagerView.locked = uiPagerLocked || browserGestureLocks.isNotEmpty()
    }

    // Item 5 (v0.9.77): the app theme's own colours for the native
    // bars, pushed by the UI WebView (JetAndroid.setThemeColors)
    // from the theme's CSS variables and persisted here so a cold
    // start opens with matching bars before the WebView loads.
    // Order: background, text, muted, accent, divider. Null = no
    // theme colours received yet; the built-in light/dark palettes
    // apply, exactly as before this item.
    private var customChromeColors: IntArray? = null

    private class BottomNavItemViews(
        val screen: String,
        val iconRes: Int,
        val solidIconRes: Int,
        val pillDrawable: GradientDrawable,
        val icon: ImageView,
        val label: TextView,
        val baseTypeface: android.graphics.Typeface?
    )
    private var lastDeliveredClipboardUrl: String? = null

    /**
     * Item 2 (v0.9.74): cached copy of the Settings "Auto-Detect
     * Clipboard Links" preference. dispatchClipboardUrlToWebView
     * used to deliver (and auto-paste) clipboard URLs without ever
     * consulting it, so turning the setting OFF changed nothing.
     * The flow is collected in onCreate; the Settings bridge also
     * updates this field immediately.
     */
    @Volatile private var clipboardDetectEnabled: Boolean = true

    /** The activity's back-press callback (item 5's chain lives in proceedWithBackPress). */
    private var jetBackCallback: androidx.activity.OnBackPressedCallback? = null
    private var musicController: MediaController? = null
    private val videoPlaybackStartedReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            runCatching { musicController?.pause(); musicController?.clearMediaItems() }
            if (::webView.isInitialized) callJs("onNativeVideoPlaybackStarted", "")
        }
    }
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private var lastMusicVolumeIndex = 0
    private var musicVolumeReceiverRegistered = false
    private val musicVolumeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val stream = intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", AudioManager.STREAM_MUSIC)
                ?: AudioManager.STREAM_MUSIC
            if (stream == AudioManager.STREAM_MUSIC) syncMusicVolumeToWeb()
        }
    }
    private var musicControllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var musicSourceLabel = "Library"
    private var lastMusicVolume = 1f
    private val musicProgressHandler = Handler(Looper.getMainLooper())
    private val musicProgressRunnable = object : Runnable {
        override fun run() {
            val c = musicController ?: return
            pushMusicProgressToWeb()
            if (c.isPlaying) musicProgressHandler.postDelayed(this, 100L)
        }
    }
    private val musicPlayerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            pushMusicStateToWeb()
            if (events.contains(Player.EVENT_TIMELINE_CHANGED) || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) pushMusicQueueToWeb()
            musicProgressHandler.removeCallbacks(musicProgressRunnable)
            pushMusicProgressToWeb()
            if (player.isPlaying) musicProgressHandler.postDelayed(musicProgressRunnable, 100L)
        }
    }

    @Volatile
    private var ytDlpReady: Boolean = false
    // Serializes yt-dlp initialization, extraction, downloads and updates.
    private val ytDlpEngineLock = Any()
    private val engineUpdateInFlight = AtomicBoolean(false)
    private val engineUpdatePreferences by lazy {
        getSharedPreferences("jet_engine_update", Context.MODE_PRIVATE)
    }
    private val engineUpdateCooldownMs = 24L * 60L * 60L * 1000L
    private val engineUpdateTimestampKey = "last_engine_update_check_ms"

    // ---- Diagnostic log (v0.9.75) ----
    // Small in-memory ring buffer surfaced in Settings > Diagnostic Logs
    // alongside the JS-side log. Entries never contain full URLs, tokens
    // or passwords — hosts and short plain-English text only.
    private val nativeDiagLog = java.util.ArrayDeque<JSONObject>()
    private val nativeDiagLock = Any()

    private fun nativeDiag(level: String, category: String, action: String, status: String, error: String, detail: String) {
        synchronized(nativeDiagLock) {
            val entry = JSONObject().apply {
                put("t", java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(java.util.Date()))
                put("level", level)
                put("category", category)
                put("action", action)
                put("status", status)
                put("error", error)
                put("detail", detail.take(200))
            }
            nativeDiagLog.addLast(entry)
            while (nativeDiagLog.size > 200) nativeDiagLog.removeFirst()
        }
    }

    /** First line of an exception message, capped — never a stack trace. */
    private fun shortDiagError(error: Throwable?): String =
        (error?.message?.lineSequence()?.firstOrNull()?.trim().orEmpty()).take(160)

    private fun hostForDiag(url: String): String =
        runCatching { java.net.URI(url).host ?: "" }.getOrDefault("")

    private fun ensureYtDlpInitialized(): Long {
        return try {
            synchronized(ytDlpEngineLock) {
                if (!ytDlpReady) {
                    // Match the youtubedl-android 0.18.1 initialization contract:
                    // initialize yt-dlp first, then extract FFmpeg's bundled support files.
                    ytDlpInitStep = "yt_dlp_init"
                    Log.d("ENGINE_DEBUG", "step=$ytDlpInitStep")
                    YoutubeDL.getInstance().init(applicationContext)

                    ytDlpInitStep = "ffmpeg_runtime_initialize"
                    Log.d("ENGINE_DEBUG", "step=$ytDlpInitStep")
                    val ffmpegInitMs = JetFfmpegRuntime.initialize(applicationContext)

                    ytDlpInitStep = "ffmpeg_files_verify"
                    Log.d("ENGINE_DEBUG", "step=$ytDlpInitStep")
                    // YoutubeDL 0.18.1 itself adds
                    // --ffmpeg-location=<nativeLibraryDir>/libffmpeg.so to every execute().
                    // Confirm that exact bundled executable is present and executable.
                    val ffmpegExecutable = File(applicationInfo.nativeLibraryDir, "libffmpeg.so")
                    check(ffmpegExecutable.isFile) {
                        "Bundled FFmpeg executable is missing: ${ffmpegExecutable.absolutePath}"
                    }
                    if (!ffmpegExecutable.canExecute()) {
                        val permissionSet = ffmpegExecutable.setExecutable(true, false)
                        check(permissionSet && ffmpegExecutable.canExecute()) {
                            "Bundled FFmpeg executable is not executable and permissions could not be fixed: ${ffmpegExecutable.absolutePath}"
                        }
                    }
                    Log.i(
                        "JET-FFmpeg",
                        "FFmpeg executable verified: ${ffmpegExecutable.absolutePath}; executable=${ffmpegExecutable.canExecute()}; bytes=${ffmpegExecutable.length()}"
                    )

                    val ffmpegArchive = File(applicationInfo.nativeLibraryDir, "libffmpeg.zip.so")
                    check(ffmpegArchive.isFile && ffmpegArchive.length() > 0L) {
                        "Bundled FFmpeg support archive is missing or empty: ${ffmpegArchive.absolutePath}"
                    }
                    val ffmpegSupportDir = File(noBackupFilesDir, "youtubedl-android/packages/ffmpeg")
                    check(ffmpegSupportDir.isDirectory && !ffmpegSupportDir.listFiles().isNullOrEmpty()) {
                        "Bundled FFmpeg support files were not extracted: ${ffmpegSupportDir.absolutePath}"
                    }
                    ytDlpReady = true
                    ffmpegInitMs
                } else {
                    0L
                }
            }
        } catch (t: Throwable) {
            ytDlpReady = false
            val errorClass = t.javaClass.name
            val errorMessage = t.message ?: ""
            ytDlpInitError = "$errorClass:$errorMessage"
            val causeChain = buildString {
                var cause: Throwable? = t
                var depth = 0
                while (cause != null) {
                    if (depth > 0) append(" <- ")
                    append(cause.javaClass.name).append(":").append(cause.message ?: "")
                    cause = cause.cause
                    depth++
                }
            }
            val stackTraceFirst10 = t.stackTraceToString().lineSequence().take(10).joinToString("\n")
            val failureTimestamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSSZ", Locale.US).format(java.util.Date())
            val failureRawLog = buildString {
                appendLine("status=FAILED")
                appendLine("initStep=$ytDlpInitStep")
                appendLine("initError=$errorClass:$errorMessage")
                appendLine("causeChain=$causeChain")
                appendLine("stackTraceFirst10:")
                appendLine(stackTraceFirst10)
                append("timestamp=$failureTimestamp")
            }
            val failureTelemetry = JSONObject().apply {
                put("status", "FAILED")
                put("engine", "yt-dlp")
                put("title", "yt-dlp initialization failed")
                put("initStep", ytDlpInitStep)
                put("initError", "$errorClass:$errorMessage")
                put("causeChain", causeChain)
                put("stackTraceFirst10", stackTraceFirst10)
                put("timestamp", failureTimestamp)
                put("rawLog", failureRawLog)
            }
            callJs("onNativeYtDlpInitFailure", failureTelemetry.toString())
            Log.e(
                "ENGINE_DEBUG",
                "yt-dlp initialization failed exceptionClass=$errorClass message=$errorMessage initStep=$ytDlpInitStep causeChain=$causeChain stackTraceFirst10=$stackTraceFirst10",
                t
            )
            Log.e("JET", "yt-dlp initialization failed", t)
            throw IllegalStateException("yt-dlp initialization failed", t)
        }
    }

    /**
     * Prefer mobile YouTube clients to avoid the stricter web-client PO-token path.
     * Keep TLS verification enabled and retain short network timeouts.
     */
    private fun applyYtDlpNetworkOptions(request: YoutubeDLRequest) {
        request.addOption("--force-ipv4")
        request.addOption("--socket-timeout", "10")
        request.addOption("--retries", "2")
        request.addOption("--fragment-retries", "2")
        request.addOption("--extractor-retries", "1")
        request.addOption("--file-access-retries", "1")
        request.addOption("--hls-prefer-native")
        request.addOption(
            "--extractor-args",
            "youtube:player_client=default,tv,web"
        )
    }

    private fun estimateBytesFromBitrateKbps(bitrateKbps: Double, durationSeconds: Long): Long {
        if (bitrateKbps <= 0.0 || durationSeconds <= 0L) return 0L
        return (bitrateKbps * 1000.0 / 8.0 * durationSeconds).coerceAtMost(Long.MAX_VALUE.toDouble()).toLong().coerceAtLeast(0L)
    }

    // NewPipe VideoStream.bitrate is bits/second; never multiply it by 1000 again.
    private fun estimateBytesFromBitrateBps(bitrateBps: Double, durationSeconds: Long): Long {
        if (bitrateBps <= 0.0 || durationSeconds <= 0L) return 0L
        return (bitrateBps / 8.0 * durationSeconds).coerceAtMost(Long.MAX_VALUE.toDouble()).toLong().coerceAtLeast(0L)
    }

    private fun resolveExactStreamContentLength(streamUrl: String?): Long {
        if (streamUrl.isNullOrBlank()) return 0L
        exactStreamSizeCache[streamUrl]?.takeIf { it > 0L }?.let { return it }
        val queryLength = runCatching {
            Uri.parse(streamUrl).getQueryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L } ?: 0L
        }.getOrDefault(0L)
        val resolvedLength = queryLength.takeIf { it > 0L }
            ?: runCatching { newPipeDownloader.contentLength(streamUrl) }.getOrDefault(0L)
        if (resolvedLength > 0L) exactStreamSizeCache.putIfAbsent(streamUrl, resolvedLength)
        return resolvedLength
    }


    private data class SizeLookup(val bytes: Long, val source: String, val elapsedMs: Long)
    private data class PendingSizeLookup(val id: String, val quality: String, val url: String, val audio: Boolean)
    private val mediaQualitySizeCache = object : LruCache<String, Pair<Long, String>>(256) {}

    private fun mediaQualitySizeKey(mediaUrl: String, quality: String): String =
        normalizeMediaInfoUrl(mediaUrl) + "|" + quality

    private fun logSizeResult(quality: String, bytes: Long, source: String, elapsedMs: Long) {
        val size = if (bytes > 0L) formatBytes(bytes) else "N/A"
        Log.d("SIZE_DEBUG", "quality=" + quality + " size=" + size + " src=" + source + " time=" + elapsedMs + "ms")
    }

    private fun readExtractedStreamLength(
        mediaUrl: String, quality: String, streamUrl: String?, extractorLength: Long
    ): SizeLookup {
        val started = SystemClock.elapsedRealtime()
        val key = mediaQualitySizeKey(mediaUrl, quality)
        synchronized(mediaQualitySizeCache) {
            mediaQualitySizeCache.get(key)?.let {
                val elapsed = SystemClock.elapsedRealtime() - started
                logSizeResult(quality, it.first, it.second, elapsed)
                return SizeLookup(it.first, it.second, elapsed)
            }
        }
        if (extractorLength > 0L) {
            synchronized(mediaQualitySizeCache) { mediaQualitySizeCache.put(key, extractorLength to "extractor") }
            val elapsed = SystemClock.elapsedRealtime() - started
            logSizeResult(quality, extractorLength, "extractor", elapsed)
            return SizeLookup(extractorLength, "extractor", elapsed)
        }
        val clen = runCatching {
            if (streamUrl.isNullOrBlank()) 0L
            else Uri.parse(streamUrl).getQueryParameter("clen")?.toLongOrNull()?.takeIf { it > 0L } ?: 0L
        }.getOrDefault(0L)
        if (clen > 0L) {
            synchronized(mediaQualitySizeCache) { mediaQualitySizeCache.put(key, clen to "clen") }
            val elapsed = SystemClock.elapsedRealtime() - started
            logSizeResult(quality, clen, "clen", elapsed)
            return SizeLookup(clen, "clen", elapsed)
        }
        return SizeLookup(0L, "estimate", SystemClock.elapsedRealtime() - started)
    }

    private suspend fun fetchMissingStreamLength(mediaUrl: String, quality: String, streamUrl: String): SizeLookup {
        val started = SystemClock.elapsedRealtime()
        val key = mediaQualitySizeKey(mediaUrl, quality)
        synchronized(mediaQualitySizeCache) {
            mediaQualitySizeCache.get(key)?.let {
                val elapsed = SystemClock.elapsedRealtime() - started
                logSizeResult(quality, it.first, it.second, elapsed)
                return SizeLookup(it.first, it.second, elapsed)
            }
        }
        val result = runCatching { newPipeDownloader.contentLengthWithSource(streamUrl) }
            .getOrDefault(0L to "estimate")
        val elapsed = SystemClock.elapsedRealtime() - started
        if (result.first > 0L) synchronized(mediaQualitySizeCache) {
            mediaQualitySizeCache.put(key, result.first to result.second)
        }
        logSizeResult(quality, result.first, result.second, elapsed)
        return SizeLookup(result.first, result.second, elapsed)
    }


    private fun videoResolutionId(shortSide: Int): String = when {
        shortSide >= 2160 -> "vid-4k"
        shortSide >= 1440 -> "vid-2k"
        shortSide >= 1080 -> "vid-1080"
        shortSide >= 720 -> "vid-720"
        shortSide >= 480 -> "vid-480"
        shortSide >= 360 -> "vid-360"
        shortSide >= 240 -> "vid-240"
        shortSide > 0 -> "vid-144"
        else -> ""
    }

    private fun videoResolutionLabel(shortSide: Int): String = when {
        shortSide >= 2160 -> "4K (2160p)"
        shortSide >= 1440 -> "2K (1440p)"
        shortSide >= 1080 -> "1080p"
        shortSide >= 720 -> "720p"
        shortSide >= 480 -> "480p"
        shortSide >= 360 -> "360p"
        else -> "${shortSide}p"
    }

    private fun extractVideoResolution(file: File): String {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val shortSide = if (width > 0 && height > 0) minOf(width, height) else maxOf(width, height)
            if (shortSide > 0) videoResolutionLabel(shortSide) else ""
        } catch (error: Exception) {
            Log.w("JET-Download", "Could not read output video dimensions for ${file.name}", error)
            ""
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun fallbackVideoBitrateKbps(shortSide: Int): Double = when {
        shortSide <= 144 -> 100.0
        shortSide <= 240 -> 250.0
        shortSide <= 360 -> 700.0
        shortSide <= 480 -> 1_200.0
        shortSide <= 720 -> 2_500.0
        shortSide <= 1080 -> 3_500.0
        shortSide <= 1440 -> 6_000.0
        else -> 12_000.0
    }

    private fun isEngineUpdateRequired(error: Throwable): Boolean {
        val messages = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
            .lowercase(Locale.US)
        val patterns = listOf(
            "http error 400", "http 400", "precondition check failed",
            "po token", "po_token", "potoken", "nsig extraction failed",
            "signature extraction failed", "please update yt-dlp",
            "sign in to confirm you're not a bot"
        )
        return patterns.any { messages.contains(it) }
    }

    private fun notifyEngineUpdateRequired(error: Throwable) {
        if (isEngineUpdateRequired(error)) {
            callJs("onNativeEngineUpdateRequired", JSONObject.quote(error.message ?: "Engine update required"))
        }
    }

    // Fifteen-minute canonical media cache shared by Analyze/prefetch and native Download.
    private val streamInfoCache=LruCache<String,StreamInfo>(12)
    private val streamInfoCacheAt=ConcurrentHashMap<String,Long>()
    private val streamInfoInFlight=ConcurrentHashMap<String,CompletableDeferred<StreamInfo>>()
    private val mediaInfoPrefetchJobs=ConcurrentHashMap<String,Job>()
    private val streamInfoCacheTtlMs=15*60*1000L
    private val exactStreamSizeCache = ConcurrentHashMap<String, Long>()
    private val verifiedNewPipeSourceSizes = ConcurrentHashMap<String, Long>()
    private val downloadTelemetrySummaries = ConcurrentHashMap<String, Pair<String, String>>()
    private val downloadFallbackReasons = ConcurrentHashMap<String, String>()
    @Volatile private var ytDlpInitStep = "not_started"
    @Volatile private var ytDlpInitError = "none"
    private val downloadStartedAtMs = ConcurrentHashMap<String, Long>()

    private fun normalizeMediaInfoUrl(rawUrl:String):String {
        return try {
            val parsed=Uri.parse(rawUrl.trim())
            val scheme=parsed.scheme?.lowercase(Locale.ROOT)
            val host=parsed.host?.lowercase(Locale.ROOT)
            if((scheme!="http"&&scheme!="https")||host.isNullOrBlank()) ""
            else {
                val authority=parsed.encodedAuthority?.replace(parsed.host.orEmpty(),host,ignoreCase=true)
                val defaultPort=(scheme=="http"&&parsed.port==80)||(scheme=="https"&&parsed.port==443)
                val normalizedAuthority=if(defaultPort)authority?.removeSuffix(":${parsed.port}") else authority
                val normalized=parsed.buildUpon().scheme(scheme).encodedAuthority(normalizedAuthority).fragment(null).build().toString()
                val videoId=when {
                    host=="youtu.be" -> parsed.pathSegments.firstOrNull()
                    host=="youtube.com" || host.endsWith(".youtube.com") ||
                        host=="youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") -> {
                        parsed.getQueryParameter("v") ?: parsed.pathSegments.let { segments ->
                            if(segments.firstOrNull() in setOf("shorts","embed","live","v")) segments.getOrNull(1) else null
                        }
                    }
                    else -> null
                }?.takeIf { Regex("^[A-Za-z0-9_-]{11}$").matches(it) }
                if(videoId!=null) "youtube:$videoId" else "url:$normalized"
            }
        } catch(_:Exception) { "" }
    }

    private suspend fun getOrFetchStreamInfo(url:String):StreamInfo {
        val cacheKey=normalizeMediaInfoUrl(url)
        require(cacheKey.isNotBlank()){"Only valid HTTP/HTTPS URLs can be inspected"}
        val now=System.currentTimeMillis()
        synchronized(streamInfoCache){
            val cached=streamInfoCache.get(cacheKey)
            val cachedAt=streamInfoCacheAt[cacheKey]?:0L
            if(cached!=null&&now-cachedAt in 0..streamInfoCacheTtlMs)return cached
            if(cached!=null)streamInfoCache.remove(cacheKey)
            streamInfoCacheAt.remove(cacheKey)
        }
        val pending=CompletableDeferred<StreamInfo>()
        val existing=streamInfoInFlight.putIfAbsent(cacheKey,pending)
        if(existing!=null)return existing.await()
        try{
            val info=extractStreamInfoWithReloadRetry(url)
            currentCoroutineContext().ensureActive()
            synchronized(streamInfoCache){
                streamInfoCache.put(cacheKey,info)
                streamInfoCacheAt[cacheKey]=System.currentTimeMillis()
            }
            pending.complete(info)
            return info
        }catch(error:Exception){
            // Failed/unsupported URL results are never retained.
            pending.completeExceptionally(error)
            throw error
        }finally{
            streamInfoInFlight.remove(cacheKey,pending)
        }
    }

    private fun isPageReloadRequired(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current.message.orEmpty().contains("page needs to be reloaded", ignoreCase = true)) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private suspend fun extractStreamInfoWithReloadRetry(url: String): StreamInfo {
        return try {
            StreamInfo.getInfo(url)
        } catch (firstError: Exception) {
            if (!isPageReloadRequired(firstError)) throw firstError

            // The extractor's site configuration/session can become stale. Reinitialize
            // its downloader once and retry the same URL before using the yt-dlp fallback.
            synchronized(newPipeInitLock) {
                NewPipe.init(newPipeDownloader)
            }
            synchronized(streamInfoCache) { streamInfoCache.remove(normalizeMediaInfoUrl(url)); streamInfoCacheAt.remove(normalizeMediaInfoUrl(url)) }
            StreamInfo.getInfo(url)
        }
    }


    // Notification and legacy startup permissions remain separate from Library media access.
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val libraryPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val hasVideo = hasVideoReadPermission()
        val hasAudio = hasAudioReadPermission()
        val state = when {
            hasVideo && hasAudio -> "granted"
            hasVideo || hasAudio -> "partial"
            else -> "denied"
        }
        callJs("onNativeLibraryPermissionState", JSONObject.quote(state))
        // Always scan after the permission result. With denied access, MediaStore queries are
        // skipped automatically while app-owned Downloads/JET files are still delivered.
        // Granted or partial access also refreshes MediaStore and replaces the stale cache.
        pushScannedLibraryToWeb(force = true)
    }

    private val feedbackMediaPicker = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { uris ->
        val items = org.json.JSONArray()
        uris.take(9).forEach { uri ->
            val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "attachment"
            items.put(JSONObject().put("uri", uri.toString()).put("name", name).put("mime", contentResolver.getType(uri) ?: "application/octet-stream"))
        }
        callJs("onNativeFeedbackMediaPicked", items.toString())
    }
    @SuppressLint("SetJavaScriptEnabled", "AllowFileAccessFromFileURLs")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(this, videoPlaybackStartedReceiver, android.content.IntentFilter("com.jet.downloader.action.VIDEO_PLAYBACK_STARTED"), ContextCompat.RECEIVER_NOT_EXPORTED)

        // Preserve the app's three-part layout; system bars remain outside WebView content.
        val initialThemeMode = runBlocking { preferencesManager.migrateLegacyThemePreference() }
        AppCompatDelegate.setDefaultNightMode(appCompatNightMode(initialThemeMode))
        applySystemBarTheme(initialThemeMode)
        nativeDiag("INFO", "APP", "STARTUP", "STARTED", "", "App v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.parseColor(windowBackgroundColor(initialThemeMode))))
        initializeFallbackEngine()

        // Keep the clipboard auto-detect gate (item 2) in sync with
        // the persisted Settings preference.
        lifecycleScope.launch {
            preferencesManager.clipboardDetectFlow.collect { clipboardDetectEnabled = it }
        }

        rootContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // ---- Shared native chrome + in-app pager ----
        // The tab bar and bottom nav are native and shared by every
        // pane, so dragging between Search / YouTube / YT Music feels
        // like one app (SnapTube-style) instead of separate screens.
        browserDarkTheme = isDarkTheme(initialThemeMode)
        computeChromeColors(browserDarkTheme)
        // Item 5 (v0.9.77): if a previous session stored the app
        // theme's own bar colours, the bars open in those colours
        // before the WebView has loaded to push them again.
        loadCustomChromeColors()
        applyCustomChromeColors()

        chromeRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(chromeBg)
        }
        chromeTabBar = buildPagerTabBar()
        chromeRoot.addView(chromeTabBar)
        chromeTabDivider = chromeDivider()
        chromeRoot.addView(chromeTabDivider)

        // Page-load progress for the browser panes, directly under the
        // tab row (pane 0 loads a local asset and never shows it).
        // It is INVISIBLE (never GONE) when idle so its 3dp slot in the
        // chrome column is permanent: showing/hiding it must never
        // re-layout the column and shift the tab bar, pager or bottom
        // nav when switching panes or loading a page.
        browserProgressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.INVISIBLE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3))
            runCatching { progressDrawable?.setTint(chromeAccent) }
        }
        chromeRoot.addView(browserProgressBar)

        pagerView = PanePagerView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setBackgroundColor(chromeBg)
            // Item 9 (v0.9.74): MORE is swipe-reachable at any time;
            // the old gate (unlock pane 3 only after a menu pick)
            // is gone.
            maxPage = PAGER_TAB_MORE
            onPageScrolled = { position ->
                // Item 8: the underline glides with the swipe itself.
                updateTabIndicator(position)
                val nearest = kotlin.math.floor(position + 0.5f).toInt()
                    .coerceIn(PAGER_TAB_SEARCH, PAGER_TAB_MORE)
                if (nearest != highlightedPagerTab) setActivePagerTab(nearest)
            }
            onPageSelected = { page -> onPagerPageSelected(page) }
            onPaneNeeded = { index -> ensureBrowserPane(index) }
        }
        chromeRoot.addView(pagerView)

        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        pagerView.addView(webView)
        // Placeholders keep the pager's geometry stable until a browser
        // pane is created lazily on first need.
        for (paneIndex in 1..3) {
            val placeholder = View(this).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(chromeBg)
            }
            browserPlaceholders[paneIndex] = placeholder
            pagerView.addView(placeholder)
        }

        chromeBottomDivider = chromeDivider()
        chromeRoot.addView(chromeBottomDivider)
        chromeBottomNav = buildPagerBottomNav()
        chromeRoot.addView(chromeBottomNav)
        rootContainer.addView(chromeRoot)
        setContentView(rootContainer)
        setActivePagerTab(PAGER_TAB_SEARCH)
        updateBottomNavHighlight()

        // Start with the chrome hidden: the splash overlay covers the
        // UI WebView at launch, and the bars must not flash around it.
        // The page's first chrome sync reports the splash (keeps them
        // hidden) and reports again when it dismisses (bars appear).
        // Safety fallback: if no setChromeHidden call ever arrives
        // (e.g. the page failed early), force the bars visible after a
        // few seconds so the app can never be left bar-less.
        chromeTabBar.visibility = View.GONE
        chromeTabDivider.visibility = View.GONE
        browserProgressBar.visibility = View.GONE
        chromeBottomDivider.visibility = View.GONE
        chromeBottomNav.visibility = View.GONE
        Handler(Looper.getMainLooper()).postDelayed({
            if (!chromeSignalReceived) {
                chromeModalHidden = false
                updateChromeVisibility()
            }
        }, 3500)

        val settings: WebSettings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = true
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = true
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true

        webView.addJavascriptInterface(JetNativeBridge(), "JetAndroid")
        webView.addJavascriptInterface(JetNetworkBridge(), "JetNetwork")
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                if (consoleMessage?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    Log.e(
                        "JET-WebView",
                        "${consoleMessage.message()} -- ${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}"
                    )
                }
                return super.onConsoleMessage(consoleMessage)
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                syncDataStorePreferencesToWeb()
                notifyEngineState()
                pendingSharedUrl?.let { shared ->
                    // The audio-hint flag (browser pane buttons)
                    // rides with the pending URL: set the flag before
                    // the hand-off fires, exactly as in
                    // deliverBrowserDownload.
                    webView.evaluateJavascript(
                        "window.__jetAudioHint = " + if (pendingAudioHint) "true" else "false",
                        null
                    )
                    pendingAudioHint = false
                    callJs("onNativeSharedUrl", JSONObject.quote(shared))
                    pendingSharedUrl = null
                }
                dispatchClipboardUrlToWebView()
                pushScannedLibraryToWeb()
                syncNetworkStateToJs()
                syncMusicVolumeToWeb()
                lifecycleScope.launch(Dispatchers.IO) { runCatching { diagnosticRecorder.flushPending() } }
            }

            override fun onReceivedError(
                view: WebView?,
                request: android.webkit.WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true && request.url.scheme != "file") {
                    callJs("onNetworkStateChanged", "false")
                }
            }
        }

        networkMonitor = NetworkMonitor(applicationContext) { online ->
            syncNetworkStateToJs(online)
        }
        handleIncomingIntent(intent)
        webView.clearCache(true)
        val html = assets.open("index.html").bufferedReader().use { it.readText() }
        val bootstrap = "<script>(function(){var m=" + JSONObject.quote(initialThemeMode) + ";var d=m==='dark'||(m==='system'&&" + isSystemDarkMode().toString() + ");document.documentElement.classList.toggle('dark',d);document.documentElement.style.backgroundColor=d?'#080B12':'#F4F6FB';try{localStorage.setItem('jet-theme-mode',m)}catch(e){}})();</script>"
        webView.loadDataWithBaseURL("file:///android_asset/", html.replaceFirst("<head>", "<head>$bootstrap"), "text/html", "UTF-8", null)
        scheduleSilentEngineAutoUpdate()
        registerMediaStoreObserver()
        if (!bgReceiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                bgSessionReceiver,
                android.content.IntentFilter().apply {
                    addAction(PlayerPlaybackService.ACTION_BG_TOGGLE_REQUEST)
                    addAction(PlayerPlaybackService.ACTION_BG_SESSION_ENDED)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            bgReceiverRegistered = true
        }

        val backCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Item 5 (v0.9.74): in the YouTube pane, the page
                // gets first say — on a watch page it jumps straight
                // back to the last non-watch page (the feed),
                // skipping any intermediate watch pages. Anything it
                // declines falls through to the standard chain.
                val activePane = if (pagerPage in 1..3) browserPanes[pagerPage] else null
                if (pagerPage == PAGER_TAB_YOUTUBE && activePane != null) {
                    activePane.evaluateJavascript(
                        "(function(){ try { return window.__jetHandleBack ? window.__jetHandleBack() : false; } catch (e) { return false; } })()"
                    ) { result ->
                        if (result != "true") proceedWithBackPress()
                    }
                    return
                }
                proceedWithBackPress()
            }
        }
        jetBackCallback = backCallback
        onBackPressedDispatcher.addCallback(this, backCallback)
    }

    /**
     * The standard back chain (unchanged behaviour): the active
     * browser pane's own history, then back to pane 0, and only
     * then the main UI's JS back flow (overlays, screens, exit).
     */
    private fun proceedWithBackPress() {
        val activePane = if (pagerPage in 1..3) browserPanes[pagerPage] else null
        if (activePane != null && activePane.canGoBack()) {
            activePane.goBack()
            return
        }
        if (pagerPage != 0) {
            pagerView.goToPage(0, animate = true)
            return
        }
        webView.evaluateJavascript(
            "(function(){ return window.handleAndroidBack ? window.handleAndroidBack() : false; })()"
        ) { result ->
            if (result != "true") {
                jetBackCallback?.let { callback ->
                    callback.isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    callback.isEnabled = true
                }
            }
        }
    }

    private lateinit var networkMonitor: NetworkMonitor

    private inner class JetNetworkBridge {
        @JavascriptInterface
        fun isOnline(): Boolean = if (::networkMonitor.isInitialized) networkMonitor.isOnline() else false
    }

    private fun syncNetworkStateToJs(online: Boolean? = null) {
        if (!::webView.isInitialized) return
        val current = online ?: if (::networkMonitor.isInitialized) networkMonitor.isOnline() else false
        webView.post {
            if (::webView.isInitialized) {
                webView.evaluateJavascript("if (window.onNetworkStateChanged) window.onNetworkStateChanged($current);", null)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (::networkMonitor.isInitialized) networkMonitor.start()
        if (!musicVolumeReceiverRegistered) {
            ContextCompat.registerReceiver(
                this, musicVolumeReceiver,
                android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            musicVolumeReceiverRegistered = true
        }
        syncMusicVolumeToWeb()
    }

    override fun onStop() {
        if (::networkMonitor.isInitialized) networkMonitor.stop()
        if (musicVolumeReceiverRegistered) {
            runCatching { unregisterReceiver(musicVolumeReceiver) }
            musicVolumeReceiverRegistered = false
        }
        super.onStop()
    }

    private fun currentMusicVolumePercent(): Int {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maximum)
        if (current > 0) lastMusicVolumeIndex = current
        return (current * 100f / maximum).toInt().coerceIn(0, 100)
    }

    private fun lastMusicVolumePercent(): Int {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val previous = lastMusicVolumeIndex.coerceIn(0, maximum)
        return (previous * 100f / maximum).toInt().coerceIn(0, 100)
    }

    private fun syncMusicVolumeToWeb() {
        if (!::webView.isInitialized) return
        callJs("onNativeMusicVolumeChanged", currentMusicVolumePercent().toString() + ", " + lastMusicVolumePercent().toString())
    }

    private fun connectMusicController() {
        try {
            if (musicController != null || musicControllerFuture != null || isFinishing || isDestroyed) return
            val token = SessionToken(this, ComponentName(this, PlayerPlaybackService::class.java))
            val future = MediaController.Builder(this, token).buildAsync()
            musicControllerFuture = future
            future.addListener({
                try {
                    val controller = future.get()
                    if (isFinishing || isDestroyed) {
                        runCatching { MediaController.releaseFuture(future) }
                        if (musicControllerFuture === future) musicControllerFuture = null
                        return@addListener
                    }
                    musicController = controller
                    controller.addListener(musicPlayerListener)
                    pushMusicStateToWeb()
                    pushMusicQueueToWeb()
                    pushMusicProgressToWeb()
                } catch (t: Throwable) {
                    Log.e("JET-Music", "MediaController connection failed", t)
                    runCatching { musicController?.removeListener(musicPlayerListener) }
                    musicController = null
                    if (musicControllerFuture === future) musicControllerFuture = null
                    runCatching { MediaController.releaseFuture(future) }
                    runCatching {
                        if (::webView.isInitialized && !isFinishing && !isDestroyed) {
                            callJs("onNativeMusicError", JSONObject.quote(t.message ?: "Music service connection failed"))
                        }
                    }
                }
            }, ContextCompat.getMainExecutor(this))
        } catch (t: Throwable) {
            Log.e("JET-Music", "MediaController setup failed", t)
            musicControllerFuture?.let { runCatching { MediaController.releaseFuture(it) } }
            musicControllerFuture = null
            runCatching {
                if (::webView.isInitialized && !isFinishing && !isDestroyed) {
                    callJs("onNativeMusicError", JSONObject.quote(t.message ?: "Music service connection failed"))
                }
            }
        }
    }
    private fun isAudioFile(file: File): Boolean = file.extension.lowercase(Locale.US) in setOf("mp3","m4a","aac","wav","flac","ogg","oga","opus","wma")
    private fun buildAudioQueue(selected: File, selectedTitle: String): List<Pair<String,String>> {
        val queue = LinkedHashMap<String,String>()
        if (selected.isFile && isAudioFile(selected)) queue[selected.absolutePath] = selectedTitle.ifBlank { selected.nameWithoutExtension }
        if (hasAudioReadPermission()) runCatching {
            val projection = arrayOf(MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.DISPLAY_NAME)
            contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, null, null, MediaStore.Audio.Media.DATE_ADDED + " DESC")?.use { cursor ->
                val pi=cursor.getColumnIndex(MediaStore.Audio.Media.DATA);val ti=cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);val ni=cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                while(cursor.moveToNext()&&queue.size<500){if(pi<0)continue;val path=cursor.getString(pi).orEmpty();if(path.isBlank())continue;val file=File(path);if(!file.isFile||!isAudioFile(file))continue;val title=if(ti>=0)cursor.getString(ti).orEmpty() else "";val name=if(ni>=0)cursor.getString(ni).orEmpty() else "";queue.putIfAbsent(file.absolutePath,title.ifBlank{name.ifBlank{file.nameWithoutExtension}})}
            }
        }.onFailure{Log.w("JET-Music","MediaStore queue query failed",it)}
        getJetDownloadDir().listFiles()?.filter{it.isFile&&isAudioFile(it)}?.sortedByDescending{it.lastModified()}?.forEach{if(queue.size<500)queue.putIfAbsent(it.absolutePath,it.nameWithoutExtension)}
        return queue.entries.map{it.key to it.value}
    }
    private fun startMusicPlayback(path:String,title:String,source:String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val selected=File(path)
            if(!selected.isFile||!isAudioFile(selected)){withContext(Dispatchers.Main){callJs("onNativeMusicError",JSONObject.quote("Audio file not found or unsupported"))};return@launch}
            val rows=buildAudioQueue(selected,title)
            val payload=JSONArray().apply{rows.forEach{(p,t)->put(JSONObject().put("path",p).put("title",t))}}.toString()
            withContext(Dispatchers.Main) {
                // Local playback takes over the service: any armed
                // background-play session ends (its service flag is
                // cleared first; the SET_QUEUE below then replaces
                // the content in order).
                if (bgPlaySession != null) {
                    bgPlaySession = null
                    sendBgServiceIntent(PlayerPlaybackService.ACTION_BG_SESSION_END)
                }
                musicSourceLabel=source.ifBlank{"Library"}
                val intent=Intent(this@MainActivity,PlayerPlaybackService::class.java).apply{action=PlayerPlaybackService.ACTION_SET_QUEUE;putExtra(PlayerPlaybackService.EXTRA_QUEUE_JSON,payload);putExtra(PlayerPlaybackService.EXTRA_SELECTED_PATH,selected.absolutePath);putExtra(PlayerPlaybackService.EXTRA_SOURCE,musicSourceLabel)}
                try{ContextCompat.startForegroundService(this@MainActivity,intent);connectMusicController()}
                catch(e:Exception){Log.e("JET-Music","Service start failed",e);callJs("onNativeMusicError",JSONObject.quote(e.message?:"Unable to start audio playback"))}
            }
        }
    }
    private var requestedMusicArtworkPath = ""
    private fun pushMusicStateToWeb() {
        val c=musicController?:return;val item=c.currentMediaItem;val meta=item?.mediaMetadata
        val state=JSONObject().apply{put("isPlaying",c.isPlaying);put("title",meta?.title?.toString().orEmpty());put("subtitle",meta?.artist?.toString().orEmpty());put("filePath",item?.mediaId.orEmpty());put("source",musicSourceLabel);put("currentIndex",c.currentMediaItemIndex.coerceAtLeast(0));put("shuffleEnabled",c.shuffleModeEnabled);put("repeatMode",when(c.repeatMode){Player.REPEAT_MODE_ONE->"one";Player.REPEAT_MODE_ALL->"all";else->"off"});put("volume",c.volume.toDouble());put("systemVolumePercent",currentMusicVolumePercent());put("lastSystemVolumePercent",lastMusicVolumePercent());put("durationMs",c.duration.coerceAtLeast(0L));put("positionMs",c.currentPosition.coerceAtLeast(0L));put("playbackState",c.playbackState)}
        callJs("onNativeMusicStateChanged",state.toString())
        val path = item?.mediaId.orEmpty()
        if (path.isNotBlank() && path != requestedMusicArtworkPath) {
            requestedMusicArtworkPath = path
            lifecycleScope.launch(Dispatchers.IO) {
                // Remote stream items (background-play hand-off)
                // have no local file to read artwork from; the
                // player UI falls back to its placeholder.
                val artwork = if (path.startsWith("http://") || path.startsWith("https://")) ""
                    else audioThumbnailFromDiskCache(File(path))
                withContext(Dispatchers.Main) {
                    if (musicController?.currentMediaItem?.mediaId == path) {
                        callJs("onNativeMusicArtwork", JSONObject.quote(artwork))
                    }
                }
            }
        }
    }
    private fun pushMusicProgressToWeb(){val c=musicController?:return;callJs("onNativeMusicProgress","${c.currentPosition.coerceAtLeast(0L)}, ${c.duration.coerceAtLeast(0L)}")}
    private fun buildMusicQueueJson():String {
        val controller = musicController ?: return "[]"
        return JSONArray().apply {
            for (index in 0 until controller.mediaItemCount) {
                val item = controller.getMediaItemAt(index)
                put(JSONObject()
                    .put("path", item.mediaId)
                    .put("title", item.mediaMetadata.title?.toString().orEmpty())
                    .put("artworkUri", musicArtworkMemoryCache.get(item.mediaId).orEmpty())
                    .put("current", index == controller.currentMediaItemIndex))
            }
        }.toString()
    }
    private fun pushMusicQueueToWeb(){callJs("onNativeMusicQueueChanged",buildMusicQueueJson())}
    private fun applyMusicSleepTimer(minutes:Int){val i=Intent(this,PlayerPlaybackService::class.java).apply{action=PlayerPlaybackService.ACTION_SLEEP_TIMER;putExtra(PlayerPlaybackService.EXTRA_SLEEP_TIMER_MINUTES,minutes.coerceIn(0,240))};runCatching{ContextCompat.startForegroundService(this,i)}.onFailure{Log.w("JET-Music","Sleep timer update failed",it)}}
    override fun onPause() {
        // Background play: the app is leaving the foreground with
        // a session armed — hand the audio off BEFORE the pane
        // WebViews are paused, while the capture JS still runs.
        // (Finishing is excluded: a deliberate exit tears down
        // through onDestroy instead.)
        if (!isFinishing) {
            val session = bgPlaySession
            if (session != null && !session.serviceActive) beginBgHandOff()
        }
        for (pane in browserPanes) pane?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        for (pane in browserPanes) {
            pane?.let { wv ->
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.destroy()
            }
        }
        mediaRefreshHandler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(videoPlaybackStartedReceiver) }
        if (bgReceiverRegistered) runCatching { unregisterReceiver(bgSessionReceiver) }
        bgReceiverRegistered = false
        if (musicVolumeReceiverRegistered) runCatching { unregisterReceiver(musicVolumeReceiver) }
        musicVolumeReceiverRegistered = false
        musicProgressHandler.removeCallbacksAndMessages(null)
        mediaStoreObserver?.let { runCatching { contentResolver.unregisterContentObserver(it) } }
        mediaStoreObserver = null
        musicController?.removeListener(musicPlayerListener)
        musicController = null
        musicControllerFuture?.let { runCatching { MediaController.releaseFuture(it) } }
        musicControllerFuture = null
        super.onDestroy()
    }

    private fun appCompatNightMode(themeMode: String): Int = when (themeMode) {
        PreferencesManager.THEME_DARK, PreferencesManager.THEME_OCEAN -> AppCompatDelegate.MODE_NIGHT_YES
        PreferencesManager.THEME_LIGHT, PreferencesManager.THEME_WARM -> AppCompatDelegate.MODE_NIGHT_NO
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    private fun isSystemDarkMode(): Boolean {
        return (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    private fun isDarkTheme(themeMode: String): Boolean = when (themeMode) {
        PreferencesManager.THEME_DARK, PreferencesManager.THEME_OCEAN -> true
        PreferencesManager.THEME_LIGHT, PreferencesManager.THEME_WARM -> false
        else -> isSystemDarkMode()
    }

    private fun applySystemBarTheme(themeMode: String) {
        val window = window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val isDarkMode = isDarkTheme(themeMode)
        // Match the Android status bar (time, signal, Wi-Fi, battery) to the
        // actual Home/page background in every theme.
        val statusColor = windowBackgroundColor(themeMode)
        // Keep the bottom navigation bar on its existing surface color.
        val navigationColor = when (themeMode) {
            PreferencesManager.THEME_WARM -> "#F4ECE4"
            PreferencesManager.THEME_OCEAN -> "#0D1D2B"
            else -> if (isDarkMode) "#121826" else "#FFFFFF"
        }
        window.statusBarColor = Color.parseColor(statusColor)
        window.navigationBarColor = Color.parseColor(navigationColor)
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
        controller.isAppearanceLightStatusBars = !isDarkMode
        controller.isAppearanceLightNavigationBars = !isDarkMode
    }

    private fun windowBackgroundColor(themeMode: String): String = when (themeMode) {
        PreferencesManager.THEME_WARM -> "#E3D7D1"
        PreferencesManager.THEME_OCEAN -> "#071321"
        else -> if (isDarkTheme(themeMode)) "#080B12" else "#F4F6FB"
    }

    private fun syncDataStorePreferencesToWeb() {
        lifecycleScope.launch {
            val themeMode = preferencesManager.themeModeFlow.first()
            val clipEnabled = preferencesManager.clipboardDetectFlow.first()
            callJs(
                "onNativePreferencesLoaded",
                "${JSONObject.quote(themeMode)}, ${isSystemDarkMode()}, $clipEnabled"
            )
        }
    }

    private fun initializeFallbackEngine() {
        // Initialize the bundled engine without doing network work on the startup path.
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                ensureYtDlpInitialized()
                val engineVersion = runCatching { YoutubeDL.getInstance().version(applicationContext) }.getOrNull().orEmpty()
                nativeDiag("INFO", "ENGINE", "INIT", "OK", "", "yt-dlp $engineVersion ready")
                withContext(Dispatchers.Main) {
                    if (::webView.isInitialized) notifyEngineState()
                }
            } catch (t: Throwable) {
                Log.e("JET", "yt-dlp initialization failed; download fallback will retry on demand", t)
                nativeDiag("ERROR", "ENGINE", "INIT", "FAILED", "", shortDiagError(t))
                ytDlpReady = false
                runCatching { diagnosticRecorder.recordInitFailure("yt-dlp", ytDlpInitStep, "initialization_failed"); diagnosticRecorder.flushPending() }
            }
        }
    }

    private fun scheduleSilentEngineAutoUpdate() {
        // Wait until the intro and initial WebView work have had time to finish.
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing && !isDestroyed) {
                lifecycleScope.launch(Dispatchers.IO) {
                    runSilentEngineAutoUpdateIfDue()
                }
            }
        }, 4_000L)
    }

    private suspend fun runSilentEngineAutoUpdateIfDue() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val lastCheck = engineUpdatePreferences.getLong(engineUpdateTimestampKey, 0L)
        if (lastCheck > 0L && now - lastCheck < engineUpdateCooldownMs) return@withContext

        // If a manual or automatic update is already active, leave this attempt unclaimed.
        if (!engineUpdateInFlight.compareAndSet(false, true)) return@withContext
        try {
            val result = runEngineUpdateBlocking()
            if (result.optBoolean("ok", false)) {
                engineUpdatePreferences.edit().putLong(engineUpdateTimestampKey, System.currentTimeMillis()).commit()
            }
            nativeDiag(
                if (result.optBoolean("ok", false)) "INFO" else "ERROR",
                "ENGINE_UPDATE", "UPDATE_NIGHTLY_AUTO",
                if (result.optBoolean("ok", false)) result.optString("status", "OK") else "FAILED",
                result.optString("code", ""),
                result.optString("error", "")
            )
            // Intentionally discard the result: automatic updates never notify the WebView.
        } catch (error: Exception) {
            // Silent by design. The next automatic attempt is after the cooldown.
            nativeDiag("ERROR", "ENGINE_UPDATE", "UPDATE_NIGHTLY_AUTO", "FAILED", "UNKNOWN", shortDiagError(error))
        } finally {
            engineUpdateInFlight.set(false)
        }
    }

    private fun runEngineUpdateBlocking(): JSONObject {
        return try {
            val result = synchronized(ytDlpEngineLock) {
                ensureYtDlpInitialized()
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    applicationContext,
                    YoutubeDL.UpdateChannel.NIGHTLY
                )
                val version = YoutubeDL.getInstance().version(applicationContext) ?: "Latest"
                (status?.name ?: "DONE") to version
            }
            JSONObject().apply {
                put("ok", true)
                put("code", "NONE")
                put("status", result.first)
                put("version", result.second)
            }
        } catch (error: Exception) {
            val installedVersion = runCatching {
                YoutubeDL.getInstance().version(applicationContext)
            }.getOrNull()
            val engineStillUsable = ytDlpReady && !installedVersion.isNullOrBlank()
            val code = classifyEngineUpdateError(error)
            val reason = shortDiagError(error)
            JSONObject().apply {
                put("ok", false)
                put("code", code)
                put("recoverable", engineStillUsable)
                if (engineStillUsable) put("version", installedVersion)
                put(
                    "error",
                    if (engineStillUsable) {
                        "Engine update failed; keeping the installed engine. " + reason
                    } else {
                        reason.ifBlank { "Engine update failed" }
                    }
                )
            }
        }
    }

    /**
     * Bucket an engine-update failure for the UI dialogs and the
     * diagnostic log: a message mentioning checksums/signatures/
     * verification means the downloaded update could not be trusted;
     * IO failures (unknown host, timeouts, dropped connections) are
     * network problems; anything else is UNKNOWN.
     */
    private fun classifyEngineUpdateError(error: Throwable): String {
        var current: Throwable? = error
        var sawIoFailure = false
        while (current != null) {
            if (current is java.io.IOException) sawIoFailure = true
            val message = (current.message ?: "").lowercase(Locale.US)
            if (message.contains("checksum") || message.contains("sha256") ||
                message.contains("signature") || message.contains("verif")
            ) return "VERIFICATION"
            current = current.cause
        }
        return if (sawIoFailure) "NETWORK" else "UNKNOWN"
    }

    private suspend fun runManualEngineUpdate() = withContext(Dispatchers.IO) {
        // Manual requests queue behind an automatic/manual run instead of racing it.
        while (!engineUpdateInFlight.compareAndSet(false, true)) {
            kotlinx.coroutines.delay(100L)
        }
        try {
            nativeDiag("INFO", "ENGINE_UPDATE", "UPDATE_NIGHTLY", "STARTED", "", "Manual engine update started")
            val result = runEngineUpdateBlocking()
            // The 24h cooldown timestamp is written ONLY after a
            // successful update. Writing it before the attempt (the old
            // behaviour) meant one failed manual update also suppressed
            // the automatic check for a full day.
            if (result.optBoolean("ok", false)) {
                engineUpdatePreferences.edit()
                    .putLong(engineUpdateTimestampKey, System.currentTimeMillis())
                    .commit()
            }
            nativeDiag(
                if (result.optBoolean("ok", false)) "INFO" else "ERROR",
                "ENGINE_UPDATE", "UPDATE_NIGHTLY",
                if (result.optBoolean("ok", false)) result.optString("status", "OK") else "FAILED",
                result.optString("code", ""),
                result.optString("error", "")
            )
            withContext(Dispatchers.Main) {
                callJs("onNativeEngineUpdated", result.toString())
            }
        } finally {
            engineUpdateInFlight.set(false)
        }
    }

    private fun notifyEngineState() {
        // Honest label (v0.9.75): the runtime-updatable engine is yt-dlp.
        // NewPipe Extractor and Media3 are libraries compiled into the
        // app — they change only with app releases, so they are not
        // presented as the updatable engine here.
        val engineVersion = runCatching { YoutubeDL.getInstance().version(applicationContext) }.getOrNull()
        val label = if (engineVersion.isNullOrBlank()) "yt-dlp engine ready" else "yt-dlp $engineVersion"
        callJs("onNativeEngineReady", "true, ${JSONObject.quote(label)}")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val tab = intent.getStringExtra(DownloadNotificationService.EXTRA_OPEN_TAB).orEmpty()
        if (tab.isNotBlank() && ::webView.isInitialized) {
            webView.post {
                webView.evaluateJavascript(
                    "if (window.onNativeNotificationOpen) window.onNativeNotificationOpen(${JSONObject.quote(tab)});",
                    null
                )
            }
        }
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        for (pane in browserPanes) pane?.onResume()
        // Background play: returning to the armed pane while the
        // service owns playback hands it back to the page; coming
        // back before a hand-off landed cancels it instead.
        bgPlaySession?.let { session ->
            if (session.serviceActive && pagerPage == session.paneIndex) {
                beginBgHandBack()
            } else if (session.handoffInFlight && !session.serviceActive) {
                session.handoffInFlight = false
            }
        }
        // Re-apply the selected theme to Android's native status bar
        // (time, signal, Wi-Fi and battery) whenever the app returns.
        lifecycleScope.launch {
            val mode = preferencesManager.themeModeFlow.first()
            applySystemBarTheme(mode)
            window.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(Color.parseColor(windowBackgroundColor(mode)))
            )
        }
        if (::webView.isInitialized) {
            webView.postDelayed({
                dispatchClipboardUrlToWebView()
                if (hasVideoReadPermission() || hasAudioReadPermission()) {
                    webView.evaluateJavascript("if (window.onNativeAppResumed) window.onNativeAppResumed();", null)
                }
            }, 350)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        lifecycleScope.launch {
            val mode = preferencesManager.themeModeFlow.first()
            val dark = isDarkTheme(mode)
            applySystemBarTheme(mode)
            applyChromeTheme(dark)
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.parseColor(windowBackgroundColor(mode))))
            if (::webView.isInitialized) {
                syncDataStorePreferencesToWeb()
                webView.evaluateJavascript("if (window.onNativeSystemThemeChanged) window.onNativeSystemThemeChanged($dark);", null)
            }
        }
    }

    private fun registerMediaStoreObserver() {
        if (mediaStoreObserver != null) return
        mediaStoreObserver = object : android.database.ContentObserver(mediaRefreshHandler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                super.onChange(selfChange, uri)
                mediaRefreshHandler.removeCallbacks(mediaRefreshRunnable)
                mediaRefreshHandler.postDelayed(mediaRefreshRunnable, 900L)
            }
        }
        runCatching {
            contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, mediaStoreObserver!!)
            contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, mediaStoreObserver!!)
        }.onFailure { Log.w("JET-Library", "MediaStore observer registration failed", it) }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!sharedText.isNullOrEmpty()) {
                val extracted = extractFirstUrl(sharedText) ?: sharedText
                if (::webView.isInitialized && webView.url != null) {
                    // A system share is never an audio-hint hand-off:
                    // clear the flag first (same batch order as
                    // deliverBrowserDownload) so it cannot leak in.
                    webView.post {
                        if (::webView.isInitialized && !isFinishing && !isDestroyed) {
                            webView.evaluateJavascript("window.__jetAudioHint = false", null)
                        }
                    }
                    callJs("onNativeSharedUrl", JSONObject.quote(extracted))
                } else {
                    pendingSharedUrl = extracted
                    pendingAudioHint = false
                }
            }
        }
    }

    private fun dispatchClipboardUrlToWebView() {
        // Item 2 (v0.9.74): the auto-detect setting gates the whole
        // auto path. (The manual Paste button is a separate, explicit
        // user action and keeps working either way.)
        if (!clipboardDetectEnabled) return
        try {
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            val rawText = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            val matchedUrl = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE).find(rawText)?.value ?: return
            if (matchedUrl == lastDeliveredClipboardUrl) return

            val quoted = org.json.JSONObject.quote(matchedUrl)
            val js = """
                (function(u){
                  if (typeof window.onNativeClipboardUrl === 'function') { window.onNativeClipboardUrl(u); return 'DELIVERED'; }
                  if (typeof window.onClipboardLinkDetected === 'function') { window.onClipboardLinkDetected(u); return 'DELIVERED'; }
                  if (typeof window.handleClipboardUrl === 'function') { window.handleClipboardUrl(u); return 'DELIVERED'; }
                  return 'NOT_READY';
                })($quoted);
            """.trimIndent()
            webView.evaluateJavascript(js) { res ->
                if (res != null && res.contains("DELIVERED")) {
                    lastDeliveredClipboardUrl = matchedUrl
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isFinishing && ::webView.isInitialized) {
            webView.postDelayed({ dispatchClipboardUrlToWebView() }, 250L)
            webView.postDelayed({ dispatchClipboardUrlToWebView() }, 900L)
        }
    }

    private fun extractFirstUrl(text: String): String? {
        val regex = Regex(
            "(?i)(https?://)?(?:www\\.|m\\.|music\\.)?(?:youtube\\.com|youtu\\.be|facebook\\.com|fb\\.watch|instagram\\.com|tiktok\\.com)/[^\\s<>\\\"']+"
        )
        val match = regex.find(text)?.value ?: return null
        val cleanUrl = match.trimEnd('.', ',', ';', ')', ']', '}')
        return if (cleanUrl.startsWith("http://", true) || cleanUrl.startsWith("https://", true)) {
            cleanUrl
        } else {
            "https://$cleanUrl"
        }
    }

    private fun callJs(fnName: String, rawArgs: String) {
        if (!::webView.isInitialized) return
        val functionName = JSONObject.quote(fnName)
        // Queue callbacks when the WebView has not installed the JS handler yet.
        // Arguments remain JavaScript expressions generated by trusted native callers.
        val script = """
            (function() {
                var name = $functionName;
                var args = [$rawArgs];
                if (typeof window[name] === 'function') {
                    window[name].apply(window, args);
                } else {
                    window.__jetPendingNativeCalls = window.__jetPendingNativeCalls || [];
                    window.__jetPendingNativeCalls.push({ name: name, args: args });
                    console.warn('[JET-Library] Queued native callback:', name);
                }
            })();
        """.trimIndent()
        webView.post {
            if (::webView.isInitialized && !isFinishing && !isDestroyed) {
                webView.evaluateJavascript(script, null)
            }
        }
    }

    // ================= In-app pager + browser panes =================

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun computeChromeColors(dark: Boolean) {
        if (dark) {
            chromeBg = Color.parseColor("#0F172A")
            chromeText = Color.parseColor("#F8FAFC")
            chromeMuted = Color.parseColor("#94A3B8")
            chromeAccent = Color.parseColor("#60A5FA")
            chromeDividerColor = Color.parseColor("#1E293B")
        } else {
            chromeBg = Color.WHITE
            chromeText = Color.parseColor("#0F172A")
            chromeMuted = Color.parseColor("#64748B")
            chromeAccent = Color.parseColor("#2563EB")
            chromeDividerColor = Color.parseColor("#E2E8F0")
        }
    }

    private fun hexColorString(color: Int): String =
        String.format(Locale.US, "#%06X", 0xFFFFFF and color)

    /** Item 5 (v0.9.77): read the persisted theme bar colours, if any. */
    private fun loadCustomChromeColors() {
        runCatching {
            val prefs = getSharedPreferences(CHROME_COLORS_PREFS, Context.MODE_PRIVATE)
            val keys = arrayOf("bg", "text", "muted", "accent", "divider")
            val values = IntArray(keys.size)
            for (i in keys.indices) {
                val raw = prefs.getString(keys[i], null) ?: return
                values[i] = Color.parseColor(raw.trim())
            }
            customChromeColors = values
        }
    }

    /**
     * Item 5 (v0.9.77): when the app theme has pushed its own bar
     * colours, they win over the generic light/dark palette that
     * [computeChromeColors] just produced.
     */
    private fun applyCustomChromeColors() {
        val custom = customChromeColors ?: return
        chromeBg = custom[0]
        chromeText = custom[1]
        chromeMuted = custom[2]
        chromeAccent = custom[3]
        chromeDividerColor = custom[4]
    }

    /** Re-apply the current light/dark palette to all native chrome. */
    private fun applyChromeTheme(dark: Boolean) {
        browserDarkTheme = dark
        computeChromeColors(dark)
        applyCustomChromeColors()
        if (!::chromeRoot.isInitialized) return
        chromeRoot.setBackgroundColor(chromeBg)
        chromeTabBar.setBackgroundColor(chromeBg)
        if (::pagerTabIndicator.isInitialized) pagerTabIndicator.setBackgroundColor(chromeAccent)
        chromeBottomNav.setBackgroundColor(chromeBg)
        if (::pagerView.isInitialized) pagerView.setBackgroundColor(chromeBg)
        for (divider in chromeDividers) divider.setBackgroundColor(chromeDividerColor)
        if (::browserProgressBar.isInitialized) {
            runCatching { browserProgressBar.progressDrawable?.setTint(chromeAccent) }
        }
        for (i in 1..3) {
            browserPlaceholders[i]?.setBackgroundColor(chromeBg)
            browserPanes[i]?.let { wv ->
                wv.setBackgroundColor(chromeBg)
                applyBrowserTheme(wv)
            }
            browserPullRefresh[i]?.refreshColors()
        }
        // Item 9: if the MORE pane is sitting on its start page,
        // reload it so the page picks up the new theme.
        browserPanes[PAGER_TAB_MORE]?.let { wv ->
            val current = wv.url.orEmpty()
            if (current.startsWith("file:///android_asset/more-start.html")) {
                val themed = moreStartUrl()
                if (current != themed) wv.loadUrl(themed)
            }
        }
        setActivePagerTab(highlightedPagerTab)
        updateBottomNavHighlight()
    }

    private fun chromeDivider(): View {
        val divider = View(this).apply {
            setBackgroundColor(chromeDividerColor)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        }
        chromeDividers.add(divider)
        return divider
    }

    /**
     * The shared top tab row: four equal text tabs styled after the
     * app's old Home tab bar (muted labels, active tab in accent).
     * Item 8 (v0.9.74): the underline is a SINGLE sliding indicator
     * that translates continuously with the pager's scroll position
     * (drag and settle alike) instead of jumping between tabs when
     * a page settles. SEARCH is pane 0; MORE goes to pane 3.
     */
    private fun buildPagerTabBar(): FrameLayout {
        val bar = FrameLayout(this).apply {
            setBackgroundColor(chromeBg)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(42)
            )
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val labels = listOf("SEARCH", "YOUTUBE", "YT MUSIC", "MORE")
        labels.forEachIndexed { index, label ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                setOnClickListener { onPagerTabClicked(index, this) }
            }
            val text = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 12f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                letterSpacing = 0.06f
                setTextColor(chromeMuted)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            pagerTabLabels.add(text)
            cell.addView(text)
            row.addView(cell)
        }
        bar.addView(row)
        pagerTabIndicator = View(this).apply {
            setBackgroundColor(chromeAccent)
            layoutParams = FrameLayout.LayoutParams(0, dp(3), Gravity.BOTTOM or Gravity.START)
        }
        bar.addView(pagerTabIndicator)
        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateTabIndicator(lastPagerScrollPosition)
        }
        return bar
    }

    /** Item 8: slide the tab underline to a fractional pager position. */
    private fun updateTabIndicator(position: Float) {
        lastPagerScrollPosition = position
        if (!::chromeTabBar.isInitialized || !::pagerTabIndicator.isInitialized) return
        val barWidth = chromeTabBar.width
        if (barWidth <= 0) return
        val cellWidth = barWidth / 4
        val lp = pagerTabIndicator.layoutParams
        if (lp.width != cellWidth) {
            lp.width = cellWidth
            pagerTabIndicator.layoutParams = lp
        }
        pagerTabIndicator.translationX = position.coerceIn(0f, 3f) * cellWidth
    }

    private fun setActivePagerTab(index: Int) {
        highlightedPagerTab = index
        pagerTabLabels.forEachIndexed { i, label ->
            label.setTextColor(if (i == index) chromeAccent else chromeMuted)
        }
    }

    private fun onPagerTabClicked(index: Int, anchor: View) {
        when (index) {
            PAGER_TAB_SEARCH -> {
                pagerView.goToPage(0, animate = true)
                callJs("onNativeBrowserSearchRequested", "")
            }
            PAGER_TAB_YOUTUBE -> {
                ensureBrowserPane(PAGER_TAB_YOUTUBE)
                pagerView.goToPage(PAGER_TAB_YOUTUBE, animate = true)
            }
            PAGER_TAB_YT_MUSIC -> {
                ensureBrowserPane(PAGER_TAB_YT_MUSIC)
                pagerView.goToPage(PAGER_TAB_YT_MUSIC, animate = true)
            }
            PAGER_TAB_MORE -> {
                // Item 9 (v0.9.74): MORE is a real pane with a
                // start page, not a popup menu. Tapping MORE while
                // already on the pane returns it to the start page.
                val pane = ensureBrowserPane(PAGER_TAB_MORE)
                if (pagerPage == PAGER_TAB_MORE) {
                    val start = moreStartUrl()
                    if (pane != null && pane.url != start) pane.loadUrl(start)
                } else {
                    pagerView.goToPage(PAGER_TAB_MORE, animate = true)
                }
            }
        }
    }

    /**
     * Item 9: the MORE pane's local start page (a bundled asset,
     * themed via a query parameter so it matches the app chrome).
     */
    private fun moreStartUrl(): String =
        "file:///android_asset/more-start.html?theme=" + if (browserDarkTheme) "dark" else "light"

    /**
     * JET's bottom navigation, replicating the main UI's old in-page
     * bar (60x32dp pill behind the icon, rgba(59,130,246,0.22) when
     * active, solid icon + bold primary-colored label when active).
     */
    private fun buildPagerBottomNav(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(chromeBg)
            setPadding(0, dp(6), 0, dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(66)
            )
        }
        addBottomNavItem(bar, R.drawable.ic_nav_home, R.drawable.ic_nav_home_solid, "Home", "home")
        addBottomNavItem(bar, R.drawable.ic_nav_download, R.drawable.ic_nav_download_solid, "Downloads", "downloads")
        addBottomNavItem(bar, R.drawable.ic_nav_library, R.drawable.ic_nav_library_solid, "Library", "library")
        addBottomNavItem(bar, R.drawable.ic_nav_settings, R.drawable.ic_nav_settings_solid, "Settings", "settings")
        return bar
    }

    private fun addBottomNavItem(
        bar: LinearLayout,
        iconRes: Int,
        solidIconRes: Int,
        label: String,
        screen: String
    ) {
        val pillDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(Color.TRANSPARENT)
        }
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            isClickable = true
            contentDescription = label
            setOnClickListener { onBottomNavItemClicked(screen) }
        }
        val pill = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(32))
            background = pillDrawable
        }
        val icon = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            setImageResource(iconRes)
            setColorFilter(chromeMuted)
        }
        pill.addView(icon)
        val text = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(chromeMuted)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        }
        cell.addView(pill)
        cell.addView(text)
        bar.addView(cell)
        bottomNavItemViews.add(
            BottomNavItemViews(screen, iconRes, solidIconRes, pillDrawable, icon, text, text.typeface)
        )
    }

    /**
     * Bottom-nav highlight: while the pager is away from pane 0, Home
     * stays highlighted (as the retired browser's bar did); on pane 0
     * the highlight follows the UI WebView's current screen.
     */
    private fun updateBottomNavHighlight() {
        if (bottomNavItemViews.isEmpty()) return
        val activeScreen = if (pagerPage != 0) "home" else uiScreen
        for (item in bottomNavItemViews) {
            val active = item.screen == activeScreen
            val color = if (active) chromeText else chromeMuted
            item.pillDrawable.setColor(
                // Item 5 (v0.9.77): the active pill is a soft wash of
                // the CURRENT accent (was a hard-coded blue that
                // clashed with the warm/ocean themes).
                if (active) Color.argb(
                    56,
                    Color.red(chromeAccent),
                    Color.green(chromeAccent),
                    Color.blue(chromeAccent)
                ) else Color.TRANSPARENT
            )
            item.icon.setImageResource(
                if (active && item.solidIconRes != 0) item.solidIconRes else item.iconRes
            )
            val size = dp(if (active) 22 else 20)
            val lp = item.icon.layoutParams as? FrameLayout.LayoutParams
            if (lp != null && lp.width != size) {
                lp.width = size
                lp.height = size
                item.icon.layoutParams = lp
            }
            item.icon.setColorFilter(color)
            item.label.setTextColor(color)
            item.label.setTypeface(
                item.baseTypeface,
                if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
            )
        }
    }

    /**
     * The single place that decides chrome visibility, combining the
     * two signals:
     *  - chromeModalHidden: the splash, a bottom sheet, a modal, the
     *    feedback screen, the music player or the mx menu is up inside
     *    the UI WebView. Both bars hide completely (GONE, not just
     *    covered) so the pager/WebView expands to full height and the
     *    layer gets the whole screen, as in the pre-pager design.
     *  - uiScreen: the top tab bar is Home/pager navigation, so it
     *    only exists on the Home screen; Downloads, Library and
     *    Settings get the full height under just the bottom nav. The
     *    bottom nav is unaffected by the screen rule — it is always
     *    there to navigate back (and the pager is locked off-Home, so
     *    hiding the tab bar there cannot strand the user).
     * The progress bar belongs to the tab bar: it hides with it, and
     * otherwise keeps its permanent-slot behaviour (INVISIBLE on pane
     * 0 / when idle; the browser panes' load callbacks own
     * VISIBLE/INVISIBLE while a page loads). Plain GONE/VISIBLE, no
     * animation — screen switches already relayout the WebView.
     */
    private fun updateChromeVisibility() {
        if (!::chromeTabBar.isInitialized || !::chromeBottomNav.isInitialized) return
        val tabBarVisible = !chromeModalHidden && uiScreen == "home"
        chromeTabBar.visibility = if (tabBarVisible) View.VISIBLE else View.GONE
        if (::chromeTabDivider.isInitialized) {
            chromeTabDivider.visibility = chromeTabBar.visibility
        }
        if (::browserProgressBar.isInitialized) {
            when {
                !tabBarVisible -> browserProgressBar.visibility = View.GONE
                pagerPage == 0 -> browserProgressBar.visibility = View.INVISIBLE
                browserProgressBar.visibility == View.GONE ->
                    browserProgressBar.visibility = View.INVISIBLE
            }
        }
        chromeBottomNav.visibility = if (!chromeModalHidden) View.VISIBLE else View.GONE
        if (::chromeBottomDivider.isInitialized) {
            chromeBottomDivider.visibility = chromeBottomNav.visibility
        }
    }

    /**
     * The browser panes' load callbacks set the progress bar's
     * visibility directly; while the chrome is supposed to be hidden
     * (modal up, or a non-Home screen) they must not resurrect it as a
     * lone strip at the top of the screen.
     */
    private fun gateProgressBarVisibility() {
        if (!::browserProgressBar.isInitialized) return
        if (chromeModalHidden || uiScreen != "home") {
            browserProgressBar.visibility = View.GONE
        }
    }

    private fun onBottomNavItemClicked(screen: String) {
        if (::pagerView.isInitialized && pagerPage != 0) {
            pagerView.goToPage(0, animate = true)
        }
        // Reuses the established callback: the page switches its own
        // screen (switchScreen) in response.
        callJs("onNativeBrowserNavigate", JSONObject.quote(screen))
    }

    private fun onPagerPageSelected(page: Int) {
        pagerPage = page
        // Item 3 (v0.9.77): a settled pane means any in-page gesture
        // is over — drop any browser seek-drag pager locks so a lost
        // pointerup can never leave the pager stuck locked.
        if (browserGestureLocks.isNotEmpty()) {
            browserGestureLocks.clear()
            applyPagerLock()
        }
        if (page != lastSettledPagerPage) {
            // A pane change must be keyboard-neutral. The window is
            // adjustResize, so any soft-keyboard show/hide resizes the
            // whole chrome column and visibly rides the bottom nav up
            // or down. If the outgoing pane had the keyboard up (e.g.
            // YouTube's search), an untouched IME session would stay
            // bound to the now off-screen WebView and close at some
            // later, unrelated tap — dropping the nav then instead.
            // Settle every pane change with the keyboard dismissed so
            // the bottom nav never moves as a side effect of leaving
            // or entering a pane.
            dismissKeyboardOnPaneChange(lastSettledPagerPage)
            // Same settle point: silence the outgoing pane's page
            // media, or run the background-play hand-off/hand-back.
            handlePaneMediaOnSettle(lastSettledPagerPage, page)
            lastSettledPagerPage = page
        }
        if (page != 0) ensureBrowserPane(page)
        // Re-run the chrome decision for the newly settled pane (on
        // pane 0 this also parks the progress bar back to its idle
        // INVISIBLE slot, or GONE while the chrome is hidden).
        updateChromeVisibility()
        updateBottomNavHighlight()
    }

    /** Drop the outgoing pane's input focus and hide the soft keyboard. */
    private fun dismissKeyboardOnPaneChange(fromPage: Int) {
        val outgoing: View? = when (fromPage) {
            0 -> if (::webView.isInitialized) webView else null
            else -> browserPanes.getOrNull(fromPage)
        }
        outgoing?.clearFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val token = outgoing?.windowToken ?: window.decorView.windowToken
        imm?.hideSoftInputFromWindow(token, 0)
    }

    /** JS interface exposed ONLY in the browser panes' WebViews. */
    private inner class BrowserDownloadInterface(private val paneIndex: Int) {
        @JavascriptInterface
        fun download(url: String) {
            val target = url.trim()
            if (target.isEmpty()) return
            runOnUiThread { deliverBrowserDownload(target, audioHint = false) }
        }

        @JavascriptInterface
        fun downloadAudio(url: String) {
            val target = url.trim()
            if (target.isEmpty()) return
            runOnUiThread { deliverBrowserDownload(target, audioHint = true) }
        }

        /** Headphone toggle ON: arm background play for this video. */
        @JavascriptInterface
        fun bgArm(url: String, title: String) {
            val target = url.trim()
            if (target.isEmpty()) return
            runOnUiThread { armBgPlay(paneIndex, target, title.trim()) }
        }

        /** Headphone toggle OFF: end the background-play session. */
        @JavascriptInterface
        fun bgDisarm() {
            runOnUiThread { disarmBgPlay() }
        }

        /** The armed pane SPA-navigated to a different video. */
        @JavascriptInterface
        fun bgRearm(url: String, title: String) {
            val target = url.trim()
            if (target.isEmpty()) return
            runOnUiThread { rearmBgPlay(paneIndex, target, title.trim()) }
        }

        /**
         * Synchronous armed-state probe for the injected script
         * (re-lights the headphone after a page reload). Reads only
         * volatile in-memory state, so it is safe on the bridge
         * thread.
         */
        @JavascriptInterface
        fun bgIsArmed(url: String): Boolean {
            val session = bgPlaySession ?: return false
            if (session.paneIndex != paneIndex) return false
            val a = youtubeVideoId(session.pageUrl)
            val b = youtubeVideoId(url.trim())
            return a != null && a == b
        }

        /**
         * Item 2 (v0.9.77): the injected script's one-way ready
         * signal — the first decorate pass after a load has applied
         * the hiding CSS and the page has real content. It may ONLY
         * hide this pane's skeleton (showing stays onPageStarted-
         * only), so it can never reintroduce the v0.9.74 scroll
         * flash.
         */
        @JavascriptInterface
        fun paneReady() {
            runOnUiThread { browserPullRefresh[paneIndex]?.onPaneReady() }
        }

        /**
         * Item 3 (v0.9.77): the injected script holds the pager
         * locked while a pointer is down on a player seek control,
         * so the pager's horizontal-gesture interception cannot
         * starve the seek drag. Released on pointerup/cancel/blur;
         * also cleared natively whenever a pane settles.
         */
        @JavascriptInterface
        fun setPagerLock(locked: Boolean) {
            runOnUiThread {
                if (locked) browserGestureLocks.add(paneIndex) else browserGestureLocks.remove(paneIndex)
                applyPagerLock()
                // If a steal beat the bridge and the pager is left
                // mid-drag, settle it back instead of leaving the
                // neighbouring pane peeking in.
                if (locked && ::pagerView.isInitialized) pagerView.settleToNearestPage()
            }
        }
    }

    /**
     * A download tap inside a browser pane lands exactly where a
     * system share used to: pane 0 comes forward and the UI WebView
     * receives onNativeSharedUrl (which opens the format sheet).
     * The watch row's Download MP3 button steers that hand-off with
     * a one-shot flag, set in the same batch, flag first, so the
     * sheet flow reads it before rendering: window.__jetAudioHint
     * makes the sheet preselect the first music option. Plain
     * downloads clear the flag so it cannot leak into a later sheet.
     */
    private fun deliverBrowserDownload(rawUrl: String, audioHint: Boolean = false) {
        val target = rawUrl.trim()
        if (target.isEmpty()) return
        val extracted = extractFirstUrl(target) ?: target
        if (::pagerView.isInitialized) pagerView.goToPage(0, animate = true)
        if (::webView.isInitialized && webView.url != null) {
            // Flag first, hand-off second: both runnables post to
            // the same WebView queue, so they run in this order.
            webView.post {
                if (::webView.isInitialized && !isFinishing && !isDestroyed) {
                    webView.evaluateJavascript(
                        "window.__jetAudioHint = " + if (audioHint) "true" else "false",
                        null
                    )
                }
            }
            callJs("onNativeSharedUrl", JSONObject.quote(extracted))
        } else {
            pendingSharedUrl = extracted
            pendingAudioHint = audioHint
        }
    }

    private fun youtubeVideoId(url: String): String? {
        val match = Regex("[?&]v=([\\w-]{6,})").find(url)
            ?: Regex("youtu\\.be/([\\w-]{6,})").find(url)
            ?: Regex("/shorts/([\\w-]{6,})").find(url)
        return match?.groupValues?.get(1)
    }

    // ---- Background play: arm / disarm / hand-off / hand-back ----

    private val PAUSE_ALL_MEDIA_JS =
        "(function(){try{document.querySelectorAll('video,audio').forEach(function(m){try{m.pause();}catch(e){}});}catch(e){}})()"

    private val BG_CAPTURE_JS = """
(function(){try{
var v=document.querySelector('#movie_player video, ytmusic-player video, video');
var out={url:location.href,title:'',pos:0,playing:false,found:false};
if(v){out.found=true;out.pos=Math.round((v.currentTime||0)*1000);out.playing=!v.paused&&!v.ended;}
var h=document.querySelector('yt-video-metadata-view-model h2, ytm-slim-video-metadata-section-renderer h2, h1');
if(h&&h.textContent)out.title=h.textContent.trim();
if(!out.title)out.title=document.title||'';
return JSON.stringify(out);
}catch(e){return JSON.stringify({found:false,pos:0,playing:false,url:location.href,title:''});}})()
""".trimIndent()

    private val BG_TOGGLE_PAGE_JS = """
(function(){try{
var v=document.querySelector('#movie_player video, ytmusic-player video, video');
if(!v)return false;
if(v.paused||v.ended){var p=null;try{p=v.play();}catch(e){} if(p&&p.catch)p.catch(function(){});return true;}
v.pause();return false;
}catch(e){return false;}})()
""".trimIndent()

    private fun sendBgServiceIntent(
        action: String,
        title: String? = null,
        pageUrl: String? = null,
        pagePlaying: Boolean? = null
    ) {
        val intent = Intent(this, PlayerPlaybackService::class.java).apply {
            this.action = action
            if (title != null) putExtra(PlayerPlaybackService.EXTRA_TITLE, title)
            if (pageUrl != null) putExtra(PlayerPlaybackService.EXTRA_PATH, pageUrl)
            if (pagePlaying != null) putExtra(PlayerPlaybackService.EXTRA_PLAY_WHEN_READY, pagePlaying)
        }
        runCatching { ContextCompat.startForegroundService(this, intent) }
            .onFailure { Log.w("JET-Music", "BG service intent $action failed", it) }
    }

    private fun armBgPlay(paneIndex: Int, url: String, title: String) {
        val existing = bgPlaySession
        if (existing != null && existing.paneIndex == paneIndex &&
            youtubeVideoId(existing.pageUrl) == youtubeVideoId(url)
        ) {
            // Same video re-armed (row re-render): refresh the title
            // only — the session and its notification already exist.
            if (title.isNotBlank()) existing.title = title
            return
        }
        if (existing != null) disarmBgPlay()
        val session = BgPlaySession(paneIndex, url, title)
        bgPlaySession = session
        sendBgServiceIntent(
            PlayerPlaybackService.ACTION_BG_SESSION_BEGIN,
            title = title, pageUrl = url, pagePlaying = true
        )
        connectMusicController()
    }

    private fun disarmBgPlay() {
        val session = bgPlaySession ?: return
        bgPlaySession = null
        if (session.serviceActive || session.handoffInFlight) {
            // The service is playing (or about to play) the stream:
            // a full stop ends playback AND the session together.
            // Its SESSION_ENDED broadcast then finds no local
            // session and is ignored.
            sendBgServiceIntent(PlayerPlaybackService.ACTION_STOP_PLAYBACK)
        } else {
            sendBgServiceIntent(PlayerPlaybackService.ACTION_BG_SESSION_END)
        }
    }

    /** The armed pane navigated to a different video: follow it. */
    private fun rearmBgPlay(paneIndex: Int, url: String, title: String) {
        val session = bgPlaySession ?: return
        if (session.paneIndex != paneIndex) return
        if (youtubeVideoId(session.pageUrl) == youtubeVideoId(url)) {
            if (title.isNotBlank()) session.title = title
            return
        }
        session.pageUrl = url
        if (title.isNotBlank()) session.title = title
        session.pagePlaying = true
        if (session.serviceActive) {
            // The service is playing the OLD video's stream: stop
            // that playback but keep the session (and notification)
            // armed for the new video.
            session.serviceActive = false
            sendBgServiceIntent(PlayerPlaybackService.ACTION_BG_HANDBACK)
        }
        sendBgServiceIntent(
            PlayerPlaybackService.ACTION_BG_SESSION_BEGIN,
            title = session.title, pageUrl = url, pagePlaying = true
        )
    }

    /** Notification Stop pressed: the service already tore down. */
    private fun onBgSessionEndedFromService() {
        val session = bgPlaySession ?: return
        bgPlaySession = null
        val wv = browserPanes.getOrNull(session.paneIndex) ?: return
        wv.evaluateJavascript("if (window.__jetBgSync) window.__jetBgSync(false);", null)
    }

    /**
     * Notification Play/Pause pressed while the PAGE owns playback
     * (the service forwarded the request): toggle the page video
     * and report the new state back so the notification icon and
     * label stay truthful.
     */
    private fun handleBgToggleRequest() {
        val session = bgPlaySession ?: return
        if (session.serviceActive) {
            connectMusicController()
            musicController?.let { if (it.isPlaying) it.pause() else it.play() }
            return
        }
        val wv = browserPanes.getOrNull(session.paneIndex) ?: return
        wv.evaluateJavascript(BG_TOGGLE_PAGE_JS) { result ->
            if (bgPlaySession === session) {
                val playing = result == "true"
                session.pagePlaying = playing
                sendBgServiceIntent(
                    PlayerPlaybackService.ACTION_BG_PAGE_STATE,
                    pagePlaying = playing
                )
            }
        }
    }

    /** Item 3: silence a browser pane's page media. */
    private fun pauseAllPaneMedia(paneIndex: Int) {
        val wv = browserPanes.getOrNull(paneIndex) ?: return
        wv.evaluateJavascript(PAUSE_ALL_MEDIA_JS, null)
    }

    /**
     * Settled pane change (Items 3 + 5): leaving a browser pane
     * pauses its page media — unless background play is armed for
     * that pane, in which case the hand-off runs instead. Settling
     * back onto the armed pane while the service owns playback
     * hands playback back to the page. No auto-resume otherwise.
     */
    private fun handlePaneMediaOnSettle(fromPage: Int, toPage: Int) {
        if (fromPage in 1..3 && fromPage != toPage) {
            val session = bgPlaySession
            if (session != null && session.paneIndex == fromPage && !session.serviceActive) {
                beginBgHandOff()
            } else if (session == null || session.paneIndex != fromPage) {
                pauseAllPaneMedia(fromPage)
            }
            // serviceActive for the outgoing pane: its page copy
            // was already paused at hand-off time.
        }
        if (toPage in 1..3) {
            val session = bgPlaySession
            if (session != null && session.paneIndex == toPage && session.serviceActive) {
                beginBgHandBack()
            }
        }
    }

    private fun parseBgCapture(result: String?): JSONObject? {
        if (result.isNullOrBlank() || result == "null") return null
        val inner = runCatching {
            org.json.JSONTokener(result).nextValue() as? String
        }.getOrNull() ?: return null
        return runCatching { JSONObject(inner) }.getOrNull()
    }

    /**
     * Hand-off: capture the page video's position/state, silence
     * the page copy, resolve the audio stream natively and continue
     * in the music service from the same position.
     */
    private fun beginBgHandOff() {
        val session = bgPlaySession ?: return
        if (session.serviceActive || session.handoffInFlight) return
        val wv = browserPanes.getOrNull(session.paneIndex) ?: return
        session.handoffInFlight = true
        wv.evaluateJavascript(BG_CAPTURE_JS) { result ->
            if (bgPlaySession !== session || !session.handoffInFlight) return@evaluateJavascript
            val capture = parseBgCapture(result)
            val posMs = capture?.optLong("pos", 0L) ?: 0L
            val playing = capture?.optBoolean("playing", session.pagePlaying) ?: session.pagePlaying
            val capUrl = capture?.optString("url")?.takeIf { it.isNotBlank() } ?: session.pageUrl
            val capTitle = capture?.optString("title")?.takeIf { it.isNotBlank() } ?: session.title
            if (youtubeVideoId(capUrl) != youtubeVideoId(session.pageUrl)) {
                session.pageUrl = capUrl
            }
            session.title = capTitle
            session.pagePlaying = playing
            pauseAllPaneMedia(session.paneIndex)
            startBgStreamPlayback(session, session.pageUrl, capTitle, posMs, playing)
        }
    }

    /**
     * Hand-back: stop the service's stream (the session and its
     * notification stay alive), seek the page video to the
     * service's position and resume it if it was playing.
     */
    private fun beginBgHandBack() {
        val session = bgPlaySession ?: return
        if (!session.serviceActive) return
        session.serviceActive = false
        val state = PlayerPlaybackService.bgHandbackState()
        val posMs = state?.first ?: 0L
        val wasPlaying = state?.second ?: session.pagePlaying
        session.pagePlaying = wasPlaying
        sendBgServiceIntent(PlayerPlaybackService.ACTION_BG_HANDBACK)
        val wv = browserPanes.getOrNull(session.paneIndex) ?: return
        val js = "(function(){try{var v=document.querySelector('#movie_player video, ytmusic-player video, video');if(!v)return;" +
            "try{v.currentTime=" + (posMs / 1000.0) + ";}catch(e){}" +
            (if (wasPlaying) "var p=null;try{p=v.play();}catch(e){} if(p&&p.catch)p.catch(function(){});"
            else "try{v.pause();}catch(e){}") +
            "}catch(e){}})()"
        wv.evaluateJavascript(js, null)
    }

    /** Resolve the page's best audio stream URL (NewPipe, as downloads do). */
    private suspend fun resolveAudioStreamUrl(pageUrl: String): String {
        val info = getOrFetchStreamInfo(pageUrl)
        val audio = info.audioStreams
            .filter { it.isUrl && it.format?.suffix.equals("m4a", ignoreCase = true) }
            .maxByOrNull { it.averageBitrate }
            ?: info.audioStreams
                .filter { it.isUrl && !it.url.isNullOrBlank() }
                .maxByOrNull { it.averageBitrate }
            ?: throw IllegalStateException("No playable audio stream found")
        return audio.url ?: throw IllegalStateException("Audio stream URL missing")
    }

    /**
     * Continue the armed session's video in the music service from
     * the captured page position. Runs the resolution on IO; if the
     * session was disarmed / handed back / cancelled meanwhile, the
     * start is dropped. Failures surface a toast and leave the
     * session armed (the user can toggle off and retry).
     */
    private fun startBgStreamPlayback(
        session: BgPlaySession,
        pageUrl: String,
        title: String,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        val target = pageUrl.trim()
        if (!target.startsWith("http://") && !target.startsWith("https://")) {
            session.handoffInFlight = false
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val streamUrl = resolveAudioStreamUrl(target)
                val trackTitle = title.ifBlank { "YouTube audio" }
                val payload = JSONArray().apply {
                    put(JSONObject().put("path", streamUrl).put("title", trackTitle))
                }.toString()
                withContext(Dispatchers.Main) {
                    if (bgPlaySession !== session || !session.handoffInFlight) return@withContext
                    session.handoffInFlight = false
                    session.serviceActive = true
                    musicSourceLabel = "YouTube"
                    val intent = Intent(this@MainActivity, PlayerPlaybackService::class.java).apply {
                        action = PlayerPlaybackService.ACTION_SET_QUEUE
                        putExtra(PlayerPlaybackService.EXTRA_QUEUE_JSON, payload)
                        putExtra(PlayerPlaybackService.EXTRA_SELECTED_PATH, streamUrl)
                        putExtra(PlayerPlaybackService.EXTRA_SOURCE, musicSourceLabel)
                        putExtra(PlayerPlaybackService.EXTRA_START_POSITION, startPositionMs)
                        putExtra(PlayerPlaybackService.EXTRA_PLAY_WHEN_READY, playWhenReady)
                        putExtra(PlayerPlaybackService.EXTRA_BG_SESSION, true)
                        putExtra(PlayerPlaybackService.EXTRA_TITLE, trackTitle)
                    }
                    try {
                        ContextCompat.startForegroundService(this@MainActivity, intent)
                        connectMusicController()
                    } catch (e: Exception) {
                        session.serviceActive = false
                        Log.e("JET-Music", "BG stream service start failed", e)
                        callJs("onNativeMusicError", JSONObject.quote(e.message ?: "Unable to start background playback"))
                    }
                }
            } catch (e: Exception) {
                Log.w("JET-Music", "BG stream resolution failed for $target", e)
                withContext(Dispatchers.Main) {
                    if (bgPlaySession === session) {
                        session.handoffInFlight = false
                        session.serviceActive = false
                        callJs("onNativeMusicError", JSONObject.quote("Could not start background audio"))
                    }
                }
            }
        }
    }

    /**
     * Pull-to-refresh for one browser pane (hand-rolled: the
     * project has no SwipeRefreshLayout dependency, and this stays
     * far lighter). The pane's WebView sits in a container with a
     * circular badge parked just above the top edge.
     *
     * Gesture arbitration: the touch listener only OBSERVES (it
     * returns false for every event), so it never competes with
     * anyone. The pager keeps first claim on horizontal drags via
     * its own intercept (a horizontal claim delivers ACTION_CANCEL
     * here, which resets the pull). The WebView keeps its normal
     * vertical scrolling — a pull is only tracked when the gesture
     * STARTED with the page already at the very top (scrollY == 0)
     * and moves clearly downward (dy beyond touch slop and
     * dominant over dx); if scrollY leaves 0 mid-gesture the pull
     * is cancelled. On release, a damped pull of 64dp or more
     * reloads the page; the badge stays pinned, spinning, until
     * the pane reports its load finished (or a main-frame error).
     */
    private inner class PanePullToRefresh(
        private val webView: WebView,
        private val paneIndex: Int
    ) {
        val container = FrameLayout(this@MainActivity)
        private val badgeSizePx = dp(44)
        private val hiddenBadgeY = -(badgeSizePx + dp(10)).toFloat()
        private val maxPullPx = dp(96).toFloat()
        private val triggerPx = dp(64).toFloat()
        private val touchSlopPx = ViewConfiguration.get(this@MainActivity).scaledTouchSlop
        private val badge = FrameLayout(this@MainActivity)
        private val arrow = TextView(this@MainActivity)
        private val spinner = ProgressBar(this@MainActivity)
        private var activePointerId = -1
        private var downX = 0f
        private var downY = 0f
        private var pulling = false
        private var pullOffsetPx = 0f
        private var refreshing = false

        // ---- Page-load skeleton (v0.9.76) ----
        // Replaces the v0.9.74 spinner overlay (removed in v0.9.75
        // after it flashed on scroll: injected JS fired nav signals
        // from pointerdown / href changes). This skeleton is SHOWN
        // only by the pane WebViewClient's native load lifecycle —
        // onLoadStarted() from onPageStarted. No JS, touch or scroll
        // signal can ever show it. Hiding: onLoadFinished() from
        // onPageFinished / main-frame onReceivedError, plus a 6s
        // safety auto-hide — except on YouTube hosts, where
        // onLoadFinished defers the hide to the injected script's
        // one-way paneReady signal (Item 2, v0.9.77: the page keeps
        // settling after onPageFinished and the early hide flashed
        // the raw page on YT Music refreshes).
        private val skeletonRoot = FrameLayout(this@MainActivity)
        private val skeletonContent = LinearLayout(this@MainActivity)
        private val skeletonBlocks = mutableListOf<GradientDrawable>()
        private val skeletonButtonBlocks = mutableListOf<GradientDrawable>()
        private val skeletonPulse = AlphaAnimation(0.55f, 1.0f).apply {
            duration = 900
            repeatMode = Animation.REVERSE
            repeatCount = Animation.INFINITE
        }
        private val skeletonHandler = Handler(Looper.getMainLooper())
        private val skeletonAutoHide = Runnable { hideSkeleton() }
        private var skeletonShown = false

        init {
            container.layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            webView.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            container.addView(webView)
            // Skeleton sits above the WebView but below the pull
            // badge; it is not clickable or focusable, so touches
            // keep reaching the WebView while it is visible.
            skeletonRoot.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            skeletonRoot.setBackgroundColor(chromeBg)
            skeletonRoot.visibility = View.GONE
            skeletonContent.orientation = LinearLayout.VERTICAL
            skeletonContent.setPadding(dp(12), dp(12), dp(12), 0)
            skeletonContent.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            if (paneIndex == PAGER_TAB_YT_MUSIC) buildListSkeleton() else buildFeedSkeleton()
            skeletonRoot.addView(skeletonContent)
            container.addView(skeletonRoot, 1)
            badge.layoutParams = FrameLayout.LayoutParams(
                badgeSizePx, badgeSizePx, Gravity.TOP or Gravity.CENTER_HORIZONTAL
            )
            badge.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(chromeBg)
                setStroke(dp(1), chromeDividerColor)
            }
            badge.elevation = dp(6).toFloat()
            badge.visibility = View.INVISIBLE
            badge.translationY = hiddenBadgeY
            arrow.text = "↓"
            arrow.textSize = 20f
            arrow.setTextColor(chromeAccent)
            arrow.gravity = Gravity.CENTER
            arrow.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            spinner.layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
            spinner.visibility = View.GONE
            runCatching { spinner.indeterminateDrawable?.setTint(chromeAccent) }
            badge.addView(arrow)
            badge.addView(spinner)
            container.addView(badge)
            webView.setOnTouchListener { _, ev -> onTouch(ev); false }
        }

        private fun onTouch(ev: MotionEvent) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = ev.getPointerId(0)
                    downX = ev.x
                    downY = ev.y
                    pulling = false
                    pullOffsetPx = 0f
                }
                MotionEvent.ACTION_MOVE -> {
                    if (refreshing || activePointerId == -1) return
                    val idx = ev.findPointerIndex(activePointerId)
                    if (idx < 0) return
                    val dx = ev.getX(idx) - downX
                    val dy = ev.getY(idx) - downY
                    if (webView.scrollY > 0) {
                        // The page can scroll again: the pull is
                        // over, normal scrolling owns the gesture.
                        if (pulling) resetPull()
                        pulling = false
                        return
                    }
                    if (!pulling) {
                        if (dy > touchSlopPx && dy > 1.2f * kotlin.math.abs(dx)) {
                            pulling = true
                        } else return
                    }
                    if (kotlin.math.abs(dx) > 1.2f * dy) {
                        // Turning horizontal: yield (the pager's
                        // intercept will cancel us anyway).
                        resetPull()
                        pulling = false
                        return
                    }
                    pullOffsetPx = (dy * 0.8f).coerceIn(0f, maxPullPx)
                    showPull()
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (pulling) resetPull()
                    pulling = false
                }
                MotionEvent.ACTION_UP -> {
                    if (refreshing) return
                    val shouldRefresh = pulling && pullOffsetPx >= triggerPx
                    pulling = false
                    if (shouldRefresh) startRefresh() else resetPull()
                }
                MotionEvent.ACTION_CANCEL -> {
                    pulling = false
                    if (!refreshing) resetPull()
                }
            }
        }

        private fun showPull() {
            badge.visibility = View.VISIBLE
            badge.translationY = hiddenBadgeY + pullOffsetPx
            arrow.rotation = if (pullOffsetPx >= triggerPx) 180f else 0f
        }

        private fun resetPull() {
            pullOffsetPx = 0f
            badge.visibility = View.INVISIBLE
            badge.translationY = hiddenBadgeY
            arrow.visibility = View.VISIBLE
            arrow.rotation = 0f
            spinner.visibility = View.GONE
        }

        private fun startRefresh() {
            if (webView.url == null) {
                resetPull()
                return
            }
            refreshing = true
            badge.visibility = View.VISIBLE
            badge.translationY = dp(8).toFloat()
            arrow.visibility = View.GONE
            spinner.visibility = View.VISIBLE
            // Item 10 (v0.9.78): a pull-to-refresh inside the
            // YouTube or YT Music pane goes home to that service's
            // main page instead of reloading whatever page the user
            // is on (a watch page, search results...). It is a
            // genuine full load, so onPageStarted shows the
            // skeleton exactly as for any other navigation, and the
            // fresh document's paneReady signal hides it again.
            // The MORE pane keeps the plain reload.
            when (paneIndex) {
                PAGER_TAB_YOUTUBE -> webView.loadUrl("https://m.youtube.com/")
                PAGER_TAB_YT_MUSIC -> webView.loadUrl("https://music.youtube.com/")
                else -> webView.reload()
            }
        }

        /** Called by the pane's WebViewClient when a load settles. */
        fun onLoadFinished(expectPaneReady: Boolean = false) {
            if (expectPaneReady) {
                // Item 2 (v0.9.77): on YouTube hosts the raw page
                // keeps settling after onPageFinished — the
                // injected nav-hiding CSS lands with the script's
                // first decorate pass — and hiding the skeleton
                // here flashed the unsettled page (Sign in bar,
                // bare rows) on every YT Music refresh. The badge /
                // pull state still settles now, but the skeleton
                // waits for the script's one-way paneReady signal,
                // with a fresh 6s backstop armed so it can never
                // stick. Non-YouTube panes pass false and hide
                // immediately, exactly as before.
                skeletonHandler.removeCallbacks(skeletonAutoHide)
                skeletonHandler.postDelayed(skeletonAutoHide, 6_000L)
            } else {
                hideSkeleton()
            }
            if (!refreshing) return
            refreshing = false
            resetPull()
        }

        /**
         * Item 2 (v0.9.77): the injected script reports the pane
         * genuinely ready (hiding CSS applied, first content in).
         * This may ONLY hide the skeleton — showing is exclusively
         * onLoadStarted's job.
         */
        fun onPaneReady() {
            hideSkeleton()
        }

        private fun skeletonBlockColor(): Int =
            // Item 5 (v0.9.77): skeleton blocks take the current
            // divider colour, so they sit naturally in whichever
            // app theme / palette the chrome is wearing (light
            // themes resolve to the same #E2E8F0 as before).
            chromeDividerColor

        private fun skeletonBlock(
            widthPx: Int,
            heightPx: Int,
            cornerPx: Int,
            oval: Boolean = false
        ): View {
            val drawable = GradientDrawable().apply {
                shape = if (oval) GradientDrawable.OVAL else GradientDrawable.RECTANGLE
                if (!oval) cornerRadius = cornerPx.toFloat()
                setColor(skeletonBlockColor())
            }
            skeletonBlocks.add(drawable)
            return View(this@MainActivity).apply {
                background = drawable
                layoutParams = LinearLayout.LayoutParams(widthPx, heightPx)
            }
        }

        private fun skeletonButtonColor(): Int {
            // Item 4 (v0.9.79): in the divider tone the download
            // placeholder was effectively invisible on device —
            // #1E293B on #0F172A is a whisper of contrast, and at
            // 40dp, further washed by the pulse animation, the
            // circle simply did not read. The real button is the
            // most saturated element on the item, so its
            // placeholder takes a clearly stronger tone: the
            // background blended a third of the way toward the
            // theme's text colour — visible on every palette,
            // light or dark.
            val bg = chromeBg
            val fg = chromeText
            val f = 0.34f
            return Color.rgb(
                (Color.red(bg) + (Color.red(fg) - Color.red(bg)) * f).toInt(),
                (Color.green(bg) + (Color.green(fg) - Color.green(bg)) * f).toInt(),
                (Color.blue(bg) + (Color.blue(fg) - Color.blue(bg)) * f).toInt()
            )
        }

        /**
         * A download-button placeholder (item 4, v0.9.79): an oval
         * in the stronger button tone. The caller owns the layout
         * params — feed rows anchor it in a FrameLayout cell, list
         * rows in the row's LinearLayout — so its placement never
         * depends on weighted-flow measurement.
         */
        private fun skeletonButtonBlock(): View {
            val drawable = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(skeletonButtonColor())
            }
            skeletonButtonBlocks.add(drawable)
            return View(this@MainActivity).apply {
                background = drawable
            }
        }

        /** Feed-style rows (YouTube / MORE): header row, then 16:9 thumb, avatar, two lines. */
        private fun buildFeedSkeleton() {
            val contentWidth = resources.displayMetrics.widthPixels - dp(24)
            val thumbHeight = contentWidth * 9 / 16
            // Item 5 (v0.9.78): the real feed opens with the site's
            // own header (YouTube logo + search), ~48dp tall; the
            // old skeleton went straight to video rows, so the
            // header popped in with a layout jump when the load
            // finished. Mirror it: logo blocks at the left, a
            // search circle at the right, same footprint.
            val header = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(48)
                ).apply { bottomMargin = dp(6) }
            }
            header.addView(skeletonBlock(dp(30), dp(21), dp(6)))
            val wordmark = skeletonBlock(dp(62), dp(15), dp(4))
            (wordmark.layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
            header.addView(wordmark)
            val headerSpacer = View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            }
            header.addView(headerSpacer)
            header.addView(skeletonBlock(dp(26), dp(26), 0, oval = true))
            skeletonContent.addView(header)
            repeat(3) {
                skeletonContent.addView(skeletonBlock(contentWidth, thumbHeight, dp(12)))
                // Item 4 (v0.9.79): the meta area is a FrameLayout,
                // not a weighted row. The v0.9.78 placeholder rode
                // at the end of the weighted lines flow in the
                // faintest divider tone and did not read on device
                // at all. Now the avatar/lines row runs underneath
                // with its right side reserved, and the placeholder
                // is a full 44dp circle — the real button's exact
                // size — anchored END|BOTTOM of the meta block,
                // which is where the real button lands on the item
                // (right:8 / bottom:8 of the whole item).
                val meta = FrameLayout(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(10)
                        bottomMargin = dp(22)
                    }
                }
                val metaRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, dp(60), 0)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                metaRow.addView(skeletonBlock(dp(36), dp(36), 0, oval = true))
                val lines = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply { marginStart = dp(10) }
                }
                lines.addView(skeletonBlock((contentWidth * 0.62f).toInt(), dp(12), dp(6)))
                val sub = skeletonBlock((contentWidth * 0.38f).toInt(), dp(10), dp(5))
                (sub.layoutParams as LinearLayout.LayoutParams).topMargin = dp(7)
                lines.addView(sub)
                metaRow.addView(lines)
                meta.addView(metaRow)
                val dlPlaceholder = skeletonButtonBlock()
                dlPlaceholder.layoutParams = FrameLayout.LayoutParams(dp(44), dp(44)).apply {
                    gravity = Gravity.END or Gravity.BOTTOM
                    marginEnd = dp(2)
                    bottomMargin = dp(2)
                }
                meta.addView(dlPlaceholder)
                skeletonContent.addView(meta)
            }
        }

        /**
         * List-style skeleton (YT Music), rebuilt in the real home
         * page's mould (item 3, v0.9.79): the old version was nine
         * identical rows, but the real page opens with a mood-chips
         * row (Energise / Feel good / Relax / Commute), a "Song
         * mixes" section heading, a handful of song rows — each
         * carrying JET's download button at the right — and then
         * an artist-circles shelf. The load visibly re-flowed when
         * the page replaced the old skeleton; this one mirrors the
         * structure so the swap is quiet. The paneReady-deferred
         * hide for this pane is unchanged.
         */
        private fun buildListSkeleton() {
            val contentWidth = resources.displayMetrics.widthPixels - dp(24)
            // Mood chips row.
            val chips = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(34)
                ).apply { bottomMargin = dp(14) }
            }
            val chipWidths = intArrayOf(78, 88, 64, 92)
            for (i in chipWidths.indices) {
                val chip = skeletonBlock(dp(chipWidths[i]), dp(30), dp(15))
                if (i > 0) (chip.layoutParams as LinearLayout.LayoutParams).marginStart = dp(8)
                chips.addView(chip)
            }
            skeletonContent.addView(chips)
            // Section heading row: section title + a right-aligned
            // "Play all" hint, as on the real shelf header.
            val heading = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(24)
                ).apply { bottomMargin = dp(8) }
            }
            heading.addView(skeletonBlock(dp(118), dp(17), dp(5)))
            val headingSpacer = View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            }
            heading.addView(headingSpacer)
            heading.addView(skeletonBlock(dp(46), dp(12), dp(6)))
            skeletonContent.addView(heading)
            // Song rows: square thumb, two lines, the download
            // placeholder, and a slim kebab hint at the far right —
            // the real rows carry JET's compact button just left
            // of the item's own menu.
            val lineWidth = contentWidth - dp(52) - dp(12) - dp(10) - dp(36) - dp(10) - dp(8)
            repeat(4) {
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(68)
                    )
                }
                row.addView(skeletonBlock(dp(52), dp(52), dp(8)))
                val lines = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply { marginStart = dp(12) }
                }
                lines.addView(skeletonBlock((lineWidth * 0.66f).toInt(), dp(12), dp(6)))
                val sub = skeletonBlock((lineWidth * 0.42f).toInt(), dp(10), dp(5))
                (sub.layoutParams as LinearLayout.LayoutParams).topMargin = dp(7)
                lines.addView(sub)
                row.addView(lines)
                val dlPlaceholder = skeletonButtonBlock()
                dlPlaceholder.layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    marginStart = dp(10)
                }
                row.addView(dlPlaceholder)
                val kebab = skeletonBlock(dp(8), dp(22), dp(4))
                (kebab.layoutParams as LinearLayout.LayoutParams).marginStart = dp(10)
                row.addView(kebab)
                skeletonContent.addView(row)
            }
            // Artist shelf: a heading, then circles with a label
            // line under each.
            val artistHeading = skeletonBlock(dp(168), dp(15), dp(5))
            (artistHeading.layoutParams as LinearLayout.LayoutParams).apply {
                topMargin = dp(18)
                bottomMargin = dp(12)
            }
            skeletonContent.addView(artistHeading)
            val artists = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            repeat(5) {
                val col = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                }
                col.addView(skeletonBlock(dp(58), dp(58), 0, oval = true))
                val label = skeletonBlock(dp(42), dp(9), dp(4))
                (label.layoutParams as LinearLayout.LayoutParams).topMargin = dp(7)
                col.addView(label)
                artists.addView(col)
            }
            skeletonContent.addView(artists)
        }

        /**
         * Called by the pane's WebViewClient from onPageStarted —
         * the only entry point that may show the skeleton. Re-arms
         * the 6s safety auto-hide on redirect chains.
         */
        fun onLoadStarted() {
            skeletonHandler.removeCallbacks(skeletonAutoHide)
            skeletonHandler.postDelayed(skeletonAutoHide, 6_000L)
            if (skeletonShown) return
            skeletonShown = true
            skeletonRoot.visibility = View.VISIBLE
            skeletonContent.startAnimation(skeletonPulse)
        }

        private fun hideSkeleton() {
            skeletonHandler.removeCallbacks(skeletonAutoHide)
            if (!skeletonShown) return
            skeletonShown = false
            skeletonContent.clearAnimation()
            skeletonRoot.visibility = View.GONE
        }

        /** Re-apply the current chrome colors after a theme change. */
        fun refreshColors() {
            (badge.background as? GradientDrawable)?.let {
                it.setColor(chromeBg)
                it.setStroke(dp(1), chromeDividerColor)
            }
            arrow.setTextColor(chromeAccent)
            runCatching { spinner.indeterminateDrawable?.setTint(chromeAccent) }
            skeletonRoot.setBackgroundColor(chromeBg)
            val blockColor = skeletonBlockColor()
            for (drawable in skeletonBlocks) drawable.setColor(blockColor)
            val buttonColor = skeletonButtonColor()
            for (drawable in skeletonButtonBlocks) drawable.setColor(buttonColor)
        }
    }

    /** Route an external "open in browser" request to the right pane. */
    private fun routeBrowserUrl(url: String) {
        val target = url.trim()
        if (target.isEmpty()) return
        val host = try {
            Uri.parse(target).host?.lowercase(Locale.US).orEmpty()
        } catch (e: Exception) {
            ""
        }
        when {
            host == "music.youtube.com" -> {
                ensureBrowserPane(PAGER_TAB_YT_MUSIC)?.loadUrl(target)
                pagerView.goToPage(PAGER_TAB_YT_MUSIC, animate = true)
            }
            host.endsWith("youtube.com") || host == "youtu.be" -> {
                ensureBrowserPane(PAGER_TAB_YOUTUBE)?.loadUrl(target)
                pagerView.goToPage(PAGER_TAB_YOUTUBE, animate = true)
            }
            else -> {
                ensureBrowserPane(PAGER_TAB_MORE)?.loadUrl(target)
                pagerView.goToPage(PAGER_TAB_MORE, animate = true)
            }
        }
    }

    /**
     * Create a browser pane's WebView on first need and swap it in for
     * its placeholder, keeping the pager's child order (and geometry)
     * stable. YouTube / YT Music panes load their home page at
     * creation; the MORE pane loads its local start page.
     */
    private fun ensureBrowserPane(index: Int): WebView? {
        if (index !in 1..3) return null
        browserPanes[index]?.let { return it }
        if (!::pagerView.isInitialized) return null
        val wv = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(chromeBg)
        }
        // The pane lives inside its pull-to-refresh container; the
        // pager swaps the placeholder for the container so geometry
        // (and the pager's child order) stays identical.
        val pullRefresh = PanePullToRefresh(wv, index)
        browserPullRefresh[index] = pullRefresh
        configureBrowserPane(wv, index)
        browserPanes[index] = wv
        val placeholder = browserPlaceholders[index]
        val at = if (placeholder != null) pagerView.indexOfChild(placeholder) else -1
        if (at >= 0) {
            pagerView.removeViewAt(at)
            pagerView.addView(pullRefresh.container, at)
        } else {
            pagerView.addView(pullRefresh.container, index.coerceAtMost(pagerView.childCount))
        }
        browserPlaceholders[index] = null
        when (index) {
            PAGER_TAB_YOUTUBE -> wv.loadUrl(BROWSER_YOUTUBE_URL)
            PAGER_TAB_YT_MUSIC -> wv.loadUrl(BROWSER_YT_MUSIC_URL)
            // Item 9: the MORE pane opens on its local start page.
            PAGER_TAB_MORE -> wv.loadUrl(moreStartUrl())
        }
        return wv
    }

    @Suppress("DEPRECATION")
    private fun applyBrowserTheme(wv: WebView) {
        // Force the WebView's color scheme to follow the app theme so
        // YouTube renders its own dark theme in dark mode (and other
        // pages get algorithmic darkening); light mode disables it.
        wv.settings.forceDark =
            if (browserDarkTheme) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, browserDarkTheme)
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun configureBrowserPane(wv: WebView, paneIndex: Int) {
        val settings = wv.settings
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
        settings.userAgentString = BROWSER_USER_AGENT
        applyBrowserTheme(wv)

        wv.addJavascriptInterface(BrowserDownloadInterface(paneIndex), "JetBrowserDl")

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, true)

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (pagerPage != paneIndex) return
                browserProgressBar.progress = newProgress
                browserProgressBar.visibility =
                    if (newProgress in 1..99) View.VISIBLE else View.INVISIBLE
                gateProgressBarVisibility()
            }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                // v0.9.76: the pane skeleton is SHOWN only by this
                // native load lifecycle — never by injected JS, touch
                // or scroll signals. Hiding: onPageFinished /
                // main-frame onReceivedError, except on YouTube
                // hosts where the hide waits for the injected
                // script's one-way paneReady signal (Item 2,
                // v0.9.77) so the unsettled page never flashes.
                browserPullRefresh[paneIndex]?.onLoadStarted()
                if (pagerPage == paneIndex) {
                    browserProgressBar.visibility = View.VISIBLE
                    browserProgressBar.progress = 0
                    gateProgressBarVisibility()
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                // Item 2 (v0.9.77): YouTube hosts defer the skeleton
                // hide to the injected script's paneReady signal —
                // the page keeps settling after this callback (the
                // nav-hiding CSS lands with the script's first
                // decorate pass), and hiding here flashed the raw
                // page on YT Music refreshes. The 6s backstop inside
                // onLoadFinished covers a signal that never comes.
                val finishedHost = try {
                    Uri.parse(url ?: "").host?.lowercase(Locale.US) ?: ""
                } catch (_: Exception) {
                    ""
                }
                val expectPaneReady = finishedHost == "music.youtube.com" ||
                    finishedHost.endsWith("youtube.com")
                browserPullRefresh[paneIndex]?.onLoadFinished(expectPaneReady)
                if (pagerPage == paneIndex) {
                    browserProgressBar.visibility = View.INVISIBLE
                    gateProgressBarVisibility()
                }
                injectBrowserDownloadButtons(wv, url)
            }

            override fun onReceivedError(
                view: WebView?,
                request: android.webkit.WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    browserPullRefresh[paneIndex]?.onLoadFinished()
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                // SPA navigations (YouTube) surface here rather than in
                // onPageFinished; keep the injected buttons in step.
                injectBrowserDownloadButtons(wv, url)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                if (url.startsWith("http://", true) ||
                    url.startsWith("https://", true) ||
                    url.startsWith("about:", true)
                ) {
                    return false
                }
                // App deep links (intent://, vnd.youtube:, market:, ...):
                // use the declared browser fallback when present, else
                // try an external viewer; never show an error page.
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
    private fun injectBrowserDownloadButtons(wv: WebView, url: String?) {
        val host = try {
            Uri.parse(url.orEmpty()).host?.lowercase(Locale.US).orEmpty()
        } catch (e: Exception) {
            ""
        }
        if (host == "music.youtube.com" || host.endsWith("youtube.com")) {
            wv.evaluateJavascript(INJECT_DOWNLOAD_BUTTONS_JS, null)
        }
    }

    private fun getJetDownloadDir(): File {
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val jetDir = File(publicDownloads, "JET")
        if (!jetDir.exists()) jetDir.mkdirs()
        return if (jetDir.exists() && jetDir.canWrite()) {
            jetDir
        } else {
            val fallback = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "JET")
            if (!fallback.exists()) fallback.mkdirs()
            fallback
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "Auto"
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1_048_576L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1_073_741_824L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    private fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return "0:00"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.filterNot { it.isISOControl() }.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim().trimEnd('.', ' ').take(100).ifEmpty { "JET_Media" }
    }

    private fun createSmartMediaThumbnailDataUrl(file: File, isAudio: Boolean, savedThumbnailUrl: String = ""): String {
        if (savedThumbnailUrl.startsWith("data:image/", true) ||
            savedThumbnailUrl.startsWith("https://", true) ||
            savedThumbnailUrl.startsWith("http://", true)
        ) return savedThumbnailUrl

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val embedded = retriever.embeddedPicture
            val cover = embedded?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                ?.takeUnless { !isAudio && isFrameTooDark(it) }
            var bitmap = cover ?: if (isAudio) null else {
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val durationUs = durationMs * 1_000L
                val fractions = longArrayOf(12L, 25L, 40L, 55L, 70L, 85L)
                var selected: Bitmap? = null
                for (fraction in fractions) {
                    val timeUs = if (durationUs > 0L) (durationUs * fraction / 100L).coerceAtLeast(250_000L)
                        else fraction * 100_000L
                    val candidate = runCatching {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }.getOrNull() ?: continue
                    if (!isFrameTooDark(candidate)) {
                        selected = candidate
                        break
                    }
                    candidate.recycle()
                }
                selected
            }
            if (bitmap == null && !isAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                bitmap = runCatching {
                    ThumbnailUtils.createVideoThumbnail(file, android.util.Size(320, 180), null)
                }.getOrNull()?.takeUnless { isFrameTooDark(it) }
            }
            val frame = bitmap ?: return if (isAudio) "file:///android_asset/images/music-placeholder.svg" else ""
            if (!isAudio && isFrameTooDark(frame)) {
                frame.recycle()
                return ""
            }
            val scale = minOf(1.0, 320.0 / frame.width, 180.0 / frame.height)
            val width = (frame.width * scale).toInt().coerceAtLeast(1)
            val height = (frame.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (width != frame.width || height != frame.height) {
                Bitmap.createScaledBitmap(frame, width, height, true).also { if (it !== frame) frame.recycle() }
            } else frame
            ByteArrayOutputStream().use { output ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 72, output)
                scaled.recycle()
                "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            }
        } catch (error: Exception) {
            Log.w("JET-Library", "Unable to create media thumbnail for ${file.name}", error)
            if (isAudio) "file:///android_asset/images/music-placeholder.svg" else ""
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun isUsableVideoThumbnailDataUrl(dataUrl: String): Boolean {
        if (!dataUrl.startsWith("data:image/", true)) return false
        return runCatching {
            val encoded = dataUrl.substringAfter(',', "")
            if (encoded.isBlank()) return@runCatching false
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching false
            try { !isFrameTooDark(bitmap) } finally { bitmap.recycle() }
        }.getOrDefault(false)
    }

    private fun isFrameTooDark(bitmap: Bitmap): Boolean {
        val stepX = (bitmap.width / 10).coerceAtLeast(1)
        val stepY = (bitmap.height / 10).coerceAtLeast(1)
        var luminance = 0.0
        var nearBlack = 0
        var samples = 0
        for (x in 0 until bitmap.width step stepX) {
            for (y in 0 until bitmap.height step stepY) {
                val pixel = bitmap.getPixel(x, y)
                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF
                val value = 0.299 * red + 0.587 * green + 0.114 * blue
                luminance += value
                if (value < 16.0) nearBlack++
                samples++
            }
        }
        val average = if (samples > 0) luminance / samples else 0.0
        val blackRatio = if (samples > 0) nearBlack.toDouble() / samples else 1.0
        return samples > 0 && average < 20.0 && blackRatio > 0.88
    }


    private fun extractAudioDominantColor(file: File): String {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val bytes = retriever.embeddedPicture ?: return "#20242E"
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return "#20242E"
            val color = try { Palette.from(bitmap).generate().getDominantColor(Color.rgb(32, 36, 46)) }
                finally { bitmap.recycle() }
            String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        } catch (_: Exception) { "#20242E" }
        finally { runCatching { retriever.release() } }
    }

    private fun pushStorageStats(audioBytes: Long, videoBytes: Long) {
        runCatching {
            val stats = StatFs(Environment.getExternalStorageDirectory().absolutePath)
            val total = stats.blockCountLong * stats.blockSizeLong
            val free = stats.availableBlocksLong * stats.blockSizeLong
            val used = (total - free).coerceAtLeast(0L)
            val payload = JSONObject().apply {
                put("totalBytes", total)
                put("audioBytes", audioBytes.coerceAtLeast(0L))
                put("videoBytes", videoBytes.coerceAtLeast(0L))
                put("otherBytes", (used - audioBytes - videoBytes).coerceAtLeast(0L))
                put("freeBytes", free)
            }
            callJs("onNativeStorageStats", payload.toString())
        }
    }

    private fun queryMediaAggregateSize(collection: Uri): Long {
        return try {
            contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                val sizeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                var totalBytes = 0L
                if (sizeIndex >= 0) {
                    while (cursor.moveToNext()) {
                        totalBytes = (totalBytes + cursor.getLong(sizeIndex).coerceAtLeast(0L))
                            .coerceAtMost(Long.MAX_VALUE)
                    }
                }
                totalBytes
            } ?: 0L
        } catch (error: Exception) {
            Log.w("JET-Library", "MediaStore aggregate size query failed for $collection", error)
            0L
        }
    }

    private suspend fun pushCompletedDownloadHistoryToWeb(files: List<File>): Map<String, DownloadEntity> {
        val savedDownloads = downloadDao.getAll()
        val savedByPath = savedDownloads.associateBy { it.filePath }
        val historyByPath = LinkedHashMap<String, DownloadHistoryPayload>()

        savedDownloads
            .filter { it.filePath.isNotBlank() && File(it.filePath).isFile }
            .forEach { item ->
                val mediaFile = File(item.filePath)
                val isVideo = mediaFile.extension.lowercase(Locale.US) in setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v")
                val resolvedThumbnail = item.thumbnailUrl.takeIf { it.isNotBlank() } ?: if (isVideo) thumbnailFromDiskCache(mediaFile) else if (isAudioFile(mediaFile)) audioThumbnailFromDiskCache(mediaFile) else ""
                val resolvedResolution = item.resolution.ifBlank { if (isVideo) extractVideoResolution(mediaFile) else "" }
                historyByPath[item.filePath] = DownloadHistoryPayload(
                    item.id, item.title, item.formatLabel, item.fileSize, item.filePath,
                    Uri.fromFile(mediaFile).toString(), resolvedThumbnail, "Saved", resolvedResolution
                )
            }

        // Recover older downloads that exist in Downloads/JET but have no Room row.
        files.forEach { file ->
            if (!historyByPath.containsKey(file.absolutePath)) {
                val saved = savedByPath[file.absolutePath]
                val ext = file.extension.uppercase(Locale.US).ifEmpty { "FILE" }
                historyByPath[file.absolutePath] = DownloadHistoryPayload(
                    saved?.id ?: "file-${file.absolutePath.hashCode()}",
                    saved?.title ?: file.nameWithoutExtension,
                    saved?.formatLabel ?: ext,
                    saved?.fileSize ?: formatBytes(file.length()),
                    file.absolutePath,
                    Uri.fromFile(file).toString(),
                    saved?.thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: if (file.extension.lowercase(Locale.US) in setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v")) thumbnailFromDiskCache(file) else if (isAudioFile(file)) audioThumbnailFromDiskCache(file) else "",
                    "Saved",
                    saved?.resolution ?: if (file.extension.lowercase(Locale.US) in setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v")) extractVideoResolution(file) else ""
                )
            }
        }

        callJs("onNativeCompletedDownloads", json.encodeToString(historyByPath.values.toList()))
        return savedByPath
    }

    private val musicArtworkMemoryCache = object : LruCache<String, String>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: String): Int = value.length * 2
    }
    private fun audioThumbnailFromDiskCache(file: File): String {
        val key = (file.absolutePath + "|" + file.length() + "|" + file.lastModified()).hashCode().toUInt().toString(16)
        val cached = File(libraryThumbnailCacheDir, "audio-$key.txt")
        if (cached.isFile) return runCatching { cached.readText().also { musicArtworkMemoryCache.put(file.absolutePath, it) } }.getOrDefault("")
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val picture = retriever.embeddedPicture ?: return ""
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(picture, 0, picture.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return ""
            val scaled = if (decoded.width > 320 || decoded.height > 320) {
                val ratio = minOf(320f / decoded.width, 320f / decoded.height)
                Bitmap.createScaledBitmap(decoded, (decoded.width * ratio).toInt().coerceAtLeast(1), (decoded.height * ratio).toInt().coerceAtLeast(1), true).also { if (it !== decoded) decoded.recycle() }
            } else decoded
            val output = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, output)
            if (!scaled.isRecycled) scaled.recycle()
            val data = "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            runCatching { cached.writeText(data) }
            musicArtworkMemoryCache.put(file.absolutePath, data)
            data
        } catch (error: Exception) {
            Log.d("JET-Music", "No embedded artwork for " + file.name, error)
            ""
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun thumbnailFromDiskCache(file: File): String {
        val key = (file.absolutePath + "|" + file.length() + "|" + file.lastModified()).hashCode().toUInt().toString(16)
        val cached = File(libraryThumbnailCacheDir, "$key.txt")
        if (cached.isFile) return runCatching { cached.readText() }.getOrDefault("")
        val data = createSmartMediaThumbnailDataUrl(file, false)
        if (data.isNotBlank()) runCatching { cached.writeText(data) }
        return data
    }

    // Library scans must never decode media thumbnails on the critical path.
    // A cache miss returns immediately; thumbnail generation can happen during later use.
    private fun cachedLibraryThumbnail(file: File, type: String): String {
        val key = (file.absolutePath + "|" + file.length() + "|" + file.lastModified()).hashCode().toUInt().toString(16)
        val cacheName = if (type == "audio") "audio-$key.txt" else "$key.txt"
        val cached = File(libraryThumbnailCacheDir, cacheName)
        return if (cached.isFile) runCatching { cached.readText() }.getOrDefault("") else ""
    }

    private fun deliverCachedLibrary(items: List<LibraryItemPayload>) {
        callJs("onNativeLibraryScanStarted", "")
        items.chunked(50).forEachIndexed { index, chunk ->
            val isFinal = index == (items.size - 1) / 50
            val chunkJson = org.json.JSONArray(json.encodeToString(chunk)).toString()
            Log.d("JET-Library", "Dispatch cached chunk size=${chunk.size}, final=$isFinal")
            callJs("onNativeLibraryChunk", "$chunkJson, $isFinal")
        }
        if (items.isEmpty()) {
            Log.d("JET-Library", "Dispatch cached empty final chunk")
            callJs("onNativeLibraryChunk", "[], true")
        }
    }

    private fun pushScannedLibraryToWeb(force: Boolean = false) {
        lifecycleScope.launch(Dispatchers.IO) {
            val scanStartedAt = SystemClock.elapsedRealtime()
            var scanFinalized = false
            var scanFailureMessage: String? = null
            try {
                if (!force) {
                    val cacheReadStartedAt = SystemClock.elapsedRealtime()
                    val diskItems = cachedLibraryItems ?: runCatching {
                        if (libraryCacheFile.isFile) json.decodeFromString<List<LibraryItemPayload>>(libraryCacheFile.readText()) else null
                    }.getOrNull()
                    Log.i("JET-Library-Perf", "cache_read_ms=${SystemClock.elapsedRealtime() - cacheReadStartedAt}; cache_items=${diskItems?.size ?: -1}")
                    if (diskItems != null) {
                        cachedLibraryItems = diskItems
                        val deliverStartedAt = SystemClock.elapsedRealtime()
                        deliverCachedLibrary(diskItems)
                        Log.i("JET-Library-Perf", "cache_deliver_ms=${SystemClock.elapsedRealtime() - deliverStartedAt}; total_ms=${SystemClock.elapsedRealtime() - scanStartedAt}")
                        // Storage totals are secondary UI data. Never hold the Library's first paint
                        // while the MediaStore aggregate queries complete.
                        lifecycleScope.launch(Dispatchers.IO) {
                            val statsStartedAt = SystemClock.elapsedRealtime()
                            val audioBytes = if (hasAudioReadPermission()) queryMediaAggregateSize(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI) else 0L
                            val videoBytes = if (hasVideoReadPermission()) queryMediaAggregateSize(MediaStore.Video.Media.EXTERNAL_CONTENT_URI) else 0L
                            pushStorageStats(audioBytes, videoBytes)
                            Log.i("JET-Library-Perf", "cached_storage_stats_ms=${SystemClock.elapsedRealtime() - statsStartedAt}")
                        }
                        scanFinalized = true
                        return@launch
                    }
                }
                Log.i("JET-Library-Perf", "full_scan_start force=$force")
                callJs("onNativeLibraryScanStarted", "")
                val videoPermission = hasVideoReadPermission()
                val audioPermission = hasAudioReadPermission()

                // Defer aggregate totals until after media rows have been delivered.
                val chunk = ArrayList<LibraryItemPayload>(50)
                val allItems = ArrayList<LibraryItemPayload>()
                var sentCount = 0
                fun flushChunk(isFinal: Boolean = false) {
                    if (chunk.isNotEmpty() || isFinal) {
                        val chunkJson = org.json.JSONArray(json.encodeToString(chunk)).toString()
                        Log.d("JET-Library", "Dispatch chunk size=${chunk.size}, final=$isFinal, elapsed_ms=${SystemClock.elapsedRealtime() - scanStartedAt}")
                        callJs("onNativeLibraryChunk", "$chunkJson, $isFinal")
                        sentCount += chunk.size
                        chunk.clear()
                    }
                }

                fun addItem(item: LibraryItemPayload) {
                    allItems.add(item)
                    chunk.add(item)
                    if (chunk.size >= 20) flushChunk()
                }

                fun queryCollection(collection: Uri, type: String) {
                    val projection = arrayOf(
                        MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.TITLE, MediaStore.MediaColumns.DATA,
                        MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DURATION,
                        MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATE_ADDED,
                        MediaStore.MediaColumns.DATE_MODIFIED
                    )
                    contentResolver.query(
                        collection, projection, null, null,
                        MediaStore.MediaColumns.DATE_ADDED + " DESC"
                    )?.use { cursor ->
                        val idIndex = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                        val nameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        val titleIndex = cursor.getColumnIndex(MediaStore.MediaColumns.TITLE)
                        val dataIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                        val sizeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                        val durationIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                        val mimeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                        val dateAddedIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                        val dateModifiedIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                        while (cursor.moveToNext()) {
                            val mediaId = if (idIndex >= 0) cursor.getLong(idIndex) else -1L
                            val mediaUri = if (mediaId >= 0L) ContentUris.withAppendedId(collection, mediaId) else null
                            val path = if (dataIndex >= 0) cursor.getString(dataIndex).orEmpty() else ""
                            // MediaStore is authoritative. On scoped-storage devices DATA may be
                            // unavailable or File.isFile may be false even for readable media.
                            // Keep the content:// URI instead of silently dropping that row.
                            val file = path.takeIf { it.isNotBlank() }?.let(::File)
                            val displayName = if (nameIndex >= 0) cursor.getString(nameIndex).orEmpty() else ""
                            val fileName = file?.name?.takeIf { it.isNotBlank() } ?: displayName
                            if (fileName.isBlank() || fileName.startsWith(".")) continue
                            val title = if (titleIndex >= 0) cursor.getString(titleIndex).orEmpty() else ""
                            val mime = if (mimeIndex >= 0) cursor.getString(mimeIndex).orEmpty() else ""
                            val size = if (sizeIndex >= 0) cursor.getLong(sizeIndex).coerceAtLeast(0L) else 0L
                            val durationMs = if (durationIndex >= 0) cursor.getLong(durationIndex).coerceAtLeast(0L) else 0L
                            val dateAddedSeconds = if (dateAddedIndex >= 0) cursor.getLong(dateAddedIndex).coerceAtLeast(0L) else 0L
                            val dateModifiedSeconds = if (dateModifiedIndex >= 0) cursor.getLong(dateModifiedIndex).coerceAtLeast(0L) else 0L
                            val dateAdded = when {
                                dateAddedSeconds > 0L -> dateAddedSeconds * 1000L
                                dateModifiedSeconds > 0L -> dateModifiedSeconds * 1000L
                                else -> file?.lastModified() ?: 0L
                            }
                            val ext = fileName.substringAfterLast('.', "").uppercase(Locale.US)
                                .ifEmpty { mime.substringAfter('/', "MEDIA").uppercase(Locale.US) }
                            val canReadPath = file?.isFile == true
                            val resolution = ""
                            val itemUri = mediaUri?.toString() ?: file?.let { Uri.fromFile(it).toString() }.orEmpty()
                            addItem(
                                LibraryItemPayload(
                                    id = if (mediaId >= 0L) mediaId.toInt() else fileName.hashCode(),
                                    title = title.ifBlank { fileName.substringBeforeLast('.', fileName) },
                                    type = type,
                                    meta = formatBytes(size) + (resolution.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") + " · " + ext,
                                    duration = formatDuration((durationMs / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()),
                                    filePath = file?.absolutePath ?: itemUri,
                                    fileUri = itemUri,
                                    // Path-based thumbnail extraction is optional; the MediaStore row
                                    // remains visible when direct filesystem access is unavailable.
                                    thumbnailUrl = if (!canReadPath) "" else cachedLibraryThumbnail(file!!, type),
                                    size = formatBytes(size),
                                    format = ext,
                                    dominantColor = "#20242E",
                                    resolution = resolution,
                                    dateAdded = dateAdded
                                )
                            )
                        }
                    }
                }

                // A MediaStore provider/query failure must not prevent scanning the app-owned
                // Downloads/JET folder below.
                if (videoPermission) {
                    val queryStartedAt = SystemClock.elapsedRealtime()
                    runCatching { queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video") }
                        .onFailure { Log.w("JET-Library", "Video MediaStore scan failed; continuing with local downloads", it) }
                    Log.i("JET-Library-Perf", "video_query_ms=${SystemClock.elapsedRealtime() - queryStartedAt}; items=${allItems.size}")
                }
                if (audioPermission) {
                    val queryStartedAt = SystemClock.elapsedRealtime()
                    runCatching { queryCollection(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "audio") }
                        .onFailure { Log.w("JET-Library", "Audio MediaStore scan failed; continuing with local downloads", it) }
                    Log.i("JET-Library-Perf", "audio_query_ms=${SystemClock.elapsedRealtime() - queryStartedAt}; items=${allItems.size}")
                }

                val dir = getJetDownloadDir()
                val files = dir.listFiles()
                    ?.filter { it.isFile && !it.name.startsWith(".") && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                    ?.sortedByDescending { it.lastModified() }
                    ?: emptyList()
                val savedByPath = runCatching { pushCompletedDownloadHistoryToWeb(files) }
                    .onFailure { Log.w("JET-Library", "Could not restore download metadata; continuing with local files", it) }
                    .getOrDefault(emptyMap())

                for (file in files) {
                    val lower = file.name.lowercase(Locale.US)
                    val type = when {
                        listOf(".mp3", ".m4a", ".opus", ".wav", ".aac", ".flac", ".ogg", ".oga", ".wma").any { lower.endsWith(it) } -> "audio"
                        listOf(".mp4", ".mkv", ".webm", ".mov", ".avi", ".3gp", ".m4v").any { lower.endsWith(it) } -> "video"
                        else -> "document"
                    }
                    val ext = file.extension.uppercase(Locale.US).ifEmpty { "FILE" }
                    val size = file.length().coerceAtLeast(0L)
                    addItem(
                        LibraryItemPayload(
                            id = file.name.hashCode(), title = file.nameWithoutExtension, type = type,
                            meta = formatBytes(size) + (if (type == "video") savedByPath[file.absolutePath]?.resolution?.ifBlank { null }?.let { " · $it" } ?: "" else "") + " · " + ext, duration = "",
                            filePath = file.absolutePath, fileUri = Uri.fromFile(file).toString(),
                            thumbnailUrl = savedByPath[file.absolutePath]?.thumbnailUrl
                                ?.takeIf { it.isNotBlank() }
                                ?: if (type == "video" || type == "audio") cachedLibraryThumbnail(file, type).ifBlank { if (type == "audio") "file:///android_asset/images/music-placeholder.svg" else "" } else "",
                            size = formatBytes(size), format = ext, dominantColor = "#20242E",
                            resolution = savedByPath[file.absolutePath]?.resolution?.ifBlank { null }
                                ?: "",
                            dateAdded = file.lastModified()
                        )
                    )
                }
                flushChunk(isFinal = true)
                scanFinalized = true
                cachedLibraryItems = allItems.toList()
                runCatching { libraryCacheFile.writeText(json.encodeToString(allItems)) }
                    .onFailure { Log.w("JET-Library", "Could not persist Library cache", it) }
                Log.i("JET-Library", "Media scan delivered $sentCount items in 20-item chunks; final chunk dispatched")
                Log.i("JET-Library-Perf", "full_scan_total_ms=${SystemClock.elapsedRealtime() - scanStartedAt}; delivered_items=$sentCount")
                lifecycleScope.launch(Dispatchers.IO) {
                    val statsStartedAt = SystemClock.elapsedRealtime()
                    val audioBytes = if (audioPermission) queryMediaAggregateSize(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI) else 0L
                    val videoBytes = if (videoPermission) queryMediaAggregateSize(MediaStore.Video.Media.EXTERNAL_CONTENT_URI) else 0L
                    pushStorageStats(audioBytes, videoBytes)
                    Log.i("JET-Library-Perf", "full_scan_storage_stats_ms=${SystemClock.elapsedRealtime() - statsStartedAt}")
                }
            } catch (error: Throwable) {
                scanFailureMessage = error.message ?: "Media scan failed"
                Log.e("JET-Library", "Device media scan failed", error)
            } finally {
                // Always close the JS-side chunk buffer so the Library cannot remain
                // on its scanning placeholder after a failed or interrupted scan.
                if (!scanFinalized) {
                    Log.d("JET-Library", "Dispatch recovery final chunk: size=0, final=true")
                    callJs("onNativeLibraryChunk", "[], true")
                    scanFailureMessage?.let {
                        callJs("onNativeLibraryScanFailed", JSONObject.quote(it))
                    }
                }
            }
        }
    }

    private fun openFileInExternalApp(filePath: String) {
        runOnUiThread {
            try {
                val file = File(filePath)
                if (!file.exists()) {
                    Toast.makeText(this, "File not found on storage", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val uri = FileProvider.getUriForFile(
                    this,
                    "${applicationContext.packageName}.fileprovider",
                    file
                )
                val lower = file.name.lowercase(Locale.US)
                val mime = when {
                    lower.endsWith(".mp3") || lower.endsWith(".m4a") -> "audio/*"
                    lower.endsWith(".pdf") -> "application/pdf"
                    else -> "video/*"
                }
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(viewIntent, "Open with"))
            } catch (e: Exception) {
                Toast.makeText(this, "Cannot open file: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun requestNotificationPermissionForDownload() {
        runOnUiThread {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun hasVideoReadPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        } else ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun hasAudioReadPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
        } else ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun hasMediaReadPermission(): Boolean = hasVideoReadPermission() && hasAudioReadPermission()

    private fun requestLibraryMediaPermissions() {
        runOnUiThread {
            val missing = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                buildList {
                    if (!hasVideoReadPermission()) add(Manifest.permission.READ_MEDIA_VIDEO)
                    if (!hasAudioReadPermission()) add(Manifest.permission.READ_MEDIA_AUDIO)
                }
            } else if (!hasMediaReadPermission()) {
                listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            } else emptyList()

            if (missing.isEmpty()) {
                callJs("onNativeLibraryPermissionState", JSONObject.quote("granted"))
                pushScannedLibraryToWeb(force = true)
                return@runOnUiThread
            }

            val permissionPrefs = getSharedPreferences("jet_library_permissions", Context.MODE_PRIVATE)
            val requestedBefore = permissionPrefs.getBoolean("media_permissions_requested", false)
            val canExplain = missing.any { shouldShowRequestPermissionRationale(it) }

            if (requestedBefore && !canExplain) {
                AlertDialog.Builder(this)
                    .setTitle("Media access needed")
                    .setMessage("Allow JET to access audio and video files so the Library can scan your device. Enable the missing permissions in App settings.")
                    .setPositiveButton("Open settings") { _, _ ->
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:$packageName")
                        })
                    }
                    .setNegativeButton("Not now") { _, _ ->
                        callJs("onNativeLibraryPermissionState", JSONObject.quote(if (hasVideoReadPermission() || hasAudioReadPermission()) "partial" else "denied"))
                        pushScannedLibraryToWeb(force = true)
                    }
                    .show()
                return@runOnUiThread
            }

            permissionPrefs.edit().putBoolean("media_permissions_requested", true).apply()
            callJs("onNativeLibraryPermissionState", JSONObject.quote("requesting"))
            libraryPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun isMobileDataConnected(): Boolean {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    }


    private fun currentCachedLibraryItems(): List<LibraryItemPayload> {
        return cachedLibraryItems ?: runCatching {
            if (libraryCacheFile.isFile) json.decodeFromString<List<LibraryItemPayload>>(libraryCacheFile.readText()) else emptyList()
        }.getOrDefault(emptyList())
    }

    private fun hasLibraryMutationReadPermission(filePath: String): Boolean {
        val ext = File(filePath).extension.lowercase(Locale.ROOT)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            when {
                ext in setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v") -> hasVideoReadPermission()
                ext in setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "wma") -> hasAudioReadPermission()
                else -> hasVideoReadPermission() || hasAudioReadPermission()
            }
        } else ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun beginLibraryMutation(action: String, filePath: String, requestedName: String? = null) {
        runOnUiThread {
            if (filePath.isBlank()) { Toast.makeText(this, "File path unavailable", Toast.LENGTH_SHORT).show(); return@runOnUiThread }
            pendingLibraryMutation = PendingLibraryMutation(action, filePath, requestedName)
            val missing = mutableListOf<String>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val ext = File(filePath).extension.lowercase(Locale.ROOT)
                if (ext in setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v")) {
                    if (!hasVideoReadPermission()) missing.add(Manifest.permission.READ_MEDIA_VIDEO)
                } else if (ext in setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "wma")) {
                    if (!hasAudioReadPermission()) missing.add(Manifest.permission.READ_MEDIA_AUDIO)
                } else {
                    if (!hasVideoReadPermission()) missing.add(Manifest.permission.READ_MEDIA_VIDEO)
                    if (!hasAudioReadPermission()) missing.add(Manifest.permission.READ_MEDIA_AUDIO)
                }
            } else {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.READ_EXTERNAL_STORAGE)
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            if (missing.isNotEmpty()) libraryMutationPermissionLauncher.launch(missing.distinct().toTypedArray())
            else continuePendingLibraryMutation()
        }
    }

    private fun continuePendingLibraryMutation(skipConsentRequest: Boolean = false) {
        val pending = pendingLibraryMutation ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            try { performLibraryMutation(pending, skipConsentRequest) }
            catch (error: Exception) {
                pendingLibraryMutation = null
                nativeDiag("ERROR", "STORAGE", pending.action.uppercase(Locale.US), "FAILED", "", shortDiagError(error))
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, error.message ?: "File operation failed", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun findLibraryMediaUri(file: File): Uri? {
        val collections = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        }
        val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DISPLAY_NAME)
        val path = file.canonicalPath
        for (collection in collections) {
            val exact = runCatching {
                contentResolver.query(collection, projection, MediaStore.MediaColumns.DATA + " = ?", arrayOf(path), null)?.use { cursor ->
                    if (cursor.moveToFirst()) ContentUris.withAppendedId(collection, cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))) else null
                }
            }.getOrNull()
            if (exact != null) return exact
            val byName = runCatching {
                contentResolver.query(collection, projection, MediaStore.MediaColumns.DISPLAY_NAME + " = ?", arrayOf(file.name), null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val index = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                        val rowPath = if (index >= 0) cursor.getString(index) else null
                        if (rowPath != null && runCatching { File(rowPath).canonicalPath == path }.getOrDefault(false)) {
                            return@use ContentUris.withAppendedId(collection, cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)))
                        }
                    }
                    null
                }
            }.getOrNull()
            if (byName != null) return byName
        }
        return null
    }

    private suspend fun performLibraryMutation(pending: PendingLibraryMutation, skipConsentRequest: Boolean) {
        val source = File(pending.filePath).canonicalFile
        require(source.isFile) { "File not found. Refresh Library and try again." }
        val sourceDir = source.parentFile
            ?: throw IllegalStateException("File not found. Refresh Library and try again.")
        // The Library lists every audio/video file on the device, so the old
        // guard (direct children of the JET download folder only) rejected
        // most listed files with "File is outside the JET Library". The
        // allowlist is now the library's own scanned set: a path may be
        // mutated only if the scan itself produced it (or it lives in the
        // JET folder), which keeps the bridge from being abused for
        // arbitrary paths that never appeared in the Library. Every
        // comparison uses canonical paths, so /sdcard-style aliases of the
        // same file pass the check.
        val inJetFolder = sourceDir == getJetDownloadDir().canonicalFile
        if (!inJetFolder) {
            val scannedPaths = currentCachedLibraryItems().mapNotNull { item ->
                runCatching { File(item.filePath).canonicalPath }.getOrNull()
            }.toHashSet()
            require(source.canonicalPath in scannedPaths) { "File is not in the Library. Refresh Library and try again." }
        }
        val newName = if (pending.action == "rename") {
            val clean = (pending.newName ?: "").trim().replace(Regex("""[\\\\/:*?"<>|]"""), "_").trim('.').take(100)
            require(clean.isNotBlank()) { "Enter a valid file name" }
            val name = if (clean.contains('.')) clean else clean + "." + source.extension
            // Rename stays in the file's own folder; the target used to be
            // computed inside the JET folder, corrupting the path records
            // of files that live anywhere else on the device.
            val target = File(sourceDir, name).canonicalFile
            require(target.parentFile == sourceDir) { "Invalid file name" }
            require(!target.exists() || target.canonicalPath == source.canonicalPath) { "A file with that name already exists" }
            name
        } else null
        // Permission model (v0.9.74): ask ONCE for All Files Access,
        // then operate on files directly and silently — never a
        // consent dialog per file. While the grant is missing, EVERY
        // mutation goes through the one-time explanation + Settings
        // hand-off (the stashed pending mutation resumes when the
        // user comes back). The MediaStore route now runs ONLY as
        // the last-resort fallback inside that prompt, when the
        // device cannot open the All Files Access settings screens.
        //
        // Root cause of the old per-file consent dialogs: files
        // inside the JET folder used to skip the prompt and go
        // straight to the MediaStore route. Those files are indexed
        // by the media scanner but NOT owned by JET, so on Android
        // 11+ MediaStore answered every delete/rename with a
        // RecoverableSecurityException — the system "Allow JET to
        // modify this file?" consent, once per file. (The JET-folder
        // test itself was also unreliable: getJetDownloadDir falls
        // back to the app-specific directory when the public folder
        // reports not writable, so "inside the JET folder" did not
        // mean what the routing assumed.)
        val allFilesAccess = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
        if (allFilesAccess) {
            performDirectLibraryMutation(pending, source, sourceDir, newName)
            return
        }
        if (libraryAccessPromptShownThisSession) {
            // The one-time explanation already ran this session and
            // access is still not granted: fail quietly instead of
            // showing the dialog for every file of a batch.
            pendingLibraryMutation = null
            nativeDiag("WARNING", "STORAGE", pending.action.uppercase(Locale.US), "FAILED", "PERMISSION", "All Files Access not granted")
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    this@MainActivity,
                    "File unchanged. Grant All Files Access to JET in Settings to delete or rename files.",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }
        libraryAccessPromptShownThisSession = true
        withContext(Dispatchers.Main) { promptLibraryAllFilesAccess(pending, source, sourceDir, newName) }
    }

    private suspend fun performMediaStoreLibraryMutation(pending: PendingLibraryMutation, skipConsentRequest: Boolean, source: File, sourceDir: File, newName: String?) {
        val uri = pending.mediaUri ?: findLibraryMediaUri(source) ?: throw IllegalStateException("File is not indexed in MediaStore. Refresh Library and try again.")
        try {
            if (pending.action == "rename") {
                val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) }
                check(contentResolver.update(uri, values, null, null) > 0) { "MediaStore could not rename this file" }
                val target = File(sourceDir, newName!!).canonicalFile
                downloadDao.getAll().firstOrNull { it.filePath == source.absolutePath }?.let { downloadDao.upsert(it.copy(filePath = target.absolutePath)) }
                MediaScannerConnection.scanFile(applicationContext, arrayOf(target.absolutePath), null, null)
                val items = currentCachedLibraryItems().map { if (it.filePath == source.absolutePath) it.copy(filePath = target.absolutePath, title = target.nameWithoutExtension) else it }
                cachedLibraryItems = items
                runCatching { libraryCacheFile.writeText(json.encodeToString(items)) }
                callJs("onNativeLibraryItemRenamed", listOf(source.absolutePath, target.absolutePath, target.name).joinToString(",") { JSONObject.quote(it) })
                pendingLibraryMutation = null
                // Item 10: no full rescan — JS updated the item in place.
                lastLibraryMutationAtMs = SystemClock.elapsedRealtime()
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "File renamed", Toast.LENGTH_SHORT).show() }
            } else {
                val thumbnailKey = (source.absolutePath + "|" + source.length() + "|" + source.lastModified()).hashCode().toUInt().toString(16)
                check(contentResolver.delete(uri, null, null) > 0) { "MediaStore could not delete this file" }
                downloadDao.getAll().firstOrNull { it.filePath == source.absolutePath }?.let { downloadDao.deleteById(it.id) }
                val items = currentCachedLibraryItems().filterNot { it.filePath == source.absolutePath }
                cachedLibraryItems = items
                runCatching { libraryCacheFile.writeText(json.encodeToString(items)) }
                runCatching { File(libraryThumbnailCacheDir, "$thumbnailKey.txt").delete() }
                callJs("onNativeLibraryItemDeleted", JSONObject.quote(source.absolutePath))
                pendingLibraryMutation = null
                // Item 10: no full rescan — JS removed the card in place.
                lastLibraryMutationAtMs = SystemClock.elapsedRealtime()
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "File deleted", Toast.LENGTH_SHORT).show() }
            }
        } catch (error: android.app.RecoverableSecurityException) {
            if (skipConsentRequest) throw error
            withContext(Dispatchers.Main) { launchLibraryConsent(error.userAction.actionIntent.intentSender, pending.copy(mediaUri = uri)) }
        } catch (error: SecurityException) {
            if (skipConsentRequest || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) throw error
            withContext(Dispatchers.Main) {
                val consent = if (pending.action == "rename") MediaStore.createWriteRequest(contentResolver, listOf(uri))
                else MediaStore.createDeleteRequest(contentResolver, listOf(uri))
                pendingLibraryMutation = pending.copy(mediaUri = uri)
                libraryMutationConsentLauncher.launch(IntentSenderRequest.Builder(consent.intentSender).build())
            }
        }
    }

    /**
     * Delete/rename with direct file operations — the normal route once
     * All Files Access is held (and on API 29's legacy storage). No
     * per-file system consent dialog is involved. MediaStore is only
     * nudged afterwards so its index drops the old path; the library UI
     * is updated through the same callbacks as the MediaStore route, so
     * cards move only after the file operation actually succeeded.
     */
    private suspend fun performDirectLibraryMutation(pending: PendingLibraryMutation, source: File, sourceDir: File, newName: String?) {
        // Resolve the MediaStore row BEFORE touching the file; afterwards
        // the old path no longer resolves.
        val mediaUri = runCatching { findLibraryMediaUri(source) }.getOrNull()
        if (pending.action == "rename") {
            val target = File(sourceDir, newName!!).canonicalFile
            check(source.renameTo(target)) { "Could not rename this file" }
            if (mediaUri != null) runCatching {
                val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) }
                contentResolver.update(mediaUri, values, null, null)
            }
            MediaScannerConnection.scanFile(applicationContext, arrayOf(source.absolutePath, target.absolutePath), null, null)
            downloadDao.getAll().firstOrNull { it.filePath == source.absolutePath }?.let { downloadDao.upsert(it.copy(filePath = target.absolutePath)) }
            val items = currentCachedLibraryItems().map { if (it.filePath == source.absolutePath) it.copy(filePath = target.absolutePath, title = target.nameWithoutExtension) else it }
            cachedLibraryItems = items
            runCatching { libraryCacheFile.writeText(json.encodeToString(items)) }
            callJs("onNativeLibraryItemRenamed", listOf(source.absolutePath, target.absolutePath, target.name).joinToString(",") { JSONObject.quote(it) })
            pendingLibraryMutation = null
            // Item 10: no full rescan — the JS callback above already
            // updated the item in place.
            lastLibraryMutationAtMs = SystemClock.elapsedRealtime()
            withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "File renamed", Toast.LENGTH_SHORT).show() }
        } else {
            val thumbnailKey = (source.absolutePath + "|" + source.length() + "|" + source.lastModified()).hashCode().toUInt().toString(16)
            check(source.delete()) { "Could not delete this file" }
            if (mediaUri != null) runCatching { contentResolver.delete(mediaUri, null, null) }
            MediaScannerConnection.scanFile(applicationContext, arrayOf(source.absolutePath), null, null)
            downloadDao.getAll().firstOrNull { it.filePath == source.absolutePath }?.let { downloadDao.deleteById(it.id) }
            val items = currentCachedLibraryItems().filterNot { it.filePath == source.absolutePath }
            cachedLibraryItems = items
            runCatching { libraryCacheFile.writeText(json.encodeToString(items)) }
            runCatching { File(libraryThumbnailCacheDir, "$thumbnailKey.txt").delete() }
            callJs("onNativeLibraryItemDeleted", JSONObject.quote(source.absolutePath))
            pendingLibraryMutation = null
            // Item 10: no full rescan — the JS callback above already
            // removed the card in place.
            lastLibraryMutationAtMs = SystemClock.elapsedRealtime()
            withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "File deleted", Toast.LENGTH_SHORT).show() }
        }
    }

    /**
     * The one-time All Files Access ask: a single explanation dialog, then
     * this app's All Files Access settings screen. The pending mutation
     * stays stashed; libraryAllFilesAccessLauncher resumes it after the
     * grant. Only if the device cannot open the settings screens at all
     * does the mutation fall back to the per-file MediaStore consent
     * route (last resort). Shown at most once per mutation session —
     * see libraryAccessPromptShownThisSession.
     */
    private fun promptLibraryAllFilesAccess(pending: PendingLibraryMutation, source: File, sourceDir: File, newName: String?) {
        pendingLibraryMutation = pending
        AlertDialog.Builder(this)
            .setTitle("Allow All Files Access")
            .setMessage("To delete or rename videos and songs in the Library, JET needs All Files Access — the same one-time permission file managers ask for. You grant it once, and after that delete and rename work everywhere without asking again.")
            .setPositiveButton("Open Settings") { _, _ ->
                val appSettings = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                val opened = runCatching { libraryAllFilesAccessLauncher.launch(appSettings); true }
                    .recoverCatching { libraryAllFilesAccessLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); true }
                    .getOrDefault(false)
                if (!opened) {
                    lifecycleScope.launch(Dispatchers.IO) {
                        try { performMediaStoreLibraryMutation(pending, false, source, sourceDir, newName) }
                        catch (error: Exception) {
                            pendingLibraryMutation = null
                            withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, error.message ?: "File operation failed", Toast.LENGTH_LONG).show() }
                        }
                    }
                }
            }
            .setNegativeButton("Cancel") { _, _ ->
                pendingLibraryMutation = null
                Toast.makeText(this, "File unchanged. All Files Access is needed to delete or rename Library files.", Toast.LENGTH_LONG).show()
            }
            .setOnCancelListener {
                if (pendingLibraryMutation == pending) pendingLibraryMutation = null
            }
            .show()
    }

    private fun launchLibraryConsent(sender: IntentSender, pending: PendingLibraryMutation) {
        pendingLibraryMutation = pending
        libraryMutationConsentLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    inner class JetNativeBridge {

        /**
         * Item 5 (v0.9.77): the UI WebView pushes the ACTIVE app
         * theme's own bar colours (read from its CSS variables:
         * --bg-surface / --text-primary / --text-muted /
         * --accent-primary / --border-subtle) on every applyTheme —
         * startup, theme picks and system dark/light flips — so the
         * native tab bar and bottom nav wear the same palette as
         * the app instead of the generic light/dark one. The values
         * are validated, persisted for the next cold start, and
         * applied through the normal chrome recolour.
         */
        @JavascriptInterface
        fun setThemeColors(colorsJson: String) {
            val parsed = runCatching {
                val obj = JSONObject(colorsJson)
                intArrayOf(
                    Color.parseColor(obj.getString("bg").trim()),
                    Color.parseColor(obj.getString("text").trim()),
                    Color.parseColor(obj.getString("muted").trim()),
                    Color.parseColor(obj.getString("accent").trim()),
                    Color.parseColor(obj.getString("divider").trim())
                )
            }.getOrNull() ?: return
            runOnUiThread {
                customChromeColors = parsed
                runCatching {
                    getSharedPreferences(CHROME_COLORS_PREFS, Context.MODE_PRIVATE).edit()
                        .putString("bg", hexColorString(parsed[0]))
                        .putString("text", hexColorString(parsed[1]))
                        .putString("muted", hexColorString(parsed[2]))
                        .putString("accent", hexColorString(parsed[3]))
                        .putString("divider", hexColorString(parsed[4]))
                        .apply()
                }
                applyChromeTheme(browserDarkTheme)
            }
        }

        @JavascriptInterface
        fun setThemeMode(mode: String) {
            val selectedMode = mode.trim().lowercase(Locale.ROOT)
            if (selectedMode !in setOf(
                    PreferencesManager.THEME_SYSTEM,
                    PreferencesManager.THEME_DARK,
                    PreferencesManager.THEME_LIGHT,
                    PreferencesManager.THEME_WARM,
                    PreferencesManager.THEME_OCEAN
                )
            ) return

            lifecycleScope.launch {
                preferencesManager.setThemeMode(selectedMode)
                withContext(Dispatchers.Main) {
                    AppCompatDelegate.setDefaultNightMode(appCompatNightMode(selectedMode))
                    applySystemBarTheme(selectedMode)
                    applyChromeTheme(isDarkTheme(selectedMode))
                }
            }
        }

        @JavascriptInterface
        fun getDownloadSettingsJson(): String {
            val prefs = runBlocking { preferencesManager.getDownloadPreferences() }
            return JSONObject().apply {
                put("defaultQuality", prefs.defaultQuality)
                put("saveSubtitles", prefs.saveSubtitles)
                put("maxDownloadTasks", prefs.maxDownloadTasks)
                put("speedLimitKbps", prefs.speedLimitKbps)
                put("allowMobileData", prefs.allowMobileData)
                put("libraryGridColumns", prefs.libraryGridColumns)
                put("downloadPath", getJetDownloadDir().absolutePath)
            }.toString()
        }

        @JavascriptInterface
        fun setDownloadPreference(key: String, value: String) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { preferencesManager.setDownloadPreference(key, value) }
                    .onFailure { Log.w("JET-Settings", "Invalid preference: " + key, it) }
            }
        }

        @JavascriptInterface
        fun getAppVersionName(): String = packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"

        @JavascriptInterface
        fun getPlayerSettingsJson(): String {
            val prefs = PlayerPrefsManager(this@MainActivity)
            return JSONObject().apply {
                put("playerColor", prefs.savedPlayerColor)
                put("playbackSpeed", prefs.savedPlaybackSpeed.toDouble())
                put("autoPlayNext", prefs.autoPlayNext)
                put("keepScreenOn", prefs.keepScreenOn)
            }.toString()
        }

        @JavascriptInterface
        fun setPlayerPreference(key: String, value: String) {
            runCatching {
                val prefs = PlayerPrefsManager(this@MainActivity)
                when (key) {
                    "playerColor" -> prefs.savedPlayerColor = value
                    "playbackSpeed" -> prefs.savedPlaybackSpeed = value.toFloat().coerceIn(0.5f, 2f)
                    "autoPlayNext" -> prefs.autoPlayNext = value.toBooleanStrict()
                    "keepScreenOn" -> prefs.keepScreenOn = value.toBooleanStrict()
                    else -> throw IllegalArgumentException("Unknown player preference")
                }
            }.onFailure { Log.w("JET-PlayerSettings", "Invalid player preference: " + key, it) }
        }

        @JavascriptInterface
        fun getDiagnosticSettingsJson(): String = runBlocking { diagnosticRecorder.settingsJson() }
        @JavascriptInterface
        fun getRecentDiagnosticLogsJson(): String = runBlocking { diagnosticRecorder.recentLogsJson() }
        @JavascriptInterface
        fun getNativeDiagLogJson(): String {
            val entries = synchronized(nativeDiagLock) { org.json.JSONArray(java.util.ArrayList(nativeDiagLog)) }
            return entries.toString()
        }
        @JavascriptInterface
        fun clearNativeDiagLog() {
            synchronized(nativeDiagLock) { nativeDiagLog.clear() }
        }
        @JavascriptInterface
        fun setDiagnosticPreference(name: String, enabled: Boolean) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { diagnosticRecorder.setPreference(name, enabled); diagnosticRecorder.flushPending() }
                runOnUiThread { callJs("onNativeDiagnosticResult", "true,${JSONObject.quote("Settings saved.")}") }
            }
        }
        @JavascriptInterface
        fun sendDiagnosticReport(payload: String) {
            lifecycleScope.launch(Dispatchers.IO) {
                val result = runCatching {
                    val data = JSONObject(payload)
                    val includeLogs = data.optJSONArray("logs")?.length()?.let { it > 0 } ?: false
                    diagnosticRecorder.submitReport(data.optString("category"), data.optString("description"), includeLogs)
                }.getOrDefault(false)
                runOnUiThread { callJs("onNativeDiagnosticResult", "${result},${JSONObject.quote(if (result) "রিপোর্ট পাঠানো হয়েছে।" else "রিপোর্ট পাঠানো যায়নি।")}") }
            }
        }
        @JavascriptInterface
        fun deleteDiagnosticData() {
            lifecycleScope.launch(Dispatchers.IO) {
                val result = diagnosticRecorder.deleteMyData()
                runOnUiThread { callJs("onNativeDiagnosticResult", "${result},${JSONObject.quote(if (result) "কাঁচা ডেটা মুছে ফেলার অনুরোধ সম্পন্ন। অজ্ঞাত সারাংশ গণনা থাকতে পারে।" else "ডেটা মুছতে অনুরোধ ব্যর্থ হয়েছে।")}") }
            }
        }

        @JavascriptInterface
        fun pickFeedbackMedia(maxItems: Int) {
            runOnUiThread { feedbackMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
        }

        @JavascriptInterface
        fun submitFeedback(payload: String) {
            val helperUrl = BuildConfig.JET_FEEDBACK_HELPER_URL.trim()
            if (helperUrl.isBlank()) {
                callJs("onNativeFeedbackResult", "false,${JSONObject.quote("Feedback service is not configured yet.")}")
                return
            }
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val input = JSONObject(payload)
                    val details = input.optString("details").trim().take(1000)
                    if (details.isBlank()) throw IllegalArgumentException("Please enter feedback details.")
                    val attachments = org.json.JSONArray()
                    val selected = input.optJSONArray("attachments") ?: org.json.JSONArray()
                    for (i in 0 until minOf(selected.length(), 9)) {
                        val uri = Uri.parse(selected.getString(i))
                        val bytes = contentResolver.openInputStream(uri)?.use { stream ->
                            val out = ByteArrayOutputStream(); val buffer = ByteArray(8192); var total = 0
                            while (true) { val n = stream.read(buffer); if (n <= 0) break; total += n
                                if (total > 5 * 1024 * 1024) throw IllegalArgumentException("Each attachment must be 5 MB or smaller.")
                                out.write(buffer, 0, n) }
                            out.toByteArray()
                        } ?: continue
                        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "attachment-$i"
                        attachments.put(JSONObject().put("name", name).put("mime", contentResolver.getType(uri) ?: "application/octet-stream").put("base64", Base64.encodeToString(bytes, Base64.NO_WRAP)))
                    }
                    val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
                    val body = JSONObject().put("details", details).put("contact", input.optString("contact").take(160)).put("attachments", attachments)
                        .put("diagnostics", JSONObject().put("appVersion", version).put("androidVersion", Build.VERSION.RELEASE ?: "unknown").put("deviceModel", Build.MODEL ?: "unknown"))
                    val request = Request.Builder().url(helperUrl).post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
                    okHttpClient.newCall(request).execute().use { if (!it.isSuccessful) throw IllegalStateException("Feedback service returned HTTP ${it.code}.") }
                    callJs("onNativeFeedbackResult", "true,${JSONObject.quote("")}")
                } catch (error: Exception) {
                    Log.e("JET-Feedback", "Feedback submission failed", error)
                    callJs("onNativeFeedbackResult", "false,${JSONObject.quote(error.message ?: "Could not send feedback.")}")
                }
            }
        }

        @JavascriptInterface
        fun shareApp() {
            runOnUiThread {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Try JET — Android video and audio downloader.")
                }
                startActivity(Intent.createChooser(intent, "Share JET"))
            }
        }

        @JavascriptInterface
        fun setClipboardAutoDetect(enabled: Boolean) {
            clipboardDetectEnabled = enabled
            lifecycleScope.launch {
                preferencesManager.setClipboardDetect(enabled)
            }
        }

        @JavascriptInterface
        fun getClipboardUrl(): String {
            return try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString() ?: ""
                extractFirstUrl(text) ?: ""
            } catch (_: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun getOpenSourceLicensesJson(): String {
            val list = listOf(
                OpenSourceLicenseItem(
                    name = "NewPipe Extractor",
                    license = "GPLv3",
                    category = "Media Stream Extraction",
                    description = "Extracts stream metadata, audio, and video URLs from streaming services.",
                    url = "https://github.com/TeamNewPipe/NewPipeExtractor"
                ),
                OpenSourceLicenseItem(
                    name = "AndroidX Media3",
                    license = "Apache 2.0",
                    category = "ExoPlayer & Media Playback",
                    description = "Hardware-accelerated video and audio playback engine for Android.",
                    url = "https://developer.android.com/jetpack/androidx/releases/media3"
                ),
                OpenSourceLicenseItem(
                    name = "AndroidX Room",
                    license = "Apache 2.0",
                    category = "Local SQLite Persistence",
                    description = "Structured database storage for download history and metadata.",
                    url = "https://developer.android.com/jetpack/androidx/releases/room"
                ),
                OpenSourceLicenseItem(
                    name = "AndroidX Navigation",
                    license = "Apache 2.0",
                    category = "App Navigation Architecture",
                    description = "Consistent navigation and back-stack handling across screens.",
                    url = "https://developer.android.com/jetpack/androidx/releases/navigation"
                ),
                OpenSourceLicenseItem(
                    name = "AndroidX DataStore",
                    license = "Apache 2.0",
                    category = "Preferences Storage",
                    description = "Asynchronous key-value storage for theme and app settings.",
                    url = "https://developer.android.com/jetpack/androidx/releases/datastore"
                ),
                OpenSourceLicenseItem(
                    name = "Koin",
                    license = "Apache 2.0",
                    category = "Dependency Injection",
                    description = "Lightweight pragmatic dependency injection framework for Kotlin.",
                    url = "https://insert-koin.io"
                ),
                OpenSourceLicenseItem(
                    name = "Coil",
                    license = "Apache 2.0",
                    category = "Image Loading",
                    description = "Coroutine-backed image and thumbnail loading library for Android.",
                    url = "https://coil-kt.github.io/coil/"
                ),
                OpenSourceLicenseItem(
                    name = "OkHttp",
                    license = "Apache 2.0",
                    category = "HTTP & Stream Networking",
                    description = "Efficient HTTP/2 client powering NewPipe Extractor and stream downloads.",
                    url = "https://square.github.io/okhttp/"
                ),
                OpenSourceLicenseItem(
                    name = "Kotlin Coroutines & Serialization",
                    license = "Apache 2.0",
                    category = "Concurrency & JSON Parsing",
                    description = "Structured asynchronous concurrency and multiplatform JSON serialization.",
                    url = "https://github.com/Kotlin/kotlinx.coroutines"
                )
            )
            return json.encodeToString(list)
        }

        private fun prewarmGoogleVideoUrls(videoId: String, streams: List<Pair<Int, String>>) {
            streams.distinctBy { it.first }.forEach { (itag, streamUrl) ->
                if (itag <= 0 || streamUrl.isBlank()) return@forEach
                val host = runCatching { Uri.parse(streamUrl).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
                if (host != "googlevideo.com" && !host.endsWith(".googlevideo.com")) return@forEach
                val cacheKey = videoId + ":" + itag
                lifecycleScope.launch(Dispatchers.IO) {
                    if (prefetchedStreamChunks.get(cacheKey)?.let { System.currentTimeMillis() - it.cachedAtMs in 0..prefetchedStreamChunkTtlMs } == true) return@launch
                    val request = Request.Builder().url(streamUrl).get()
                        .header("Range", "bytes=0-262143")
                        .header("Accept-Encoding", "identity")
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
                        .header("Origin", "https://www.youtube.com")
                        .header("Referer", "https://www.youtube.com/")
                        .build()
                    runCatching {
                        okHttpClient.newCall(request).execute().use { response ->
                            if (response.code != 206) return@use
                            val range = response.header("Content-Range") ?: return@use
                            val match = Regex("bytes 0-(\\d+)/(\\d+)").find(range) ?: return@use
                            val total = match.groupValues[2].toLongOrNull() ?: return@use
                            val bytes = response.body?.bytes() ?: return@use
                            if (bytes.isNotEmpty() && bytes.size <= firstStreamChunkBytes && bytes.size.toLong() <= total) {
                                prefetchedStreamChunks.put(cacheKey, PrefetchedStreamChunk(bytes, total, System.currentTimeMillis()))
                            }
                        }
                    }.onFailure { Log.d("JET-Prewarm", "Googlevideo prebuffer skipped: " + (it.message ?: "network error")) }
                }
            }
        }
        private suspend fun buildNewPipeMediaInfoPayload(
            info: StreamInfo, mediaUrl: String, onUpdate: (MediaInfoPayload) -> Unit
        ): MediaInfoPayload = kotlinx.coroutines.coroutineScope {
            val bestThumb = info.thumbnails.maxByOrNull { it.width }?.url ?: ""
            val durationSec = info.duration.toLong()
            val bestAudio = info.audioStreams.filter { it.isUrl }.maxByOrNull { it.averageBitrate }
            fun shortSide(width: Int, height: Int): Int =
                if (width > 0 && height > 0) minOf(width, height) else maxOf(width, height)

            val streamSizes = mutableMapOf<String, StreamSizePayload>()
            listOf("aud-70" to 70L, "aud-128" to 128L, "aud-160" to 160L, "aud-320" to 320L)
                .forEach { (id, bitrateKbps) ->
                    val bytes = (bitrateKbps * 1000L * durationSec) / 8L
                    streamSizes[id] = StreamSizePayload(sizeText = "~ " + formatBytes(bytes), sizeBytes = bytes, available = true)
                    logSizeResult(id, bytes, "estimate", 0L)
                }

            val audioMeta = readExtractedStreamLength(
                mediaUrl, "Audio", bestAudio?.url, bestAudio?.getItagItem()?.getContentLength() ?: 0L
            )
            val audioEstimate = estimateBytesFromBitrateKbps(
                bestAudio?.averageBitrate?.takeIf { it > 0 }?.toDouble() ?: 128.0, durationSec
            )
            var audioBytes = audioMeta.bytes.takeIf { it > 0L } ?: audioEstimate
            if (audioMeta.bytes <= 0L) logSizeResult("Audio", audioBytes, "estimate", audioMeta.elapsedMs)
            streamSizes["aud-fast"] = StreamSizePayload(
                sizeText = if (audioMeta.bytes > 0L) formatBytes(audioBytes) else "~ " + formatBytes(audioBytes),
                sizeBytes = audioBytes,
                available = audioBytes > 0L
            )

            data class VideoEntry(
                val id: String, val quality: String,
                val video: org.schabi.newpipe.extractor.stream.VideoStream,
                val needsAudio: Boolean, var bytes: Long
            )
            val entries = mutableListOf<VideoEntry>()
            val pending = mutableListOf<PendingSizeLookup>()
            if (audioMeta.bytes <= 0L) bestAudio?.url?.takeIf { it.isNotBlank() }?.let {
                pending.add(PendingSizeLookup("aud-fast", "Audio", it, true))
            }

            val actualVideos = (info.videoOnlyStreams + info.videoStreams)
                .filter { it.isUrl && shortSide(it.width, it.height) > 0 }
            actualVideos.groupBy { videoResolutionId(shortSide(it.width, it.height)) }
                .filterKeys { it.isNotBlank() }
                .forEach { (id, candidates) ->
                    // At 4K, prefer the VP9/webm stream over AV1/mp4 at the same
                    // height: VP9 decodes on devices without AV1 hardware support,
                    // so the downloaded file stays playable in-app.
                    val preferWebm = id == "vid-4k"
                    val video = candidates.maxWithOrNull(
                        compareBy<org.schabi.newpipe.extractor.stream.VideoStream>(
                            { shortSide(it.width, it.height) },
                            { if (preferWebm && it.format?.suffix.equals("webm", ignoreCase = true)) 1 else 0 },
                            { it.bitrate }
                        )
                    ) ?: return@forEach
                    val short = shortSide(video.width, video.height)
                    val quality = videoResolutionLabel(short)
                    val meta = readExtractedStreamLength(
                        mediaUrl, id, video.url, video.getItagItem()?.getContentLength() ?: 0L
                    )
                    val estimate = if (video.bitrate > 0)
                        estimateBytesFromBitrateBps(video.bitrate.toDouble(), durationSec)
                    else estimateBytesFromBitrateKbps(fallbackVideoBitrateKbps(short), durationSec)
                    val videoBytes = meta.bytes.takeIf { it > 0L } ?: estimate
                    val needsAudio = video.isVideoOnly || video.bitrate <= 0
                    entries.add(VideoEntry(id, quality, video, needsAudio, videoBytes))
                    if (meta.bytes <= 0L) {
                        logSizeResult(quality, videoBytes + if (needsAudio) audioBytes else 0L, "estimate", meta.elapsedMs)
                        video.url?.takeIf { it.isNotBlank() }?.let {
                            pending.add(PendingSizeLookup(id, quality, it, false))
                        }
                    }
                }

            fun refreshVideos() {
                entries.forEach { entry ->
                    val video = entry.video
                    val short = shortSide(video.width, video.height)
                    val total = entry.bytes + if (entry.needsAudio) audioBytes else 0L
                    val exact = synchronized(mediaQualitySizeCache) {
                        mediaQualitySizeCache.get(mediaQualitySizeKey(mediaUrl, entry.id))
                    } != null
                    streamSizes[entry.id] = StreamSizePayload(
                        sizeText = if (exact) formatBytes(total) else "~ " + formatBytes(total),
                        sizeBytes = total,
                        available = true,
                        itag = video.getItag().takeIf { it > 0 },
                        height = video.getHeight().takeIf { it > 0 },
                        shortSide = short,
                        resolution = videoResolutionLabel(short)
                    )
                }
            }

            val topVideo = (info.videoOnlyStreams + info.videoStreams)
                .filter { it.isUrl && it.getHeight() <= 1080 }
                .maxWithOrNull(compareBy<org.schabi.newpipe.extractor.stream.VideoStream>({ it.getHeight() }, { it.bitrate }))
                ?: (info.videoOnlyStreams + info.videoStreams).filter { it.isUrl }
                    .maxWithOrNull(compareBy<org.schabi.newpipe.extractor.stream.VideoStream>({ it.getHeight() }, { it.bitrate }))
            val topAudio = info.audioStreams.filter { it.isUrl }.maxByOrNull { it.averageBitrate }
            val prewarmStreams = listOfNotNull(
                topVideo?.url?.let { topVideo.getItag() to it },
                topAudio?.url?.let { topAudio.getItag() to it }
            )
            prewarmGoogleVideoUrls(info.id, prewarmStreams)

            fun snapshot() = MediaInfoPayload(
                ok = true, title = info.name ?: "JET Media Stream",
                duration = formatDuration(info.duration.toInt()), thumbnail = bestThumb,
                uploader = info.uploaderName ?: "", extractor = "NewPipe Extractor",
                streams = streamSizes.toMutableMap()
            )
            refreshVideos()
            onUpdate(snapshot())

            suspend fun resolveBatch(batch: List<PendingSizeLookup>) {
                if (batch.isEmpty()) return
                val results = batch.map { task ->
                    async(Dispatchers.IO) { task to fetchMissingStreamLength(mediaUrl, task.quality, task.url) }
                }.map { it.await() }
                results.forEach { (task, result) ->
                    if (result.bytes > 0L) {
                        if (task.audio) {
                            audioBytes = result.bytes
                            streamSizes["aud-fast"] = StreamSizePayload(sizeText = formatBytes(audioBytes), sizeBytes = audioBytes, available = true)
                        } else {
                            entries.firstOrNull { it.id == task.id }?.bytes = result.bytes
                        }
                    } else if (task.audio) {
                        logSizeResult("Audio", audioBytes, "estimate", result.elapsedMs)
                    } else {
                        val entry = entries.firstOrNull { it.id == task.id } ?: return@forEach
                        logSizeResult(entry.quality, entry.bytes + if (entry.needsAudio) audioBytes else 0L, "estimate", result.elapsedMs)
                    }
                }
                refreshVideos()
                onUpdate(snapshot())
            }

            val priority = pending.filter { it.audio || it.id in setOf("vid-4k", "vid-2k", "vid-1080", "vid-720", "vid-480") }
            val lazy = pending.filterNot { it.audio || it.id in setOf("vid-4k", "vid-2k", "vid-1080", "vid-720", "vid-480") }
            resolveBatch(priority)
            resolveBatch(lazy)
            snapshot()
        }

        @JavascriptInterface
        fun prefetchMediaInfo(url: String) {
            val cacheKey=normalizeMediaInfoUrl(url)
            if(cacheKey.isBlank())return
            val job=lifecycleScope.launch(Dispatchers.IO,start=CoroutineStart.LAZY){
                try{
                    val info=getOrFetchStreamInfo(url)
                    buildNewPipeMediaInfoPayload(info, url) { payload ->
                        callJs("onNativePrefetchedMediaInfo",JSONObject.quote(url)+","+JSONObject.quote(json.encodeToString(payload)))
                    }
                }catch(_:CancellationException){
                    // Clearing/editing the URL invalidates this silent request.
                }catch(_:Exception){
                    // Unsupported URLs/network errors are deliberately silent and uncached.
                    callJs("onNativePrefetchFailed",JSONObject.quote(url))
                }finally{
                    mediaInfoPrefetchJobs.remove(cacheKey,currentCoroutineContext()[Job])
                }
            }
            val existing=mediaInfoPrefetchJobs.putIfAbsent(cacheKey,job)
            if(existing==null)job.start() else job.cancel()
        }

        @JavascriptInterface
        fun cancelMediaInfoPrefetch(url: String) {
            val cacheKey=normalizeMediaInfoUrl(url)
            if(cacheKey.isBlank())return
            mediaInfoPrefetchJobs.remove(cacheKey)?.cancel()
        }

        @JavascriptInterface
        fun fetchMediaInfo(url: String) {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    // A prefetched StreamInfo is reused; concurrent requests share one extraction.
                    val info = getOrFetchStreamInfo(url)
                    buildNewPipeMediaInfoPayload(info, url) { payload ->
                        callJs("onNativeMediaInfo", json.encodeToString(payload))
                    }
                } catch (npError: Exception) {
                    // 2. Fallback to yt-dlp for sites outside NewPipe Extractor
                    try {
                        ensureYtDlpInitialized()
                        val metadataRequest = YoutubeDLRequest(url).apply {
                            addOption("--dump-single-json")
                            addOption("--no-playlist")
                            addOption("--no-check-certificates")
                            addOption("--cache-dir", File(noBackupFilesDir, "yt-dlp-cache").apply { mkdirs() }.absolutePath)
                            addOption("--no-warnings")
                            applyYtDlpNetworkOptions(this)
                            // Let yt-dlp choose supported YouTube clients automatically.
                        }
                        val info = synchronized(ytDlpEngineLock) {
                            YoutubeDL.getInstance().getInfo(metadataRequest)
                        }
                        val durationSec = info.duration.toLong()
                        val formats = info.formats.orEmpty()

                        fun formatBytes(
                            exactBytes: Long,
                            approximateBytes: Long,
                            bitrateKbps: Double,
                            durationSec: Long
                        ): Long {
                            if (exactBytes > 0L) return exactBytes
                            // Ignore approximate container estimates; fall back to bitrate only when exact length is absent.
                            // yt-dlp tbr/abr are in kbps. Estimate bytes from bitrate and duration.
                            if (bitrateKbps > 0.0 && durationSec > 0L) {
                                return (bitrateKbps * 1000.0 / 8.0 * durationSec).toLong()
                            }
                            return 0L
                        }

                        fun sizeLabel(bytes: Long): String =
                            if (bytes > 0L) String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
                            else "Approx. unavailable"

                        fun shortSide(width: Int, height: Int): Int =
                            if (width > 0) minOf(width, height) else height

                        val audioFormats = formats.filter {
                            it.acodec != null && it.acodec != "none" &&
                                (it.vcodec == null || it.vcodec == "none") &&
                                !it.url.isNullOrBlank()
                        }
                        val bestAudioFormat = audioFormats.maxByOrNull {
                            (it.abr.takeIf { bitrate -> bitrate > 0 } ?: it.tbr).toLong()
                        }
                        val bestAudioBytes = bestAudioFormat?.let { audioFormat ->
                            resolveExactStreamContentLength(audioFormat.url).takeIf { it > 0L } ?: formatBytes(
                                audioFormat.fileSize,
                                audioFormat.fileSizeApproximate,
                                (audioFormat.abr.takeIf { bitrate -> bitrate > 0 } ?: audioFormat.tbr).toDouble(),
                                durationSec
                            )
                        }?.takeIf { it > 0L } ?: estimateBytesFromBitrateKbps(128.0, durationSec)

                        val streamSizes = mutableMapOf<String, StreamSizePayload>()
                        listOf(
                            "aud-70" to 70L,
                            "aud-128" to 128L,
                            "aud-160" to 160L,
                            "aud-320" to 320L
                        ).forEach { (id, targetKbps) ->
                            val audioFormat = audioFormats.minByOrNull {
                                kotlin.math.abs(
                                    (it.abr.takeIf { bitrate -> bitrate > 0 } ?: it.tbr).toLong() - targetKbps
                                )
                            }
                            val bytes = audioFormat?.let {
                                formatBytes(
                                    it.fileSize,
                                    it.fileSizeApproximate,
                                    (it.abr.takeIf { bitrate -> bitrate > 0 } ?: it.tbr).toDouble(),
                                    durationSec
                                )
                            } ?: (targetKbps.toDouble() * 1000.0 * durationSec.coerceAtLeast(0L).toDouble() / 8.0).toLong()
                            streamSizes[id] = StreamSizePayload(
                                sizeText = sizeLabel(bytes), sizeBytes = bytes, available = bytes > 0L
                            )
                        }
                        streamSizes["aud-fast"] = StreamSizePayload(
                            sizeText = sizeLabel(bestAudioBytes), sizeBytes = bestAudioBytes, available = bestAudioBytes > 0L
                        )

                        val videoCandidates = formats.filter { format ->
                            val streamUrl = format.url ?: return@filter false
                            format.vcodec != null && format.vcodec != "none" &&
                                streamUrl.isNotBlank() &&
                                streamUrl.startsWith("https://", ignoreCase = true) &&
                                !streamUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true) &&
                                !streamUrl.substringBefore('?').endsWith(".mpd", ignoreCase = true) &&
                                shortSide(format.width, format.height) > 0
                        }
                        // Publish only real extracted formats, grouped by short-side resolution.
                        videoCandidates.groupBy { videoResolutionId(shortSide(it.width, it.height)) }
                            .filterKeys { it.isNotBlank() }
                            .forEach { (id, candidates) ->
                                val videoFormat = candidates.maxWithOrNull(
                                    compareBy<com.yausername.youtubedl_android.mapper.VideoFormat>(
                                        { if (it.fileSize > 0L || it.fileSizeApproximate > 0L) 1 else 0 },
                                        { shortSide(it.width, it.height) }, { it.tbr }
                                    )
                                ) ?: return@forEach
                                val short = shortSide(videoFormat.width, videoFormat.height)
                                val videoBytes = resolveExactStreamContentLength(videoFormat.url).takeIf { it > 0L }
                                    ?: formatBytes(
                                        videoFormat.fileSize, videoFormat.fileSizeApproximate,
                                        videoFormat.tbr.toDouble(), durationSec
                                    ).takeIf { it > 0L } ?: estimateBytesFromBitrateKbps(
                                        videoFormat.tbr.takeIf { it > 0 }?.toDouble()
                                            ?: fallbackVideoBitrateKbps(short), durationSec
                                    )
                                val isVideoOnly = videoFormat.acodec == null || videoFormat.acodec == "none" || videoFormat.tbr <= 0
                                val totalBytes = if (isVideoOnly) videoBytes + bestAudioBytes else videoBytes
                                streamSizes[id] = StreamSizePayload(
                                    sizeText = sizeLabel(totalBytes), sizeBytes = totalBytes, available = true,
                                    height = videoFormat.height, shortSide = short,
                                    resolution = videoResolutionLabel(short)
                                )
                            }

                        // yt-dlp fallback format IDs are not NewPipe itags; only NewPipe streams use this cache.
                        val payload = MediaInfoPayload(
                            ok = true,
                            title = info.title ?: "JET Media Stream",
                            duration = formatDuration(info.duration),
                            thumbnail = info.thumbnail ?: "",
                            uploader = info.uploader ?: "",
                            extractor = "yt-dlp Fallback",
                            streams = streamSizes
                        )
                        callJs("onNativeMediaInfo", json.encodeToString(payload))
                    } catch (e: Exception) {
                        notifyEngineUpdateRequired(e)
                        notifyEngineUpdateRequired(npError)
                        val errPayload = MediaInfoPayload(
                            ok = false,
                            error = npError.message ?: e.message ?: "Unable to parse URL"
                        )
                        callJs("onNativeMediaInfo", json.encodeToString(errPayload))
                    }
                }
            }
        }

        @JavascriptInterface
        fun startRealDownload(
            downloadId: String,
            url: String,
            title: String,
            isAudio: Boolean,
            audioBitrate: String,
            audioExt: String,
            maxHeight: Int,
            selectedItag: Int,
            includeSubtitles: Boolean,
            thumbnailUrl: String,
            selectedResolution: String
        ) {
            realDownloadSpecs[downloadId] = RealDownloadSpec(
                downloadId, url, title, isAudio, audioBitrate, audioExt, maxHeight, selectedItag, includeSubtitles, thumbnailUrl, selectedResolution
            )
            downloadStartedAtMs[downloadId] = System.currentTimeMillis()
            pauseRequestedDownloads.remove(downloadId)
            pausedDownloads.remove(downloadId)
            requestNotificationPermissionForDownload()
            runCatching { DownloadNotificationService.start(this@MainActivity, downloadId, title, thumbnailUrl) }
            lifecycleScope.launch(Dispatchers.IO) {
                val outDir = getJetDownloadDir()
                val downloadPrefs = preferencesManager.getDownloadPreferences()
                acquireDownloadSlot(downloadPrefs.maxDownloadTasks)
                var downloadWifiLock: WifiManager.WifiLock? = null

                try {
                    downloadWifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                        .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "JET:ActiveDownload").apply {
                            setReferenceCounted(false)
                            acquire()
                        }
                    if (!downloadPrefs.allowMobileData && isMobileDataConnected()) {
                        val blocked = DownloadErrorPayload(downloadId, "Mobile data downloads are disabled in Settings")
                        nativeDiag("WARNING", "DOWNLOAD", "START", "BLOCKED", "", "Mobile data downloads are disabled in Settings")
                        callJs("onNativeDownloadError", json.encodeToString(blocked))
                        runCatching { DownloadNotificationService.failed(this@MainActivity, downloadId, title, blocked.error) }
                        return@launch
                    }
                    nativeDiag("INFO", "DOWNLOAD", "START", "STARTED", "", hostForDiag(url))
                    downloadDao.upsert(DownloadEntity(downloadId, title, url, if (isAudio) audioExt.uppercase(Locale.US) else "${maxHeight}p", "", "", if (isAudio) "audio" else "video", thumbnailUrl = thumbnailUrl, resolution = selectedResolution))
                    val resolvedThumbnailUrl = thumbnailUrl

                    // Show extraction as a separate phase; yt-dlp can spend several seconds
                    // resolving formats before it reports actual byte progress.
                    callJs("onNativeDownloadProgress", "${JSONObject.quote(downloadId)}, 0, ${JSONObject.quote("Preparing...")}, ${JSONObject.quote("PREPARING")}, 0, 0, 0, 0, -1")
                    runCatching { DownloadNotificationService.update(this@MainActivity, downloadId, title, 0, "Preparing...", resolvedThumbnailUrl) }

                    downloadFallbackReasons.remove(downloadId)
                    val newPipeFile = if (isAudio) {
                        downloadAudioWithNewPipe(downloadId, url, title, outDir, audioExt, audioBitrate)
                    } else {
                        downloadWithNewPipe(downloadId, url, title, outDir, selectedItag, maxHeight)
                    }
                    val fallbackReason = downloadFallbackReasons.remove(downloadId) ?: "custom_engine_failed"
                    if (newPipeFile == null) lifecycleScope.launch(Dispatchers.IO) { runCatching { diagnosticRecorder.recordFallback(fallbackReason, "newpipe"); diagnosticRecorder.flushPending() } }
                    if (newPipeFile != null) {
                        Log.d("ENGINE_DEBUG", "downloadId=$downloadId engine=custom reason=custom_download_succeeded")
                        finishDownloadSuccess(downloadId, url, newPipeFile, if (isAudio) "audio" else "video", resolvedThumbnailUrl, selectedResolution)
                    } else {
                        Log.d("ENGINE_DEBUG", "downloadId=$downloadId engine=yt-dlp reason=$fallbackReason")
                        if (pauseRequestedDownloads.remove(downloadId)) {
                            pausedDownloads.add(downloadId)
                            callJs("onNativeDownloadPaused", JSONObject.quote(downloadId))
                            return@launch
                        }
                        if (!realDownloadSpecs.containsKey(downloadId)) return@launch
                        // NewPipe stream selection or FFmpeg mux failed; use strict yt-dlp fallback.
                        ensureYtDlpInitialized()

                    val beforeFiles = outDir.listFiles()?.map { it.absolutePath }?.toSet() ?: emptySet()
                    val request = YoutubeDLRequest(url)
                    request.addOption("-o", "${outDir.absolutePath}/%(title).80B [%(id)s].%(ext)s")
                    request.addOption("--no-mtime")
                    request.addOption("--no-playlist")
                    request.addOption("--no-check-certificates")
                    request.addOption("--cache-dir", File(noBackupFilesDir, "yt-dlp-cache").apply { mkdirs() }.absolutePath)
                    request.addOption("--ignore-config")
                    request.addOption("--continue")
                    applyYtDlpNetworkOptions(request)
                    request.addOption("-N", "8")
                    if (downloadPrefs.speedLimitKbps > 0) {
                        request.addOption("--limit-rate", downloadPrefs.speedLimitKbps.toString() + "K")
                    }
                    // Thumbnail metadata is carried over from the media-info request.

                    if (isAudio) {
                        request.addOption("-f", "bestaudio[ext=m4a]/bestaudio")
                        if (audioExt.equals("mp3", ignoreCase = true)) {
                            request.addOption("--extract-audio")
                            request.addOption("--audio-format", "mp3")
                            request.addOption("--audio-quality", audioBitrate)
                        }
                    } else {
                        // Resolve only the selected itag or exact requested height.
                        // youtubedl-android injects its bundled
                        // --ffmpeg-location automatically; do not override that path.
                        val strictSelector = "bestvideo[height=${maxHeight}][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height=${maxHeight}]+bestaudio/bestvideo[height<=${maxHeight}]+bestaudio/best[height<=${maxHeight}]"
                        // If the selected itag is unavailable, fail instead of silently changing quality.
                        val formatSelector = if (selectedItag > 0) "$selectedItag+bestaudio" else strictSelector
                        request.addOption("-f", formatSelector)
                        // Container choice: the exact-height alternatives stay
                        // first, but at 2K/4K the generic fallback is typically
                        // VP9/webm, which external players handle poorly inside
                        // MP4. MKV carries both VP9 and AV1 cleanly, so merge
                        // high-resolution maxHeight-route downloads to MKV.
                        // The itag route (codec not known in this scope) and
                        // <=1080p keep MP4 exactly as before.
                        val mergeFormat = if (selectedItag <= 0 && maxHeight >= 1440) "mkv" else "mp4"
                        request.addOption("--merge-output-format", mergeFormat)
                        request.addOption("--remux-video", mergeFormat)
                        if (includeSubtitles || downloadPrefs.saveSubtitles) {
                            request.addOption("--write-auto-subs")
                            request.addOption("--sub-lang", "en.*")
                        }
                    }

                    val downloadedBytesRegex = Regex("""^.*?([0-9]+(?:\.[0-9]+)?)\s*(B|KiB|MiB|GiB)\b""")
                    val totalBytesRegex = Regex("""of\s+~?([0-9]+(?:\.[0-9]+)?)\s*(B|KiB|MiB|GiB)\b""")
                    var lastReportedProgress = 0
                    var lastBytesRead = 0L
                    var lastTotalBytes = 0L
                    val ytDlpPhaseStartedAtMs = SystemClock.elapsedRealtime()
                    var ytDlpMuxStartedAtMs: Long? = null
                    var ytDlpRetryCount = 0
                    var ytDlpBlockCount = 0
                    fun parseYtDlpSize(match: MatchResult?): Long {
                        if (match == null) return 0L
                        val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
                        val multiplier = when (match.groupValues[2]) { "KiB" -> 1024.0; "MiB" -> 1024.0 * 1024.0; "GiB" -> 1024.0 * 1024.0 * 1024.0; else -> 1.0 }
                        return (value * multiplier).toLong().coerceAtLeast(0L)
                    }
                    callJs("onNativeDownloadProgress", "${JSONObject.quote(downloadId)}, 0, ${JSONObject.quote("Connecting...")}, ${JSONObject.quote("CONNECTING")}, 0, 0, 0, 0, -1")
                    synchronized(ytDlpEngineLock) {
                        YoutubeDL.getInstance().execute(request, "jet_dl_$downloadId") { progress, _, line ->
                            val reported = if (progress >= 0f) progress.toInt().coerceIn(0, 99) else lastReportedProgress
                            lastReportedProgress = maxOf(lastReportedProgress, reported)
                            lastBytesRead = maxOf(lastBytesRead, parseYtDlpSize(downloadedBytesRegex.find(line)))
                            lastTotalBytes = maxOf(lastTotalBytes, parseYtDlpSize(totalBytesRegex.find(line)))
                            val merging = line.contains("Merging", ignoreCase = true) ||
                                line.contains("ExtractAudio", ignoreCase = true)
                            if (merging && ytDlpMuxStartedAtMs == null) ytDlpMuxStartedAtMs = SystemClock.elapsedRealtime()
                            if (Regex("""HTTP\s+(403|429)|\b(403|429)\b""", RegexOption.IGNORE_CASE).containsMatchIn(line)) ytDlpBlockCount++
                            if (line.contains("retry", ignoreCase = true)) ytDlpRetryCount++
                            val stage = when {
                                merging -> "MERGING"
                                lastBytesRead > 0L -> "DOWNLOADING"
                                else -> "CONNECTING"
                            }
                            val pct = when {
                                stage == "MERGING" -> maxOf(lastReportedProgress, 99)
                                lastBytesRead > 0L -> maxOf(1, lastReportedProgress)
                                else -> 0
                            }.coerceAtMost(99)
                            val speedLabel = when {
                                merging -> "Merging..."
                                lastBytesRead == 0L -> "Connecting..."
                                else -> "Downloading..."
                            }
                            val callbackArgs = listOf(
                                JSONObject.quote(downloadId), pct.toString(),
                                JSONObject.quote(speedLabel), JSONObject.quote(stage),
                                lastBytesRead.toString(), lastBytesRead.toString(),
                                lastTotalBytes.toString(), "0", "-1",
                                JSONObject.quote("--"), JSONObject.quote("--"), "false", "false"
                            ).joinToString(", ")
                            callJs("onNativeDownloadProgress", callbackArgs)
                            runCatching {
                                DownloadNotificationService.update(
                                    this@MainActivity, downloadId, title, pct, speedLabel, resolvedThumbnailUrl
                                )
                            }
                        }
                    }

                    val afterFiles = outDir.listFiles()
                        ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                        ?: emptyList()
                    val newFile = afterFiles
                        .filter { it.absolutePath !in beforeFiles }
                        .maxByOrNull { it.lastModified() }
                        ?: afterFiles.maxByOrNull { it.lastModified() }

                    if (newFile != null && newFile.exists()) {
                        val ytDlpFinishedAtMs = SystemClock.elapsedRealtime()
                        val ytDlpMuxStart = ytDlpMuxStartedAtMs
                        val ytDlpDownloadEndMs = ytDlpMuxStart ?: ytDlpFinishedAtMs
                        val ytDlpDownloadSec = ((ytDlpDownloadEndMs - ytDlpPhaseStartedAtMs).coerceAtLeast(1L)) / 1000.0
                        val ytDlpMuxSec = if (ytDlpMuxStart != null) ((ytDlpFinishedAtMs - ytDlpMuxStart).coerceAtLeast(0L)) / 1000.0 else 0.0
                        val ytDlpTotalSec = ytDlpDownloadSec + ytDlpMuxSec
                        val ytDlpBytes = newFile.length().coerceAtLeast(0L)
                        val ytDlpAvgSpeed = String.format(Locale.US, "%.2f", ytDlpBytes / (1024.0 * 1024.0) / ytDlpTotalSec.coerceAtLeast(0.001))
                        val ytDlpDlLabel = String.format(Locale.US, "%.2f", ytDlpDownloadSec)
                        val ytDlpMuxLabel = String.format(Locale.US, "%.2f", ytDlpMuxSec)
                        val ytDlpConvertLabel = if (isAudio) ytDlpMuxLabel else "0.00"
                        val ytDlpMergeLabel = if (isAudio) "0.00" else ytDlpMuxLabel
                        val ytDlpSummary = "engine=yt-dlp-managed fallbackReason=${fallbackReason} conn=n/a chunk=n/a download=${ytDlpDlLabel}s convert=${ytDlpConvertLabel}s avg=${ytDlpAvgSpeed} MB/s\nretries=${ytDlpRetryCount} blocks=${ytDlpBlockCount} merge=${ytDlpMergeLabel}s"
                        downloadTelemetrySummaries[downloadId] = ytDlpSummary to "yt-dlp • ${ytDlpDlLabel}s • ${ytDlpAvgSpeed} MB/s"
                        if (!isAudio && !containsVideoTrack(newFile)) {
                            newFile.delete()
                            throw IllegalStateException("Downloaded file has no video track; audio-only output was rejected.")
                        }
                        finishDownloadSuccess(downloadId, url, newFile, if (isAudio) "audio" else "video", resolvedThumbnailUrl, selectedResolution)
                    } else {
                        val fail = DownloadErrorPayload(downloadId, "Output file not found after download")
                        nativeDiag("ERROR", "DOWNLOAD", "DOWNLOAD", "FAILED", "OUTPUT_MISSING", "Output file not found after download")
                        downloadDao.deleteById(downloadId)
                        runCatching { DownloadNotificationService.failed(this@MainActivity, downloadId, title, fail.error) }
                        callJs("onNativeDownloadError", json.encodeToString(fail))
                    }

                    }                } catch (e: Exception) {
                    if (pauseRequestedDownloads.remove(downloadId)) {
                        pausedDownloads.add(downloadId)
                        runCatching {
                            DownloadNotificationService.update(this@MainActivity, downloadId, title, 0, "Paused", thumbnailUrl)
                        }
                        callJs("onNativeDownloadPaused", JSONObject.quote(downloadId))
                        return@launch
                    }
                    Log.e(
                        "JET-Download",
                        "Download failed for id=$downloadId; selectedFormat=${if (isAudio) "audio" else "${maxHeight}p"}; FFmpeg/yt-dlp stderr follows",
                        e
                    )
                    notifyEngineUpdateRequired(e)
                    nativeDiag("ERROR", "DOWNLOAD", "DOWNLOAD", "FAILED", "", shortDiagError(e))
                    lifecycleScope.launch(Dispatchers.IO) { runCatching { diagnosticRecorder.recordFailure("yt-dlp", ytDlpInitStep, "download_failed"); diagnosticRecorder.flushPending() } }
                    val fail = DownloadErrorPayload(downloadId, e.message ?: "Download failed")
                    runCatching { DownloadNotificationService.failed(this@MainActivity, downloadId, title, fail.error) }
                    callJs("onNativeDownloadError", json.encodeToString(fail))
                } finally {
                    downloadStartedAtMs.remove(downloadId)
                    runCatching { if (downloadWifiLock?.isHeld == true) downloadWifiLock?.release() }
                    releaseDownloadSlot()
                }
            }
        }

        private fun downloadAudioWithNewPipe(
            downloadId: String, url: String, title: String, outDir: File, requestedExt: String, audioBitrate: String
        ): File? {
            val targetExt = if (requestedExt.equals("mp3", ignoreCase = true)) "mp3" else "m4a"
            val audioPart = File(cacheDir, "jet-" + downloadId + "-audio.part")
            val checkpointFile = File(cacheDir, "jet-" + downloadId + ".chunks.ckpt")
            val output = File(outDir, sanitizeFileName(title) + "." + targetExt)
            var ffmpegProcess: Process? = null
            val downloadStartedAtMs = SystemClock.elapsedRealtime()
            var downloadSec = 0.0
            var convertSec = 0.0
            var ffInitSec = 0.0
            var ffPrepSec = 0.0
            var ffExecSec = 0.0
            var ffMoveSec = 0.0
            var ffSpeedLine = "n/a"
            val retryCount = AtomicInteger(0)
            val blockCount = AtomicInteger(0)
            val activeConnectionLimit = AtomicInteger(DEFAULT_MAX_CONNECTIONS)
            val connectionHistory = java.util.Collections.synchronizedList(mutableListOf(DEFAULT_MAX_CONNECTIONS))

            fun logAudioDebug(prefix: String, value: String) {
                val chunkSize = 900
                if (value.isEmpty()) {
                    Log.d("ENGINE_DEBUG", prefix + "=")
                    return
                }
                var offset = 0
                var part = 1
                while (offset < value.length) {
                    val end = (offset + chunkSize).coerceAtMost(value.length)
                    Log.d("ENGINE_DEBUG", prefix + " part=" + part + " text=" + value.substring(offset, end))
                    offset = end
                    part++
                }
            }
            fun normalized(value: String): String =
                value.replace("\r\n", "\n").replace('\r', '\n').replace("\n", " ⏎ ")
            fun fallback(reason: String): File? {
                val fullReason = normalized(reason)
                downloadFallbackReasons[downloadId] = fullReason
                logAudioDebug("downloadId=" + downloadId + " engine=yt-dlp fallbackReason", fullReason)
                return null
            }

            try {
                val info = runBlocking(Dispatchers.IO) { getOrFetchStreamInfo(url) }
                val audio = info.audioStreams
                    .filter { it.isUrl && it.format?.suffix.equals("m4a", ignoreCase = true) }
                    .maxByOrNull { it.averageBitrate }
                    ?: return fallback("m4a_audio_stream_not_found")
                val streamUrl = audio.url ?: return fallback("audio_url_missing")
                val audioItag = audio.getItag()
                if (audioItag <= 0) return fallback("audio_itag_missing")

                var totalBytes = resolveExactStreamContentLength(streamUrl)
                val rangeSupported = if (totalBytes > 0L) {
                    runCatching {
                        val probe = Request.Builder().url(streamUrl).get()
                            .header("Range", "bytes=0-0")
                            .header("Accept-Encoding", "identity")
                            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
                            .build()
                        JetOkHttpDownloader.withRangeRequestPermit {
                            okHttpClient.newCall(probe).execute().use { response ->
                                if (response.code != 206) false
                                else {
                                    val rangeTotal = response.header("Content-Range")
                                        ?.substringAfterLast("/")?.toLongOrNull() ?: 0L
                                    if (rangeTotal > 0L) totalBytes = rangeTotal
                                    rangeTotal > 0L
                                }
                            }
                        }
                    }.getOrDefault(false)
                } else false

                val downloadedBytes = AtomicLong(0L)
                audioPart.parentFile?.mkdirs()
                if (audioPart.exists()) audioPart.delete()
                callJs(
                    "onNativeDownloadProgress",
                    listOf(
                        JSONObject.quote(downloadId), "0", JSONObject.quote("Downloading..."),
                        JSONObject.quote("DOWNLOADING"), "0", "0", totalBytes.toString(),
                        "0", "-1", JSONObject.quote("0.0 KB/s"), JSONObject.quote("--"), "true", "false"
                    ).joinToString(", ")
                )
                if (rangeSupported) {
                    RandomAccessFile(audioPart, "rw").use { access ->
                        access.setLength(totalBytes)
                        try {
                            runBlocking(Dispatchers.IO) {
                                downloadSharedGoogleVideoParts(
                                    downloadId, info.id, audioItag, streamUrl,
                                    audioPart, totalBytes, access.channel,
                                    -1, null, audioPart, 0L, null, downloadedBytes,
                                    retryCount, blockCount, activeConnectionLimit, connectionHistory
                                )
                            }
                        } catch (rangeError: RangeUnsupportedException) {
                            checkpointFile.delete()
                            activeConnectionLimit.set(1)
                            synchronized(connectionHistory) {
                                if (connectionHistory.lastOrNull() != 1) connectionHistory.add(1)
                            }
                            access.setLength(0L)
                            downloadedBytes.set(0L)
                            totalBytes = downloadSequentialStream(streamUrl, audioPart, downloadId, downloadedBytes)
                        }
                    }
                } else {
                    checkpointFile.delete()
                    activeConnectionLimit.set(1)
                    synchronized(connectionHistory) {
                        if (connectionHistory.lastOrNull() != 1) connectionHistory.add(1)
                    }
                    totalBytes = downloadSequentialStream(streamUrl, audioPart, downloadId, downloadedBytes)
                }

                val actualBytes = if (audioPart.isFile) audioPart.length() else 0L
                if (!audioPart.isFile || actualBytes <= 0L || actualBytes != totalBytes) {
                    return fallback("audio_output_size_mismatch_expected_" + totalBytes + "_actual_" + actualBytes)
                }
                downloadSec = ((SystemClock.elapsedRealtime() - downloadStartedAtMs).coerceAtLeast(1L)) / 1000.0
                callJs(
                    "onNativeDownloadProgress",
                    listOf(
                        JSONObject.quote(downloadId), "100", JSONObject.quote("Downloading..."),
                        JSONObject.quote("DOWNLOADING"), actualBytes.toString(), actualBytes.toString(),
                        actualBytes.toString(), "0", "0", JSONObject.quote("0.0 KB/s"),
                        JSONObject.quote("0s"), "true", "false"
                    ).joinToString(", ")
                )
                output.parentFile?.mkdirs()
                if (output.exists()) output.delete()

                if (targetExt == "m4a") {
                    // The selected source is already M4A: preserve its bytes without re-encoding.
                    if (!audioPart.copyTo(output, overwrite = true).isFile || output.length() != actualBytes) {
                        return fallback("m4a_direct_save_failed")
                    }
                } else {
                    callJs(
                        "onNativeDownloadProgress",
                        listOf(
                            JSONObject.quote(downloadId), "0", JSONObject.quote("Converting to MP3..."),
                            JSONObject.quote("CONVERTING"), actualBytes.toString(), actualBytes.toString(),
                            actualBytes.toString(), "0", "-1", JSONObject.quote("--"),
                            JSONObject.quote("--"), "true", "false"
                        ).joinToString(", ")
                    )
                    val nativeLibraryDir = File(applicationInfo.nativeLibraryDir)
                    val ffmpeg = File(nativeLibraryDir, "libffmpeg.so")
                    val ffmpegInitMs = try {
                        ytDlpInitStep = "ffmpeg_runtime_initialize"
                        Log.d("ENGINE_DEBUG", "step=$ytDlpInitStep")
                        val initializedMs = JetFfmpegRuntime.initialize(applicationContext)

                        ytDlpInitStep = "ffmpeg_files_verify"
                        Log.d("ENGINE_DEBUG", "step=$ytDlpInitStep")
                        check(ffmpeg.isFile && ffmpeg.canExecute()) {
                            "Bundled FFmpeg executable is unavailable: ${ffmpeg.absolutePath}"
                        }
                        val ffmpegArchive = File(nativeLibraryDir, "libffmpeg.zip.so")
                        check(ffmpegArchive.isFile && ffmpegArchive.length() > 0L) {
                            "Bundled FFmpeg support archive is missing or empty: ${ffmpegArchive.absolutePath}"
                        }
                        val ffmpegSupportDir = File(noBackupFilesDir, "youtubedl-android/packages/ffmpeg")
                        check(ffmpegSupportDir.isDirectory && !ffmpegSupportDir.listFiles().isNullOrEmpty()) {
                            "Bundled FFmpeg support files were not extracted: ${ffmpegSupportDir.absolutePath}"
                        }
                        initializedMs
                    } catch (t: Throwable) {
                        val errorClass = t.javaClass.name
                        val errorMessage = t.message ?: ""
                        ytDlpInitError = "$errorClass:$errorMessage"
                        val causeChain = buildString {
                            var cause: Throwable? = t
                            var depth = 0
                            while (cause != null) {
                                if (depth > 0) append(" <- ")
                                append(cause.javaClass.name).append(":").append(cause.message ?: "")
                                cause = cause.cause
                                depth++
                            }
                        }
                        val stackTraceFirst10 = t.stackTraceToString().lineSequence().take(10).joinToString("\n")
                        val failureTimestamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSSZ", Locale.US).format(java.util.Date())
                        val failureRawLog = buildString {
                            appendLine("status=FAILED")
                            appendLine("initStep=$ytDlpInitStep")
                            appendLine("initError=$errorClass:$errorMessage")
                            appendLine("causeChain=$causeChain")
                            appendLine("stackTraceFirst10:")
                            appendLine(stackTraceFirst10)
                            append("timestamp=$failureTimestamp")
                        }
                        val failureTelemetry = JSONObject().apply {
                            put("status", "FAILED")
                            put("engine", "ffmpeg")
                            put("title", "FFmpeg initialization failed")
                            put("initStep", ytDlpInitStep)
                            put("initError", "$errorClass:$errorMessage")
                            put("causeChain", causeChain)
                            put("stackTraceFirst10", stackTraceFirst10)
                            put("timestamp", failureTimestamp)
                            put("rawLog", failureRawLog)
                        }
                        callJs("onNativeYtDlpInitFailure", failureTelemetry.toString())
                        Log.e(
                            "ENGINE_DEBUG",
                            "FFmpeg initialization failed exceptionClass=$errorClass message=$errorMessage initStep=$ytDlpInitStep causeChain=$causeChain stackTraceFirst10=$stackTraceFirst10",
                            t
                        )
                        Log.e("JET-FFmpeg", "FFmpeg initialization or file verification failed", t)
                        throw IllegalStateException("FFmpeg initialization failed", t)
                    }
                    ffInitSec = ffmpegInitMs.coerceAtLeast(0L) / 1000.0
                    val ffPrepStartedAtMs = SystemClock.elapsedRealtime()
                    val packagesDir = File(noBackupFilesDir, "youtubedl-android/packages")
                    val libraryDirs = listOf(
                        nativeLibraryDir,
                        File(packagesDir, "python/usr/lib"),
                        File(packagesDir, "ffmpeg/usr/lib"),
                        File(packagesDir, "aria2c/usr/lib")
                    )
                    val ldLibraryPath = libraryDirs.joinToString(File.pathSeparator) { it.absolutePath }
                    val bitrateKbps = Regex("[0-9]+").find(audioBitrate)?.value?.toIntOrNull()
                        ?.coerceIn(64, 320) ?: 192
                    val args = listOf(
                        ffmpeg.absolutePath, "-y", "-hide_banner", "-i", audioPart.absolutePath,
                        "-map", "0:a:0", "-vn", "-c:a", "libmp3lame",
                        "-b:a", bitrateKbps.toString() + "k", "-progress", "pipe:1", "-nostats",
                        output.absolutePath
                    )
                    val started = SystemClock.elapsedRealtime()
                    val runningProcess = ProcessBuilder(args)
                        .redirectErrorStream(false)
                        .apply {
                            environment()["LD_LIBRARY_PATH"] = ldLibraryPath
                            environment()["PATH"] = System.getenv("PATH").orEmpty() +
                                File.pathSeparator + nativeLibraryDir.absolutePath
                        }
                        .start()
                    ffPrepSec = ((SystemClock.elapsedRealtime() - ffPrepStartedAtMs).coerceAtLeast(0L)) / 1000.0
                    val ffExecStartedAtMs = SystemClock.elapsedRealtime()
                    ffmpegProcess = runningProcess
                    activeNewPipeProcesses[downloadId] = runningProcess
                    val stderrOutput = StringBuilder()
                    var lastProgressTime = "n/a"
                    var lastProgressSpeed = "n/a"
                    val readers = Executors.newFixedThreadPool(2) { runnable ->
                        Thread(runnable, "JET-Audio-FFmpeg-Reader").apply { isDaemon = true }
                    }
                    val stdoutFuture = readers.submit(Callable {
                        try {
                            runningProcess.inputStream.bufferedReader().useLines { lines ->
                                lines.forEach { line ->
                                    if (line.startsWith("out_time=")) lastProgressTime = line.substringAfter("=")
                                    if (line.startsWith("speed=")) lastProgressSpeed = line.substringAfter("=")
                                    Regex("""time=([^\s]+)""").find(line)?.groupValues?.getOrNull(1)?.let { lastProgressTime = it }
                                    Regex("""speed=([^\s]+)""").find(line)?.groupValues?.getOrNull(1)?.let { lastProgressSpeed = it }
                                    if (pauseRequestedDownloads.contains(downloadId) || !realDownloadSpecs.containsKey(downloadId)) {
                                        runningProcess.destroyForcibly()
                                        throw CancellationException("Download paused or cancelled")
                                    }
                                    if (line.startsWith("progress=")) {
                                        val percent = if (line.substringAfter("=") == "end") 99 else 50
                                        callJs(
                                            "onNativeDownloadProgress",
                                            listOf(
                                                JSONObject.quote(downloadId), percent.toString(),
                                                JSONObject.quote("Converting to MP3..."), JSONObject.quote("CONVERTING"),
                                                actualBytes.toString(), actualBytes.toString(), actualBytes.toString(),
                                                "0", "-1", JSONObject.quote("--"), JSONObject.quote("--"), "true", "false"
                                            ).joinToString(", ")
                                        )
                                    }
                                }
                            }
                        } catch (error: Throwable) {
                            runningProcess.destroyForcibly()
                            throw error
                        }
                    })
                    val stderrFuture = readers.submit(Callable {
                        try {
                            runningProcess.errorStream.bufferedReader().useLines { lines ->
                                lines.forEach { line ->
                                    stderrOutput.append(line).append('\n')
                                    Regex("""time=([^\s]+)""").find(line)?.groupValues?.getOrNull(1)?.let { lastProgressTime = it }
                                    Regex("""speed=([^\s]+)""").find(line)?.groupValues?.getOrNull(1)?.let { lastProgressSpeed = it }
                                    }
                            }
                        } catch (error: Throwable) {
                            runningProcess.destroyForcibly()
                            throw error
                        }
                    })
                    val exitCode = try {
                        val code = runningProcess.waitFor()
                        ffExecSec = ((SystemClock.elapsedRealtime() - ffExecStartedAtMs).coerceAtLeast(0L)) / 1000.0
                        var readerFailure: Throwable? = null
                        try { stdoutFuture.get() } catch (error: Exception) { readerFailure = error.cause ?: error }
                        try { stderrFuture.get() } catch (error: Exception) {
                            if (readerFailure == null) readerFailure = error.cause ?: error
                        }
                        if (readerFailure != null) {
                            throw (readerFailure as? Exception ?: RuntimeException(readerFailure))
                        }
                        ffSpeedLine = "time=" + lastProgressTime + "|speed=" + lastProgressSpeed
                        code
                    } finally {
                        readers.shutdownNow()
                    }
                    convertSec = ((SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)) / 1000.0
                    activeNewPipeProcesses.remove(downloadId, runningProcess)
                    val ffMoveStartedAtMs = SystemClock.elapsedRealtime()
                    if (exitCode != 0) {
                        ffMoveSec = ((SystemClock.elapsedRealtime() - ffMoveStartedAtMs).coerceAtLeast(0L)) / 1000.0
                        val detail = normalized(stderrOutput.toString()).ifBlank { "<empty stderr>" }
                        return fallback("ffmpeg_mp3_conversion_failed_exit_" + exitCode + ": " + detail)
                    }
                    if (!output.isFile || output.length() <= 0L) {
                        ffMoveSec = ((SystemClock.elapsedRealtime() - ffMoveStartedAtMs).coerceAtLeast(0L)) / 1000.0
                        return fallback("mp3_output_file_missing")
                    }
                    ffMoveSec = ((SystemClock.elapsedRealtime() - ffMoveStartedAtMs).coerceAtLeast(0L)) / 1000.0
                }

                val finalConnections = activeConnectionLimit.get()
                val connectionPath = synchronized(connectionHistory) { connectionHistory.joinToString("->") }
                val chunks = (totalBytes + CHUNK_SIZE_BYTES - 1L) / CHUNK_SIZE_BYTES
                val avgSpeed = String.format(
                    Locale.US, "%.2f", downloadedBytes.get() / (1024.0 * 1024.0) / downloadSec.coerceAtLeast(0.001)
                )
                val telemetrySummary = "engine=custom fallbackReason=none connections=" + finalConnections +
                    " connectionPath=" + connectionPath + " chunks=" + chunks +
                    " chunkSize=" + (CHUNK_SIZE_BYTES / (1024 * 1024)) + "MB download=" +
                    String.format(Locale.US, "%.2f", downloadSec) + "s convert=" +
                    String.format(Locale.US, "%.2f", convertSec) + "s merge=0s ffInit=" +
                    String.format(Locale.US, "%.3f", ffInitSec) + "s ffPrep=" +
                    String.format(Locale.US, "%.3f", ffPrepSec) + "s ffExec=" +
                    String.format(Locale.US, "%.3f", ffExecSec) + "s ffMove=" +
                    String.format(Locale.US, "%.3f", ffMoveSec) + "s ffSpeedLine=" + ffSpeedLine +
                    " avg=" + avgSpeed + " MB/s retries=" + retryCount.get() + " blocks=" + blockCount.get()
                downloadTelemetrySummaries[downloadId] = telemetrySummary to
                    (finalConnections.toString() + " conn • " +
                        String.format(Locale.US, "%.1f", downloadSec) + "s • " + avgSpeed + " MB/s")
                Log.d("DL_DEBUG", telemetrySummary)
                downloadFallbackReasons.remove(downloadId)
                return output
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                activeNewPipeProcesses.remove(downloadId)?.let { runCatching { it.destroyForcibly() } }
                output.delete()
                val detail = error.message ?: error.javaClass.simpleName
                return fallback("custom_audio_download_failed: " + detail)
            } finally {
                activeNewPipeProcesses.remove(downloadId)
                runCatching { ffmpegProcess?.destroy() }
                checkpointFile.delete()
                val bytesBeforeDelete = if (audioPart.isFile) audioPart.length() else 0L
                val deleted = runCatching { !audioPart.exists() || audioPart.delete() }.getOrDefault(false)
                Log.d(
                    "ENGINE_DEBUG",
                    "downloadId=" + downloadId + " ffInitSec=" + String.format(Locale.US, "%.3f", ffInitSec) +
                        " ffPrepSec=" + String.format(Locale.US, "%.3f", ffPrepSec) +
                        " ffExecSec=" + String.format(Locale.US, "%.3f", ffExecSec) +
                        " ffMoveSec=" + String.format(Locale.US, "%.3f", ffMoveSec) +
                        " ffSpeedLine=" + ffSpeedLine
                )
                Log.d(
                    "ENGINE_DEBUG",
                    "downloadId=" + downloadId + " tempFile=audio actualBytes=" + bytesBeforeDelete + " deleted=" + deleted
                )
            }
        }

        private fun downloadWithNewPipe(
            downloadId: String, url: String, title: String, outDir: File, selectedItag: Int, maxHeight: Int
        ): File? {
            var output = File(outDir, sanitizeFileName(title) + ".mp4")
            val videoPart = File(cacheDir, "jet-" + downloadId + "-video.part")
            val audioPart = File(cacheDir, "jet-" + downloadId + "-audio.part")
            var process: Process? = null
            var downloadStartedAtMs = SystemClock.elapsedRealtime()
            var downloadDurationSec = 0.0
            var customVidSec = 0.0
            var customAudSec = 0.0
            var customMuxSec = 0.0
            var activeCustomFailureReason = "custom_video_download_failed"
            val downloadRetryCount = AtomicInteger(0)
            val downloadBlockCount = AtomicInteger(0)
            val activeConnectionLimit = AtomicInteger(DEFAULT_MAX_CONNECTIONS)
            val connectionHistory = java.util.Collections.synchronizedList(mutableListOf(DEFAULT_MAX_CONNECTIONS))
            fun logEngineDebugText(prefix: String, value: String) {
                val chunkSize = 900
                if (value.isEmpty()) {
                    Log.d("ENGINE_DEBUG", "$prefix=")
                    return
                }
                var offset = 0
                var part = 1
                while (offset < value.length) {
                    val end = (offset + chunkSize).coerceAtMost(value.length)
                    Log.d("ENGINE_DEBUG", "$prefix part=$part text=" + value.substring(offset, end))
                    offset = end
                    part++
                }
            }
            fun normalizeDiagnosticText(value: String): String =
                value.replace("\r\n", "\n").replace('\r', '\n').replace("\n", " ⏎ ")
            fun fallback(reason: String): File? {
                val safeReason = normalizeDiagnosticText(reason)
                downloadFallbackReasons[downloadId] = safeReason
                logEngineDebugText("downloadId=$downloadId engine=yt-dlp fallbackReason", safeReason)
                return null
            }
            try {
                val info = runBlocking(Dispatchers.IO) { getOrFetchStreamInfo(url) }
                val candidates = (info.videoOnlyStreams + info.videoStreams).filter { it.isUrl }
                val selected = if (selectedItag > 0) {
                    candidates.firstOrNull { it.getItag() == selectedItag }
                } else {
                    candidates.filter { it.getHeight() == maxHeight }
                        .sortedByDescending {
                            // At 4K prefer VP9/webm over AV1/mp4 so the merged
                            // file plays on devices without AV1 hardware
                            // decoding; below 4K keep MP4 first, as before.
                            if (maxHeight >= 2160) it.format?.suffix.equals("webm", ignoreCase = true)
                            else it.format?.suffix.equals("mp4", ignoreCase = true)
                        }
                        .firstOrNull()
                } ?: return fallback("stream_not_found")
                check(selected.getItag() > 0) { "Selected video stream has no valid itag" }
                val audio = if (selected.isVideoOnly) {
                    info.audioStreams.filter { it.isUrl }
                        .sortedWith(compareByDescending<org.schabi.newpipe.extractor.stream.AudioStream> {
                            it.format?.suffix.equals("m4a", ignoreCase = true)
                        }.thenByDescending { it.averageBitrate })
                        .firstOrNull() ?: return fallback("audio_stream_not_found")
                } else null
                if (audio != null) check(audio.getItag() > 0) { "Selected audio stream has no valid itag" }
                val videoSuffix = selected.format?.suffix?.lowercase(Locale.ROOT).orEmpty()
                val audioSuffix = audio?.format?.suffix?.lowercase(Locale.ROOT).orEmpty()
                val useMkv = videoSuffix in setOf("webm", "mkv", "opus") ||
                    audioSuffix in setOf("webm", "opus", "mkv")
                output = File(outDir, sanitizeFileName(title) + if (useMkv) ".mkv" else ".mp4")
                if (output.exists()) output.delete()
                val checkpointFile = File(cacheDir, "jet-" + downloadId + ".chunks.ckpt")
                if (!checkpointFile.exists()) {
                    if (videoPart.exists()) videoPart.delete()
                    if (audioPart.exists()) audioPart.delete()
                }

                val selectedUrl = selected.url ?: return fallback("video_url_missing")
                val audioUrl = if (audio != null) audio.url ?: return fallback("audio_url_missing") else null
                var videoTotalBytes = resolveExactStreamContentLength(selectedUrl)
                var audioTotalBytes = if (audio != null) resolveExactStreamContentLength(audioUrl) else 0L
                if (checkpointFile.exists() && (
                    !videoPart.isFile || videoPart.length() != videoTotalBytes ||
                    (audio != null && (!audioPart.isFile || audioPart.length() != audioTotalBytes))
                )) checkpointFile.delete()
                if (!checkpointFile.exists()) {
                    videoPart.delete()
                    audioPart.delete()
                }
                var totalBytes = Math.addExact(videoTotalBytes, audioTotalBytes)

                fun supportsRanges(streamUrl: String): Boolean {
                    return runCatching {
                        val probe = Request.Builder().url(streamUrl).get()
                            .header("Range", "bytes=0-0")
                            .header("Accept-Encoding", "identity")
                            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
                            .build()
                        JetOkHttpDownloader.withRangeRequestPermit {
                            okHttpClient.newCall(probe).execute().use { response ->
                                if (response.code != 206) false
                                else {
                                    val rangeTotal = response.header("Content-Range")
                                        ?.substringAfterLast("/")?.toLongOrNull() ?: 0L
                                    if (rangeTotal > 0L) {
                                        if (streamUrl == selectedUrl) videoTotalBytes = rangeTotal
                                        else audioTotalBytes = rangeTotal
                                        true
                                    } else false
                                }
                            }
                        }
                    }.getOrDefault(false)
                }
                val rangeSupported = videoTotalBytes > 0L && supportsRanges(selectedUrl) &&
                    (audio == null || (audioTotalBytes > 0L && supportsRanges(audioUrl!!)))
                if (videoTotalBytes <= 0L || (audioUrl != null && audioTotalBytes <= 0L)) {
                    Log.d("ENGINE_DEBUG", "downloadId=$downloadId engine=custom transferMode=sequential reason=no_content_length")
                } else if (!rangeSupported) {
                    Log.d("ENGINE_DEBUG", "downloadId=$downloadId engine=custom transferMode=sequential reason=range_unsupported")
                }
                if (rangeSupported) {
                    totalBytes = Math.addExact(videoTotalBytes, audioTotalBytes)
                } else if (videoTotalBytes <= 0L || (audioUrl != null && audioTotalBytes <= 0L)) {
                    // Unknown sequential response length: keep percent indeterminate until both files finish.
                    totalBytes = 0L
                }

                val totalDownloadedBytes = AtomicLong(0L)
                val customTransferStartedAtMs = SystemClock.elapsedRealtime()
                videoPart.parentFile?.mkdirs()
                val videoAccess = RandomAccessFile(videoPart, "rw")
                var audioAccess: RandomAccessFile? = null
                try {
                    // Preallocate only when the server has confirmed byte-range support.
                    if (rangeSupported) videoAccess.setLength(videoTotalBytes)
                    if (audio != null) {
                        audioAccess = RandomAccessFile(audioPart, "rw")
                        if (rangeSupported) audioAccess!!.setLength(audioTotalBytes)
                    }

                    val progressLock = Any()
                    var lastTickBytes = 0L
                    var lastTickTimeMs = SystemClock.elapsedRealtime()
                    var lastDataTimeMs = lastTickTimeMs
                    var smoothedSpeed = 0.0
                    var lastTransferPercent = 0

                    fun emitTransferProgress() {
                        synchronized(progressLock) {
                            val now = SystemClock.elapsedRealtime()
                            val currentBytes = totalDownloadedBytes.get().coerceIn(0L, totalBytes.coerceAtLeast(0L))
                            val deltaBytes = (currentBytes - lastTickBytes).coerceAtLeast(0L)
                            val deltaMs = (now - lastTickTimeMs).coerceAtLeast(1L)
                            if (deltaBytes > 0L) {
                                val bytesPerSec = (deltaBytes * 1000.0) / deltaMs.toDouble()
                                smoothedSpeed = if (smoothedSpeed <= 0.0) bytesPerSec
                                else 0.35 * bytesPerSec + 0.65 * smoothedSpeed
                                lastDataTimeMs = now
                            } else {
                                smoothedSpeed *= 0.5
                                if (now - lastDataTimeMs > 2000L) smoothedSpeed = 0.0
                            }
                            lastTickBytes = currentBytes
                            lastTickTimeMs = now

                            val remainingBytes = (totalBytes - currentBytes).coerceAtLeast(0L)
                            val etaSeconds = when {
                                currentBytes == totalBytes -> 0L
                                smoothedSpeed > 1024.0 ->
                                    kotlin.math.ceil(remainingBytes / smoothedSpeed).toLong()
                                else -> -1L
                            }
                            val speedText = if (smoothedSpeed >= 1024.0 * 1024.0) {
                                String.format(Locale.US, "%.1f MB/s", smoothedSpeed / (1024.0 * 1024.0))
                            } else {
                                String.format(Locale.US, "%.1f KB/s", smoothedSpeed / 1024.0)
                            }
                            val etaText = when {
                                etaSeconds < 0L -> "--"
                                etaSeconds < 60L -> etaSeconds.toString() + "s"
                                else -> (etaSeconds / 60L).toString() + "m " + (etaSeconds % 60L).toString() + "s"
                            }
                            val rawPercent = if (totalBytes > 0L) (currentBytes.toDouble() / totalBytes.toDouble() * 100.0).toInt().coerceIn(0, 100) else 0
                            lastTransferPercent = maxOf(lastTransferPercent, rawPercent)
                            val args = listOf(
                                JSONObject.quote(downloadId), lastTransferPercent.toString(),
                                JSONObject.quote("Downloading..."), JSONObject.quote("DOWNLOADING"),
                                currentBytes.toString(), currentBytes.toString(), totalBytes.toString(),
                                smoothedSpeed.toLong().coerceAtLeast(0L).toString(), etaSeconds.toString(),
                                JSONObject.quote(speedText), JSONObject.quote(etaText), "true", "false"
                            ).joinToString(", ")
                            callJs("onNativeDownloadProgress", args)
                        }
                    }

                    downloadStartedAtMs = SystemClock.elapsedRealtime()
                    callJs(
                        "onNativeDownloadProgress",
                        listOf(
                            JSONObject.quote(downloadId), "0", JSONObject.quote("Downloading..."),
                            JSONObject.quote("DOWNLOADING"), "0", "0", totalBytes.toString(),
                            "0", "-1", JSONObject.quote("0.0 KB/s"), JSONObject.quote("--"),
                            "true", "false"
                        ).joinToString(", ")
                    )
                    val ticker = Executors.newSingleThreadScheduledExecutor { runnable ->
                        Thread(runnable, "JET-Download-Progress").apply { isDaemon = true }
                    }
                    try {
                        ticker.scheduleAtFixedRate(
                            { runCatching { emitTransferProgress() } }, 0L, 500L, TimeUnit.MILLISECONDS
                        )
                        if (rangeSupported) {
                            try {
                                runBlocking(Dispatchers.IO) {
                                    downloadSharedGoogleVideoParts(
                                        downloadId, info.id, selected.getItag(), selectedUrl,
                                        videoPart, videoTotalBytes, videoAccess.channel,
                                        audio?.getItag() ?: -1, audioUrl, audioPart, audioTotalBytes,
                                        audioAccess?.channel, totalDownloadedBytes,
                                        downloadRetryCount, downloadBlockCount, activeConnectionLimit, connectionHistory
                                    )
                                }
                            } catch (rangeError: RangeUnsupportedException) {
                                File(cacheDir, "jet-" + downloadId + ".chunks.ckpt").delete()
                                activeConnectionLimit.set(1)
                                synchronized(connectionHistory) { if (connectionHistory.lastOrNull() != 1) connectionHistory.add(1) }
                                totalDownloadedBytes.set(0L)
                                videoAccess.close()
                                audioAccess?.close()
                                activeCustomFailureReason = "custom_video_download_failed"
                                val videoStartedAtMs = SystemClock.elapsedRealtime()
                                videoTotalBytes = downloadSequentialStream(selectedUrl, videoPart, downloadId, totalDownloadedBytes)
                                customVidSec = ((SystemClock.elapsedRealtime() - videoStartedAtMs).coerceAtLeast(0L)) / 1000.0
                                activeCustomFailureReason = "custom_audio_download_failed"
                                val audioStartedAtMs = SystemClock.elapsedRealtime()
                                audioTotalBytes = if (audioUrl != null) downloadSequentialStream(audioUrl, audioPart, downloadId, totalDownloadedBytes) else 0L
                                customAudSec = if (audioUrl != null) ((SystemClock.elapsedRealtime() - audioStartedAtMs).coerceAtLeast(0L)) / 1000.0 else 0.0
                                totalBytes = Math.addExact(videoTotalBytes, audioTotalBytes)
                            }
                        } else {
                            checkpointFile.delete()
                            activeConnectionLimit.set(1)
                            synchronized(connectionHistory) { if (connectionHistory.lastOrNull() != 1) connectionHistory.add(1) }
                            activeCustomFailureReason = "custom_video_download_failed"
                            val videoStartedAtMs = SystemClock.elapsedRealtime()
                            videoTotalBytes = downloadSequentialStream(selectedUrl, videoPart, downloadId, totalDownloadedBytes)
                            customVidSec = ((SystemClock.elapsedRealtime() - videoStartedAtMs).coerceAtLeast(0L)) / 1000.0
                            activeCustomFailureReason = "custom_audio_download_failed"
                            val audioStartedAtMs = SystemClock.elapsedRealtime()
                            audioTotalBytes = if (audioUrl != null) downloadSequentialStream(audioUrl, audioPart, downloadId, totalDownloadedBytes) else 0L
                            customAudSec = if (audioUrl != null) ((SystemClock.elapsedRealtime() - audioStartedAtMs).coerceAtLeast(0L)) / 1000.0 else 0.0
                            totalBytes = Math.addExact(videoTotalBytes, audioTotalBytes)
                        }
                        emitTransferProgress()
                    } finally {
                        ticker.shutdownNow()
                    }
                } finally {
                    runCatching { audioAccess?.close() }
                    runCatching { videoAccess.close() }
                }

                val actualVideoBytes = if (videoPart.isFile) videoPart.length() else 0L
                if (!videoPart.isFile || actualVideoBytes != videoTotalBytes) {
                    Log.w("ENGINE_DEBUG", "downloadId=" + downloadId + " fallbackReason=output_size_mismatch stream=video expected=" + videoTotalBytes + " actual=" + actualVideoBytes)
                    return fallback("output_size_mismatch:video_expected_" + videoTotalBytes + "_actual_" + actualVideoBytes)
                }
                if (audio != null) {
                    val actualAudioBytes = if (audioPart.isFile) audioPart.length() else 0L
                    if (!audioPart.isFile || actualAudioBytes != audioTotalBytes) {
                        Log.w("ENGINE_DEBUG", "downloadId=" + downloadId + " fallbackReason=output_size_mismatch stream=audio expected=" + audioTotalBytes + " actual=" + actualAudioBytes)
                        return fallback("output_size_mismatch:audio_expected_" + audioTotalBytes + "_actual_" + actualAudioBytes)
                    }
                }
                check(totalDownloadedBytes.get() == totalBytes) {
                    "Combined downloaded bytes do not match the exact stream total"
                }
                downloadDurationSec = ((SystemClock.elapsedRealtime() - downloadStartedAtMs).coerceAtLeast(1L)) / 1000.0
                if (rangeSupported) {
                    val sharedElapsed = ((SystemClock.elapsedRealtime() - customTransferStartedAtMs).coerceAtLeast(0L)) / 1000.0
                    customVidSec = sharedElapsed
                    customAudSec = if (audio != null) sharedElapsed else 0.0
                }

                callJs(
                    "onNativeDownloadProgress",
                    listOf(
                        JSONObject.quote(downloadId), "100", JSONObject.quote("Downloading..."),
                        JSONObject.quote("DOWNLOADING"), totalBytes.toString(), totalBytes.toString(),
                        totalBytes.toString(), "0", "0", JSONObject.quote("0.0 KB/s"),
                        JSONObject.quote("0s"), "true", "false"
                    ).joinToString(", ")
                )

                ensureYtDlpInitialized()
                val ffmpeg = File(applicationInfo.nativeLibraryDir, "libffmpeg.so")
                check(ffmpeg.isFile && ffmpeg.canExecute()) { "Bundled FFmpeg is unavailable" }
                callJs(
                    "onNativeDownloadProgress",
                    listOf(
                        JSONObject.quote(downloadId), "0", JSONObject.quote("Merging audio & video..."),
                        JSONObject.quote("MERGING"), totalBytes.toString(), totalBytes.toString(),
                        totalBytes.toString(), "0", "-1", JSONObject.quote("--"),
                        JSONObject.quote("--"), "true", "false"
                    ).joinToString(", ")
                )
                val args = mutableListOf(ffmpeg.absolutePath, "-y", "-hide_banner", "-i", videoPart.absolutePath)
                if (audio != null) args += listOf("-i", audioPart.absolutePath, "-map", "0:v:0", "-map", "1:a:0")
                else args += listOf("-map", "0:v:0", "-map", "0:a?")
                args += listOf("-c", "copy")
                if (!useMkv) args += listOf("-movflags", "+faststart")
                args += listOf("-progress", "pipe:1", "-nostats", output.absolutePath)
                val nativeLibraryDir = File(applicationInfo.nativeLibraryDir)
                val packagesDir = File(noBackupFilesDir, "youtubedl-android/packages")
                val libraryDirs = listOf(
                    nativeLibraryDir,
                    File(packagesDir, "python/usr/lib"),
                    File(packagesDir, "ffmpeg/usr/lib"),
                    File(packagesDir, "aria2c/usr/lib")
                )
                val ldLibraryPath = libraryDirs.joinToString(File.pathSeparator) { it.absolutePath }

                val runningProcess = ProcessBuilder(args)
                    .redirectErrorStream(false)
                    .apply {
                        environment()["LD_LIBRARY_PATH"] = ldLibraryPath
                        environment()["PATH"] = System.getenv("PATH").orEmpty() +
                            File.pathSeparator + nativeLibraryDir.absolutePath
                    }
                    .start()
                process = runningProcess
                activeNewPipeProcesses[downloadId] = runningProcess
                val durationMicros = info.duration.coerceAtLeast(0L) * 1_000_000L
                var outTimeMicros = 0L
                var lastPercent = 0
                val muxStartedAtMs = SystemClock.elapsedRealtime()
                val stderrOutput = StringBuilder()
                val streamReaders = Executors.newFixedThreadPool(2) { runnable ->
                    Thread(runnable, "JET-FFmpeg-StreamReader").apply { isDaemon = true }
                }
                val stdoutFuture = streamReaders.submit(Callable {
                    try {
                        runningProcess.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { line ->
                                if (pauseRequestedDownloads.contains(downloadId) || !realDownloadSpecs.containsKey(downloadId)) {
                                    runningProcess.destroyForcibly()
                                    throw CancellationException("Download paused or cancelled")
                                }
                                if (line.startsWith("out_time_ms=")) {
                                    outTimeMicros = maxOf(outTimeMicros, line.substringAfter("=").toLongOrNull() ?: 0L)
                                }
                                if (line.startsWith("progress=")) {
                                    val finished = line.substringAfter("=") == "end"
                                    val timedFallback = ((SystemClock.elapsedRealtime() - muxStartedAtMs) / 1500L).toInt().coerceIn(0, 99)
                                    val pct = if (finished) 99 else if (durationMicros > 0L) {
                                        (outTimeMicros.toDouble() * 100.0 / durationMicros.toDouble()).toInt().coerceIn(0, 99)
                                    } else timedFallback
                                    lastPercent = maxOf(lastPercent, pct).coerceAtMost(99)
                                    callJs(
                                        "onNativeDownloadProgress",
                                        listOf(
                                            JSONObject.quote(downloadId), lastPercent.toString(),
                                            JSONObject.quote("Merging audio & video..."),
                                            JSONObject.quote("MERGING"), totalBytes.toString(), totalBytes.toString(),
                                            totalBytes.toString(), "0", "-1", JSONObject.quote("--"),
                                            JSONObject.quote("--"), "true", "false"
                                        ).joinToString(", ")
                                    )
                                }
                            }
                        }
                    } catch (error: Throwable) {
                        runningProcess.destroyForcibly()
                        throw error
                    }
                    Unit
                })
                val stderrFuture = streamReaders.submit(Callable {
                    try {
                        runningProcess.errorStream.bufferedReader().useLines { lines ->
                            lines.forEach { line ->
                                stderrOutput.append(line).append('\n')
                            }
                        }
                    } catch (error: Throwable) {
                        runningProcess.destroyForcibly()
                        throw error
                    }
                    Unit
                })
                val exitCode = try {
                    val code = runningProcess.waitFor()
                    var stdoutFailure: Throwable? = null
                    var stderrFailure: Throwable? = null
                    try {
                        stdoutFuture.get()
                    } catch (error: Exception) {
                        stdoutFailure = error.cause ?: error
                    }
                    try {
                        stderrFuture.get()
                    } catch (error: Exception) {
                        stderrFailure = error.cause ?: error
                    }
                    if (stdoutFailure != null) throw (stdoutFailure as? Exception ?: RuntimeException(stdoutFailure))
                    if (stderrFailure != null) throw (stderrFailure as? Exception ?: RuntimeException(stderrFailure))
                    code
                } finally {
                    streamReaders.shutdownNow()
                }
                customMuxSec = ((SystemClock.elapsedRealtime() - muxStartedAtMs).coerceAtLeast(0L)) / 1000.0
                val mergeSec = customMuxSec
                activeNewPipeProcesses.remove(downloadId, runningProcess)
                if (exitCode != 0) {
                    val fullStderr = stderrOutput.toString()
                    val stderrForReason = normalizeDiagnosticText(fullStderr).ifBlank { "<empty stderr>" }
                    val fullReason = "ffmpeg_merge_failed_exit_${exitCode}: ${stderrForReason}"
                    logEngineDebugText("downloadId=$downloadId ffmpeg_exit_failure", fullReason)
                    return fallback(fullReason)
                }
                if (!output.isFile || output.length() <= 0L) {
                    Log.w("ENGINE_DEBUG", "downloadId=" + downloadId + " fallbackReason=output_file_missing")
                    return fallback("output_file_missing")
                }
                if (containsVideoTrack(output)) {
                    verifiedNewPipeSourceSizes[downloadId] = totalBytes
                    val dlSec = downloadDurationSec.coerceAtLeast(0.001)
                    val videoMb = String.format(Locale.US, "%.1f", videoTotalBytes / (1024.0 * 1024.0))
                    val audioMb = String.format(Locale.US, "%.1f", audioTotalBytes / (1024.0 * 1024.0))
                    val avgMbps = String.format(Locale.US, "%.2f", totalDownloadedBytes.get() / (1024.0 * 1024.0) / dlSec)
                    val finalConn = activeConnectionLimit.get()
                    val connectionPath = synchronized(connectionHistory) { connectionHistory.joinToString("->") }
                    val retryCount = downloadRetryCount
                    val blockCount = downloadBlockCount
                    val videoChunks = (videoTotalBytes + CHUNK_SIZE_BYTES - 1L) / CHUNK_SIZE_BYTES
                    val audioChunks = if (audio != null) (audioTotalBytes + CHUNK_SIZE_BYTES - 1L) / CHUNK_SIZE_BYTES else 0L
                    val chunkCount = videoChunks + audioChunks
                    val telemetrySummary = "engine=custom fallbackReason=none connections=" + finalConn + " connectionPath=" + connectionPath + " chunks=" + chunkCount + " chunkSize=" + (CHUNK_SIZE_BYTES / (1024 * 1024)) + "MB customVidSec=" + String.format(Locale.US, "%.2f", customVidSec) + " customAudSec=" + String.format(Locale.US, "%.2f", customAudSec) + " customMuxSec=" + String.format(Locale.US, "%.2f", customMuxSec) + " video=" + videoMb + "MB audio=" + audioMb + "MB download=" + dlSec + "s avg=" + avgMbps + " MB/s retries=" + retryCount.get() + " blocks=" + blockCount.get() + " merge=" + mergeSec + "s"
                    val displaySeconds = String.format(Locale.US, "%.1f", dlSec)
                    val displayAvgMbps = String.format(Locale.US, "%.1f", totalDownloadedBytes.get() / (1024.0 * 1024.0) / dlSec)
                    downloadTelemetrySummaries[downloadId] = telemetrySummary to "$finalConn conn • ${displaySeconds}s • ${displayAvgMbps} MB/s"
                    Log.d("DL_DEBUG", telemetrySummary)
                    callJs(
                        "onNativeDownloadProgress",
                        listOf(
                            JSONObject.quote(downloadId), "100", JSONObject.quote("Complete"),
                            JSONObject.quote("MERGING"), totalBytes.toString(), totalBytes.toString(),
                            totalBytes.toString(), "0", "0", JSONObject.quote("0.0 KB/s"),
                            JSONObject.quote("0s"), "true", "true"
                        ).joinToString(", ")
                    )
                    downloadFallbackReasons.remove(downloadId)
                    return output
                }
                output.delete()
                return fallback("output_file_missing")
            } catch (error: Exception) {
                verifiedNewPipeSourceSizes.remove(downloadId)
                activeNewPipeProcesses.remove(downloadId)?.let { runCatching { it.destroyForcibly() } }
                output.delete()
                Log.w("JET-NewPipe", "Local parallel NewPipe download/remux failed; falling back to yt-dlp", error)
                val detail = error.message ?: error.javaClass.simpleName
                val reason = if (detail.contains("audio", ignoreCase = true)) "custom_audio_download_failed" else activeCustomFailureReason
                return fallback(reason + ":" + detail.take(120))
            } finally {
                activeNewPipeProcesses.remove(downloadId)
                runCatching { process?.destroy() }
                if (!File(cacheDir, "jet-" + downloadId + ".chunks.ckpt").exists()) {
                    val videoBytesBeforeDelete = if (videoPart.isFile) videoPart.length() else 0L
                    val audioBytesBeforeDelete = if (audioPart.isFile) audioPart.length() else 0L
                    val videoDeleted = runCatching { !videoPart.exists() || videoPart.delete() }.getOrDefault(false)
                    val audioDeleted = runCatching { !audioPart.exists() || audioPart.delete() }.getOrDefault(false)
                    Log.d("ENGINE_DEBUG", "downloadId=" + downloadId + " tempFile=video actualBytes=" + videoBytesBeforeDelete + " deleted=" + videoDeleted)
                    Log.d("ENGINE_DEBUG", "downloadId=" + downloadId + " tempFile=audio actualBytes=" + audioBytesBeforeDelete + " deleted=" + audioDeleted)
                } else {
                    Log.w("ENGINE_DEBUG", "downloadId=" + downloadId + " tempFilesRetained=true reason=checkpoint_exists videoActualBytes=" + (if (videoPart.isFile) videoPart.length() else 0L) + " audioActualBytes=" + (if (audioPart.isFile) audioPart.length() else 0L))
                }
            }
        }

        private fun downloadSequentialStream(streamUrl: String, target: File, downloadId: String, downloaded: AtomicLong): Long {
            val request = Request.Builder().url(streamUrl).get()
                .header("Accept-Encoding", "identity")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
                .build()
            return JetOkHttpDownloader.withRangeRequestPermit {
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("Sequential stream failed with HTTP " + response.code)
                    val input = response.body?.byteStream() ?: throw IOException("Sequential stream body is empty")
                    var countTotal = 0L
                    target.parentFile?.mkdirs()
                    input.use {
                        FileOutputStream(target, false).use { output ->
                            val buffer = ByteArray(DISK_BUFFER_BYTES)
                            while (true) {
                                if (pauseRequestedDownloads.contains(downloadId) || !realDownloadSpecs.containsKey(downloadId)) {
                                    throw CancellationException("Download paused or cancelled")
                                }
                                val count = it.read(buffer)
                                if (count < 0) break
                                if (count == 0) continue
                                output.write(buffer, 0, count)
                                countTotal += count.toLong()
                                downloaded.addAndGet(count.toLong())
                            }
                            output.fd.sync()
                        }
                    }
                    countTotal
                }
            }
        }

        private fun downloadSharedGoogleVideoParts(
            downloadId: String, videoId: String, videoItag: Int, videoUrl: String,
            videoFile: File, videoSize: Long, videoChannel: FileChannel,
            audioItag: Int, audioUrl: String?, audioFile: File, audioSize: Long,
            audioChannel: FileChannel?, downloaded: AtomicLong,
            retryCount: AtomicInteger, blockCount: AtomicInteger, activeLimit: AtomicInteger,
            connectionHistory: MutableList<Int>
        ) {
            data class Task(val audio: Boolean, val start: Long, val end: Long, val index: Int)
            val queue = ConcurrentLinkedQueue<Task>()
            val checkpoint = File(cacheDir, "jet-" + downloadId + ".chunks.ckpt")
            val completed = java.util.Collections.synchronizedSet(mutableSetOf<String>())
            val checkpointLock = Any()
            val consecutiveFailures = AtomicInteger(0)
            val previous = runCatching { if (checkpoint.isFile) JSONObject(checkpoint.readText()) else null }.getOrNull()
            val validCheckpoint = previous != null &&
                videoFile.isFile && videoFile.length() == videoSize &&
                (audioUrl == null || (audioFile.isFile && audioFile.length() == audioSize)) &&
                previous.optLong("videoSize") == videoSize && previous.optLong("audioSize") == audioSize &&
                previous.optInt("videoItag") == videoItag && previous.optInt("audioItag") == audioItag
            if (validCheckpoint) {
                val entries = previous!!.optJSONArray("completed")
                if (entries != null) for (i in 0 until entries.length()) {
                    entries.optString(i).takeIf { it.isNotBlank() }?.let { completed.add(it) }
                }
            } else {
                checkpoint.delete()
                videoChannel.truncate(0L)
                if (videoSize > 0L) {
                    videoChannel.position(videoSize - 1L)
                    videoChannel.write(ByteBuffer.wrap(byteArrayOf(0)))
                }
                if (audioUrl != null) {
                    val channel = audioChannel ?: throw IOException("Audio output channel is unavailable")
                    channel.truncate(0L)
                    if (audioSize > 0L) {
                        channel.position(audioSize - 1L)
                        channel.write(ByteBuffer.wrap(byteArrayOf(0)))
                    }
                }
            }
            fun saveCheckpoint() {
                synchronized(checkpointLock) {
                    checkpoint.writeText(JSONObject()
                        .put("videoSize", videoSize).put("audioSize", audioSize)
                        .put("videoItag", videoItag).put("audioItag", audioItag)
                        .put("completed", JSONArray().apply {
                            val snapshot = synchronized(completed) { completed.toList().sorted() }
                            snapshot.forEach { put(it) }
                        })
                        .toString())
                }
            }
            fun restorePrefetched(isAudio: Boolean, itag: Int, size: Long, channel: FileChannel?): ByteArray {
                if (channel == null || itag <= 0 || (if (isAudio) "a:0" else "v:0") in completed) return ByteArray(0)
                val cacheKey = videoId + ":" + itag
                val cached = prefetchedStreamChunks.get(cacheKey)
                val valid = cached?.takeIf {
                    System.currentTimeMillis() - it.cachedAtMs in 0..prefetchedStreamChunkTtlMs &&
                        it.totalBytes == size && it.bytes.isNotEmpty() && it.bytes.size.toLong() <= size
                }
                if (cached != null && valid == null) prefetchedStreamChunks.remove(cacheKey)
                val bytes = valid?.bytes ?: return ByteArray(0)
                val buffer = ByteBuffer.wrap(bytes)
                var position = 0L
                while (buffer.hasRemaining()) {
                    val written = channel.write(buffer, position)
                    if (written <= 0) throw IOException("Could not restore prefetched stream bytes")
                    position += written.toLong()
                }
                downloaded.addAndGet(position)
                return bytes
            }
            val cachedVideo = restorePrefetched(false, videoItag, videoSize, videoChannel)
            val cachedAudio = restorePrefetched(true, audioItag, audioSize, audioChannel)
            fun seed(isAudio: Boolean, size: Long, cachedBytes: ByteArray) {
                var start = 0L
                var index = 0
                while (start < size) {
                    val end = minOf(size - 1L, start + CHUNK_SIZE_BYTES - 1L)
                    val key = (if (isAudio) "a:" else "v:") + index
                    val resumeStart = if (index == 0) maxOf(start, cachedBytes.size.toLong()) else start
                    if (key !in completed && resumeStart <= end) queue.add(Task(isAudio, resumeStart, end, index))
                    else if (key in completed) downloaded.addAndGet(end - start + 1L)
                    start = end + 1L
                    index++
                }
            }
            seed(true, audioSize, cachedAudio)
            seed(false, videoSize, cachedVideo)
            fun poll(wantAudio: Boolean): Task? {
                for (task in queue) if (task.audio == wantAudio && queue.remove(task)) return task
                return null
            }
            fun stepDown() {
                while (true) {
                    val old = activeLimit.get()
                    val next = when (old) { 8 -> 6; 6 -> 4; else -> 4 }
                    if (old == next) return
                    if (activeLimit.compareAndSet(old, next)) {
                        synchronized(connectionHistory) { if (connectionHistory.lastOrNull() != next) connectionHistory.add(next) }
                        return
                    }
                }
            }
            fun runTask(task: Task) {
                val targetUrl = if (task.audio) audioUrl!! else videoUrl
                val channel = if (task.audio) audioChannel!! else videoChannel
                val expectedSize = if (task.audio) audioSize else videoSize
                var offset = task.start
                var attempts = 0
                while (offset <= task.end) {
                    if (pauseRequestedDownloads.contains(downloadId) || !realDownloadSpecs.containsKey(downloadId)) {
                        throw CancellationException("Download paused or cancelled")
                    }
                    try {
                        JetOkHttpDownloader.withRangeRequestPermit {
                            val request = Request.Builder().url(targetUrl).get()
                                .header("Range", "bytes=" + offset + "-" + task.end)
                                .header("Accept-Encoding", "identity")
                                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0")
                                .header("Origin", "https://www.youtube.com")
                                .header("Referer", "https://www.youtube.com/")
                                .build()
                            okHttpClient.newCall(request).execute().use { response ->
                                if (response.code == 403 || response.code == 429) {
                                    blockCount.incrementAndGet()
                                    stepDown()
                                    throw IOException("HTTP " + response.code + " throttled media request")
                                }
                                if (response.code != 206) throw RangeUnsupportedException("Range unsupported: HTTP " + response.code)
                                val range = Regex("^bytes (\\d+)-(\\d+)/(\\d+)$")
                                    .matchEntire(response.header("Content-Range").orEmpty())
                                    ?: throw IOException("Invalid Content-Range")
                                val first = range.groupValues[1].toLong()
                                val last = range.groupValues[2].toLong()
                                val total = range.groupValues[3].toLong()
                                if (first != offset || last < first || last > task.end || total != expectedSize) {
                                    throw IOException("Unexpected media byte range")
                                }
                                val input = response.body?.byteStream() ?: throw IOException("Empty range body")
                                input.use {
                                    val buffer = ByteArray(DISK_BUFFER_BYTES)
                                    var position = offset
                                    while (true) {
                                        if (pauseRequestedDownloads.contains(downloadId) || !realDownloadSpecs.containsKey(downloadId)) {
                                            throw CancellationException("Download paused or cancelled")
                                        }
                                        val count = it.read(buffer)
                                        if (count < 0) break
                                        if (count == 0) continue
                                        val bytes = ByteBuffer.wrap(buffer, 0, count)
                                        while (bytes.hasRemaining()) {
                                            val written = channel.write(bytes, position)
                                            if (written <= 0) throw IOException("FileChannel positional write stalled")
                                            position += written.toLong()
                                            offset = position
                                            downloaded.addAndGet(written.toLong())
                                        }
                                    }
                                    if (position != last + 1L) throw IOException("Range response ended early")
                                }
                            }
                        }
                        consecutiveFailures.set(0)
                    } catch (error: RangeUnsupportedException) {
                        throw error
                    } catch (error: IOException) {
                        retryCount.incrementAndGet()
                        attempts++
                        if (consecutiveFailures.incrementAndGet() >= 2) stepDown()
                        if (attempts >= MAX_RETRIES) throw error
                        Thread.sleep(when (attempts) { 1 -> 1000L; 2 -> 2000L; else -> 4000L })
                    }
                }
                completed.add((if (task.audio) "a:" else "v:") + task.index)
                saveCheckpoint()
            }
            val executor = Executors.newFixedThreadPool(DEFAULT_MAX_CONNECTIONS)
            try {
                val futures = (0 until DEFAULT_MAX_CONNECTIONS).map { worker ->
                    executor.submit(Callable {
                        while (worker < activeLimit.get()) {
                            if (pauseRequestedDownloads.contains(downloadId) || !realDownloadSpecs.containsKey(downloadId)) {
                                throw CancellationException("Download paused or cancelled")
                            }
                            val preferAudio = worker < 2 && audioUrl != null
                            val task = poll(preferAudio) ?: poll(!preferAudio) ?: break
                            try {
                                runTask(task)
                            } catch (error: RangeUnsupportedException) {
                                throw error
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                val reason = if (task.audio) "custom_audio_download_failed" else "custom_video_download_failed"
                                throw IOException(reason + ": " + (error.message ?: error.javaClass.simpleName), error)
                            }
                        }
                    })
                }
                futures.forEach { future ->
                    try { future.get() } catch (error: ExecutionException) {
                        futures.forEach { it.cancel(true) }
                        throw (error.cause ?: error)
                    }
                }
                executor.shutdown()
                check(executor.awaitTermination(30L, TimeUnit.SECONDS)) { "Shared media workers did not terminate" }
                videoChannel.force(false)
                audioChannel?.force(false)
                val videoChunks = (videoSize + CHUNK_SIZE_BYTES - 1L) / CHUNK_SIZE_BYTES
                val audioChunks = if (audioUrl != null) (audioSize + CHUNK_SIZE_BYTES - 1L) / CHUNK_SIZE_BYTES else 0L
                check(completed.size.toLong() == videoChunks + audioChunks) { "Not all media chunks were checkpointed" }
                checkpoint.delete()
                Log.d("DL_DEBUG", "shared queue complete conn=" + activeLimit.get() +
                    " chunk=" + (CHUNK_SIZE_BYTES / (1024 * 1024)) + "MB retries=" + retryCount.get() +
                    " blocks=" + blockCount.get())
            } finally {
                executor.shutdownNow()
                runCatching { executor.awaitTermination(5L, TimeUnit.SECONDS) }
            }
        }

        private fun containsVideoTrack(file: File): Boolean {
            val extractor = MediaExtractor()
            return try {
                extractor.setDataSource(file.absolutePath)
                (0 until extractor.trackCount).any { index ->
                    extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                }
            } finally {
                extractor.release()
            }
        }

        private suspend fun finishDownloadSuccess(
            downloadId: String,
            url: String,
            file: File,
            mediaType: String,
            thumbnailUrl: String,
            selectedResolution: String
        ) {
            MediaScannerConnection.scanFile(applicationContext, arrayOf(file.absolutePath), null, null)
            val displayTitle = realDownloadSpecs[downloadId]?.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
            verifiedNewPipeSourceSizes.remove(downloadId)
            val displaySizeBytes = file.length().coerceAtLeast(0L)
            val sizeStr = formatBytes(displaySizeBytes)
            val resolution = if (mediaType == "video") selectedResolution.ifBlank { extractVideoResolution(file) } else ""

            // Persist in Room database
            downloadDao.upsert(
                DownloadEntity(
                    id = downloadId,
                    title = displayTitle,
                    url = url,
                    formatLabel = file.extension.uppercase(Locale.US),
                    filePath = file.absolutePath,
                    fileSize = sizeStr,
                    mediaType = mediaType,
                    thumbnailUrl = thumbnailUrl,
                    resolution = resolution
                )
            )

            val payload = DownloadCompletePayload(
                id = downloadId,
                title = displayTitle,
                size = sizeStr,
                filePath = file.absolutePath,
                fileUri = Uri.fromFile(file).toString(),
                thumbnailUrl = thumbnailUrl,
                resolution = resolution,
                format = file.extension.uppercase(Locale.US)
            )
            realDownloadSpecs.remove(downloadId)
            pauseRequestedDownloads.remove(downloadId)
            pausedDownloads.remove(downloadId)
            runCatching { DownloadNotificationService.completed(this@MainActivity, downloadId, displayTitle, sizeStr, thumbnailUrl) }
            val completedPayloadJson = JSONObject(json.encodeToString(payload))
            val telemetry = downloadTelemetrySummaries.remove(downloadId)
            val elapsedMs = (System.currentTimeMillis() -
                (downloadStartedAtMs[downloadId] ?: System.currentTimeMillis())).coerceAtLeast(1L)
            val fallbackSec = elapsedMs / 1000.0
            val previousSummary = telemetry?.first.orEmpty()
            fun metric(pattern: String, fallback: Double): Double =
                Regex(pattern, RegexOption.IGNORE_CASE).find(previousSummary)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: fallback
            fun metricInt(pattern: String, fallback: Int): Int =
                Regex(pattern, RegexOption.IGNORE_CASE).find(previousSummary)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: fallback
            val downloadSec = metric("""download=([0-9]+(?:\.[0-9]+)?)s""", fallbackSec).coerceAtLeast(0.001)
            val convertSec = metric("""convert=([0-9]+(?:\.[0-9]+)?)s""", 0.0).coerceAtLeast(0.0)
            val ffInitSec = metric("""ffInit=([0-9]+(?:\.[0-9]+)?)s""", 0.0).coerceAtLeast(0.0)
            val ffPrepSec = metric("""ffPrep=([0-9]+(?:\.[0-9]+)?)s""", 0.0).coerceAtLeast(0.0)
            val ffExecSec = metric("""ffExec=([0-9]+(?:\.[0-9]+)?)s""", 0.0).coerceAtLeast(0.0)
            val ffMoveSec = metric("""ffMove=([0-9]+(?:\.[0-9]+)?)s""", 0.0).coerceAtLeast(0.0)
            val ffSpeedLine = Regex("""ffSpeedLine=([^\s]+)""", RegexOption.IGNORE_CASE)
                .find(previousSummary)?.groupValues?.getOrNull(1) ?: "n/a"
            val muxSec = metric("""merge=([0-9]+(?:\.[0-9]+)?)s""", 0.0).coerceAtLeast(0.0)
            val totalSec = downloadSec + convertSec + muxSec
            val netSpeed = displaySizeBytes / (1024.0 * 1024.0) / downloadSec
            val avgSpeed = displaySizeBytes / (1024.0 * 1024.0) / totalSec.coerceAtLeast(0.001)
            val connections = Regex("""(?:connections|conn)=([^\s]+)""", RegexOption.IGNORE_CASE)
                .find(previousSummary)?.groupValues?.getOrNull(1) ?: "n/a"
            val chunkSize = Regex("""(?:chunkSize|chunk)=([^\s]+)""", RegexOption.IGNORE_CASE)
                .find(previousSummary)?.groupValues?.getOrNull(1) ?: "n/a"
            val fallbackReason = Regex("""fallbackReason=(.*?)(?=\s(?:connections|conn|connectionPath|chunks|chunkSize|download|convert|merge|avg|initError|initStep|retries|blocks)=|\nretries=|$)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(previousSummary)?.groupValues?.getOrNull(1) ?: "none"
            val initError = ytDlpInitError.replace(Regex("\\s+"), "_").take(300).ifBlank { "none" }
            val initStep = ytDlpInitStep
            val retries = metricInt("""retries=([0-9]+)""", 0)
            val blocks = metricInt("""blocks=([0-9]+)""", 0)
            val timestamp = java.text.SimpleDateFormat("hh:mm a", Locale.US).format(java.util.Date())
            fun seconds(value: Double) = String.format(Locale.US, "%.1f", value) + "s"
            fun speed(value: Double) = String.format(Locale.US, "%.1f MB/s", value)
            val avgSpeedText = speed(avgSpeed)
            val netSpeedText = speed(netSpeed)
            val container = file.extension.lowercase(Locale.US).ifBlank { "unknown" }
            val engine = if (previousSummary.contains("engine=yt-dlp-managed", ignoreCase = true)) "yt-dlp-managed" else "newpipe-okhttp-ffmpeg"
            val rawLog = "engine=${engine} title=${displayTitle} resolution=${resolution.ifBlank { "audio" }} container=${container} sizeText=${sizeStr} bytes=${displaySizeBytes} downloadSec=${seconds(downloadSec)} convertSec=${seconds(convertSec)} ffInitSec=${seconds(ffInitSec)} ffPrepSec=${seconds(ffPrepSec)} ffExecSec=${seconds(ffExecSec)} ffMoveSec=${seconds(ffMoveSec)} ffSpeedLine=${ffSpeedLine} muxSec=${seconds(muxSec)} totalSec=${seconds(totalSec)} avgSpeedText=${avgSpeedText} netSpeedText=${netSpeedText} connections=${connections} chunkSize=${chunkSize} fallbackReason=${fallbackReason} initError=${initError} initStep=${initStep} retries=${retries} blocks=${blocks} timestamp=${timestamp}"
            Log.d("DL_DEBUG", rawLog)
            val telemetryJson = JSONObject().apply {
                put("engine", engine)
                put("title", displayTitle)
                put("resolution", resolution.ifBlank { "audio" })
                put("container", container)
                put("sizeText", sizeStr)
                put("bytes", displaySizeBytes)
                put("downloadSec", seconds(downloadSec))
                put("convertSec", seconds(convertSec))
                put("ffInitSec", seconds(ffInitSec))
                put("ffPrepSec", seconds(ffPrepSec))
                put("ffExecSec", seconds(ffExecSec))
                put("ffMoveSec", seconds(ffMoveSec))
                put("ffSpeedLine", ffSpeedLine)
                put("muxSec", seconds(muxSec))
                put("totalSec", seconds(totalSec))
                put("avgSpeedText", avgSpeedText)
                put("netSpeedText", netSpeedText)
                put("connections", connections)
                put("chunkSize", chunkSize)
                put("fallbackReason", fallbackReason)
                put("initError", ytDlpInitError)
                put("initStep", initStep)
                put("retries", retries)
                put("blocks", blocks)
                put("timestamp", timestamp)
                put("rawLog", rawLog)
            }
            completedPayloadJson.put("telemetry", telemetryJson)
            completedPayloadJson.put("telemetrySummary", rawLog)
            completedPayloadJson.put("telemetryDisplay", "${connections} conn • ${seconds(downloadSec)} • ${avgSpeedText}")
            val elapsedDiagnosticMs = (System.currentTimeMillis() - (downloadStartedAtMs[downloadId] ?: System.currentTimeMillis())).coerceAtLeast(0L)
            runCatching { diagnosticRecorder.recordSuccess(engine, file.extension, resolution, netSpeed, elapsedDiagnosticMs, initStep, if (ytDlpInitError.isBlank()) "none" else "initialization_failed", fallbackReason) }
            lifecycleScope.launch(Dispatchers.IO) { runCatching { diagnosticRecorder.flushPending() } }
            downloadStartedAtMs.remove(downloadId)
            callJs("onNativeDownloadComplete", completedPayloadJson.toString())
            pushScannedLibraryToWeb()
        }

        @JavascriptInterface
        fun pauseRealDownload(downloadId: String) {
            if (!realDownloadSpecs.containsKey(downloadId)) return
            pauseRequestedDownloads.add(downloadId)
            activeNewPipeProcesses.remove(downloadId)?.let { runCatching { it.destroy() } }
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { YoutubeDL.getInstance().destroyProcessById("jet_dl_$downloadId") }
            }
        }

        @JavascriptInterface
        fun resumeRealDownload(downloadId: String) {
            val spec = realDownloadSpecs[downloadId] ?: return
            if (!pausedDownloads.remove(downloadId)) return
            startRealDownload(spec.id, spec.url, spec.title, spec.isAudio, spec.audioBitrate,
                spec.audioExt, spec.maxHeight, spec.selectedItag, spec.includeSubtitles, spec.thumbnailUrl, spec.selectedResolution)
        }

        @JavascriptInterface
        fun retryRealDownload(downloadId: String) {
            val spec = realDownloadSpecs[downloadId] ?: return
            startRealDownload(spec.id, spec.url, spec.title, spec.isAudio, spec.audioBitrate,
                spec.audioExt, spec.maxHeight, spec.selectedItag, spec.includeSubtitles, spec.thumbnailUrl, spec.selectedResolution)
        }

        @JavascriptInterface
        fun cancelRealDownload(downloadId: String) {
            realDownloadSpecs.remove(downloadId)
            activeNewPipeProcesses.remove(downloadId)?.let { runCatching { it.destroyForcibly() } }
            pauseRequestedDownloads.remove(downloadId)
            pausedDownloads.remove(downloadId)
            runCatching { DownloadNotificationService.cancel(this@MainActivity, downloadId) }
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { YoutubeDL.getInstance().destroyProcessById("jet_dl_$downloadId") }
                runCatching { downloadDao.deleteById(downloadId) }
            }
        }

        @JavascriptInterface
        fun getNotificationOpenTab(): String = intent?.getStringExtra(DownloadNotificationService.EXTRA_OPEN_TAB).orEmpty()

        @JavascriptInterface
        fun refreshDownloadHistory() {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val files = getJetDownloadDir().listFiles()
                        ?.filter {
                            it.isFile && !it.name.startsWith(".") &&
                                !it.name.endsWith(".part") && !it.name.endsWith(".ytdl")
                        }
                        ?.sortedByDescending { it.lastModified() }
                        ?: emptyList()
                    pushCompletedDownloadHistoryToWeb(files)
                } catch (error: Exception) {
                    Log.e("JET-Downloads", "Unable to restore download history", error)
                }
            }
        }

        @JavascriptInterface
        fun requestFileThumbnail(filePath: String, fileUri: String, consumerId: String) {
            val path = filePath.trim()
            val uriText = fileUri.trim()
            val requestKey = libraryThumbnailIdentity(path, uriText)
            if (requestKey.isBlank()) return
            val waiterId = consumerId.trim().ifBlank { "legacy:${path.ifBlank { uriText }}" }

            synchronized(libraryThumbnailRequestLock) {
                val waiters = libraryThumbnailWaiters.getOrPut(requestKey) { mutableSetOf() }
                if (!waiters.add(waiterId)) return
                if (libraryThumbnailInFlight.containsKey(requestKey)) return

                val requestJob = lifecycleScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                    var acquired = false
                    var countedActive = false
                    try {
                        val requestStartedAt = SystemClock.elapsedRealtime()
                        libraryThumbnailSemaphore.acquire()
                        acquired = true
                        val currentJob = currentCoroutineContext()[Job]
                        synchronized(libraryThumbnailRequestLock) {
                            if (currentJob?.isCancelled == true) throw CancellationException("Thumbnail request cancelled before start")
                            libraryThumbnailStarted.add(requestKey)
                        }

                        val active = libraryThumbnailActiveCount.incrementAndGet()
                        countedActive = true
                        var hit = false
                        var generationMs = 0L
                        var cacheBytes = 0L
                        val thumbnail = try {
                            val file = path.takeIf { it.isNotBlank() }?.let(::File)
                            val cached = libraryThumbnailCacheFile(requestKey)
                            val cachedValue = if (cached.isFile && cached.length() > 0L) {
                                runCatching { cached.readText(Charsets.UTF_8) }.getOrDefault("")
                            } else ""
                            val result = if (isUsableVideoThumbnailDataUrl(cachedValue)) {
                                hit = true
                                cachedValue
                            } else {
                                if (cached.isFile) runCatching { cached.delete() }
                                val genStart = SystemClock.elapsedRealtime()
                                val generated = if (file != null && file.isFile && isAudioFile(file)) {
                                    // Audio cards need embedded album artwork, not a video-frame thumbnail.
                                    audioThumbnailFromDiskCache(file)
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uriText.isNotBlank()) {
                                    // Prefer Android's MediaStore thumbnail pipeline for video files.
                                    val systemThumbnail = runCatching {
                                        val bitmap = contentResolver.loadThumbnail(Uri.parse(uriText), android.util.Size(320, 180), null)
                                        try {
                                            if (isFrameTooDark(bitmap)) "" else ByteArrayOutputStream().use { output ->
                                                bitmap.compress(Bitmap.CompressFormat.JPEG, 72, output)
                                                "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                                            }
                                        } finally { bitmap.recycle() }
                                    }.getOrDefault("")
                                    if (systemThumbnail.isNotBlank()) systemThumbnail
                                    else if (file != null && file.isFile) createSmartMediaThumbnailDataUrl(file, false) else ""
                                } else if (file != null && file.isFile) createSmartMediaThumbnailDataUrl(file, false)
                                else ""
                                generationMs = SystemClock.elapsedRealtime() - genStart
                                if (isUsableVideoThumbnailDataUrl(generated)) runCatching { cached.writeText(generated, Charsets.UTF_8) }
                                generated
                            }
                            cacheBytes = cached.takeIf { it.isFile }?.length() ?: 0L
                            result
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            Log.w("JET-LibraryThumb", "Thumbnail failed for key=$requestKey", error)
                            ""
                        }

                        val requestMs = SystemClock.elapsedRealtime() - requestStartedAt
                        val activeNow = libraryThumbnailActiveCount.decrementAndGet().coerceAtLeast(0)
                        countedActive = false
                        withContext(Dispatchers.Main) {
                            val record = JSONObject().apply {
                                put("cache", if (hit) "HIT" else "MISS")
                                put("generationMs", generationMs)
                                put("requestMs", requestMs)
                                put("imageKB", cacheBytes / 1024.0)
                                put("cacheBytes", cacheBytes)
                                put("activeAtStart", active)
                                put("activeNow", activeNow)
                                put("success", thumbnail.isNotBlank())
                            }
                            callJs("onNativeThumbnailTelemetry", record.toString())
                            if (thumbnail.isNotBlank()) callJs("onNativeFileThumbnail", "${JSONObject.quote(path)}, ${JSONObject.quote(thumbnail)}")
                        }
                    } finally {
                        if (countedActive) libraryThumbnailActiveCount.decrementAndGet()
                        if (acquired) libraryThumbnailSemaphore.release()
                    }
                }
                libraryThumbnailInFlight[requestKey] = requestJob
                requestJob.invokeOnCompletion {
                    synchronized(libraryThumbnailRequestLock) {
                        if (libraryThumbnailInFlight[requestKey] === requestJob) {
                            libraryThumbnailInFlight.remove(requestKey)
                            libraryThumbnailStarted.remove(requestKey)
                            libraryThumbnailWaiters.remove(requestKey)
                        }
                    }
                }
                requestJob.start()
            }
        }

        @JavascriptInterface
        fun cancelFileThumbnail(filePath: String, fileUri: String, consumerId: String) {
            val path = filePath.trim()
            val uriText = fileUri.trim()
            val requestKey = libraryThumbnailIdentity(path, uriText)
            val waiterId = consumerId.trim().ifBlank { "legacy:${path.ifBlank { uriText }}" }
            synchronized(libraryThumbnailRequestLock) {
                val waiters = libraryThumbnailWaiters[requestKey] ?: return
                waiters.remove(waiterId)
                if (waiters.isEmpty() && requestKey !in libraryThumbnailStarted) {
                    val queuedJob = libraryThumbnailInFlight.remove(requestKey)
                    libraryThumbnailWaiters.remove(requestKey)
                    queuedJob?.cancel(CancellationException("Thumbnail left the viewport before generation started"))
                }
            }
        }

        @JavascriptInterface
        fun requestLibraryPermission() {
            requestLibraryMediaPermissions()
        }

        @JavascriptInterface
        fun refreshLibrary() {
            if (hasVideoReadPermission() || hasAudioReadPermission()) pushScannedLibraryToWeb()
            else requestLibraryMediaPermissions()
        }

        @JavascriptInterface
        fun forceRefreshLibrary() {
            if (hasVideoReadPermission() || hasAudioReadPermission()) pushScannedLibraryToWeb(force = true)
            else requestLibraryMediaPermissions()
        }

        @JavascriptInterface fun playAudio(filePath:String,title:String,source:String){startMusicPlayback(filePath,title,source)}
        @JavascriptInterface fun musicPlayPause(){runOnUiThread{connectMusicController();musicController?.let{if(it.isPlaying)it.pause() else it.play()}}}
        @JavascriptInterface fun musicSeekTo(positionMs:Long){runOnUiThread{connectMusicController();musicController?.seekTo(positionMs.coerceAtLeast(0L))}}
        @JavascriptInterface fun musicNext(){runOnUiThread{connectMusicController();musicController?.let{if(it.hasNextMediaItem())it.seekToNextMediaItem()}}}
        @JavascriptInterface fun musicPrevious(){runOnUiThread{connectMusicController();musicController?.let{if(it.hasPreviousMediaItem())it.seekToPreviousMediaItem() else it.seekTo(0L)}}}
        @JavascriptInterface fun musicSetShuffle(enabled:Boolean){runOnUiThread{connectMusicController();musicController?.shuffleModeEnabled=enabled}}
        @JavascriptInterface fun musicSetRepeat(mode:String){runOnUiThread{connectMusicController();musicController?.repeatMode=when(mode.lowercase(Locale.ROOT)){"one"->Player.REPEAT_MODE_ONE;"all"->Player.REPEAT_MODE_ALL;else->Player.REPEAT_MODE_OFF}}}
        @JavascriptInterface fun musicSetVolume(volume:Double) {
            runOnUiThread {
                val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val percent = (volume.coerceIn(0.0, 1.0) * 100.0).toInt().coerceIn(0, 100)
                val target = if (percent == 0) 0 else ((percent * maximum + 50) / 100).coerceIn(1, maximum)
                if (target > 0) lastMusicVolumeIndex = target
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                syncMusicVolumeToWeb()
            }
        }
        @JavascriptInterface fun musicGetQueue():String=runBlocking(Dispatchers.Main){buildMusicQueueJson()}
        @JavascriptInterface fun musicPlayIndex(index:Int){runOnUiThread{connectMusicController();musicController?.let{if(index in 0 until it.mediaItemCount){it.seekToDefaultPosition(index);it.play()}}}}
        @JavascriptInterface fun musicSleepTimer(minutes:Int){applyMusicSleepTimer(minutes)}
        @JavascriptInterface fun musicMinimize()=Unit

        @JavascriptInterface
        fun playInNativeMedia3(title: String, filePath: String) {
            runOnUiThread {
                val file = File(filePath)
                if (!file.exists()) {
                    Toast.makeText(this@MainActivity, "File not found on storage", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                if (isAudioFile(file)) { startMusicPlayback(file.absolutePath, title, "Library"); return@runOnUiThread }
                startActivity(Intent(this@MainActivity, VideoPlayerActivity::class.java).apply {
                    putExtra(VideoPlayerActivity.EXTRA_TITLE, title)
                    putExtra(VideoPlayerActivity.EXTRA_FILE_PATH, file.absolutePath)
                })
            }
        }

        @JavascriptInterface
        fun openInAppBrowser(url: String) {
            val target = url.trim()
            if (target.isEmpty()) return
            runOnUiThread { routeBrowserUrl(target) }
        }

        @JavascriptInterface
        fun openInAppBrowserThemed(url: String, dark: Boolean) {
            // The browser now lives inside this activity, so its theme
            // comes from the app theme natively; the dark flag the page
            // passes is kept only for bridge compatibility.
            val target = url.trim()
            if (target.isEmpty()) return
            runOnUiThread { routeBrowserUrl(target) }
        }

        /**
         * The UI WebView reports its current main screen on every
         * switchScreen, so the native bottom nav can follow it while
         * the pager sits on pane 0.
         */
        @JavascriptInterface
        fun notifyScreenChanged(screen: String) {
            val target = screen.trim().lowercase(Locale.US)
            if (target !in setOf("home", "downloads", "library", "settings")) return
            runOnUiThread {
                if (uiScreen != target) {
                    uiScreen = target
                    updateBottomNavHighlight()
                    // The tab bar is Home-only chrome: entering
                    // Downloads / Library / Settings hides it, coming
                    // back to Home restores it.
                    updateChromeVisibility()
                }
            }
        }

        /**
         * The UI WebView reports whenever a modal layer is up (the
         * splash overlay, a bottom sheet, a modal, the feedback
         * screen, the music player, the mx menu) so both native chrome
         * bars can hide completely and the layer gets the full screen.
         * Idempotent; also marks that the page's chrome signal is
         * alive, which disarms the startup fallback.
         */
        @JavascriptInterface
        fun setChromeHidden(hidden: Boolean) {
            runOnUiThread {
                chromeSignalReceived = true
                if (chromeModalHidden != hidden) {
                    chromeModalHidden = hidden
                    updateChromeVisibility()
                }
            }
        }

        /**
         * The UI WebView locks the pager whenever the user is not on
         * the plain Home screen or an overlay (player, sheets, modals)
         * is open, so horizontal drags never fight in-page gestures.
         */
        @JavascriptInterface
        fun setPagerLocked(locked: Boolean) {
            runOnUiThread {
                uiPagerLocked = locked
                applyPagerLock()
                if (locked && ::pagerView.isInitialized) pagerView.settleToNearestPage()
            }
        }

        @JavascriptInterface
        fun openFileExternal(filePath: String) {
            openFileInExternalApp(filePath)
        }

        @JavascriptInterface
        fun showLibraryMenu(filePath: String, anchorX: Int, anchorY: Int) {
            runOnUiThread {
                if (filePath.isBlank()) {
                    Toast.makeText(this@MainActivity, "File path unavailable", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val file = File(filePath)
                if (!file.isFile) {
                    Toast.makeText(this@MainActivity, "File not found", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }

                val density = resources.displayMetrics.density
                val dialog = BottomSheetDialog(this@MainActivity)
                val sheet = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding((22 * density).toInt(), (18 * density).toInt(), (22 * density).toInt(), (24 * density).toInt())
                    background = GradientDrawable().apply {
                        setColor(Color.rgb(25, 29, 39))
                        cornerRadii = floatArrayOf(24 * density, 24 * density, 24 * density, 24 * density, 0f, 0f, 0f, 0f)
                    }
                }
                TextView(this@MainActivity).apply {
                    text = file.name
                    textSize = 16f
                    setTextColor(Color.WHITE)
                    maxLines = 1
                    setPadding(0, 0, 0, (12 * density).toInt())
                    sheet.addView(this)
                }
                fun addAction(label: String, glyph: String, action: () -> Unit) {
                    TextView(this@MainActivity).apply {
                        text = "$glyph    $label"
                        textSize = 15f
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding((8 * density).toInt(), 0, 8, 0)
                        minHeight = (52 * density).toInt()
                        isClickable = true
                        isFocusable = true
                        setOnClickListener { dialog.dismiss(); action() }
                        sheet.addView(this, LinearLayout.LayoutParams(-1, -2))
                    }
                }
                addAction("Open With", "↗") { openFileInExternalApp(filePath) }
                addAction("Rename", "✎") { callJs("openLibraryRenameModal", JSONObject.quote(filePath) + ", " + JSONObject.quote(file.name)) }
                addAction("Delete", "⌫") { callJs("openLibraryDeleteModal", JSONObject.quote(filePath) + ", " + JSONObject.quote(file.name)) }
                dialog.setContentView(sheet)
                dialog.show()
                dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                    ?.setBackgroundColor(Color.TRANSPARENT)
            }
        }

        @JavascriptInterface
        fun renameLibraryFile(filePath: String, requestedName: String) { this@MainActivity.beginLibraryMutation("rename", filePath, requestedName) }

        @JavascriptInterface
        fun deleteLibraryFile(filePath: String) { this@MainActivity.beginLibraryMutation("delete", filePath) }

        @JavascriptInterface
        fun shareFile(filePath: String) {
            runOnUiThread {
                try {
                    val file = File(filePath)
                    if (!file.exists()) return@runOnUiThread
                    val uri = FileProvider.getUriForFile(
                        this@MainActivity,
                        "${applicationContext.packageName}.fileprovider",
                        file
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "*/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Share via JET"))
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Share failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun updateYtDlpEngine() {
            lifecycleScope.launch(Dispatchers.IO) {
                runManualEngineUpdate()
            }
        }


        private val latestReleaseApiUrl =
            "https://api.github.com/repos/siraanabin/JET/releases/latest"
        private val releasesApiUrl =
            "https://api.github.com/repos/siraanabin/JET/releases?per_page=100"

        /**
         * GitHub's unauthenticated Releases API can return HTTP 403 when its
         * rate limit is exhausted. For Debug builds, fall back to GitHub's
         * public Releases HTML and derive the standard release asset URL.
         */
        private fun fetchLatestReleaseFromWeb(isDebugApp: Boolean): JSONObject {
            val pageRequest = okhttp3.Request.Builder()
                .url("https://github.com/siraanabin/JET/releases")
                .header("User-Agent", "JET-Android-Updater")
                .header("Cache-Control", "no-cache")
                .build()
            val pageHtml = okHttpClient.newCall(pageRequest).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Official Release Channel unavailable (${response.code})")
                }
                response.body?.string()
                    ?: throw IllegalStateException("Official Release Channel returned no release page.")
            }

            val tags = Regex("""/siraanabin/JET/releases/tag/((?:debug-v|v)[0-9A-Za-z._-]+)""")
                .findAll(pageHtml)
                .map { it.groupValues[1] }
                .filter { tag -> tag.startsWith("debug-v") == isDebugApp }
                .distinct()
                .toList()
            val latestTag = tags.maxWithOrNull { left, right ->
                val prefix = if (isDebugApp) "debug-v" else "v"
                compareVersionStrings(left.removePrefix(prefix), right.removePrefix(prefix))
            } ?: throw IllegalStateException("No published ${if (isDebugApp) "JET Debug" else "JET"} update was found.")

            val assetName = if (isDebugApp) "JET-debug.apk" else "app-universal-release.apk"
            val version = latestTag.removePrefix(if (isDebugApp) "debug-v" else "v")
            val appName = if (isDebugApp) "JET Debug" else "JET"
            val assetUrl = "https://github.com/siraanabin/JET/releases/download/$latestTag/$assetName"
            val checksumRequest = okhttp3.Request.Builder()
                .url("$assetUrl.sha256")
                .header("User-Agent", "JET-Android-Updater")
                .header("Cache-Control", "no-cache")
                .build()
            val checksumText = okHttpClient.newCall(checksumRequest).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("Official APK checksum file is unavailable.")
                response.body?.string()?.trim().orEmpty()
            }
            val checksum = Regex("(?i)\\b[a-f0-9]{64}\\b").find(checksumText)?.value
                ?: throw IllegalStateException("Official APK checksum file is invalid.")
            return JSONObject().apply {
                put("tag_name", latestTag)
                put("name", "$appName $version")
                put("body", "Update retrieved from the official GitHub Releases page.")
                put("html_url", "https://github.com/siraanabin/JET/releases/tag/$latestTag")
                put("assets", org.json.JSONArray().put(JSONObject().apply {
                    put("name", assetName)
                    put("browser_download_url", assetUrl)
                    put("digest", "sha256:$checksum")
                }))
            }
        }

        private fun compareVersionStrings(remoteVersion: String, installedVersion: String): Int {
            fun parts(value: String): List<Int> = value.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .split('.')
                .map { it.toIntOrNull() ?: 0 }

            val remote = parts(remoteVersion)
            val installed = parts(installedVersion)
            for (index in 0 until maxOf(remote.size, installed.size)) {
                val left = remote.getOrElse(index) { 0 }
                val right = installed.getOrElse(index) { 0 }
                if (left != right) return left.compareTo(right)
            }
            return 0
        }

        /**
         * Reject truncated or malformed APKs before allowing Android's installer to open.
         * Reading every ZIP entry forces CRC/size checks instead of trusting the APK manifest
         * parser, which can sometimes read package metadata from an incomplete archive.
         */
        private fun verifyDownloadedApk(apkFile: File, expectedSha256: String): Long {
            if (!apkFile.isFile || apkFile.length() <= 0L) throw IllegalStateException("Downloaded APK is missing or empty.")
            val expected = expectedSha256.trim().removePrefix("sha256:").lowercase(Locale.ROOT)
            if (!expected.matches(Regex("^[a-f0-9]{64}$"))) throw IllegalStateException("Official SHA-256 checksum unavailable; update blocked.")
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(apkFile).use { input ->
                val buffer = ByteArray(131072)
                while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(expected, true)) throw IllegalStateException("APK SHA-256 verification failed.")
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries(); val buffer = ByteArray(65536); var count = 0
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement(); count++
                    if (!entry.isDirectory) zip.getInputStream(entry).use { input -> while (input.read(buffer) != -1) { } }
                }
                if (count == 0) throw IllegalStateException("APK archive is empty.")
            }
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val archive = packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: throw IllegalStateException("Invalid APK archive.")
            if (archive.packageName != packageName) throw IllegalStateException("APK package does not match this app.")
            val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong())) else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, flags)
            }
            if (PackageInfoCompat.getLongVersionCode(archive) <= PackageInfoCompat.getLongVersionCode(installed)) throw IllegalStateException("APK version is not newer.")
            val newSigners = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
            val oldSigners = installed.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
            if (newSigners.isEmpty() || oldSigners.isEmpty() || newSigners != oldSigners) throw IllegalStateException("APK signing certificate does not match installed app.")
            return apkFile.length()
        }

        @JavascriptInterface
        fun checkForAppUpdate(isManual: Boolean) {
            if (BuildConfig.DEBUG) {
                callJs(
                    "onNativeAppUpdateResult",
                    JSONObject().apply {
                        put("ok", true)
                        put("manual", isManual)
                        put("hasUpdate", false)
                        put("currentVersion", BuildConfig.VERSION_NAME)
                    }.toString()
                )
                return
            }

            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val isDebugApp = packageName.endsWith(".debug")
                    val apiUrl = if (isDebugApp) releasesApiUrl else latestReleaseApiUrl
                    val release = if (isDebugApp) {
                        val request = okhttp3.Request.Builder()
                            .url(apiUrl)
                            .header("Accept", "application/vnd.github+json")
                            .header("X-GitHub-Api-Version", "2022-11-28")
                            .header("Cache-Control", "no-cache")
                            .build()
                        try {
                            okHttpClient.newCall(request).execute().use { response ->
                                if (!response.isSuccessful || response.body == null) {
                                    throw IllegalStateException("Official Release Channel unavailable (${response.code})")
                                }
                                val releases = org.json.JSONArray(response.body!!.string())
                                (0 until releases.length())
                                    .mapNotNull { releases.optJSONObject(it) }
                                    .filter { candidate ->
                                        candidate.optBoolean("prerelease", false) &&
                                            candidate.optString("tag_name", "").startsWith("debug-v")
                                    }
                                    .maxWithOrNull { left, right ->
                                        compareVersionStrings(
                                            left.optString("tag_name").removePrefix("debug-v"),
                                            right.optString("tag_name").removePrefix("debug-v")
                                        )
                                    } ?: throw IllegalStateException("No published JET Debug update is available yet.")
                            }
                        } catch (apiError: Exception) {
                            fetchLatestReleaseFromWeb(true)
                        }
                    } else {
                        val request = okhttp3.Request.Builder()
                            .url(apiUrl)
                            .header("Accept", "application/vnd.github+json")
                            .header("X-GitHub-Api-Version", "2022-11-28")
                            .header("Cache-Control", "no-cache")
                            .build()
                        try {
                            okHttpClient.newCall(request).execute().use { response ->
                                if (!response.isSuccessful || response.body == null) {
                                    throw IllegalStateException("Official Release Channel unavailable (${response.code})")
                                }
                                JSONObject(response.body!!.string())
                            }
                        } catch (apiError: Exception) {
                            Log.w("JET-Updater", "GitHub Releases API failed; using public Releases page fallback", apiError)
                            fetchLatestReleaseFromWeb(false)
                        }
                    }

                        val tagName = release.optString("tag_name", "").trim()
                        val tagVersion = if (isDebugApp) {
                            tagName.removePrefix("debug-v")
                        } else {
                            tagName.removePrefix("v").removePrefix("V")
                        }
                        val releaseNotes = release.optString("body", "").trim()
                        val assets = release.optJSONArray("assets")
                        val expectedAssetName = if (isDebugApp) "JET-debug.apk" else "app-universal-release.apk"
                        var apkUrl = ""
                        var apkSha256 = ""
                        if (assets != null) {
                            for (index in 0 until assets.length()) {
                                val asset = assets.optJSONObject(index) ?: continue
                                if (asset.optString("name", "").equals(expectedAssetName, ignoreCase = true)) {
                                    val url = asset.optString("browser_download_url", "")
                                    if (url.startsWith("https://github.com/")) {
                                        apkUrl = url
                                        apkSha256 = asset.optString("digest", "")
                                        break
                                    }
                                }
                            }
                        }

                        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                        } else {
                            @Suppress("DEPRECATION")
                            packageManager.getPackageInfo(packageName, 0)
                        }
                        val installedVersion = packageInfo.versionName ?: "0"
                        val versionIsNewer = tagVersion.isNotBlank() &&
                            compareVersionStrings(tagVersion, installedVersion) > 0
                        if (versionIsNewer && apkUrl.isBlank()) {
                            throw IllegalStateException("The matching ${if (isDebugApp) "JET Debug" else "JET Release"} APK asset is missing from the Official Release Channel.")
                        }

                        if (versionIsNewer && !apkSha256.matches(Regex("^sha256:[a-fA-F0-9]{64}$"))) {
                            val checksumRequest = okhttp3.Request.Builder()
                                .url("$apkUrl.sha256")
                                .header("User-Agent", "JET-Android-Updater")
                                .header("Cache-Control", "no-cache")
                                .build()
                            val checksumText = okHttpClient.newCall(checksumRequest).execute().use { response ->
                                if (!response.isSuccessful) throw IllegalStateException("Official APK SHA-256 checksum is unavailable.")
                                response.body?.string()?.trim().orEmpty()
                            }
                            val checksum = Regex("(?i)\\b[a-f0-9]{64}\\b").find(checksumText)?.value
                                ?: throw IllegalStateException("Official APK SHA-256 checksum is invalid.")
                            apkSha256 = "sha256:$checksum"
                        }

                        val appLabel = if (isDebugApp) "JET Debug" else "JET"
                        val result = JSONObject().apply {
                            put("ok", true)
                            put("manual", isManual)
                            put("hasUpdate", versionIsNewer)
                            put("currentVersion", installedVersion)
                            put("latestVersion", tagVersion)
                            put("tagName", tagName)
                            put("appName", appLabel)
                            put("releaseName", "Official Release Channel")
                            put("changelog", releaseNotes.ifBlank { "No release notes provided." })
                            put("apkUrl", apkUrl)
                            put("apkSha256", apkSha256)
                            put("releaseUrl", release.optString("html_url", ""))
                        }
                        nativeDiag(
                            "INFO", "APK_UPDATE", "CHECK",
                            if (versionIsNewer) "UPDATE_AVAILABLE" else "UP_TO_DATE",
                            "",
                            "Latest v$tagVersion · installed v$installedVersion"
                        )
                        callJs("onNativeAppUpdateResult", result.toString())
                } catch (error: Exception) {
                    nativeDiag("ERROR", "APK_UPDATE", "CHECK", "FAILED", "", shortDiagError(error))
                    val result = JSONObject().apply {
                        put("ok", false)
                        put("manual", isManual)
                        put("error", error.message ?: "Update check failed")
                    }
                    callJs("onNativeAppUpdateResult", result.toString())
                }
            }
        }

        @JavascriptInterface
        fun downloadAndInstallAppUpdate(apkUrl: String, expectedSha256: String) {
            pendingVerifiedAppUpdateFile = null
            pendingVerifiedAppUpdateSha256 = null
            val parsedUrl = Uri.parse(apkUrl)
            if (parsedUrl.scheme != "https" || parsedUrl.host != "github.com") {
                callJs("onNativeAppUpdateProgress", "-1, ${JSONObject.quote("Invalid JET update package URL")}")
                return
            }

            lifecycleScope.launch {
                val apkFile = File(cacheDir, "updates/JET-update.apk")
                try {
                    withContext(Dispatchers.IO) {
                        val updateDirectory = apkFile.parentFile
                            ?: throw IllegalStateException("App update directory unavailable")
                        if (!updateDirectory.exists() && !updateDirectory.mkdirs()) {
                            throw IllegalStateException("Unable to create app update directory")
                        }
                        if (apkFile.exists() && !apkFile.delete()) {
                            throw IllegalStateException("Unable to replace previous APK")
                        }

                        var downloadedBytes = 0L
                        var totalBytes = 0L
                        var retryCount = 0
                        var lastProgressPercent = -1
                        var lastProgressAtMs = 0L
                        val buffer = ByteArray(64 * 1024)

                        while (totalBytes == 0L || downloadedBytes < totalBytes) {
                            val requestBuilder = Request.Builder()
                                .url(apkUrl)
                                .header("User-Agent", "JET-Android-Updater")
                                .header("Accept", "application/vnd.android.package-archive, application/octet-stream")
                            if (downloadedBytes > 0L) {
                                requestBuilder.header("Range", "bytes=$downloadedBytes-")
                            }

                            var streamInterrupted = false
                            val response = try {
                                okHttpClient.newCall(requestBuilder.build()).execute()
                            } catch (networkError: java.io.IOException) {
                                streamInterrupted = true
                                null
                            }
                            if (response == null) {
                                if (retryCount >= 3) {
                                    throw IllegalStateException(
                                        "APK connection failed after 3 resume retries",
                                        java.io.IOException("Connection interrupted")
                                    )
                                }
                                retryCount++
                                val retryPercent = if (totalBytes > 0L) {
                                    ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                } else 0
                                callJs(
                                    "onNativeAppUpdateProgress",
                                    "$retryPercent, ${JSONObject.quote("Connection interrupted · retrying download (retry $retryCount/3)…")}"
                                )
                                continue
                            }
                            response.use { response ->
                                if (!response.isSuccessful) {
                                    throw IllegalStateException("APK download failed (HTTP ${response.code})")
                                }
                                if (response.request.url.scheme != "https") {
                                    throw IllegalStateException("APK download redirected to an insecure URL")
                                }
                                val body = response.body
                                    ?: throw IllegalStateException("APK download response was empty")
                                var expectedSegmentBytes = 0L

                                if (response.code == 206) {
                                    val range = Regex("^bytes (\\d+)-(\\d+)/(\\d+)$")
                                        .matchEntire(response.header("Content-Range").orEmpty())
                                        ?: throw IllegalStateException("APK server returned an invalid Content-Range")
                                    val rangeStart = range.groupValues[1].toLong()
                                    val rangeEnd = range.groupValues[2].toLong()
                                    val rangeTotal = range.groupValues[3].toLong()
                                    if (rangeStart != downloadedBytes || rangeEnd < rangeStart || rangeTotal <= rangeEnd) {
                                        throw IllegalStateException("APK resume response did not match the requested byte offset")
                                    }
                                    if (totalBytes > 0L && totalBytes != rangeTotal) {
                                        throw IllegalStateException("APK size changed while resuming the download")
                                    }
                                    totalBytes = rangeTotal
                                    expectedSegmentBytes = rangeEnd - rangeStart + 1L
                                    if (body.contentLength() >= 0L && body.contentLength() != expectedSegmentBytes) {
                                        throw IllegalStateException("APK response length did not match Content-Range")
                                    }
                                } else if (response.code == 200) {
                                    // The server ignored Range: restart from byte zero instead of appending a duplicate APK.
                                    downloadedBytes = 0L
                                    totalBytes = body.contentLength()
                                    if (totalBytes <= 0L) {
                                        throw IllegalStateException("APK server did not provide a valid Content-Length")
                                    }
                                    expectedSegmentBytes = totalBytes
                                } else {
                                    throw IllegalStateException("APK server returned unsupported HTTP ${response.code}")
                                }

                                if (totalBytes <= 0L || expectedSegmentBytes <= 0L) {
                                    throw IllegalStateException("APK server did not provide a valid total size")
                                }

                                var responseBytesRead = 0L
                                body.byteStream().use { input ->
                                    FileOutputStream(apkFile, downloadedBytes > 0L).use { output ->
                                        while (true) {
                                            val count = try {
                                                input.read(buffer)
                                            } catch (readError: java.io.IOException) {
                                                streamInterrupted = true
                                                break
                                            }
                                            if (count == -1) break
                                            output.write(buffer, 0, count)
                                            responseBytesRead += count
                                            downloadedBytes += count
                                            if (responseBytesRead > expectedSegmentBytes || downloadedBytes > totalBytes) {
                                                throw IllegalStateException("APK download exceeded the advertised response size")
                                            }

                                            val percent = ((downloadedBytes * 100L) / totalBytes)
                                                .toInt().coerceIn(0, 99)
                                            val now = SystemClock.elapsedRealtime()
                                            if (percent != lastProgressPercent || now - lastProgressAtMs >= 200L) {
                                                lastProgressPercent = percent
                                                lastProgressAtMs = now
                                                val progressText =
                                                    "Downloading APK · $percent% · ${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}"
                                                callJs(
                                                    "onNativeAppUpdateProgress",
                                                    "$percent, ${JSONObject.quote(progressText)}"
                                                )
                                            }
                                        }
                                        output.flush()
                                    }
                                }
                                if (responseBytesRead < expectedSegmentBytes) streamInterrupted = true
                            }

                            if (downloadedBytes == totalBytes) break
                            if (downloadedBytes > totalBytes) {
                                throw IllegalStateException("Downloaded APK size exceeded the expected total")
                            }
                            if (!streamInterrupted) continue
                            if (retryCount >= 3) {
                                val reason = if (streamInterrupted) "connection repeatedly closed" else "server ended the response early"
                                throw IllegalStateException(
                                    "APK download incomplete at ${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}; $reason. Tap Try Again to retry."
                                )
                            }
                            retryCount++
                            val retryPercent = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
                            callJs(
                                "onNativeAppUpdateProgress",
                                "$retryPercent, ${JSONObject.quote("Connection interrupted · resuming download (retry $retryCount/3)…")}"
                            )
                        }

                        if (totalBytes <= 0L || downloadedBytes != totalBytes) {
                            throw IllegalStateException("APK download did not reach the exact expected byte count")
                        }
                        if (!apkFile.isFile || apkFile.length() != totalBytes) {
                            throw IllegalStateException("Downloaded APK size verification failed")
                        }
                        verifyDownloadedApk(apkFile, expectedSha256)
                        nativeDiag("INFO", "APK_UPDATE", "DOWNLOAD_VERIFY", "OK", "", "Update APK downloaded and checksum verified")
                    }

                    pendingVerifiedAppUpdateFile = apkFile
                    pendingVerifiedAppUpdateSha256 = expectedSha256
                    callJs(
                        "onNativeAppUpdateProgress",
                        "100, ${JSONObject.quote("APK verified · 100% · Ready to update")}, true"
                    )
                } catch (error: Exception) {
                    nativeDiag("ERROR", "APK_UPDATE", "DOWNLOAD_VERIFY", "FAILED", "", shortDiagError(error))
                    pendingVerifiedAppUpdateFile = null
                    pendingVerifiedAppUpdateSha256 = null
                    withContext(Dispatchers.IO) {
                        if (apkFile.exists()) apkFile.delete()
                    }
                    callJs(
                        "onNativeAppUpdateProgress",
                        "-1, ${JSONObject.quote(error.message ?: "Unable to download APK update")}"
                    )
                }
            }
        }

        @JavascriptInterface
        fun installDownloadedAppUpdate() {
            val apkFile = pendingVerifiedAppUpdateFile
            val expectedSha256 = pendingVerifiedAppUpdateSha256
            if (apkFile == null || expectedSha256.isNullOrBlank() || !apkFile.isFile || apkFile.length() <= 0L) {
                pendingVerifiedAppUpdateFile = null
                pendingVerifiedAppUpdateSha256 = null
                callJs(
                    "onNativeAppUpdateProgress",
                    "-1, ${JSONObject.quote("Verified APK is no longer available. Download it again.")}"
                )
                return
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                callJs(
                    "onNativeAppUpdateInstallError",
                    JSONObject.quote("Allow JET to install unknown apps in Android Settings, then tap Update Now again.")
                )
                runOnUiThread {
                    Toast.makeText(
                        this@MainActivity,
                        "Allow JET to install unknown apps, then tap Update Now again.",
                        Toast.LENGTH_LONG
                    ).show()
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
                return
            }

            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        verifyDownloadedApk(apkFile, expectedSha256)
                    }
                    val apkUri = FileProvider.getUriForFile(
                        this@MainActivity,
                        "${applicationContext.packageName}.fileprovider",
                        apkFile
                    )
                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(apkUri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(installIntent)
                    nativeDiag("INFO", "APK_UPDATE", "INSTALL", "STARTED", "", "Android installer opened for the verified update APK")
                } catch (error: Exception) {
                    nativeDiag("ERROR", "APK_UPDATE", "INSTALL", "FAILED", "", shortDiagError(error))
                    callJs(
                        "onNativeAppUpdateInstallError",
                        JSONObject.quote(error.message ?: "Unable to open Android installer")
                    )
                }
            }
        }

        @JavascriptInterface
        fun showToast(message: String) {
            runOnUiThread {
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/**
 * Horizontal pane pager: children are laid out side by side, each one
 * full-width, and the user drags between them with a finger — the
 * panes follow the finger and snap to the nearest pane on release
 * (SnapTube-style tab swapping).
 *
 * Gesture discipline: a touch is intercepted only once the gesture is
 * clearly horizontal (|dx| > touchSlop and |dx| > 1.2 * |dy|). A
 * vertical-dominant gesture is never intercepted, so scrolling inside
 * the WebView panes is completely unaffected. While [locked] is set
 * (the UI WebView locks the pager off the plain Home screen and while
 * overlays are open), nothing is intercepted at all.
 */
private class PanePagerView(context: Context) : ViewGroup(context) {

    /** Highest reachable page index (inclusive); pages are 0..maxPage. */
    var maxPage: Int = 0
        set(value) {
            field = value.coerceAtLeast(0)
            if (width > 0 && scrollX > field * width) scrollTo(field * width, 0)
            if (currentPage > field) goToPage(field, animate = false)
        }

    var locked: Boolean = false

    /** Continuous position (in pages) while dragging or settling. */
    var onPageScrolled: ((Float) -> Unit)? = null

    /** Fired once when a new page has settled. */
    var onPageSelected: ((Int) -> Unit)? = null

    /** Fired when a drag first reveals part of another pane. */
    var onPaneNeeded: ((Int) -> Unit)? = null

    var currentPage: Int = 0
        private set

    // v0.9.78 (items 4+6): the settle runs on a quartic ease-out
    // (DecelerateInterpolator factor 2) instead of the default
    // viscous curve, whose soft start and floating stop read as
    // "weightless" (একদম হালকা) to the user. The ease-out starts
    // firm and lands grounded; together with goToPage's longer
    // durations below, the slide has real heft. This scroller is
    // only ever driven by startScroll (never fling()), so the
    // interpolator shapes settles and tab glides only.
    private val scroller = OverScroller(context, DecelerateInterpolator(2f))
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false
    private var dragStartPage = 0

    private fun maxScrollX(): Int = maxPage * width
    private fun clampScrollX(x: Int): Int = x.coerceIn(0, maxScrollX())
    private fun nearestPage(): Int =
        if (width <= 0) currentPage else ((scrollX + width / 2) / width).coerceIn(0, maxPage)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val childWidth = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val childHeight = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(childWidth, childHeight)
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        for (i in 0 until childCount) {
            getChildAt(i).layout(i * w, 0, i * w + w, h)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && oldw > 0 && w != oldw) {
            scroller.abortAnimation()
            scrollTo(currentPage * w, 0)
            reportScrolled()
        }
    }

    private fun reportScrolled() {
        if (width <= 0) return
        val position = scrollX.toFloat() / width.toFloat()
        onPageScrolled?.invoke(position)
        val floorPage = kotlin.math.floor(position).toInt().coerceIn(0, maxPage)
        val ceilPage = kotlin.math.ceil(position).toInt().coerceIn(0, maxPage)
        if (floorPage != currentPage) onPaneNeeded?.invoke(floorPage)
        if (ceilPage != currentPage && ceilPage != floorPage) onPaneNeeded?.invoke(ceilPage)
    }

    private fun reportSelectedIfChanged() {
        val page = nearestPage()
        if (page != currentPage) {
            currentPage = page
            onPageSelected?.invoke(page)
        }
    }

    fun goToPage(page: Int, animate: Boolean) {
        val target = page.coerceIn(0, maxPage)
        if (width <= 0) {
            if (target != currentPage) {
                currentPage = target
                onPageSelected?.invoke(target)
            }
            return
        }
        val targetX = target * width
        if (!animate) {
            scroller.abortAnimation()
            scrollTo(targetX, 0)
            reportScrolled()
            reportSelectedIfChanged()
            return
        }
        if (scrollX == targetX) {
            reportSelectedIfChanged()
            return
        }
        val distance = kotlin.math.abs(targetX - scrollX)
        // v0.9.78 (item 6): a longer, heavier settle — a full-pane
        // slide takes ~430ms (was ~320ms) and even a short snap-back
        // keeps a 240ms floor (was 140ms), so the pane lands with
        // weight instead of skating to a stop.
        val duration = (430f * distance / width).toInt().coerceIn(240, 620)
        scroller.startScroll(scrollX, 0, targetX - scrollX, 0, duration)
        postInvalidateOnAnimation()
    }

    /** Settle an interrupted drag (e.g. the pager just got locked). */
    fun settleToNearestPage() {
        if (width <= 0) return
        if (!scroller.isFinished) return
        goToPage(nearestPage(), animate = true)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(clampScrollX(scroller.currX), 0)
            reportScrolled()
            postInvalidateOnAnimation()
        } else if (!dragging) {
            reportSelectedIfChanged()
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (locked) {
            dragging = false
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                dragStartPage = nearestPage()
                if (!scroller.isFinished) {
                    // Grabbing the pager mid-settle: take the gesture
                    // over so the drag continues from here.
                    scroller.abortAnimation()
                    dragging = true
                    obtainVelocityTracker(ev)
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) return true
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (kotlin.math.abs(dx) > touchSlop &&
                    kotlin.math.abs(dx) > 1.2f * kotlin.math.abs(dy)
                ) {
                    dragging = true
                    lastX = ev.x
                    dragStartPage = nearestPage()
                    obtainVelocityTracker(ev)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (locked) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                dragStartPage = nearestPage()
                if (!scroller.isFinished) scroller.abortAnimation()
                dragging = true
                obtainVelocityTracker(ev)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                velocityTracker?.addMovement(ev)
                if (ev.pointerCount == 1) {
                    val delta = (lastX - ev.x).toInt()
                    lastX = ev.x
                    if (delta != 0) {
                        scrollTo(clampScrollX(scrollX + delta), 0)
                        reportScrolled()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(ev)
                velocityTracker?.computeCurrentVelocity(1000)
                val velocityX = velocityTracker?.xVelocity ?: 0f
                recycleVelocityTracker()
                dragging = false
                val w = if (width > 0) width else 1
                val offset = scrollX - dragStartPage * w
                // Switching panes must feel deliberate. v0.9.72 set
                // the bar at ~40% of the pane width or a >= 1100 px/s
                // fling; on-device the user still flipped panes with
                // a light swipe, so v0.9.78 (item 4) raises it to
                // HALF the pane width, or a hard >= 1700 px/s fling
                // whose direction AGREES with the drag — a fling back
                // against the drag falls through to the distance
                // rule instead of flipping. Anything less snaps back.
                var target = dragStartPage
                when {
                    velocityX < -1700f && offset >= 0 -> target = dragStartPage + 1
                    velocityX > 1700f && offset <= 0 -> target = dragStartPage - 1
                    offset > w * 0.50f -> target = dragStartPage + 1
                    offset < -w * 0.50f -> target = dragStartPage - 1
                }
                goToPage(target.coerceIn(0, maxPage), animate = true)
                return true
            }
        }
        return true
    }

    private fun obtainVelocityTracker(ev: MotionEvent) {
        recycleVelocityTracker()
        velocityTracker = VelocityTracker.obtain()
        velocityTracker?.addMovement(ev)
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }
}
