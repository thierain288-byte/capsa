package com.capsa.autoreader

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var etRoomCode: EditText
    private lateinit var etServerUrl: EditText
    private lateinit var rgSlot: RadioGroup
    private lateinit var rbP1: RadioButton
    private lateinit var rbP2: RadioButton
    private lateinit var rbP3: RadioButton
    private lateinit var rgPlatform: RadioGroup
    private lateinit var rbAuto: RadioButton
    private lateinit var rbPkv: RadioButton
    private lateinit var rbIdn: RadioButton
    private lateinit var tvAuthBadge: TextView
    private lateinit var tvStatus: TextView

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val msg = intent?.getStringExtra(ScreenScanService.EXTRA_STATUS_MSG) ?: return
            tvStatus.text = msg
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        requestScreenCapture()
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val room = etRoomCode.text.toString().trim().uppercase()
                .replace(Regex("[^A-Z0-9]"), "").ifEmpty { "5396" }
            val serverUrl = etServerUrl.text.toString().trim()
                .trimEnd('/').ifEmpty { ScreenScanService.DEFAULT_BASE_URL }
            val slot = when (rgSlot.checkedRadioButtonId) {
                rbP2.id -> "p2"
                rbP3.id -> "p3"
                else -> "p1"
            }
            val platform = when (rgPlatform.checkedRadioButtonId) {
                rbPkv.id -> "pkv"
                rbIdn.id -> "idn"
                else -> "auto"
            }

            getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit()
                .putString("room", room)
                .putString("slot", slot)
                .putString("platform", platform)
                .putString("serverUrl", serverUrl)
                .apply()

            val svcIntent = Intent(this, ScreenScanService::class.java).apply {
                action = ScreenScanService.ACTION_START
                putExtra(ScreenScanService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenScanService.EXTRA_RESULT_DATA, result.data)
                putExtra(ScreenScanService.EXTRA_ROOM_CODE, room)
                putExtra(ScreenScanService.EXTRA_SLOT, slot)
                putExtra(ScreenScanService.EXTRA_PLATFORM, platform)
                putExtra(ScreenScanService.EXTRA_SERVER_URL, serverUrl)
            }
            ContextCompat.startForegroundService(this, svcIntent)
            tvStatus.text = "Aktif di Kamar $room ($slot). Silakan buka PKV / IDNPoker!"
        } else {
            Toast.makeText(this, "Izin tangkap layar dibatalkan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1310"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
        }
        scroll.addView(root)

        fun label(text: String, topMarginDp: Int = 14): TextView = TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = dp(topMarginDp)
            layoutParams = lp
        }

        root.addView(TextView(this).apply {
            text = "Capsa Auto Reader (APK)"
            setTextColor(Color.WHITE)
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Baca layar PKV / IDNPoker otomatis & kirim ke HP Induk"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
        })

        root.addView(label("Kode Kamar (sama dengan HP Induk):", 18))
        etRoomCode = EditText(this).apply {
            setText("5396")
            hint = "Contoh: 5396"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            setBackgroundColor(Color.parseColor("#131F1B"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            filters = arrayOf(InputFilter.LengthFilter(8))
        }
        root.addView(etRoomCode)

        root.addView(label("Pilih Posisi HP ini:"))
        rbP1 = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "P1"; setTextColor(Color.WHITE) }
        rbP2 = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "P2"; setTextColor(Color.WHITE) }
        rbP3 = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "P3"; setTextColor(Color.WHITE) }
        rgSlot = RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(rbP1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbP2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbP3, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(rgSlot)

        root.addView(label("Platform Game:"))
        rbAuto = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "PKV+IDN"; setTextColor(Color.WHITE) }
        rbPkv = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "PKV"; setTextColor(Color.WHITE) }
        rbIdn = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "IDN"; setTextColor(Color.WHITE) }
        rgPlatform = RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(rbAuto, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbPkv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbIdn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(rgPlatform)

        root.addView(label("URL Server Induk:"))
        etServerUrl = EditText(this).apply {
            setText(ScreenScanService.DEFAULT_BASE_URL)
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            setBackgroundColor(Color.parseColor("#131F1B"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        root.addView(etServerUrl)

        tvAuthBadge = TextView(this).apply {
            text = "Sesi Server: Cek..."
            setTextColor(Color.parseColor("#FBBF24"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(10)
            layoutParams = lp
        }
        root.addView(tvAuthBadge)

        val btnLogin = Button(this).apply {
            text = "1. LOGIN SERVER (WAJIB SEKALI)"
            setBackgroundColor(Color.parseColor("#F59E0B"))
            setTextColor(Color.parseColor("#0F172A"))
            setTypeface(null, Typeface.BOLD)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
            lp.topMargin = dp(10)
            layoutParams = lp
        }
        root.addView(btnLogin)

        val btnStart = Button(this).apply {
            text = "2. MULAI BACA LAYAR OTOMATIS"
            setBackgroundColor(Color.parseColor("#10B981"))
            setTextColor(Color.parseColor("#052E16"))
            setTypeface(null, Typeface.BOLD)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
            lp.topMargin = dp(10)
            layoutParams = lp
        }
        root.addView(btnStart)

        val btnStop = Button(this).apply {
            text = "BERHENTI"
            setBackgroundColor(Color.parseColor("#EF4444"))
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
            lp.topMargin = dp(10)
            layoutParams = lp
        }
        root.addView(btnStop)

        tvStatus = TextView(this).apply {
            text = "Status: Belum aktif. Isi Kode Kamar, tekan MULAI, lalu buka PKV/IDNPoker."
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 13f
            setBackgroundColor(Color.parseColor("#131F1B"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(16)
            layoutParams = lp
        }
        root.addView(tvStatus)

        setContentView(scroll)

        val prefs = getSharedPreferences("capsa_prefs", MODE_PRIVATE)
        prefs.getString("room", null)?.let { etRoomCode.setText(it) }
        prefs.getString("serverUrl", null)?.let { etServerUrl.setText(it) }
        when (prefs.getString("slot", "p1")) {
            "p2" -> rgSlot.check(rbP2.id)
            "p3" -> rgSlot.check(rbP3.id)
            else -> rgSlot.check(rbP1.id)
        }
        when (prefs.getString("platform", "auto")) {
            "pkv" -> rgPlatform.check(rbPkv.id)
            "idn" -> rgPlatform.check(rbIdn.id)
            else -> rgPlatform.check(rbAuto.id)
        }

        btnLogin.setOnClickListener {
            openLoginDialog()
        }

        btnStart.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                requestScreenCapture()
            }
        }

        btnStop.setOnClickListener {
            val stopIntent = Intent(this, ScreenScanService::class.java).apply {
                action = ScreenScanService.ACTION_STOP
            }
            startService(stopIntent)
            tvStatus.text = "Status: Dihentikan."
        }

        updateLoginBadge()
    }

    private fun updateLoginBadge() {
        val serverUrl = etServerUrl.text.toString().trim()
            .trimEnd('/').ifEmpty { ScreenScanService.DEFAULT_BASE_URL }
        val cookie = CookieManager.getInstance().getCookie(serverUrl).orEmpty()
        val loggedIn = getSharedPreferences("capsa_prefs", MODE_PRIVATE)
            .getBoolean("serverLoggedIn", false)
        if (cookie.isNotBlank() && loggedIn) {
            tvAuthBadge.text = "Sesi Server: Tersimpan (Siap dipakai)"
            tvAuthBadge.setTextColor(Color.parseColor("#34D399"))
        } else {
            tvAuthBadge.text = "Sesi Server: Belum login — tekan tombol 1 dulu"
            tvAuthBadge.setTextColor(Color.parseColor("#FBBF24"))
        }
    }

    private fun openLoginDialog() {
        val serverUrl = etServerUrl.text.toString().trim()
            .trimEnd('/').ifEmpty { ScreenScanService.DEFAULT_BASE_URL }

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1310"))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#131F1B"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val tvTitle = TextView(this).apply {
            text = "Login Google lalu tunggu halaman Capsa muncul..."
            setTextColor(Color.WHITE)
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnClose = Button(this).apply {
            text = "Tutup"
            setBackgroundColor(Color.parseColor("#10B981"))
            setTextColor(Color.parseColor("#052E16"))
            setTypeface(null, Typeface.BOLD)
            setOnClickListener {
                CookieManager.getInstance().flush()
                updateLoginBadge()
                dialog.dismiss()
            }
        }
        topBar.addView(tvTitle)
        topBar.addView(btnClose)
        box.addView(topBar)

        val webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = settings.userAgentString.replace("; wv", "")
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean = false

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url != null &&
                    url.startsWith(serverUrl) &&
                    !url.contains("__cookie_check") &&
                    !url.contains("applet-auth")
                ) {
                    cm.flush()
                    getSharedPreferences("capsa_prefs", MODE_PRIVATE)
                        .edit()
                        .putBoolean("serverLoggedIn", true)
                        .apply()
                    tvTitle.text = "Login berhasil! Tekan Tutup lalu tekan 2. MULAI."
                    updateLoginBadge()
                }
            }
        }

        box.addView(webView)
        dialog.setContentView(box)
        dialog.setOnDismissListener {
            webView.destroy()
            updateLoginBadge()
        }
        dialog.show()
        webView.loadUrl(serverUrl)
    }

    override fun onStart() {
        super.onStart()
        updateLoginBadge()
        val filter = IntentFilter(ScreenScanService.ACTION_STATUS_BROADCAST)
        ContextCompat.registerReceiver(
            this,
            statusReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(statusReceiver)
        } catch (_: Exception) {
        }
    }

    private fun requestScreenCapture() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
    }
}

class ScreenScanService : Service() {

    companion object {
        const val DEFAULT_BASE_URL = "https://ais-pre-cpobxuy43ggs4nnfuq3hdb-221067954590.asia-northeast1.run.app"
        const val ACTION_START = "START_SCAN"
        const val ACTION_STOP = "STOP_SCAN"
        const val ACTION_SCAN_NOW = "SCAN_NOW"
        const val ACTION_STATUS_BROADCAST = "com.capsa.autoreader.STATUS"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_ROOM_CODE = "room_code"
        const val EXTRA_SLOT = "slot"
        const val EXTRA_PLATFORM = "platform"
        const val EXTRA_SERVER_URL = "server_url"
        const val EXTRA_STATUS_MSG = "status_msg"

        private const val CHANNEL_ID = "capsa_screen_scan"
        private const val NOTIF_ID = 101
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val captureLock = Any()

    private var baseUrl = DEFAULT_BASE_URL
    private var roomCode = "5396"
    private var slot = "p1"
    private var platform = "auto"

    private var capWidth = 720
    private var capHeight = 1280
    private var lastDisplayW = 0
    private var lastDisplayH = 0
    private var prevThumb: IntArray? = null
    private var lastScanAt = 0L
    private var lastSentSignature = ""
    private val isScanning = AtomicBoolean(false)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var pollRunnable: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                cleanup()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SCAN_NOW -> {
                if (!isScanning.get()) {
                    captureAndSendFrame(force = true)
                }
                return START_STICKY
            }
            ACTION_START -> {
                roomCode = intent.getStringExtra(EXTRA_ROOM_CODE) ?: "5396"
                slot = intent.getStringExtra(EXTRA_SLOT) ?: "p1"
                platform = intent.getStringExtra(EXTRA_PLATFORM) ?: "auto"
                baseUrl = (intent.getStringExtra(EXTRA_SERVER_URL) ?: DEFAULT_BASE_URL).trimEnd('/')

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                try {
                    startForegroundWithNotif("Aktif: Kamar $roomCode ($slot)")
                    initMediaProjection(resultCode, resultData)
                } catch (e: Exception) {
                    updateStatus("Error izin layar: ${e.message ?: "Gagal memulai"}")
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncDisplayRotationSize()
    }

    private fun startForegroundWithNotif(contentText: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Capsa Auto Screen Reader",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(ch)
        }

        val notif = buildNotification(contentText)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else 0
        ServiceCompat.startForeground(this, NOTIF_ID, notif, fgType)
    }

    private fun buildNotification(text: String): Notification {
        val scanNowIntent = PendingIntent.getService(
            this, 1,
            Intent(this, ScreenScanService::class.java).apply { action = ACTION_SCAN_NOW },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 2,
            Intent(this, ScreenScanService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Capsa Auto Reader · $slot ($roomCode)")
            .setContentText(text)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_search, "Scan Sekarang", scanNowIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    private fun updateStatus(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(text))
        sendBroadcast(Intent(ACTION_STATUS_BROADCAST).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATUS_MSG, text)
        })
    }

    private fun computeScaledSize(): Pair<Int, Int> {
        val metrics = resources.displayMetrics
        lastDisplayW = metrics.widthPixels
        lastDisplayH = metrics.heightPixels
        val scale = minOf(1f, 1080f / maxOf(metrics.widthPixels, metrics.heightPixels).toFloat())
        val w = (metrics.widthPixels * scale).toInt().coerceAtLeast(360)
        val h = (metrics.heightPixels * scale).toInt().coerceAtLeast(360)
        return w to h
    }

    private fun syncDisplayRotationSize() {
        val metrics = resources.displayMetrics
        if (metrics.widthPixels == lastDisplayW && metrics.heightPixels == lastDisplayH) return
        val vd = virtualDisplay ?: return
        synchronized(captureLock) {
            val (w, h) = computeScaledSize()
            capWidth = w
            capHeight = h
            val oldReader = imageReader
            val newReader = ImageReader.newInstance(capWidth, capHeight, PixelFormat.RGBA_8888, 2)
            imageReader = newReader
            vd.setSurface(newReader.surface)
            vd.resize(capWidth, capHeight, metrics.densityDpi)
            oldReader?.close()
            prevThumb = null
        }
        mainHandler.postDelayed({
            if (!isScanning.get()) captureAndSendFrame(force = false)
        }, 1400L)
    }

    private fun initMediaProjection(resultCode: Int, data: Intent) {
        cleanup()
        val (w, h) = computeScaledSize()
        capWidth = w
        capHeight = h

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp: MediaProjection? = mpm.getMediaProjection(resultCode, data)
        if (mp == null) {
            stopSelf()
            return
        }
        mediaProjection = mp

        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                cleanup()
                stopSelf()
            }
        }, mainHandler)

        val reader = ImageReader.newInstance(capWidth, capHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        virtualDisplay = mp.createVirtualDisplay(
            "CapsaAutoCapture",
            capWidth,
            capHeight,
            resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler
        )

        startPolling()
        mainHandler.postDelayed({
            if (!isScanning.get()) captureAndSendFrame(force = false)
        }, 2500L)
    }

    private fun startPolling() {
        val r = object : Runnable {
            override fun run() {
                if (imageReader == null) return
                syncDisplayRotationSize()
                if (!isScanning.get() && System.currentTimeMillis() - lastScanAt >= 3200L) {
                    checkFrameChange()
                }
                mainHandler.postDelayed(this, 1100L)
            }
        }
        pollRunnable = r
        mainHandler.postDelayed(r, 1100L)
    }

    private fun acquireLatestBitmap(): Bitmap? {
        synchronized(captureLock) {
            val image = imageReader?.acquireLatestImage() ?: return null
            return try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * capWidth
                val fullBitmap = Bitmap.createBitmap(
                    capWidth + rowPadding / pixelStride,
                    capHeight,
                    Bitmap.Config.ARGB_8888
                )
                fullBitmap.copyPixelsFromBuffer(buffer)
                if (rowPadding == 0) {
                    fullBitmap
                } else {
                    val cropped = Bitmap.createBitmap(fullBitmap, 0, 0, capWidth, capHeight)
                    fullBitmap.recycle()
                    cropped
                }
            } catch (_: Exception) {
                null
            } finally {
                image.close()
            }
        }
    }

    private fun checkFrameChange() {
        val bmp = acquireLatestBitmap() ?: return
        val thumb = Bitmap.createScaledBitmap(bmp, 32, 18, false)
        bmp.recycle()

        val pixels = IntArray(32 * 18)
        thumb.getPixels(pixels, 0, 32, 0, 0, 32, 18)
        thumb.recycle()

        val prev = prevThumb
        prevThumb = pixels
        if (prev == null) return

        var diffSum = 0L
        for (i in pixels.indices) {
            val c1 = pixels[i]
            val c2 = prev[i]
            diffSum += abs(((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF))
            diffSum += abs(((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF))
            diffSum += abs((c1 and 0xFF) - (c2 and 0xFF))
        }
        val avgDiff = diffSum.toDouble() / (32 * 18 * 3)

        if (avgDiff > 4.5) {
            mainHandler.postDelayed({
                if (!isScanning.get()) captureAndSendFrame(force = false)
            }, 450L)
        }
    }

    private fun captureAndSendFrame(force: Boolean) {
        val bmp = acquireLatestBitmap() ?: return
        if (!isScanning.compareAndSet(false, true)) {
            bmp.recycle()
            return
        }
        lastScanAt = System.currentTimeMillis()
        updateStatus("Membaca kartu layar ($slot)...")

        worker.execute {
            val base64 = try {
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                bmp.recycle()
            }

            try {
                val cards = callScanCardsApi(base64)
                if (cards.isNotEmpty()) {
                    val sig = cards.joinToString(",")
                    if (force || sig != lastSentSignature) {
                        lastSentSignature = sig
                        pushCardsToRoom(cards)
                    }
                    mainHandler.post {
                        updateStatus("Terkirim ${cards.size}/13 ke Induk ($roomCode): ${cards.joinToString(" ")}")
                    }
                } else {
                    mainHandler.post {
                        updateStatus("Belum terlihat kartu di layar ($slot)")
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    updateStatus("Error: ${e.message ?: "Gagal koneksi"}")
                }
            } finally {
                isScanning.set(false)
            }
        }
    }

    private fun callScanCardsApi(base64: String): List<String> {
        val conn = (URL("$baseUrl/api/scan-cards").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            val cookie = CookieManager.getInstance().getCookie(baseUrl)
            if (!cookie.isNullOrBlank()) {
                setRequestProperty("Cookie", cookie)
            }
            instanceFollowRedirects = false
            connectTimeout = 15000
            readTimeout = 30000
            doOutput = true
        }

        val body = JSONObject().apply {
            put("imageBase64", base64)
            put("mimeType", "image/jpeg")
            put("mode", "cepat")
            put("targetCount", 13)
            put("gamePlatform", platform)
        }

        OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }

        val code = conn.responseCode
        if (code in 300..399) {
            conn.disconnect()
            throw RuntimeException("Server butuh login! Buka APK lalu tekan '1. LOGIN SERVER' dulu.")
        }
        val stream = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?: throw RuntimeException("HTTP $code")
        var latestCards = emptyList<String>()
        BufferedReader(InputStreamReader(stream)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val trimmed = line?.trim().orEmpty()
                if (trimmed.isEmpty()) continue
                if (trimmed.startsWith("<")) {
                    throw RuntimeException("Belum login server! Tekan '1. LOGIN SERVER' di APK.")
                }
                val obj = JSONObject(trimmed)
                if (obj.has("error")) {
                    throw RuntimeException(obj.getString("error"))
                }
                val arr = obj.optJSONArray("cards")
                if (arr != null) {
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        list.add(arr.getString(i))
                    }
                    if (list.isNotEmpty()) latestCards = list
                }
            }
        }
        conn.disconnect()
        return latestCards.take(13)
    }

    private fun pushCardsToRoom(cards: List<String>) {
        val conn = (URL("$baseUrl/api/room/$roomCode/action").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            val cookie = CookieManager.getInstance().getCookie(baseUrl)
            if (!cookie.isNullOrBlank()) {
                setRequestProperty("Cookie", cookie)
            }
            instanceFollowRedirects = false
            connectTimeout = 10000
            readTimeout = 10000
            doOutput = true
        }

        val body = JSONObject().apply {
            put("type", "slot:set")
            put("slot", slot)
            put("cards", JSONArray(cards))
        }

        OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
        val code = conn.responseCode
        conn.disconnect()
        if (code in 300..399) {
            throw RuntimeException("Kirim kamar ditolak! Tekan '1. LOGIN SERVER' di APK.")
        }
        if (code !in 200..299) {
            throw RuntimeException("Gagal kirim ke kamar (HTTP $code).")
        }
    }

    private fun cleanup() {
        pollRunnable?.let { mainHandler.removeCallbacks(it) }
        pollRunnable = null
        synchronized(captureLock) {
            virtualDisplay?.release()
            virtualDisplay = null
            imageReader?.close()
            imageReader = null
        }
        mediaProjection?.stop()
        mediaProjection = null
    }

    override fun onDestroy() {
        cleanup()
        worker.shutdownNow()
        super.onDestroy()
    }
}
