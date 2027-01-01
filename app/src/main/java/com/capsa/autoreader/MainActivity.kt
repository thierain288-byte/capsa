package com.capsa.autoreader

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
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
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Base64
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.CheckBox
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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var etRoomCode: EditText
    private lateinit var etServerUrl: EditText
    private lateinit var rgRole: RadioGroup
    private lateinit var rbP1: RadioButton
    private lateinit var rbP2: RadioButton
    private lateinit var rbP3: RadioButton
    private lateinit var rbInduk: RadioButton
    private lateinit var rgPlatform: RadioGroup
    private lateinit var rbAuto: RadioButton
    private lateinit var rbPkv: RadioButton
    private lateinit var rbIdn: RadioButton
    private lateinit var rgEngine: RadioGroup
    private lateinit var rbLocal: RadioButton
    private lateinit var rbServerAi: RadioButton
    private lateinit var rgTrigger: RadioGroup
    private lateinit var rbTriggerDisplay: RadioButton
    private lateinit var rbTriggerAuto: RadioButton
    private lateinit var rgTableMode: RadioGroup
    private lateinit var rbModeLawan: RadioButton
    private lateinit var rbModeSeri: RadioButton
    private lateinit var cbAutoSusun: CheckBox
    private lateinit var cbAutoEnemyDetect: CheckBox
    private lateinit var tvAuthBadge: TextView
    private lateinit var tvAccBadge: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button

    @Volatile
    private var activeEngineMode: String = "local"
    private var overlayPrompted: Boolean = false
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val msg = intent?.getStringExtra(ScreenScanService.EXTRA_STATUS_MSG) ?: return
            tvStatus.text = msg
        }
    }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        ensureOverlayThenCapture()
    }

    private val overlayPermLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        requestScreenCapture()
    }

    private val cameraPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        openIndukDialog()
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        pendingFileCallback?.onReceiveValue(uris)
        pendingFileCallback = null
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val room = currentRoomCode()
            val serverUrl = currentServerUrl()
            val slot = selectedRole()
            val platform = selectedPlatform()
            val engine = selectedEngine()
            val triggerMode = selectedTriggerMode()
            val tableMode = selectedTableMode()
            val autoSusun = cbAutoSusun.isChecked
            val autoEnemyDetect = cbAutoEnemyDetect.isChecked

            savePrefs(room, slot, platform, serverUrl, engine, triggerMode, tableMode, autoSusun, autoEnemyDetect)

            val svcIntent = Intent(this, ScreenScanService::class.java).apply {
                action = ScreenScanService.ACTION_START
                putExtra(ScreenScanService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenScanService.EXTRA_RESULT_DATA, result.data)
                putExtra(ScreenScanService.EXTRA_ROOM_CODE, room)
                putExtra(ScreenScanService.EXTRA_SLOT, slot)
                putExtra(ScreenScanService.EXTRA_PLATFORM, platform)
                putExtra(ScreenScanService.EXTRA_SERVER_URL, serverUrl)
                putExtra(ScreenScanService.EXTRA_SCAN_ENGINE, engine)
                putExtra(ScreenScanService.EXTRA_TRIGGER_MODE, triggerMode)
                putExtra(ScreenScanService.EXTRA_TABLE_MODE, tableMode)
                putExtra(ScreenScanService.EXTRA_AUTO_SUSUN, autoSusun)
                putExtra(ScreenScanService.EXTRA_AUTO_ENEMY_DETECT, autoEnemyDetect)
            }
            ContextCompat.startForegroundService(this, svcIntent)
            val engineLabel = if (engine == "local") "Lokal Cepat" else "AI Server"
            val trigLabel = if (triggerMode == "display") "Tekan DISPLAY Induk" else "Otomatis"
            val modeLabel = if (tableMode == "seri") "ANTI-BUST" else "LAWAN"
            val autoLabel = if (autoSusun && CapsaAutoTapService.isReady()) "Auto-Susun ON" else "Panel Saja"
            val enemyLabel = if (autoEnemyDetect) "Musuh Auto ON" else "Musuh Manual"
            tvStatus.text = "Aktif v3.15 ($slot · $room · $modeLabel · $engineLabel · $trigLabel · $autoLabel · $enemyLabel). Buka IDNPoker!"
        } else {
            Toast.makeText(this, "Izin tangkap layar dibatalkan", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun currentRoomCode(): String =
        etRoomCode.text.toString().trim().uppercase()
            .replace(Regex("[^A-Z0-9]"), "").ifEmpty { "5396" }

    private fun currentServerUrl(): String {
        val raw = etServerUrl.text.toString().trim().trimEnd('/')
        return if (raw.isEmpty() || raw.contains("ais-dev-") || raw.contains("ais-pre-")) {
            ScreenScanService.DEFAULT_BASE_URL
        } else {
            raw
        }
    }

    private fun selectedRole(): String = when (rgRole.checkedRadioButtonId) {
        rbP2.id -> "p2"
        rbP3.id -> "p3"
        rbInduk.id -> "induk"
        else -> "p1"
    }

    private fun selectedPlatform(): String = when (rgPlatform.checkedRadioButtonId) {
        rbPkv.id -> "pkv"
        rbIdn.id -> "idn"
        else -> "auto"
    }

    private fun selectedEngine(): String =
        if (rgEngine.checkedRadioButtonId == rbServerAi.id) "server" else "local"

    private fun selectedTriggerMode(): String =
        if (rgTrigger.checkedRadioButtonId == rbTriggerDisplay.id) "display" else "auto"

    private fun selectedTableMode(): String =
        if (rgTableMode.checkedRadioButtonId == rbModeSeri.id) "seri" else "lawan"

    private fun savePrefs(
        room: String,
        role: String,
        platform: String,
        serverUrl: String,
        engine: String,
        triggerMode: String,
        tableMode: String,
        autoSusun: Boolean,
        autoEnemyDetect: Boolean
    ) {
        getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit()
            .putString("room", room)
            .putString("slot", role)
            .putString("platform", platform)
            .putString("serverUrl", serverUrl)
            .putString("engine", engine)
            .putString("triggerMode", triggerMode)
            .putString("tableMode", tableMode)
            .putBoolean("autoSusun", autoSusun)
            .putBoolean("autoEnemyDetect", autoEnemyDetect)
            .apply()
    }

    private fun refreshRoleButtons() {
        val isInduk = rgRole.checkedRadioButtonId == rbInduk.id
        if (isInduk) {
            btnStart.text = "3. BUKA DISPLAY INDUK (APK TANPA LIMIT)"
            btnStop.visibility = View.GONE
        } else {
            btnStart.text = "3. MULAI SIAGA SCAN + AUTO-SUSUN"
            btnStop.visibility = View.VISIBLE
        }
    }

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
            setPadding(dp(20), dp(24), dp(20), dp(28))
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
            text = "Capsa Susun 4 HP (APK)"
            setTextColor(Color.WHITE)
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Baca kartu PKV / IDN langsung di HP — Tanpa Limit & Tanpa Antrean"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
        })

        root.addView(label("Kode Kamar (sama di semua 4 HP):", 16))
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

        root.addView(label("Pilih Peran HP ini:"))
        rbP1 = RadioButton(this).apply { id = View.generateViewId(); text = "P1"; setTextColor(Color.WHITE) }
        rbP2 = RadioButton(this).apply { id = View.generateViewId(); text = "P2"; setTextColor(Color.WHITE) }
        rbP3 = RadioButton(this).apply { id = View.generateViewId(); text = "P3"; setTextColor(Color.WHITE) }
        rbInduk = RadioButton(this).apply { id = View.generateViewId(); text = "INDUK"; setTextColor(Color.parseColor("#34D399")); setTypeface(null, Typeface.BOLD) }
        rgRole = RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(rbP1, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbP2, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbP3, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbInduk, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f))
        }
        root.addView(rgRole)

        root.addView(label("Platform Game:"))
        rbAuto = RadioButton(this).apply { id = View.generateViewId(); text = "PKV+IDN"; setTextColor(Color.WHITE) }
        rbPkv = RadioButton(this).apply { id = View.generateViewId(); text = "PKV"; setTextColor(Color.WHITE) }
        rbIdn = RadioButton(this).apply { id = View.generateViewId(); text = "IDN"; setTextColor(Color.WHITE) }
        rgPlatform = RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(rbAuto, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbPkv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(rbIdn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(rgPlatform)

        root.addView(label("Mesin Pembaca Kartu:"))
        rbLocal = RadioButton(this).apply { id = View.generateViewId(); text = "Lokal HP (Tanpa Limit · Gratis)"; setTextColor(Color.parseColor("#34D399")); setTypeface(null, Typeface.BOLD) }
        rbServerAi = RadioButton(this).apply { id = View.generateViewId(); text = "AI Server (Cadangan)"; setTextColor(Color.WHITE) }
        rgEngine = RadioGroup(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(rbLocal)
            addView(rbServerAi)
        }
        root.addView(rgEngine)

        root.addView(label("Cara Tangkap Kartu (Khusus 13 Kartu Meja):"))
        rbTriggerAuto = RadioButton(this).apply { id = View.generateViewId(); text = "Otomatis Kilat Saat 13 Kartu Tampil (Anti User-ID)"; setTextColor(Color.parseColor("#34D399")); setTypeface(null, Typeface.BOLD) }
        rbTriggerDisplay = RadioButton(this).apply { id = View.generateViewId(); text = "Hanya Saat Tekan DISPLAY Induk"; setTextColor(Color.WHITE) }
        rgTrigger = RadioGroup(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(rbTriggerAuto)
            addView(rbTriggerDisplay)
        }
        root.addView(rgTrigger)

        root.addView(label("Mode Meja (IDNPoker):"))
        rbModeLawan = RadioButton(this).apply {
            id = View.generateViewId()
            text = "LAWAN (Normal · Auto Konfirmasi stlh susun)"
            setTextColor(Color.WHITE)
        }
        rbModeSeri = RadioButton(this).apply {
            id = View.generateViewId()
            text = "ANTI-BUST (Tim · Auto Konfirmasi sesuai timer)"
            setTextColor(Color.parseColor("#C4B5FD"))
            setTypeface(null, Typeface.BOLD)
        }
        rgTableMode = RadioGroup(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(rbModeLawan)
            addView(rbModeSeri)
        }
        root.addView(rgTableMode)

        cbAutoSusun = CheckBox(this).apply {
            text = "Auto-Susun 13 Kartu + Auto Konfirmasi sesuai Timer Induk"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            isChecked = true
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(10)
            layoutParams = lp
        }
        root.addView(cbAutoSusun)

        cbAutoEnemyDetect = CheckBox(this).apply {
            text = "Deteksi Musuh Otomatis (Ada=Raja Keliling · Kosong=ANTI-BUST)"
            setTextColor(Color.parseColor("#FBBF24"))
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            isChecked = true
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(4)
            layoutParams = lp
        }
        root.addView(cbAutoEnemyDetect)

        root.addView(label("URL Server Sinkron (Sudah otomatis, tidak perlu diubah):"))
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

        tvAccBadge = TextView(this).apply {
            text = "Izin Auto-Susun: Cek..."
            setTextColor(Color.parseColor("#FB7185"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(4)
            layoutParams = lp
        }
        root.addView(tvAccBadge)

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

        val btnAccessibility = Button(this).apply {
            text = "2. AKTIFKAN AUTO-SUSUN (AKSESIBILITAS)"
            setBackgroundColor(Color.parseColor("#38BDF8"))
            setTextColor(Color.parseColor("#082F49"))
            setTypeface(null, Typeface.BOLD)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
            lp.topMargin = dp(10)
            layoutParams = lp
        }
        root.addView(btnAccessibility)

        btnStart = Button(this).apply {
            text = "3. MULAI SIAGA SCAN + AUTO-SUSUN"
            setBackgroundColor(Color.parseColor("#10B981"))
            setTextColor(Color.parseColor("#052E16"))
            setTypeface(null, Typeface.BOLD)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
            lp.topMargin = dp(10)
            layoutParams = lp
        }
        root.addView(btnStart)

        btnStop = Button(this).apply {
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
            text = "Tips Android 13+: Jika izin Aksesibilitas 'Capsa Susun 4HP' abu-abu, buka Info Aplikasi APK ini → titik tiga kanan atas → Izinkan setelan terbatas. Di v3.11, setelah 13 kartu terpasang & tombol Konfirmasi hijau aktif, aplikasi otomatis langsung menekan Konfirmasi."
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 12.5f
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
        val savedServerUrl = prefs.getString("serverUrl", null)?.trim()?.trimEnd('/')
        if (!savedServerUrl.isNullOrEmpty() && !savedServerUrl.contains("ais-dev-") && !savedServerUrl.contains("ais-pre-")) {
            etServerUrl.setText(savedServerUrl)
        } else {
            etServerUrl.setText(ScreenScanService.DEFAULT_BASE_URL)
            prefs.edit().putString("serverUrl", ScreenScanService.DEFAULT_BASE_URL).apply()
        }
        when (prefs.getString("slot", "p1")) {
            "p2" -> rgRole.check(rbP2.id)
            "p3" -> rgRole.check(rbP3.id)
            "induk" -> rgRole.check(rbInduk.id)
            else -> rgRole.check(rbP1.id)
        }
        when (prefs.getString("platform", "auto")) {
            "pkv" -> rgPlatform.check(rbPkv.id)
            "idn" -> rgPlatform.check(rbIdn.id)
            else -> rgPlatform.check(rbAuto.id)
        }
        when (prefs.getString("engine", "local")) {
            "server" -> rgEngine.check(rbServerAi.id)
            else -> rgEngine.check(rbLocal.id)
        }
        when (prefs.getString("triggerMode", "auto")) {
            "display" -> rgTrigger.check(rbTriggerDisplay.id)
            else -> rgTrigger.check(rbTriggerAuto.id)
        }
        when (prefs.getString("tableMode", "lawan")) {
            "seri" -> rgTableMode.check(rbModeSeri.id)
            else -> rgTableMode.check(rbModeLawan.id)
        }
        cbAutoSusun.isChecked = prefs.getBoolean("autoSusun", true)
        cbAutoEnemyDetect.isChecked = prefs.getBoolean("autoEnemyDetect", true)
        activeEngineMode = selectedEngine()

        rgEngine.setOnCheckedChangeListener { _, _ ->
            activeEngineMode = selectedEngine()
        }
        rgRole.setOnCheckedChangeListener { _, _ -> refreshRoleButtons() }
        refreshRoleButtons()

        btnLogin.setOnClickListener {
            openLoginDialog()
        }

        btnAccessibility.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                Toast.makeText(this, "Cari 'Capsa Susun 4HP' lalu aktifkan", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Buka Setelan → Aksesibilitas → Capsa Susun 4HP", Toast.LENGTH_LONG).show()
            }
        }

        btnStart.setOnClickListener {
            val room = currentRoomCode()
            val role = selectedRole()
            val platform = selectedPlatform()
            val serverUrl = currentServerUrl()
            val engine = selectedEngine()
            val triggerMode = selectedTriggerMode()
            val tableMode = selectedTableMode()
            val autoSusun = cbAutoSusun.isChecked
            val autoEnemyDetect = cbAutoEnemyDetect.isChecked
            savePrefs(room, role, platform, serverUrl, engine, triggerMode, tableMode, autoSusun, autoEnemyDetect)

            if (role == "induk") {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    cameraPermLauncher.launch(Manifest.permission.CAMERA)
                } else {
                    openIndukDialog()
                }
                return@setOnClickListener
            }

            if (autoSusun && !CapsaAutoTapService.isReady()) {
                Toast.makeText(
                    this,
                    "Aktifkan dulu tombol 2 (Aksesibilitas) agar Auto-Susun 13 kartu otomatis berjalan!",
                    Toast.LENGTH_LONG
                ).show()
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                ensureOverlayThenCapture()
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
        val serverUrl = currentServerUrl()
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
        if (CapsaAutoTapService.isReady()) {
            tvAccBadge.text = "Izin Auto-Susun: AKTIF (Siap Susun 13 Kartu!)"
            tvAccBadge.setTextColor(Color.parseColor("#34D399"))
        } else {
            tvAccBadge.text = "Izin Auto-Susun: BELUM AKTIF — tekan tombol 2 untuk aktifkan"
            tvAccBadge.setTextColor(Color.parseColor("#FB7185"))
        }
    }

    private fun openLoginDialog() {
        val serverUrl = currentServerUrl()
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

    inner class AndroidScannerBridge {
        @JavascriptInterface
        fun isAvailable(): Boolean = true

        @JavascriptInterface
        fun getEngineMode(): String = activeEngineMode

        @JavascriptInterface
        fun scanBase64(base64: String, platform: String, maxCards: Int): String {
            return try {
                val clean = base64.substringAfter(",")
                val bytes = Base64.decode(clean, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: return JSONObject().put("error", "Gagal membaca gambar").toString()
                val cards = try {
                    LocalCardReader.recognizeCards(
                        bmp,
                        platform,
                        maxCards.coerceIn(1, 39),
                        allowRotated = true
                    )
                } finally {
                    bmp.recycle()
                }
                val arr = JSONArray()
                cards.forEach { arr.put(it) }
                JSONObject().put("cards", arr).toString()
            } catch (e: Exception) {
                JSONObject().put("error", e.message ?: "Gagal scan lokal").toString()
            }
        }
    }

    private fun openIndukDialog() {
        val serverUrl = currentServerUrl()
        val room = currentRoomCode()
        val engine = selectedEngine()
        val indukUrl = "$serverUrl/induk?room=$room&apk=1&engine=$engine"

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1310"))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#131F1B"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val tvTitle = TextView(this).apply {
            text = "HP Induk · Kamar $room · Tanpa Limit"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnMenu = Button(this).apply {
            text = "Pengaturan"
            setBackgroundColor(Color.parseColor("#1E293B"))
            setTextColor(Color.WHITE)
            textSize = 12f
            setOnClickListener {
                dialog.dismiss()
            }
        }
        topBar.addView(tvTitle)
        topBar.addView(btnMenu)
        box.addView(topBar)

        val webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.userAgentString = settings.userAgentString.replace("; wv", "")
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.addJavascriptInterface(AndroidScannerBridge(), "AndroidScanner")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                runOnUiThread {
                    request?.grant(request.resources)
                }
            }

            override fun onShowFileChooser(
                view: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = filePathCallback
                return try {
                    val intent = fileChooserParams?.createIntent()
                        ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "image/*"
                        }
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    pendingFileCallback = null
                    false
                }
            }
        }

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
                    updateLoginBadge()

                    val indukPatchJs = """
                    (function() {
                      if (window.__capsaIndukPatchInstalled) return;
                      window.__capsaIndukPatchInstalled = true;

                      var styleEl = document.createElement('style');
                      styleEl.textContent =
                        '.capsa-flip-col { display: flex !important; flex-direction: column !important; gap: 1.25rem !important; }' +
                        '.capsa-flip-col > * { margin-top: 0 !important; }' +
                        '.capsa-flip-builder { display: flex !important; flex-direction: column !important; gap: 0.75rem !important; }' +
                        '.capsa-flip-builder > * { margin-top: 0 !important; }';
                      document.head.appendChild(styleEl);

                      function findButtonExactOrSub(substr, exactOnly) {
                        var btns = document.querySelectorAll('button');
                        for (var i = 0; i < btns.length; i++) {
                          var txt = (btns[i].innerText || btns[i].textContent || '').trim();
                          if (exactOnly ? (txt === substr) : (txt.indexOf(substr) !== -1)) {
                            return btns[i];
                          }
                        }
                        return null;
                      }

                      function replaceButtonText(btn, fromStr, toStr) {
                        if (!btn) return;
                        var walker = document.createTreeWalker(btn, NodeFilter.SHOW_TEXT, null, false);
                        var node;
                        while ((node = walker.nextNode())) {
                          if (node.nodeValue && node.nodeValue.indexOf(fromStr) !== -1) {
                            node.nodeValue = node.nodeValue.split(fromStr).join(toStr);
                          }
                        }
                      }

                      var isApplying = false;
                      function applyUiPatches() {
                        if (isApplying) return;
                        isApplying = true;
                        try {
                          var btns = document.querySelectorAll('button');
                          for (var i = 0; i < btns.length; i++) {
                            var t = (btns[i].innerText || btns[i].textContent || '').trim();
                            if (t.indexOf('REFRESH DISPLAY') !== -1) {
                              replaceButtonText(btns[i], 'REFRESH DISPLAY', 'DISPLAY');
                              if (btns[i].getAttribute('data-capsa-display') !== '1') {
                                btns[i].setAttribute('data-capsa-display', '1');
                              }
                            } else if (t === 'DISPLAY') {
                              if (btns[i].getAttribute('data-capsa-display') !== '1') {
                                btns[i].setAttribute('data-capsa-display', '1');
                              }
                            }
                          }

                          var ps = document.querySelectorAll('p');
                          for (var p = 0; p < ps.length; p++) {
                            var pt = ps[p].textContent || '';
                            if (pt.indexOf('tetap tampil sampai tekan Reset Meja') !== -1) {
                              ps[p].textContent = '13 kartu sisa & susunan siap — saat ronde baru mulai, cukup tekan DISPLAY 1x untuk ganti kartu baru.';
                            } else if (pt.indexOf('Bawah 5 · Tengah 5 · Atas 3') !== -1) {
                              ps[p].textContent = pt.replace('Bawah 5 · Tengah 5 · Atas 3', 'Atas 3 · Tengah 5 · Bawah 5');
                            }
                          }

                          var s13 = document.getElementById('sisa-13');
                          if (s13) {
                            var h2 = s13.querySelector('h2');
                            if (h2 && h2.textContent && h2.textContent.indexOf('Sisa Kartu Terkunci (Reset Meja untuk ulang)') !== -1) {
                              h2.textContent = h2.textContent.replace('Sisa Kartu Terkunci (Reset Meja untuk ulang)', 'Sisa Kartu Ronde Ini (Tekan DISPLAY di ronde baru)');
                            }
                          }

                          var susunan = document.getElementById('susunan');
                          if (susunan) {
                            var sub = susunan.querySelector('p');
                            if (sub && sub.textContent && sub.textContent.indexOf('Bawah paling kuat') === 0) {
                              sub.textContent = 'Atas ringan · Tengah menengah · Bawah paling kuat · Pair tidak dipecah';
                            }
                            var listBox = susunan.querySelector('div.pt-4');
                            if (listBox) {
                              if (!listBox.classList.contains('capsa-flip-col')) {
                                listBox.classList.add('capsa-flip-col');
                              }
                              var ch = listBox.children;
                              var dividerCount = 0;
                              for (var j = 0; j < ch.length; j++) {
                                var el = ch[j];
                                var text = el.innerText || el.textContent || '';
                                var targetOrder = '';
                                if (el.getAttribute('role') === 'tablist') {
                                  targetOrder = '2';
                                } else if (text.indexOf('Terdeteksi Susunan Spesial') !== -1) {
                                  targetOrder = '1';
                                } else if (el.tagName === 'P') {
                                  targetOrder = '3';
                                } else if (text.indexOf('Atas (3 Kartu)') !== -1) {
                                  targetOrder = '4';
                                } else if (el.className && el.className.indexOf('border-t') !== -1) {
                                  dividerCount += 1;
                                  targetOrder = dividerCount === 1 ? '5' : '7';
                                } else if (text.indexOf('Tengah (5 Kartu)') !== -1) {
                                  targetOrder = '6';
                                } else if (text.indexOf('Bawah (5 Kartu)') !== -1) {
                                  targetOrder = '8';
                                }
                                if (targetOrder && el.style.order !== targetOrder) {
                                  el.style.order = targetOrder;
                                }
                              }
                            }
                          }

                          var builder = document.getElementById('susun-induk-raja');
                          if (builder) {
                            var divs = builder.querySelectorAll('div');
                            for (var d = 0; d < divs.length; d++) {
                              var dc = divs[d].children;
                              if (dc.length === 3 &&
                                  (dc[0].textContent || '').indexOf('BAWAH (') !== -1 &&
                                  (dc[1].textContent || '').indexOf('TENGAH (') !== -1 &&
                                  (dc[2].textContent || '').indexOf('ATAS (') !== -1) {
                                if (!divs[d].classList.contains('capsa-flip-builder')) {
                                  divs[d].classList.add('capsa-flip-builder');
                                }
                                if (dc[2].style.order !== '1') dc[2].style.order = '1';
                                if (dc[1].style.order !== '2') dc[1].style.order = '2';
                                if (dc[0].style.order !== '3') dc[0].style.order = '3';
                                break;
                              }
                            }
                          }
                        } finally {
                          isApplying = false;
                        }
                      }

                      var bypassClick = false;
                      var resettingNow = false;
                      document.addEventListener('click', function(e) {
                        if (bypassClick) return;
                        var btn = e.target && e.target.closest ? e.target.closest('button') : null;
                        if (!btn) return;
                        var label = (btn.innerText || btn.textContent || '').trim();
                        if (btn.getAttribute('data-capsa-display') !== '1' && label !== 'DISPLAY' && label !== 'REFRESH DISPLAY') {
                          return;
                        }
                        if (resettingNow) {
                          e.preventDefault();
                          e.stopImmediatePropagation();
                          return;
                        }

                        var bodyTxt = document.body ? (document.body.innerText || '') : '';
                        var hasFullRound =
                          bodyTxt.indexOf('P1: 13/13 | P2: 13/13 | P3: 13/13') !== -1 ||
                          bodyTxt.indexOf('Masuk 39/39') !== -1 ||
                          bodyTxt.indexOf('Sisa Kartu Terkunci') !== -1 ||
                          bodyTxt.indexOf('Sisa Kartu Ronde Ini') !== -1;

                        if (!hasFullRound) return;

                        var resetBtn = findButtonExactOrSub('Reset Meja', false);
                        if (!resetBtn) return;

                        e.preventDefault();
                        e.stopImmediatePropagation();
                        resettingNow = true;

                        resetBtn.click();

                        var tries = 0;
                        var timer = setInterval(function() {
                          tries += 1;
                          var txtNow = document.body ? (document.body.innerText || '') : '';
                          var cleared =
                            txtNow.indexOf('Masuk 0/39') !== -1 &&
                            txtNow.indexOf('Sisa Kartu Terkunci') === -1 &&
                            txtNow.indexOf('Sisa Kartu Ronde Ini') === -1;
                          if ((cleared && tries >= 2) || tries >= 10) {
                            clearInterval(timer);
                            setTimeout(function() {
                              resettingNow = false;
                              var targetBtn =
                                document.querySelector('button[data-capsa-display="1"]') ||
                                findButtonExactOrSub('DISPLAY', true) ||
                                findButtonExactOrSub('REFRESH DISPLAY', false);
                              if (targetBtn) {
                                bypassClick = true;
                                targetBtn.click();
                                setTimeout(function() { bypassClick = false; }, 120);
                              }
                            }, 240);
                          }
                        }, 50);
                      }, true);

                      applyUiPatches();
                      var obs = new MutationObserver(function() {
                        applyUiPatches();
                      });
                      if (document.body) {
                        obs.observe(document.body, { childList: true, subtree: true, characterData: true });
                      }
                    })();
                    """.trimIndent()
                    view?.evaluateJavascript(indukPatchJs, null)
                }
            }
        }

        box.addView(webView)
        dialog.setContentView(box)
        dialog.setOnDismissListener {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            webView.destroy()
            updateLoginBadge()
        }
        dialog.show()
        webView.loadUrl(indukUrl)
        tvStatus.text = "Mode Induk APK aktif (Kamar $room · Tanpa Limit)."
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

    override fun onResume() {
        super.onResume()
        updateLoginBadge()
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(statusReceiver)
        } catch (_: Exception) {
        }
    }

    private fun ensureOverlayThenCapture() {
        if (!Settings.canDrawOverlays(this) && !overlayPrompted) {
            overlayPrompted = true
            Toast.makeText(
                this,
                "Aktifkan 'Tampil di atas aplikasi lain' agar Koin Mengambang muncul!",
                Toast.LENGTH_LONG
            ).show()
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                overlayPermLauncher.launch(intent)
                return
            } catch (_: Exception) {
            }
        }
        requestScreenCapture()
    }

    private fun requestScreenCapture() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
    }
}

object LocalCardReader {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private data class Candidate(
        val code: String,
        val score: Float,
        val cx: Int,
        val cy: Int
    )

    data class EnemyDetectResult(
        val isTableValid: Boolean,
        val occupiedCount: Int,
        val detail: String
    ) {
        val enemyPresent: Boolean?
            get() = when {
                !isTableValid || occupiedCount < 2 -> null
                occupiedCount >= 3 -> true
                else -> false
            }
    }

    private data class IdnSeat(val tag: String, val cardBox: FloatArray, val plateBox: FloatArray)

    private data class IdnBoxStats(
        val white: Float,
        val teal: Float,
        val plate: Float,
        val gold: Float
    )

    private fun idnBoxMetrics(
        bmp: Bitmap,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float
    ): IdnBoxStats {
        val w = bmp.width
        val h = bmp.height
        val ix0 = (w * x0).toInt().coerceIn(0, w - 1)
        val ix1 = (w * x1).toInt().coerceIn(ix0 + 1, w)
        val iy0 = (h * y0).toInt().coerceIn(0, h - 1)
        val iy1 = (h * y1).toInt().coerceIn(iy0 + 1, h)
        val stepX = max(1, (ix1 - ix0) / 26)
        val stepY = max(1, (iy1 - iy0) / 22)
        var total = 0
        var white = 0
        var teal = 0
        var plate = 0
        var gold = 0
        var y = iy0
        while (y < iy1) {
            var x = ix0
            while (x < ix1) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                total += 1
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                val isTeal = g >= 95 && b >= 75 && g > r + 25 && b > r + 15
                if (isTeal) teal += 1
                if (r >= 185 && g >= 185 && b >= 185 && (mx - mn) <= 40) white += 1
                if (mx <= 115 && !isTeal && (g - r) <= 35) plate += 1
                if (r >= 150 && g >= 125 && b <= 115 && (r - b) >= 40) gold += 1
                x += stepX
            }
            y += stepY
        }
        if (total == 0) return IdnBoxStats(0f, 0f, 0f, 0f)
        val tf = total.toFloat()
        return IdnBoxStats(white / tf, teal / tf, plate / tf, gold / tf)
    }

    // Calibrated directly from live IDNPoker Landscape screenshots & video (1600x720 + waiting enemy P35752259):
    // - Dimmed arranging modal gives feltOk<2 -> cleanly skipped.
    // - Empty seats show clean teal felt (white=0.00..0.01, plate=0.00, gold=0.00, teal=0.93..1.00).
    // - Waiting seated enemy (NO cards yet!) shows dark nameplate + gold balance (plate=0.09..0.18, gold=0.004..0.009, teal=0.38..0.69).
    // - Playing/showdown seats show bright white/pink-bordered 13-card stack (white=0.26..0.41).
    fun detectIdnEnemyPresence(bmp: Bitmap): EnemyDetectResult {
        val w = bmp.width
        val h = bmp.height
        if (w <= h || min(w, h) < 160) return EnemyDetectResult(false, 0, "non-land")

        val feltBoxes = listOf(
            floatArrayOf(0.34f, 0.25f, 0.43f, 0.42f),
            floatArrayOf(0.57f, 0.25f, 0.66f, 0.42f)
        )
        var feltOk = 0
        for (fb in feltBoxes) {
            val st = idnBoxMetrics(bmp, fb[0], fb[1], fb[2], fb[3])
            if (st.teal >= 0.45f) feltOk += 1
        }
        if (feltOk < 2) return EnemyDetectResult(false, 0, "non-table")

        val seats = listOf(
            IdnSeat("L", floatArrayOf(0.15f, 0.27f, 0.31f, 0.56f), floatArrayOf(0.14f, 0.45f, 0.32f, 0.64f)),
            IdnSeat("T", floatArrayOf(0.43f, 0.14f, 0.57f, 0.41f), floatArrayOf(0.42f, 0.31f, 0.58f, 0.46f)),
            IdnSeat("R", floatArrayOf(0.68f, 0.27f, 0.84f, 0.56f), floatArrayOf(0.67f, 0.45f, 0.87f, 0.64f))
        )
        var occ = 0
        val parts = ArrayList<String>(3)
        for (s in seats) {
            val cb = idnBoxMetrics(bmp, s.cardBox[0], s.cardBox[1], s.cardBox[2], s.cardBox[3])
            val hasCards = cb.white >= 0.14f
            val hasPlate = if (hasCards) {
                false
            } else {
                val pb = idnBoxMetrics(bmp, s.plateBox[0], s.plateBox[1], s.plateBox[2], s.plateBox[3])
                pb.plate >= 0.06f && pb.teal <= 0.82f && (pb.gold >= 0.002f || pb.white >= 0.008f || pb.plate >= 0.14f)
            }
            if (hasCards || hasPlate) occ += 1
            val mark = when {
                hasCards -> "1"
                hasPlate -> "P"
                else -> "0"
            }
            parts.add("${s.tag}:$mark")
        }
        return EnemyDetectResult(true, occ, "L ${parts.joinToString(",")}")
    }

    fun warmUp() {
        try {
            val dummy = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            runOcrSync(dummy)
            dummy.recycle()
        } catch (_: Exception) {
        }
    }

    fun hasWhiteCardAreaInThumb(thumbPixels: IntArray): Boolean {
        var whiteSamples = 0
        val startIdx = 32 * 3
        for (i in startIdx until thumbPixels.size) {
            val p = thumbPixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            if (r > 165 && g > 165 && b > 165 && (maxC - minC) < 58) {
                whiteSamples += 1
                if (whiteSamples >= 3) return true
            }
        }
        return false
    }

    fun hasWhiteCardArea(bmp: Bitmap): Boolean {
        val stepX = max(12, bmp.width / 28)
        val stepY = max(12, bmp.height / 20)
        val yStart = (bmp.height * 0.14f).toInt()
        val yEnd = (bmp.height * 0.96f).toInt()
        var whiteSamples = 0
        var y = yStart
        while (y < yEnd) {
            var x = 0
            while (x < bmp.width) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                if (r > 165 && g > 165 && b > 165 && (maxC - minC) < 58) {
                    whiteSamples += 1
                    if (whiteSamples >= 8) return true
                }
                x += stepX
            }
            y += stepY
        }
        return false
    }

    data class StripScanResult(
        val cards: List<String>,
        val cardRects: Map<String, Rect>,
        val bmpW: Int,
        val bmpH: Int
    )

    private fun unrotateRect(r: Rect, rotW: Int, rotH: Int, deg: Int): Rect {
        fun mapPt(rx: Int, ry: Int): Pair<Int, Int> = when (((deg % 360) + 360) % 360) {
            90 -> ry to (rotW - rx)
            180 -> (rotW - rx) to (rotH - ry)
            270 -> (rotH - ry) to rx
            else -> rx to ry
        }
        val (x1, y1) = mapPt(r.left, r.top)
        val (x2, y2) = mapPt(r.right, r.bottom)
        return Rect(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2))
    }

    private fun unrotateStripResult(res: StripScanResult, deg: Int, srcW: Int, srcH: Int): StripScanResult {
        if (((deg % 360) + 360) % 360 == 0 || res.cardRects.isEmpty()) {
            return StripScanResult(res.cards, res.cardRects, srcW, srcH)
        }
        val mapped = LinkedHashMap<String, Rect>(res.cardRects.size)
        for ((code, rect) in res.cardRects) {
            mapped[code] = unrotateRect(rect, res.bmpW, res.bmpH, deg)
        }
        return StripScanResult(res.cards, mapped, srcW, srcH)
    }

    fun recognizeStripWithRectsRotationHint(
        src: Bitmap,
        platform: String,
        maxCards: Int,
        preferredDeg: Int,
        allowFallbackRotations: Boolean = true
    ): Pair<StripScanResult, Int> {
        val firstBmp = rotateBitmap(src, preferredDeg)
        val firstRes = try {
            if (maxCards <= 13 && firstBmp.width > firstBmp.height) {
                scanHorizontalCardStripWithRects(firstBmp, maxCards)
            } else {
                StripScanResult(emptyList(), emptyMap(), firstBmp.width, firstBmp.height)
            }
        } finally {
            if (firstBmp !== src) firstBmp.recycle()
        }
        if (firstRes.cards.size >= 9 || !allowFallbackRotations) {
            return unrotateStripResult(firstRes, preferredDeg, src.width, src.height) to preferredDeg
        }
        var bestRes = firstRes
        var bestDeg = preferredDeg
        for (deg in intArrayOf(0, 90, 270)) {
            if (deg == preferredDeg) continue
            val rotated = rotateBitmap(src, deg)
            val res = try {
                if (maxCards <= 13 && rotated.width > rotated.height) {
                    scanHorizontalCardStripWithRects(rotated, maxCards)
                } else {
                    StripScanResult(emptyList(), emptyMap(), rotated.width, rotated.height)
                }
            } finally {
                if (rotated !== src) rotated.recycle()
            }
            if (res.cards.size > bestRes.cards.size) {
                bestRes = res
                bestDeg = deg
            }
            if (bestRes.cards.size >= 9) break
        }
        return unrotateStripResult(bestRes, bestDeg, src.width, src.height) to bestDeg
    }

    fun recognizeCardsWithRotationHint(
        src: Bitmap,
        platform: String,
        maxCards: Int,
        preferredDeg: Int,
        allowFallbackRotations: Boolean = true,
        stripOnly: Boolean = true
    ): Pair<List<String>, Int> {
        val firstBmp = rotateBitmap(src, preferredDeg)
        val firstRes = try {
            scanSingleOrientation(firstBmp, platform, maxCards, skipTopBanner = true, stripOnly = stripOnly)
        } finally {
            if (firstBmp !== src) firstBmp.recycle()
        }
        if (firstRes.size >= 9 || !allowFallbackRotations) {
            return firstRes to preferredDeg
        }
        var bestList = firstRes
        var bestDeg = preferredDeg
        for (deg in intArrayOf(0, 90, 270)) {
            if (deg == preferredDeg) continue
            val rotated = rotateBitmap(src, deg)
            val res = try {
                scanSingleOrientation(rotated, platform, maxCards, skipTopBanner = true, stripOnly = stripOnly)
            } finally {
                if (rotated !== src) rotated.recycle()
            }
            if (res.size > bestList.size) {
                bestList = res
                bestDeg = deg
            }
            if (bestList.size >= 9) break
        }
        return bestList to bestDeg
    }

    fun recognizeCards(
        src: Bitmap,
        platform: String,
        maxCards: Int,
        allowRotated: Boolean = false
    ): List<String> {
        val best = scanSingleOrientation(src, platform, maxCards, skipTopBanner = false)
        if (best.size >= 5 || !allowRotated) {
            return best
        }
        var topList = best
        for (deg in intArrayOf(90, 270)) {
            val rotated = rotateBitmap(src, deg)
            val res = try {
                scanSingleOrientation(rotated, platform, maxCards, skipTopBanner = false)
            } finally {
                if (rotated !== src) rotated.recycle()
            }
            if (res.size > topList.size) {
                topList = res
            }
            if (topList.size >= 5) break
        }
        if (topList.isEmpty()) {
            val rot180 = rotateBitmap(src, 180)
            val res180 = try {
                scanSingleOrientation(rot180, platform, maxCards, skipTopBanner = false)
            } finally {
                if (rot180 !== src) rot180.recycle()
            }
            if (res180.size > topList.size) topList = res180
        }
        return topList
    }

    private fun rotateBitmap(src: Bitmap, deg: Int): Bitmap {
        if (deg == 0) return src
        val m = Matrix().apply { postRotate(deg.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun runOcrSync(bmp: Bitmap): Text? {
        val latch = CountDownLatch(1)
        var textResult: Text? = null
        recognizer.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener {
                textResult = it
                latch.countDown()
            }
            .addOnFailureListener {
                latch.countDown()
            }
        latch.await(2500, TimeUnit.MILLISECONDS)
        return textResult
    }

    // Reads the live IDNPoker landscape countdown stopwatch integer (0..45) strictly inside the circle (x=0.783..0.823, y=0.100..0.158)
    // Tight crop excludes the yellow circular border arcs so ML Kit OCR never misreads arcs as extra digits.
    fun readIdnCountdownSeconds(bmp: Bitmap): Int? {
        val w = bmp.width
        val h = bmp.height
        if (w <= h || w < 360 || h < 200) return null
        val x0 = (w * 0.783f).toInt().coerceIn(0, w - 1)
        val y0 = (h * 0.100f).toInt().coerceIn(0, h - 1)
        val cw = (w * 0.040f).toInt().coerceIn(16, w - x0)
        val ch = (h * 0.058f).toInt().coerceIn(16, h - y0)
        return try {
            val crop = Bitmap.createBitmap(bmp, x0, y0, cw, ch)
            val up = Bitmap.createScaledBitmap(crop, cw * 3, ch * 3, true)
            crop.recycle()
            val bw = up.width
            val bh = up.height
            val px = IntArray(bw * bh)
            up.getPixels(px, 0, bw, 0, 0, bw, bh)
            for (i in px.indices) {
                val p = px[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val isDigitInk = (r >= 155 && g >= 130 && r - b >= 25) || (r >= 190 && g >= 190 && b >= 180)
                px[i] = if (isDigitInk) Color.BLACK else Color.WHITE
            }
            val clean = Bitmap.createBitmap(bw + 32, bh + 32, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(clean)
            c.drawColor(Color.WHITE)
            val digitBmp = Bitmap.createBitmap(px, bw, bh, Bitmap.Config.ARGB_8888)
            c.drawBitmap(digitBmp, 16f, 16f, null)
            digitBmp.recycle()
            up.recycle()
            val res = try {
                runOcrSync(clean)
            } finally {
                clean.recycle()
            }
            val raw = res?.text?.trim().orEmpty()
            val digits = raw.replace(Regex("[^0-9]"), "")
            if (digits.length !in 1..2) return null
            val v = digits.toIntOrNull()
            if (v != null && v in 0..46) v else null
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeRankToken(raw: String): String? {
        val clean = raw.trim().uppercase().replace(".", "").replace(",", "")
        if (clean.isEmpty() || clean.startsWith("+") || clean.startsWith("-")) return null
        return when (clean) {
            "10", "IO", "I0", "L0", "1O", "T" -> "10"
            "A" -> "A"
            "K" -> "K"
            "Q", "O", "0" -> "Q"
            "J" -> "J"
            "9", "8", "7", "6", "5", "4", "3", "2" -> clean
            else -> null
        }
    }

    private fun isWhiteCardPixel(p: Int): Boolean {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return r > 152 && g > 152 && b > 152 && (maxC - minC) < 66
    }

    private fun isStrictCardWhite(p: Int): Boolean {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return r > 182 && g > 182 && b > 182 && (maxC - minC) < 42
    }

    private fun isPureCardFaceWhite(p: Int): Boolean {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return r > 192 && g > 186 && b > 175 && (maxC - minC) < 54
    }

    private fun classifyInkPixel(p: Int): Int {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        if (r > 62 && r - g > 30 && r - b > 30 && g < 168) return 1 // Red (bright top + dark maroon bottom, skips pink anti-aliasing)
        val lum = (r * 30 + g * 59 + b * 11) / 100
        if (b > r + 26 && b > g + 12 && lum < 175) return 3 // Blue Diamond (4-color deck)
        if (lum < 146) return 2 // Black/Dark (S/C)
        if (g > r + 18 && g > b + 10 && lum < 178) return 2 // Green Club (4-color deck)
        return 0
    }

    private fun classifyCornerInkPixel(p: Int, forcedInk: Int, cardWhiteLum: Int, warmBiasRG: Int = 0): Int {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val lum = (r * 30 + g * 59 + b * 11) / 100
        val rg = r - g - warmBiasRG
        val rb = r - b - warmBiasRG
        val minGb = min(g, b)
        val darkCut = (cardWhiteLum * 0.78f).toInt().coerceIn(135, 184)
        if (forcedInk == 1) {
            return if (r > 60 && rg >= 15 && (r - minGb - warmBiasRG) >= 18 && (rg * 100 >= rb * 55) && minGb < cardWhiteLum - 16) 1 else 0
        }
        if (forcedInk == 3) {
            return if (b - r >= 22 && b - g >= 10 && lum < cardWhiteLum - 20) 3 else 0
        }
        if (forcedInk == 2) {
            if (lum < darkCut && rb < 34) return 2
            if (g - r >= 16 && g - b >= 10 && lum < cardWhiteLum - 20) return 2
            return 0
        }
        if (r > 60 && rg >= 22 && (r - minGb - warmBiasRG) >= 24 && (rg * 100 >= rb * 60) && minGb < cardWhiteLum - 18) return 1
        if (b - r >= 24 && b - g >= 12 && lum < cardWhiteLum - 20) return 3
        if (lum < darkCut && rb < 34) return 2
        if (g - r >= 16 && g - b >= 10 && lum < cardWhiteLum - 20) return 2
        return 0
    }

    private fun cornerInkGray(p: Int, forcedInk: Int, cardWhiteLum: Int): Int {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val sig = when (forcedInk) {
            1 -> min(g, b)
            3 -> r
            else -> (r * 30 + g * 59 + b * 11) / 100
        }
        val maxSig = (cardWhiteLum - 16).coerceAtLeast(90)
        return ((sig * 120) / maxSig).coerceIn(0, 128)
    }

    private fun cropAndZoomCardZone(src: Bitmap, skipTopBanner: Boolean): Bitmap {
        val sw = src.width
        val sh = src.height
        val yStart = if (skipTopBanner) (sh * 0.14f).toInt() else 0
        val ySpan = (sh - yStart).coerceAtLeast(1)
        val cols = 48
        val rows = 44
        val rowCounts = IntArray(rows)
        val rowMinX = IntArray(rows) { sw }
        val rowMaxX = IntArray(rows) { 0 }

        for (r in 0 until rows) {
            val y = (yStart + ((r + 0.5f) * ySpan / rows)).toInt().coerceIn(0, sh - 1)
            var cnt = 0
            for (c in 0 until cols) {
                val x = (((c + 0.5f) * sw) / cols).toInt().coerceIn(0, sw - 1)
                if (isStrictCardWhite(src.getPixel(x, y))) {
                    cnt += 1
                    if (x < rowMinX[r]) rowMinX[r] = x
                    if (x > rowMaxX[r]) rowMaxX[r] = x
                }
            }
            rowCounts[r] = cnt
        }

        // Find the largest contiguous card-white band (bridges 1 sparse row; ignores tiny chip/lobby buttons)
        var bestSum = 0
        var bestR0 = -1
        var bestR1 = -1
        var r = 0
        while (r < rows) {
            if (rowCounts[r] >= 5) {
                var end = r
                var sum = rowCounts[r]
                var gap = 0
                var k = r + 1
                while (k < rows) {
                    if (rowCounts[k] >= 4) {
                        sum += rowCounts[k]
                        end = k
                        gap = 0
                    } else {
                        gap += 1
                        if (gap > 1) break
                    }
                    k += 1
                }
                if (sum > bestSum) {
                    bestSum = sum
                    bestR0 = r
                    bestR1 = end
                }
                r = k + 1
            } else {
                r += 1
            }
        }

        val cx0: Int
        val cy0: Int
        val cx1: Int
        val cy1: Int
        if (bestR0 != -1 && bestSum >= 10) {
            var bandMinX = sw
            var bandMaxX = 0
            for (k in bestR0..bestR1) {
                if (rowCounts[k] >= 4) {
                    if (rowMinX[k] < bandMinX) bandMinX = rowMinX[k]
                    if (rowMaxX[k] > bandMaxX) bandMaxX = rowMaxX[k]
                }
            }
            val padX = max(44, sw / 16)
            val padY = max(36, sh / 14)
            val rawY0 = yStart + (bestR0 * ySpan / rows)
            val rawY1 = yStart + ((bestR1 + 1) * ySpan / rows)
            cx0 = (bandMinX - padX).coerceAtLeast(0)
            cx1 = (bandMaxX + padX).coerceAtMost(sw)
            cy0 = (rawY0 - padY).coerceAtLeast(yStart)
            cy1 = (rawY1 + padY).coerceAtMost(sh)
        } else {
            cx0 = 0
            cy0 = yStart
            cx1 = sw
            cy1 = sh
        }

        val cw = cx1 - cx0
        val ch = cy1 - cy0
        if (cw < 90 || ch < 60) return src

        val cropped = if (cx0 == 0 && cy0 == 0 && cw == sw && ch == sh) {
            src
        } else {
            Bitmap.createBitmap(src, cx0, cy0, cw, ch)
        }

        val zoom = min(2.5f, min(2400f / cw.toFloat(), 1320f / ch.toFloat()))
        if (zoom >= 1.18f) {
            val zw = (cw * zoom).toInt().coerceAtLeast(cw)
            val zh = (ch * zoom).toInt().coerceAtLeast(ch)
            val zoomed = Bitmap.createScaledBitmap(cropped, zw, zh, true)
            if (cropped !== src) cropped.recycle()
            return zoomed
        }
        return cropped
    }

    private fun scanSingleOrientation(
        src: Bitmap,
        platform: String,
        maxCards: Int,
        skipTopBanner: Boolean,
        stripOnly: Boolean = false
    ): List<String> {
        if (maxCards <= 13 && src.width > src.height) {
            val fastStrip = scanHorizontalCardStrip(src, maxCards)
            if (fastStrip.size >= 9) {
                return fastStrip
            }
        }
        if (stripOnly) {
            return emptyList()
        }
        val bmp = cropAndZoomCardZone(src, skipTopBanner)
        return try {
            scanBitmapDirect(bmp, platform, maxCards)
        } finally {
            if (bmp !== src) bmp.recycle()
        }
    }

    private data class PixelRankMatch(
        val rank: String?,
        val score: Float,
        val altRank: String?,
        val altScore: Float
    )

    private data class StripSlotMeta(
        val rankBmp: Bitmap,
        val suit: String,
        val suitConf: Float,
        val isWideTen: Boolean,
        val pixelGuess: String?,
        val pixelScore: Float,
        val altGuess: String?,
        val altScore: Float
    )

    private fun normalizeStripSlotRank(
        raw: String,
        isWideTen: Boolean,
        pixelGuess: String? = null,
        pixelScore: Float = 0f,
        altScore: Float = 0f
    ): String? {
        val rawTrim = raw.trim()
        val clean = rawTrim.uppercase().replace(".", "").replace(",", "").replace(" ", "")
        if (isWideTen) {
            return when (clean) {
                "10", "IO", "I0", "L0", "LO", "1O", "T", "O", "0", "Q", "D", "C", "U", "1" -> "10"
                else -> normalizeRankToken(clean) ?: "10"
            }
        }
        val strongPixel = pixelGuess != null && (pixelScore >= 0.74f || (pixelScore >= 0.64f && (pixelScore - altScore) >= 0.03f))
        if (rawTrim == "b") return if (pixelGuess == "8" || pixelGuess == "6") pixelGuess else "6"
        if (rawTrim == "g" || rawTrim == "q") return if (pixelGuess == "Q" && pixelScore >= 0.64f) "Q" else "9"
        if (rawTrim == "j") return "J"
        normalizeRankToken(clean)?.let { tok ->
            if (strongPixel && pixelGuess != null && pixelGuess != tok) {
                val twinAQ = tok in setOf("A", "Q") && pixelGuess in setOf("A", "Q")
                val twin4QA = tok in setOf("4", "Q", "A") && pixelGuess in setOf("4", "Q", "A")
                val twin689Q = tok in setOf("6", "8", "9", "Q") && pixelGuess in setOf("6", "8", "9", "Q")
                val twin358 = tok in setOf("3", "5", "8") && pixelGuess in setOf("3", "5", "8")
                val twin56 = tok in setOf("5", "6") && pixelGuess in setOf("5", "6")
                val twin7J = tok in setOf("7", "J") && pixelGuess in setOf("7", "J")
                if (twinAQ || twin4QA || twin689Q || twin358 || twin56 || twin7J) return pixelGuess
            }
            return tok
        }
        return when (clean) {
            "Z" -> "2"
            "S" -> if (pixelGuess == "5" || pixelGuess == "3" || pixelGuess == "8") pixelGuess else "5"
            "B" -> if (pixelGuess == "6" || pixelGuess == "9" || pixelGuess == "8" || pixelGuess == "Q") pixelGuess else "8"
            "G" -> if (pixelGuess == "9" || pixelGuess == "6" || pixelGuess == "Q" || pixelGuess == "8") pixelGuess else "6"
            "O", "0" -> if (pixelGuess == "Q" || pixelGuess == "8" || pixelGuess == "6" || pixelGuess == "9" || pixelGuess == "4") pixelGuess else "Q"
            "D", "C", "U" -> if (pixelGuess == "Q") "Q" else pixelGuess
            "E" -> if (pixelGuess == "3" || pixelGuess == "5") pixelGuess else "3"
            "H", "R" -> if (pixelGuess == "K" || pixelGuess == "A") pixelGuess else pixelGuess
            "I", "L", "1", "]" -> if (pixelGuess == "J") "J" else pixelGuess
            else -> pixelGuess
        }
    }

    private val rankTemplates10x14: Array<Pair<String, IntArray>> by lazy {
        arrayOf(
            "2" to intArrayOf(120, 254, 391, 771, 771, 6, 28, 56, 112, 192, 384, 387, 1023, 1023),
            "3" to intArrayOf(1023, 1023, 1023, 782, 28, 126, 255, 3, 1, 1, 1, 967, 511, 254),
            "3" to intArrayOf(504, 1020, 774, 6, 30, 124, 126, 31, 3, 3, 387, 967, 510, 252),
            "3" to intArrayOf(1023, 1022, 780, 48, 120, 254, 6, 3, 1, 3, 3, 775, 910, 252),
            "3" to intArrayOf(1022, 780, 24, 24, 48, 254, 6, 3, 1, 3, 3, 774, 508, 248),
            "4" to intArrayOf(12, 30, 30, 62, 126, 238, 238, 462, 1023, 1023, 1023, 30, 30, 30),
            "4" to intArrayOf(12, 28, 28, 60, 124, 100, 196, 452, 460, 479, 1023, 7, 14, 31),
            "5" to intArrayOf(1022, 1022, 1020, 768, 1020, 1022, 911, 3, 1, 1, 3, 775, 991, 510),
            "5" to intArrayOf(510, 510, 384, 384, 1016, 1020, 414, 7, 3, 3, 387, 967, 510, 252),
            "6" to intArrayOf(120, 254, 510, 384, 1016, 1020, 1022, 903, 899, 387, 391, 510, 252, 120),
            "6" to intArrayOf(48, 252, 510, 898, 768, 1022, 967, 899, 769, 769, 769, 967, 510, 252),
            "6" to intArrayOf(120, 254, 386, 256, 376, 1020, 898, 769, 257, 257, 387, 387, 254, 60),
            "6" to intArrayOf(120, 254, 390, 256, 888, 1020, 966, 771, 771, 771, 387, 391, 510, 252),
            "7" to intArrayOf(511, 1023, 1023, 903, 270, 14, 28, 28, 24, 56, 48, 48, 112, 96),
            "8" to intArrayOf(124, 254, 391, 387, 387, 254, 254, 511, 899, 899, 899, 511, 254, 124),
            "8" to intArrayOf(120, 254, 510, 391, 391, 454, 510, 510, 455, 771, 771, 903, 510, 248),
            "9" to intArrayOf(120, 252, 462, 899, 771, 771, 771, 903, 511, 255, 3, 391, 510, 252),
            "9" to intArrayOf(56, 252, 510, 902, 903, 899, 899, 975, 511, 255, 63, 7, 510, 252),
            "J" to intArrayOf(31, 63, 14, 14, 14, 14, 14, 14, 14, 782, 910, 908, 508, 248),
            "Q" to intArrayOf(124, 254, 510, 390, 390, 390, 390, 966, 998, 1022, 446, 479, 255, 127),
            "Q" to intArrayOf(248, 396, 388, 390, 262, 262, 390, 390, 966, 1014, 414, 414, 255, 121),
            "Q" to intArrayOf(252, 486, 451, 387, 387, 387, 387, 387, 995, 1011, 511, 159, 15, 15),
            "Q" to intArrayOf(124, 252, 390, 260, 774, 260, 260, 262, 966, 1022, 446, 396, 511, 252),
            "K" to intArrayOf(1007, 1007, 390, 398, 408, 440, 504, 504, 504, 460, 398, 390, 975, 975),
            "K" to intArrayOf(830, 828, 796, 824, 888, 1008, 1008, 992, 956, 828, 814, 798, 775, 775),
            "K" to intArrayOf(397, 975, 134, 132, 152, 176, 240, 240, 248, 140, 128, 134, 967, 975),
            "K" to intArrayOf(495, 1023, 462, 460, 476, 504, 504, 504, 248, 220, 204, 206, 198, 495),
            "A" to intArrayOf(56, 56, 56, 124, 108, 108, 108, 102, 198, 254, 254, 195, 999, 999),
            "A" to intArrayOf(120, 120, 124, 252, 254, 478, 462, 454, 390, 391, 1023, 1023, 1023, 771),
            "A" to intArrayOf(112, 112, 120, 248, 248, 476, 460, 452, 390, 390, 1022, 1022, 1023, 775),
            "A" to intArrayOf(48, 112, 112, 112, 120, 88, 92, 204, 204, 252, 252, 510, 967, 975),
            // 52-card calibrated IDNPoker templates
            "2" to intArrayOf(252, 510, 1023, 903, 903, 263, 30, 124, 240, 480, 451, 1023, 1023, 1023),
            "2" to intArrayOf(252, 510, 903, 899, 771, 6, 30, 56, 240, 448, 387, 899, 1023, 1023),
            "3" to intArrayOf(1023, 1023, 1022, 828, 376, 254, 255, 79, 7, 7, 903, 1023, 510, 248),
            "3" to intArrayOf(1023, 1023, 910, 828, 120, 254, 255, 3, 3, 3, 771, 975, 510, 252),
            "4" to intArrayOf(14, 30, 62, 62, 126, 126, 254, 510, 990, 1023, 1023, 30, 63, 62),
            "5" to intArrayOf(1022, 1022, 1020, 1016, 1020, 1022, 479, 7, 7, 7, 903, 1023, 1022, 120),
            "5" to intArrayOf(510, 510, 384, 504, 508, 510, 135, 3, 3, 3, 775, 975, 510, 252),
            "6" to intArrayOf(124, 254, 511, 454, 1020, 1022, 1023, 967, 903, 903, 455, 511, 254, 124),
            "7" to intArrayOf(1023, 1023, 1023, 910, 14, 12, 28, 60, 56, 56, 120, 112, 112, 96),
            "8" to intArrayOf(124, 510, 1023, 455, 967, 511, 510, 1023, 975, 899, 899, 975, 510, 252),
            "9" to intArrayOf(124, 510, 1022, 975, 903, 903, 967, 511, 511, 127, 23, 510, 510, 252),
            "J" to intArrayOf(63, 63, 31, 14, 14, 14, 14, 14, 398, 910, 974, 1022, 508, 248),
            "Q" to intArrayOf(120, 252, 510, 462, 462, 462, 462, 462, 1006, 1022, 510, 510, 511, 255),
            "K" to intArrayOf(1023, 1023, 478, 476, 504, 504, 504, 504, 504, 476, 476, 462, 1023, 1023),
            "A" to intArrayOf(56, 120, 120, 124, 124, 124, 252, 252, 252, 254, 254, 494, 1007, 1007)
        )
    }

    private fun classifyRankFromPixels(
        mask: BooleanArray,
        gw: Int,
        gh: Int
    ): PixelRankMatch {
        if (gw < 4 || gh < 8) return PixelRankMatch(null, 0f, null, 0f)
        if (gw >= gh * 1.14f) return PixelRankMatch("10", 1f, null, 0f)

        // Tight-trim single-pixel noise margins inside glyph box
        var x0 = 0
        var x1 = gw - 1
        while (x0 < x1) {
            var c = 0
            for (y in 0 until gh) if (mask[y * gw + x0]) c += 1
            if (c > 1) break
            x0 += 1
        }
        while (x1 > x0) {
            var c = 0
            for (y in 0 until gh) if (mask[y * gw + x1]) c += 1
            if (c > 1) break
            x1 -= 1
        }
        var y0 = 0
        var y1 = gh - 1
        while (y0 < y1) {
            var c = 0
            val off = y0 * gw
            for (x in x0..x1) if (mask[off + x]) c += 1
            if (c > 1) break
            y0 += 1
        }
        while (y1 > y0) {
            var c = 0
            val off = y1 * gw
            for (x in x0..x1) if (mask[off + x]) c += 1
            if (c > 1) break
            y1 -= 1
        }

        val nw = (x1 - x0 + 1).coerceAtLeast(1)
        val nh = (y1 - y0 + 1).coerceAtLeast(1)
        val tw = 10
        val th = 14
        val normGrid = IntArray(th)
        for (ty in 0 until th) {
            val ry0 = y0 + (ty * nh) / th
            val ry1 = max(ry0 + 1, y0 + ((ty + 1) * nh) / th).coerceAtMost(y1 + 1)
            var rowBits = 0
            for (tx in 0 until tw) {
                val cx0 = x0 + (tx * nw) / tw
                val cx1 = max(cx0 + 1, x0 + ((tx + 1) * nw) / tw).coerceAtMost(x1 + 1)
                var on = 0
                val tot = max(1, (ry1 - ry0) * (cx1 - cx0))
                for (yy in ry0 until ry1) {
                    val off = yy * gw
                    for (xx in cx0 until cx1) {
                        if (mask[off + xx]) on += 1
                    }
                }
                if (on * 2 >= tot) {
                    rowBits = rowBits or (1 shl (9 - tx))
                }
            }
            normGrid[ty] = rowBits
        }

        fun runsIn(y0f: Float, y1f: Float): Float {
            val r0 = (y0f * nh).toInt().coerceIn(0, nh - 1)
            val r1 = (y1f * nh).toInt().coerceIn(r0, nh - 1)
            var cnt2 = 0
            var tot = 0
            for (dy in r0..r1) {
                tot += 1
                var rn = 0
                var inRun = false
                val off = (y0 + dy) * gw
                for (dx in x0..x1) {
                    val on = mask[off + dx]
                    if (on && !inRun) {
                        rn += 1
                        inRun = true
                    } else if (!on) {
                        inRun = false
                    }
                }
                if (rn >= 2) cnt2 += 1
            }
            return cnt2.toFloat() / max(1, tot)
        }

        fun density(y0f: Float, y1f: Float, x0f: Float, x1f: Float): Float {
            val r0 = (y0f * nh).toInt().coerceIn(0, nh - 1)
            val r1 = (y1f * nh).toInt().coerceIn(r0, nh - 1)
            val c0 = (x0f * nw).toInt().coerceIn(0, nw - 1)
            val c1 = (x1f * nw).toInt().coerceIn(c0, nw - 1)
            var on = 0
            for (dy in r0..r1) {
                val off = (y0 + dy) * gw
                for (dx in c0..c1) {
                    if (mask[off + x0 + dx]) on += 1
                }
            }
            val area = max(1, (r1 - r0 + 1) * (c1 - c0 + 1))
            return on.toFloat() / area
        }

        val u2 = runsIn(0.18f, 0.42f)
        val m2 = runsIn(0.42f, 0.58f)
        val l2 = runsIn(0.58f, 0.85f)
        val top = density(0.0f, 0.16f, 0.0f, 1.0f)
        val bot = density(0.84f, 1.0f, 0.0f, 1.0f)
        val ul = density(0.18f, 0.45f, 0.0f, 0.45f)
        val ur = density(0.18f, 0.45f, 0.55f, 1.0f)
        val ll = density(0.55f, 0.82f, 0.0f, 0.45f)
        val lr = density(0.55f, 0.82f, 0.55f, 1.0f)
        val urGap = density(0.22f, 0.36f, 0.70f, 1.0f)
        val llGap = density(0.64f, 0.78f, 0.0f, 0.30f)
        val footL = density(0.85f, 1.00f, 0.0f, 0.36f)
        val ulEdge = density(0.16f, 0.36f, 0.0f, 0.28f)

        // Score against canonical 10x14 bitmask templates
        val bestPerRank = HashMap<String, Float>(16)
        for ((rank, tmpl) in rankTemplates10x14) {
            var inter = 0
            var union = 0
            var same = 0
            for (r in 0 until th) {
                val a = normGrid[r]
                val b = tmpl[r]
                val andBits = a and b
                val orBits = a or b
                val xorBits = (a xor b) and 0x3FF
                inter += Integer.bitCount(andBits)
                union += Integer.bitCount(orBits)
                same += (10 - Integer.bitCount(xorBits))
            }
            val iou = inter.toFloat() / max(1, union)
            val acc = same.toFloat() / 140f
            val score = 0.60f * iou + 0.40f * acc
            val prev = bestPerRank[rank] ?: 0f
            if (score > prev) bestPerRank[rank] = score
        }

        var topRank: String? = null
        var topScore = 0f
        var secondRank: String? = null
        var secondScore = 0f
        for ((rank, sc) in bestPerRank) {
            if (sc > topScore) {
                secondRank = topRank
                secondScore = topScore
                topScore = sc
                topRank = rank
            } else if (sc > secondScore) {
                secondRank = rank
                secondScore = sc
            }
        }

        if (topRank != null && topScore >= 0.56f) {
            var structuralSure = false
            val resolved = if (topScore < 0.82f || (topScore - secondScore) < 0.08f) {
                when (topRank) {
                    "3", "5" -> {
                        if (topRank == "5" && l2 >= 0.65f && ll >= 0.32f && u2 <= 0.35f) {
                            structuralSure = true; "6"
                        } else if (ulEdge >= 0.48f && ur <= 0.22f && ul >= 0.42f) {
                            structuralSure = true; "5"
                        } else if (ulEdge <= 0.16f) {
                            structuralSure = true; "3"
                        } else if (ul >= 0.50f && ur <= 0.22f) {
                            structuralSure = true; "5"
                        } else if (ur >= 0.45f && ul <= 0.30f) {
                            structuralSure = true; "3"
                        } else topRank
                    }
                    "4", "Q", "A" -> {
                        if (topRank == "4" && footL >= 0.22f && ll >= 0.28f && bot >= 0.38f) {
                            if (u2 >= 0.42f && lr >= 0.34f) {
                                structuralSure = true; "Q"
                            } else if (top <= 0.30f && lr >= 0.42f) {
                                structuralSure = true; "A"
                            } else topRank
                        } else if (topRank == "Q" && footL <= 0.14f && top <= 0.28f && ur <= 0.48f) {
                            structuralSure = true; "4"
                        } else if (topRank == "A" && footL <= 0.14f && top <= 0.28f && l2 <= 0.48f) {
                            structuralSure = true; "4"
                        } else topRank
                    }
                    "6", "8", "9" -> when {
                        u2 <= 0.36f && l2 >= 0.45f && (urGap <= 0.30f || ul >= 0.52f) -> {
                            structuralSure = true; "6"
                        }
                        l2 <= 0.38f && u2 >= 0.45f && (llGap <= 0.30f || lr >= 0.52f) -> {
                            structuralSure = true; "9"
                        }
                        u2 >= 0.48f && l2 >= 0.48f && urGap >= 0.34f && llGap >= 0.34f -> {
                            structuralSure = true; "8"
                        }
                        else -> topRank
                    }
                    "7", "J" -> {
                        if (ul <= 0.16f && l2 >= 0.35f) {
                            structuralSure = true; "J"
                        } else if (top >= 0.48f && bot <= 0.30f) {
                            structuralSure = true; "7"
                        } else topRank
                    }
                    else -> topRank
                }
            } else {
                topRank
            }
            val finalScore = if (structuralSure) max(topScore, 0.85f) else topScore
            if (finalScore >= 0.66f || (topScore - secondScore) >= 0.03f) {
                return PixelRankMatch(resolved, finalScore, secondRank, secondScore)
            }
        }

        val topo = when {
            ul <= 0.15f && u2 == 0f && m2 == 0f && l2 >= 0.40f -> "J"
            bot >= 0.65f && m2 <= 0.15f -> "2"
            top >= 0.55f && bot <= 0.28f && l2 <= 0.15f -> "7"
            m2 >= 0.60f && u2 <= 0.45f && top <= 0.38f && footL <= 0.16f -> "4"
            u2 >= 0.55f && m2 >= 0.55f && l2 >= 0.35f && ll >= 0.50f && footL >= 0.22f -> "Q"
            l2 >= 0.50f && u2 >= 0.50f && urGap >= 0.36f && llGap >= 0.36f && m2 <= 0.38f -> "8"
            l2 >= 0.50f && u2 <= 0.36f && urGap <= 0.28f && ul >= 0.48f -> "6"
            u2 >= 0.50f && l2 <= 0.38f && llGap <= 0.28f && lr >= 0.48f -> "9"
            ul >= 0.45f && ur <= 0.24f && top >= 0.55f -> "5"
            ur >= 0.45f && ul <= 0.26f && top >= 0.55f -> "3"
            ul >= 0.45f && ll >= 0.45f && m2 <= 0.50f && top >= 0.42f -> "K"
            top <= 0.38f && bot <= 0.42f && l2 >= 0.55f && ll >= 0.45f && lr >= 0.45f -> "A"
            else -> null
        }
        return PixelRankMatch(topo, if (topo != null) 0.68f else 0f, topRank, topScore)
    }

    private fun scanHorizontalCardStrip(src: Bitmap, maxCards: Int): List<String> =
        scanHorizontalCardStripWithRects(src, maxCards).cards

    private fun scanHorizontalCardStripWithRects(src: Bitmap, maxCards: Int): StripScanResult {
        val sw = src.width
        val sh = src.height
        val emptyRes = StripScanResult(emptyList(), emptyMap(), sw, sh)
        if (sw < 320 || sh < 200) return emptyRes

        // 1. Find pure-white 13-card strip in the lower half of landscape table (fast bulk read)
        val ySearchStart = (sh * 0.48f).toInt()
        val searchH = sh - ySearchStart
        if (searchH < 24) return emptyRes
        val lowerPixels = IntArray(sw * searchH)
        src.getPixels(lowerPixels, 0, sw, 0, ySearchStart, sw, searchH)

        val xSampleStep = max(2, sw / 320)
        val xSamples = ((sw + xSampleStep - 1) / xSampleStep).coerceAtLeast(1)
        var bestStripY0 = -1
        var bestStripY1 = -1
        var bestStripH = 0

        var curY0 = -1
        var curY1 = -1
        var gapRows = 0
        var rySearch = 0
        while (rySearch < searchH) {
            val rowOff = rySearch * sw
            var whiteCnt = 0
            var x = 0
            while (x < sw) {
                if (isPureCardFaceWhite(lowerPixels[rowOff + x])) whiteCnt += 1
                x += xSampleStep
            }
            val frac = whiteCnt.toFloat() / xSamples
            val absY = ySearchStart + rySearch
            if (frac >= 0.24f) {
                if (curY0 == -1) curY0 = absY
                curY1 = absY
                gapRows = 0
            } else if (curY0 != -1) {
                gapRows += 1
                if (gapRows > 2) {
                    val hSpan = curY1 - curY0 + 1
                    if (hSpan > bestStripH) {
                        bestStripH = hSpan
                        bestStripY0 = curY0
                        bestStripY1 = curY1
                    }
                    curY0 = -1
                }
            }
            rySearch += 2
        }
        if (curY0 != -1) {
            val hSpan = curY1 - curY0 + 1
            if (hSpan > bestStripH) {
                bestStripH = hSpan
                bestStripY0 = curY0
                bestStripY1 = curY1
            }
        }

        if (bestStripY0 == -1 || bestStripH < (sh * 0.08f).toInt() || bestStripH > (sh * 0.36f).toInt()) {
            return emptyRes
        }

        val stripY0 = (bestStripY0 - 4).coerceAtLeast(0)
        val stripY1 = (bestStripY1 + 4).coerceAtMost(sh - 1)
        val stripH = stripY1 - stripY0 + 1
        val stripPixels = IntArray(sw * stripH)
        src.getPixels(stripPixels, 0, sw, 0, stripY0, sw, stripH)

        // 2. Segment individual card slices horizontally (fast array scan)
        val colActive = BooleanArray(sw)
        val colWhiteSum = IntArray(sw)
        val totalRows = stripH.coerceAtLeast(1)
        for (x in 0 until sw) {
            var wc = 0
            var brightOrCard = 0
            for (ry in 0 until stripH) {
                val p = stripPixels[ry * sw + x]
                if (isPureCardFaceWhite(p)) wc += 1
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (max(r, max(g, b)) >= 105) brightOrCard += 1
            }
            colWhiteSum[x] = wc
            val wcFrac = wc.toFloat() / totalRows
            colActive[x] = wcFrac >= 0.24f || (wcFrac >= 0.13f && (brightOrCard.toFloat() / totalRows) >= 0.50f)
        }

        val rawRuns = mutableListOf<IntRange>()
        var runStart = -1
        var colGap = 0
        for (x in 0 until sw) {
            if (colActive[x]) {
                if (runStart == -1) runStart = x
                colGap = 0
            } else if (runStart != -1) {
                colGap += 1
                if (colGap > 2) {
                    val runEnd = x - colGap
                    if (runEnd - runStart + 1 >= max(10, (stripH * 0.22f).toInt())) {
                        rawRuns.add(runStart..runEnd)
                    }
                    runStart = -1
                }
            }
        }
        if (runStart != -1) {
            val runEnd = sw - 1
            if (runEnd - runStart + 1 >= max(10, (stripH * 0.22f).toInt())) {
                rawRuns.add(runStart..runEnd)
            }
        }

        if (rawRuns.isEmpty()) return emptyRes

        val singleWidths = rawRuns.map { it.last - it.first + 1 }.filter { it in (stripH * 0.42f).toInt()..(stripH * 0.96f).toInt() }.sorted()
        val estCardW = if (singleWidths.size >= 3) {
            singleWidths[singleWidths.size / 2].toFloat().coerceAtLeast(stripH * 0.50f)
        } else {
            stripH * 0.52f
        }
        val singleCardMaxW = max((estCardW * 1.38f).toInt(), (stripH * 1.12f).toInt())
        val cardSlices = mutableListOf<IntRange>()
        for (run in rawRuns) {
            val rw = run.last - run.first + 1
            if (rw <= singleCardMaxW) {
                cardSlices.add(run)
            } else {
                // Split wide merged block snapping to darkest vertical gap between adjacent cards
                val estCount = (rw.toFloat() / estCardW).roundToInt().coerceIn(2, 13)
                val stepF = rw.toFloat() / estCount
                var prevEdge = run.first
                for (i in 1 until estCount) {
                    val ideal = (run.first + i * stepF).toInt()
                    val searchR = max(4, (stepF * 0.22f).toInt())
                    var bestX = ideal
                    var bestWhite = Int.MAX_VALUE
                    for (sx in (ideal - searchR).coerceAtLeast(prevEdge + 8)..(ideal + searchR).coerceAtMost(run.last - 8)) {
                        if (colWhiteSum[sx] < bestWhite) {
                            bestWhite = colWhiteSum[sx]
                            bestX = sx
                        }
                    }
                    cardSlices.add(prevEdge..bestX)
                    prevEdge = bestX + 1
                }
                if (run.last - prevEdge >= 8) {
                    cardSlices.add(prevEdge..run.last)
                }
            }
        }

        if (cardSlices.size < 10) return emptyRes

        // 3. Extract isolated top-left rank glyph + clipped suit for every card slice
        val slots = mutableListOf<StripSlotMeta?>()
        val slotTopOffsets = IntArray(cardSlices.size.coerceAtMost(20))
        val rankTargetH = 64
        val rankMaxW = 72

        for (slice in cardSlices.take(20)) {
            val cw = slice.last - slice.first + 1
            // Refine card top row inside this slice
            var cardTop = 0
            for (ry in 0 until stripH / 2) {
                var wc = 0
                for (x in slice) {
                    if (isPureCardFaceWhite(stripPixels[ry * sw + x])) wc += 1
                }
                if (wc.toFloat() / cw >= 0.45f) {
                    cardTop = ry
                    break
                }
            }
            slotTopOffsets[slots.size] = cardTop

            val inset = max(2, (stripH * 0.032f).toInt())
            val cornerW = min((cw * 0.86f).toInt(), (stripH * 0.36f).toInt()).coerceAtLeast(10)
            val cornerX0 = (slice.first + inset).coerceAtMost(sw - 1)
            val cornerX1 = (slice.first + cornerW).coerceAtMost(min(slice.last, sw - 1))
            val ry0 = (cardTop + inset).coerceAtMost(stripH - 1)
            val ry1 = (cardTop + (stripH * 0.35f).toInt()).coerceAtMost(stripH - 1)
            if (cornerX1 - cornerX0 < 6 || ry1 - ry0 < 8) {
                slots.add(null)
                continue
            }

            // Measure local neutral card face brightness so phone brightness/dimmer never fades strokes
            val whiteLums = IntArray((ry1 - ry0 + 1) * (cornerX1 - cornerX0 + 1))
            var whiteLumCount = 0
            for (ry in ry0..ry1) {
                val off = ry * sw
                for (x in cornerX0..cornerX1) {
                    val p = stripPixels[off + x]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    val maxC = max(r, max(g, b))
                    val minC = min(r, min(g, b))
                    val lum = (r * 30 + g * 59 + b * 11) / 100
                    if (maxC - minC < 45 && lum >= 150) {
                        whiteLums[whiteLumCount++] = lum
                    }
                }
            }
            val cardWhiteLum = if (whiteLumCount >= 8) {
                java.util.Arrays.sort(whiteLums, 0, whiteLumCount)
                whiteLums[(whiteLumCount * 3) / 4].coerceIn(170, 252)
            } else {
                228
            }
            val warmBiasRG = 0

            // Detect dominant ink color strictly in pure top-left rank zone (before portrait frame/crown)
            val fx1 = (slice.first + max(10, (stripH * 0.21f).toInt())).coerceAtMost(cornerX1)
            val fy1 = (cardTop + max(12, (stripH * 0.28f).toInt())).coerceAtMost(ry1)
            var leftRed = 0
            var leftDark = 0
            var leftBlue = 0
            for (ry in ry0..fy1) {
                val off = ry * sw
                for (x in cornerX0..fx1) {
                    when (classifyCornerInkPixel(stripPixels[off + x], 0, cardWhiteLum, warmBiasRG)) {
                        1 -> leftRed += 1
                        3 -> leftBlue += 1
                        2 -> leftDark += 1
                    }
                }
            }
            val forcedInk = when {
                leftRed > (leftDark * 1.4f).toInt() && leftRed >= 5 -> 1
                leftBlue > (leftDark * 1.4f).toInt() && leftBlue >= 5 -> 3
                leftDark >= 5 -> 2
                else -> 0
            }

            // Column ink profile strictly in upper rank rows (avoids portrait frame/suit wing contamination)
            val cW = cornerX1 - cornerX0 + 1
            val cInk = IntArray(cW)
            val ryCinkMax = min(ry1, cardTop + max(12, (stripH * 0.295f).toInt()))
            for (ry in ry0..ryCinkMax) {
                val off = ry * sw
                for (x in cornerX0..cornerX1) {
                    if (classifyCornerInkPixel(stripPixels[off + x], forcedInk, cardWhiteLum, warmBiasRG) != 0) {
                        cInk[x - cornerX0] += 1
                    }
                }
            }
            if (cInk.all { it < 2 } && ryCinkMax < ry1) {
                for (ry in (ryCinkMax + 1)..ry1) {
                    val off = ry * sw
                    for (x in cornerX0..cornerX1) {
                        if (classifyCornerInkPixel(stripPixels[off + x], forcedInk, cardWhiteLum, warmBiasRG) != 0) {
                            cInk[x - cornerX0] += 1
                        }
                    }
                }
            }

            var inkFirstCol = -1
            var inkLastCol = -1
            var emptyCols = 0
            val maxInternalGap = max(4, (stripH * 0.055f).toInt())
            val singleGlyphMinW = max(6, (stripH * 0.095f).toInt())
            for (c in 0 until cW) {
                if (cInk[c] >= 2) {
                    if (inkFirstCol == -1) inkFirstCol = c
                    inkLastCol = c
                    emptyCols = 0
                } else if (inkFirstCol != -1) {
                    emptyCols += 1
                    val curW = inkLastCol - inkFirstCol + 1
                    if (emptyCols >= maxInternalGap || (curW >= singleGlyphMinW && emptyCols >= 2)) {
                        break
                    }
                }
            }
            if (inkFirstCol == -1 || inkLastCol <= inkFirstCol) {
                slots.add(null)
                continue
            }

            val rx0 = cornerX0 + inkFirstCol
            val rx1 = cornerX0 + inkLastCol
            var rTop = -1
            var rBot = -1
            var emptyRows = 0
            val minRankH = max(10, (stripH * 0.185f).toInt())
            var rankRed = 0
            var rankDark = 0
            var rankBlue = 0
            val rowHitCounts = IntArray(ry1 - ry0 + 1)
            for (ry in ry0..ry1) {
                val off = ry * sw
                var rowHits = 0
                for (x in rx0..rx1) {
                    val cls = classifyCornerInkPixel(stripPixels[off + x], forcedInk, cardWhiteLum, warmBiasRG)
                    if (cls != 0) {
                        rowHits += 1
                        when (cls) {
                            1 -> rankRed += 1
                            3 -> rankBlue += 1
                            else -> rankDark += 1
                        }
                    }
                }
                rowHitCounts[ry - ry0] = rowHits
                val minHits = if (rTop != -1 && ry - rTop >= max(8, (stripH * 0.16f).toInt())) 2 else 1
                if (rowHits >= minHits) {
                    if (rTop == -1) rTop = ry
                    rBot = ry
                    emptyRows = 0
                } else if (rTop != -1) {
                    emptyRows += 1
                    val curH = rBot - rTop + 1
                    if ((curH >= minRankH && emptyRows >= 1) || emptyRows >= 2) {
                        break
                    }
                }
            }
            if (rTop != -1 && rBot - rTop > (stripH * 0.265f).toInt()) {
                val vStart = (rTop + (stripH * 0.19f).toInt()).coerceAtLeast(rTop + 4)
                val vEnd = (rTop + (stripH * 0.28f).toInt()).coerceAtMost(rBot)
                var bestValley = -1
                var minValleyHits = Int.MAX_VALUE
                for (ry in vStart..vEnd) {
                    val hits = rowHitCounts[ry - ry0]
                    if (hits < minValleyHits) {
                        minValleyHits = hits
                        bestValley = ry
                    }
                }
                if (bestValley != -1 && minValleyHits <= max(4, (rx1 - rx0 + 1) / 4)) {
                    rBot = (bestValley - 1).coerceAtLeast(rTop + 5)
                }
            }
            if (rTop == -1 || rBot - rTop < 5 || rankRed + rankDark + rankBlue < 4) {
                slots.add(null)
                continue
            }

            val rankBox = Rect(rx0, rTop, rx1, rBot)
            val rankIsBlue = forcedInk == 3 || (rankBlue > rankRed && rankBlue > rankDark)
            val rankIsRed = forcedInk == 1 || (rankRed > rankDark && !rankIsBlue)
            val suitRes = detectSuitBelowBox(
                stripPixels,
                sw,
                stripH,
                rankBox,
                rankIsRed,
                rankIsBlue,
                maxRightX = min(cornerX1, rx1 + max(2, (stripH * 0.025f).toInt())),
                forcedInkClass = forcedInk,
                cardWhiteLum = cardWhiteLum,
                warmBiasRG = warmBiasRG
            )
            if (suitRes == null) {
                slots.add(null)
                continue
            }

            // Build anti-aliased high-contrast scaled rank tile for OCR + clean boolean mask for pixel topology
            val gw = (rx1 - rx0 + 1).coerceAtLeast(2)
            val gh = (rBot - rTop + 1).coerceAtLeast(2)
            val glyphPx = IntArray(gw * gh)
            val mask = BooleanArray(gw * gh)
            for (gy in 0 until gh) {
                val srcOff = (rTop + gy) * sw + rx0
                val dstOff = gy * gw
                for (gx in 0 until gw) {
                    val p = stripPixels[srcOff + gx]
                    val cls = classifyCornerInkPixel(p, forcedInk, cardWhiteLum, warmBiasRG)
                    val on = cls != 0
                    mask[dstOff + gx] = on
                    glyphPx[dstOff + gx] = if (on) {
                        val v = cornerInkGray(p, forcedInk, cardWhiteLum)
                        Color.rgb(v, v, v)
                    } else {
                        Color.WHITE
                    }
                }
            }
            val rawGlyph = Bitmap.createBitmap(glyphPx, gw, gh, Bitmap.Config.ARGB_8888)
            val scale = min(rankTargetH.toFloat() / gh, rankMaxW.toFloat() / gw)
            val tw = (gw * scale).roundToInt().coerceIn(8, rankMaxW)
            val th = (gh * scale).roundToInt().coerceIn(16, rankTargetH)
            val scaledGlyph = Bitmap.createScaledBitmap(rawGlyph, tw, th, true)
            rawGlyph.recycle()

            val isWideTen = gw >= (gh * 0.90f) && gh >= max(10, (stripH * 0.16f).toInt()) && gw >= max(14, (stripH * 0.23f).toInt())
            val pixelMatch = if (isWideTen) {
                PixelRankMatch("10", 1f, null, 0f)
            } else {
                classifyRankFromPixels(mask, gw, gh)
            }
            slots.add(
                StripSlotMeta(
                    scaledGlyph,
                    suitRes.first,
                    suitRes.second,
                    isWideTen,
                    pixelMatch.rank,
                    pixelMatch.score,
                    pixelMatch.altRank,
                    pixelMatch.altScore
                )
            )
        }

        val validCount = slots.count { it != null }
        if (validCount < 9) {
            slots.forEach { it?.rankBmp?.recycle() }
            return emptyRes
        }

        // 4. OCR all valid slots together in one clean horizontal 13-slot banner (~25ms)
        val slotPitch = 116
        val slotW = 100
        val bannerH = 124
        val bannerW = slots.size * slotPitch + 24
        val banner = Bitmap.createBitmap(bannerW, bannerH, Bitmap.Config.ARGB_8888)
        banner.eraseColor(Color.WHITE)
        val bannerCanvas = Canvas(banner)

        for (i in slots.indices) {
            val meta = slots[i] ?: continue
            val dx = 12 + i * slotPitch + (slotW - meta.rankBmp.width) / 2
            val dy = (bannerH - meta.rankBmp.height) / 2
            bannerCanvas.drawBitmap(meta.rankBmp, dx.toFloat(), dy.toFloat(), null)
        }

        val bannerText = try {
            runOcrSync(banner)
        } finally {
            banner.recycle()
        }

        val slotRank = arrayOfNulls<String>(slots.size)
        if (bannerText != null) {
            val slotPieces = Array(slots.size) { mutableListOf<Pair<Int, String>>() }
            for (block in bannerText.textBlocks) {
                for (line in block.lines) {
                    for (elem in line.elements) {
                        val box = elem.boundingBox ?: continue
                        val slotIdx = ((box.centerX() - 12) / slotPitch)
                        if (slotIdx in slots.indices) {
                            val txt = elem.text.trim()
                            if (txt.isNotEmpty()) {
                                slotPieces[slotIdx].add(box.left to txt)
                            }
                        }
                    }
                }
            }
            for (i in slots.indices) {
                val meta = slots[i] ?: continue
                if (slotPieces[i].isEmpty()) continue
                val joined = slotPieces[i].sortedBy { it.first }.joinToString("") { it.second }
                slotRank[i] = normalizeStripSlotRank(joined, meta.isWideTen, meta.pixelGuess, meta.pixelScore, meta.altScore)
            }
        }

        // 5. Single batch "8 <glyph>" anchor banner for any missed slots (~25ms total instead of N calls)
        val missedIndices = slots.indices.filter { slots[it] != null && slotRank[it] == null }
        if (missedIndices.isNotEmpty()) {
            val aPitch = 230
            val aBannerW = missedIndices.size * aPitch + 24
            val aBanner = Bitmap.createBitmap(aBannerW, 118, Bitmap.Config.ARGB_8888)
            aBanner.eraseColor(Color.WHITE)
            val ac = Canvas(aBanner)
            val anchorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 66f
                typeface = Typeface.DEFAULT_BOLD
            }
            for ((k, slotIdx) in missedIndices.withIndex()) {
                val meta = slots[slotIdx] ?: continue
                val sx = 12 + k * aPitch
                ac.drawText("8", (sx + 18).toFloat(), 84f, anchorPaint)
                val gx = (sx + 114) + (84 - meta.rankBmp.width) / 2f
                val gy = (118 - meta.rankBmp.height) / 2f
                ac.drawBitmap(meta.rankBmp, gx, gy, null)
            }
            val aText = try {
                runOcrSync(aBanner)
            } finally {
                aBanner.recycle()
            }
            if (aText != null) {
                val perK = Array(missedIndices.size) { mutableListOf<Pair<Int, String>>() }
                for (block in aText.textBlocks) {
                    for (line in block.lines) {
                        for (elem in line.elements) {
                            val b = elem.boundingBox ?: continue
                            val k = (b.centerX() - 12) / aPitch
                            if (k !in missedIndices.indices) continue
                            val localCx = b.centerX() - (12 + k * aPitch)
                            val rawTxt = elem.text.trim()
                            if (rawTxt.isEmpty()) continue
                            if (localCx >= 88) {
                                perK[k].add(b.left to rawTxt)
                            } else if (rawTxt.length >= 2 && rawTxt.startsWith("8")) {
                                perK[k].add(b.left to rawTxt.substring(1))
                            }
                        }
                    }
                }
                for ((k, slotIdx) in missedIndices.withIndex()) {
                    val meta = slots[slotIdx] ?: continue
                    if (perK[k].isNotEmpty()) {
                        val joined = perK[k].sortedBy { it.first }.joinToString("") { it.second }
                        slotRank[slotIdx] = normalizeStripSlotRank(joined, meta.isWideTen, meta.pixelGuess, meta.pixelScore, meta.altScore)
                    }
                }
            }
        }

        // 6. Instant sub-millisecond pixel-shape fallback + bidirectional duplicate & server-blocked collision recovery
        val slotConf = FloatArray(slots.size)
        for (i in slots.indices) {
            val meta = slots[i] ?: continue
            val rk = slotRank[i]
            if (rk == null) {
                slotRank[i] = if (meta.isWideTen) "10" else meta.pixelGuess
                slotConf[i] = if (meta.isWideTen) 0.92f else meta.pixelScore * 0.9f
            } else {
                slotConf[i] = when {
                    meta.isWideTen && rk == "10" -> 0.96f
                    rk == meta.pixelGuess -> 0.78f + meta.pixelScore * 0.22f
                    meta.pixelGuess != null && (meta.pixelScore - meta.altScore) >= 0.04f -> 0.62f
                    else -> 0.80f
                }
            }
        }

        val placedSlotByCode = LinkedHashMap<String, Int>()
        val finalBySlot = arrayOfNulls<String>(slots.size)
        fun altCodeFor(slotIdx: Int, excludeCode: String): String? {
            val meta = slots[slotIdx] ?: return null
            val suit = meta.suit
            val pxCand = if (meta.pixelScore >= 0.54f) meta.pixelGuess?.let { it + suit } else null
            if (pxCand != null && pxCand != excludeCode && !placedSlotByCode.containsKey(pxCand)) {
                return pxCand
            }
            val altCand = if (meta.altScore >= 0.56f) meta.altGuess?.let { it + suit } else null
            if (altCand != null && altCand != excludeCode && !placedSlotByCode.containsKey(altCand)) {
                return altCand
            }
            if (meta.suitConf < 0.88f) {
                val flipSuit = when (suit) {
                    "H" -> "D"
                    "D" -> "H"
                    "S" -> "C"
                    "C" -> "S"
                    else -> null
                }
                if (flipSuit != null) {
                    val baseRank = slotRank[slotIdx] ?: meta.pixelGuess
                    val flipCand = baseRank?.let { it + flipSuit }
                    if (flipCand != null && flipCand != excludeCode && !placedSlotByCode.containsKey(flipCand)) {
                        return flipCand
                    }
                }
            }
            return null
        }

        for (i in slots.indices) {
            val meta = slots[i]
            val rk = slotRank[i]
            if (meta != null && rk != null) {
                val primary = rk + meta.suit
                val existingIdx = placedSlotByCode[primary]
                if (existingIdx == null) {
                    placedSlotByCode[primary] = i
                    finalBySlot[i] = primary
                } else {
                    val altPrev = if (slotConf[i] > slotConf[existingIdx]) altCodeFor(existingIdx, primary) else null
                    if (altPrev != null) {
                        placedSlotByCode.remove(primary)
                        placedSlotByCode[altPrev] = existingIdx
                        finalBySlot[existingIdx] = altPrev
                        placedSlotByCode[primary] = i
                        finalBySlot[i] = primary
                    } else {
                        val altCurr = altCodeFor(i, primary)
                        if (altCurr != null) {
                            placedSlotByCode[altCurr] = i
                            finalBySlot[i] = altCurr
                        } else {
                            val altPrevFallback = altCodeFor(existingIdx, primary)
                            if (altPrevFallback != null) {
                                placedSlotByCode.remove(primary)
                                placedSlotByCode[altPrevFallback] = existingIdx
                                finalBySlot[existingIdx] = altPrevFallback
                                placedSlotByCode[primary] = i
                                finalBySlot[i] = primary
                            }
                        }
                    }
                }
            }
            meta?.rankBmp?.recycle()
        }

        val rectMap = LinkedHashMap<String, Rect>()
        val finalList = ArrayList<String>(13)
        for (i in finalBySlot.indices) {
            val code = finalBySlot[i] ?: continue
            if (finalList.size >= maxCards) break
            finalList.add(code)
            val sl = cardSlices[i]
            val cardTopAbs = (stripY0 + slotTopOffsets[i]).coerceIn(0, sh - 1)
            val cardBotAbs = stripY1.coerceIn(cardTopAbs + 4, sh)
            rectMap[code] = Rect(sl.first, cardTopAbs, sl.last, cardBotAbs)
        }
        if (finalList.size < 9) return emptyRes
        return StripScanResult(finalList, rectMap, sw, sh)
    }

    private fun extractTokensFromText(text: Text): List<Pair<String, Rect>> {
        val rawTokens = mutableListOf<Pair<String, Rect>>()
        for (block in text.textBlocks) {
            for (line in block.lines) {
                val atoms = mutableListOf<Pair<String, Rect>>()
                for (elem in line.elements) {
                    val elemTxt = elem.text.trim().uppercase()
                    val elemBox = elem.boundingBox ?: continue
                    val singleNormalized = normalizeRankToken(elemTxt)
                    if (elemTxt.length <= 2 && singleNormalized != null) {
                        atoms.add(singleNormalized to elemBox)
                        continue
                    }
                    val syms = elem.symbols
                    if (syms.isNotEmpty()) {
                        for (sym in syms) {
                            val sBox = sym.boundingBox ?: continue
                            val sTxt = sym.text.trim().uppercase()
                            if (sTxt.isNotEmpty()) {
                                atoms.add(sTxt to sBox)
                            }
                        }
                    } else if (elemTxt.length in 2..8) {
                        val n = elemTxt.length
                        val sliceW = max(1, elemBox.width() / n)
                        for (i in 0 until n) {
                            val ch = elemTxt[i].toString()
                            val l = elemBox.left + i * sliceW
                            val r = if (i == n - 1) elemBox.right else (l + sliceW)
                            atoms.add(ch to Rect(l, elemBox.top, r, elemBox.bottom))
                        }
                    }
                }

                var idx = 0
                while (idx < atoms.size) {
                    val (curTxt, curBox) = atoms[idx]
                    if ((curTxt == "1" || curTxt == "I" || curTxt == "L") && idx + 1 < atoms.size) {
                        val (nextTxt, nextBox) = atoms[idx + 1]
                        val maxGap = max(5, (curBox.height() * 0.50f).toInt())
                        val maxDy = max(6, (curBox.height() * 0.45f).toInt())
                        if ((nextTxt == "0" || nextTxt == "O") &&
                            nextBox.left - curBox.right in -4..maxGap &&
                            abs(nextBox.centerY() - curBox.centerY()) <= maxDy
                        ) {
                            val merged = Rect(
                                min(curBox.left, nextBox.left),
                                min(curBox.top, nextBox.top),
                                max(curBox.right, nextBox.right),
                                max(curBox.bottom, nextBox.bottom)
                            )
                            rawTokens.add("10" to merged)
                            idx += 2
                            continue
                        }
                    }
                    val rank = normalizeRankToken(curTxt)
                    if (rank != null) {
                        rawTokens.add(rank to curBox)
                    }
                    idx += 1
                }
            }
        }
        return rawTokens
    }

    private fun evaluateTokens(
        rawTokens: List<Pair<String, Rect>>,
        pixels: IntArray,
        w: Int,
        h: Int
    ): List<Candidate> {
        val candidates = mutableListOf<Candidate>()
        for ((rank, box) in rawTokens) {
            val bh = box.height()
            val bw = box.width()
            if (bh < 10 || bh > (h * 0.38f).toInt() || bw < 3) continue

            // Check white card face inside/beside/below the corner rank (avoids dark table/PKV frame)
            val bgX0 = (box.left - 1).coerceAtLeast(0)
            val bgX1 = (box.right + max(5, (bh * 0.65f).toInt())).coerceAtMost(w - 1)
            val bgY0 = box.top.coerceAtLeast(0)
            val bgY1 = (box.bottom + max(5, (bh * 0.85f).toInt())).coerceAtMost(h - 1)
            var whiteCnt = 0
            var totalBg = 0
            var rankRed = 0
            var rankDark = 0
            var rankBlue = 0

            for (y in bgY0..bgY1) {
                val rowOff = y * w
                for (x in bgX0..bgX1) {
                    val p = pixels[rowOff + x]
                    totalBg += 1
                    if (isWhiteCardPixel(p)) whiteCnt += 1
                    if (x in box.left..box.right && y in box.top..box.bottom) {
                        when (classifyInkPixel(p)) {
                            1 -> rankRed += 1
                            2 -> rankDark += 1
                            3 -> rankBlue += 1
                        }
                    }
                }
            }

            if (totalBg == 0 || whiteCnt.toFloat() / totalBg < 0.22f) continue
            if (rankRed + rankDark + rankBlue < max(3, (bw * bh) / 30)) continue
            val rankIsBlue = rankBlue > rankRed && rankBlue > rankDark
            val rankIsRed = rankRed > rankDark && !rankIsBlue

            val detected = detectSuitBelowBox(pixels, w, h, box, rankIsRed, rankIsBlue) ?: continue
            val (suit, conf) = detected
            candidates.add(Candidate(rank + suit, conf, box.centerX(), box.centerY()))
        }
        return candidates
    }

    private fun scanBitmapDirect(bmp: Bitmap, platform: String, maxCards: Int): List<String> {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)

        val allCandidates = mutableListOf<Candidate>()

        val pass1Text = runOcrSync(bmp)
        if (pass1Text != null) {
            allCandidates.addAll(evaluateTokens(extractTokensFromText(pass1Text), pixels, w, h))
        }

        val quickUnique = allCandidates.map { it.code }.toSet().size
        if (quickUnique < maxCards && w * h <= 4_200_000) {
            val inkPixels = IntArray(w * h)
            val black = Color.BLACK
            val white = Color.WHITE
            for (i in pixels.indices) {
                inkPixels[i] = if (classifyInkPixel(pixels[i]) != 0) black else white
            }
            val inkBmp = Bitmap.createBitmap(inkPixels, w, h, Bitmap.Config.ARGB_8888)
            val pass2Text = try {
                runOcrSync(inkBmp)
            } finally {
                inkBmp.recycle()
            }
            if (pass2Text != null) {
                allCandidates.addAll(evaluateTokens(extractTokensFromText(pass2Text), pixels, w, h))
            }
        }

        if (allCandidates.isEmpty()) return emptyList()

        val rowStep = max(36, h / 14)
        val ordered = allCandidates.sortedWith(compareBy<Candidate>({ it.cy / rowStep }, { it.cx }))
        val byCode = linkedMapOf<String, Candidate>()
        for (c in ordered) {
            val existing = byCode[c.code]
            if (existing == null || c.score > existing.score) {
                byCode[c.code] = c
            }
        }
        return byCode.keys.take(maxCards)
    }

    private fun detectSuitBelowBox(
        pixels: IntArray,
        w: Int,
        h: Int,
        box: Rect,
        rankIsRed: Boolean,
        rankIsBlue: Boolean,
        maxRightX: Int = w - 1,
        forcedInkClass: Int = 0,
        cardWhiteLum: Int = 228,
        warmBiasRG: Int = 0
    ): Pair<String, Float>? {
        val rh = max(box.height(), 12)
        val rw = max(box.width(), 10)
        val isWideBox = rw > rh * 0.95f
        val cx = if (isWideBox) (box.left + (rw * 0.36f).toInt()) else box.centerX()
        val halfW = if (isWideBox) (rh * 0.48f).toInt() else max((rh * 0.48f).toInt(), (rw * 0.56f).toInt())

        val sx0 = (cx - halfW).coerceAtLeast(0)
        val sx1 = (cx + halfW).coerceAtMost(min(w - 1, maxRightX))
        val sy0 = (box.bottom + 1).coerceAtMost(h - 1)
        val sy1 = (box.bottom + (rh * 1.42f).toInt()).coerceAtMost(h - 1)
        if (sx1 - sx0 < 5 || sy1 - sy0 < 5) return null

        // Isolate first contiguous ink band directly below rank (stops cleanly before giant center pip)
        var inkStartY = -1
        var inkEndY = -1
        var emptyStreak = 0
        var activeRows = 0
        val maxSuitBandH = max(14, (rh * 1.02f).toInt())
        val minActiveBeforeBreak = max(3, (rh * 0.25f).toInt())

        for (y in sy0..sy1) {
            val rowOff = y * w
            var rowInk = 0
            for (x in sx0..sx1) {
                val cls = classifyCornerInkPixel(pixels[rowOff + x], forcedInkClass, cardWhiteLum, warmBiasRG)
                if (cls != 0) rowInk += 1
            }
            if (rowInk >= 2) {
                if (inkStartY == -1) inkStartY = y
                inkEndY = y
                activeRows += 1
                emptyStreak = 0
                if (inkEndY - inkStartY >= maxSuitBandH) break
            } else if (inkStartY != -1) {
                emptyStreak += 1
                if (activeRows >= minActiveBeforeBreak && emptyStreak >= 2) break
            }
        }

        if (inkStartY == -1 || inkEndY - inkStartY < 4) return null

        // Trim horizontal noise columns
        val bandW = sx1 - sx0 + 1
        val bandH = inkEndY - inkStartY + 1
        val colCounts = IntArray(bandW)
        var redCnt = 0
        var darkCnt = 0
        var blueCnt = 0

        for (y in inkStartY..inkEndY) {
            val rowOff = y * w
            for (x in sx0..sx1) {
                val cls = classifyCornerInkPixel(pixels[rowOff + x], forcedInkClass, cardWhiteLum, warmBiasRG)
                if (cls != 0) {
                    colCounts[x - sx0] += 1
                    when (cls) {
                        1 -> redCnt += 1
                        3 -> blueCnt += 1
                        else -> darkCnt += 1
                    }
                }
            }
        }

        if (redCnt + darkCnt + blueCnt < 8) return null
        if (rankIsBlue || blueCnt >= max(6, (redCnt + darkCnt) * 2)) {
            return "D" to 0.96f
        }
        val suitIsRed = redCnt >= darkCnt
        if (suitIsRed != rankIsRed && abs(redCnt - darkCnt) > max(4, (redCnt + darkCnt) / 3)) return null

        // Find tightest horizontal core around center peak column
        var peakCol = bandW / 2
        var peakVal = -1
        for (c in colCounts.indices) {
            if (colCounts[c] > peakVal) {
                peakVal = colCounts[c]
                peakCol = c
            }
        }
        var cLeft = peakCol
        var emptyCol = 0
        while (cLeft > 0) {
            cLeft -= 1
            if (colCounts[cLeft] == 0) {
                emptyCol += 1
                if (emptyCol >= 2) {
                    cLeft += 2
                    break
                }
            } else {
                emptyCol = 0
            }
        }
        var cRight = peakCol
        emptyCol = 0
        val minWingDist = (rh * 0.36f).toInt()
        while (cRight < bandW - 1) {
            cRight += 1
            if (colCounts[cRight] == 0) {
                emptyCol += 1
                if (emptyCol >= 2 || (cRight - peakCol >= minWingDist)) {
                    cRight -= emptyCol
                    break
                }
            } else {
                emptyCol = 0
            }
        }
        while (cLeft < cRight && colCounts[cLeft] == 0) cLeft += 1
        while (cRight > cLeft && colCounts[cRight] == 0) cRight -= 1

        // Isolate main contiguous vertical suit block inside tight cLeft..cRight (drops stray rank sliver + blank gap)
        var bestR0 = -1
        var bestR1 = -1
        var bestSpan = 0
        var curR0 = -1
        var curR1 = -1
        var gapR = 0
        for (y in inkStartY..inkEndY) {
            val rowOff = y * w
            var rc = 0
            for (c in cLeft..cRight) {
                if (classifyCornerInkPixel(pixels[rowOff + sx0 + c], forcedInkClass, cardWhiteLum, warmBiasRG) != 0) rc += 1
            }
            if (rc >= 2) {
                if (curR0 == -1) curR0 = y
                curR1 = y
                gapR = 0
            } else if (curR0 != -1) {
                gapR += 1
                if (gapR >= 2) {
                    if (curR1 - curR0 + 1 > bestSpan) {
                        bestSpan = curR1 - curR0 + 1
                        bestR0 = curR0
                        bestR1 = curR1
                    }
                    curR0 = -1
                }
            }
        }
        if (curR0 != -1 && (curR1 - curR0 + 1 > bestSpan)) {
            bestSpan = curR1 - curR0 + 1
            bestR0 = curR0
            bestR1 = curR1
        }
        if (bestR0 != -1 && bestSpan >= 4) {
            inkStartY = bestR0
            inkEndY = bestR1
        }

        val suitW = cRight - cLeft + 1
        val suitH = inkEndY - inkStartY + 1
        if (suitW < 5 || suitH < 5 || suitW > (rh * 1.65f).toInt()) return null

        val spans = FloatArray(suitH)
        val runsPerRow = IntArray(suitH)
        val maxGapsPerRow = IntArray(suitH)
        var totalInk = 0

        for (r in 0 until suitH) {
            val rowOff = (inkStartY + r) * w
            var leftMost = -1
            var rightMost = -1
            var inRun = false
            var runs = 0
            var lastEnd = -1
            var maxGap = 0
            for (c in 0 until suitW) {
                val x = sx0 + cLeft + c
                val cls = classifyCornerInkPixel(pixels[rowOff + x], forcedInkClass, cardWhiteLum, warmBiasRG)
                val on = cls != 0
                if (on) {
                    totalInk += 1
                    if (leftMost == -1) leftMost = c
                    rightMost = c
                    if (!inRun) {
                        if (lastEnd != -1) maxGap = max(maxGap, c - lastEnd - 1)
                        runs += 1
                        inRun = true
                    }
                } else {
                    if (inRun) {
                        lastEnd = c - 1
                        inRun = false
                    }
                }
            }
            runsPerRow[r] = runs
            maxGapsPerRow[r] = maxGap
            spans[r] = if (leftMost != -1) (rightMost - leftMost + 1).toFloat() / suitW else 0f
        }

        if (totalInk < 10) return null

        fun avgSpan(fromFrac: Float, toFrac: Float): Float {
            val r0 = (fromFrac * suitH).toInt().coerceIn(0, suitH - 1)
            val r1 = (toFrac * suitH).toInt().coerceIn(r0, suitH - 1)
            var sum = 0f
            var cnt = 0
            for (r in r0..r1) {
                sum += spans[r]
                cnt += 1
            }
            return if (cnt > 0) sum / cnt else 0f
        }

        fun maxSpan(fromFrac: Float, toFrac: Float): Float {
            val r0 = (fromFrac * suitH).toInt().coerceIn(0, suitH - 1)
            val r1 = (toFrac * suitH).toInt().coerceIn(r0, suitH - 1)
            var m = 0f
            for (r in r0..r1) if (spans[r] > m) m = spans[r]
            return m
        }

        fun minSpan(fromFrac: Float, toFrac: Float): Float {
            val r0 = (fromFrac * suitH).toInt().coerceIn(0, suitH - 1)
            val r1 = (toFrac * suitH).toInt().coerceIn(r0, suitH - 1)
            var m = 2f
            for (r in r0..r1) if (spans[r] < m) m = spans[r]
            return if (m > 1.5f) 0f else m
        }

        if (suitIsRed) {
            var hasTopNotch = false
            val notchStart = (0.04f * suitH).toInt().coerceIn(0, suitH - 1)
            val notchEnd = (0.28f * suitH).toInt().coerceIn(notchStart, suitH - 1)
            for (r in notchStart..notchEnd) {
                if (runsPerRow[r] >= 2 && maxGapsPerRow[r] >= 2) {
                    hasTopNotch = true
                    break
                }
            }
            val topSpan = avgSpan(0.10f, 0.32f)
            val midSpan = avgSpan(0.42f, 0.58f)
            val botSpan = avgSpan(0.68f, 0.88f)
            val strongDiamond = midSpan > topSpan * 1.38f && midSpan > botSpan * 1.38f

            return if (strongDiamond) {
                "D" to 0.96f
            } else if ((hasTopNotch && topSpan >= 0.72f) || topSpan > botSpan * 1.24f || topSpan >= midSpan * 0.94f) {
                "H" to 0.95f
            } else if (midSpan > topSpan * 1.12f && midSpan > botSpan * 1.12f) {
                "D" to 0.92f
            } else if (topSpan >= botSpan) {
                "H" to 0.72f
            } else {
                "D" to 0.72f
            }
        } else {
            val topTip = avgSpan(0.05f, 0.18f)
            val upperPeak = maxSpan(0.12f, 0.28f)
            val neckMin = minSpan(0.28f, 0.44f)
            val lowerMid = maxSpan(0.45f, 0.66f)
            val pinch = upperPeak - neckMin

            var lowerMultiRun = false
            val lr0 = (0.64f * suitH).toInt().coerceIn(0, suitH - 1)
            val lr1 = (0.80f * suitH).toInt().coerceIn(lr0, suitH - 1)
            for (r in lr0..lr1) {
                if (runsPerRow[r] >= 2) {
                    lowerMultiRun = true
                    break
                }
            }

            var clubScore = 0f
            if (pinch > 0.08f) {
                clubScore += 2.0f
            } else if (pinch >= 0.04f) {
                clubScore += 1.0f
            }
            if (topTip > 0.36f) clubScore += 1.0f
            val neckGate = pinch >= 0.03f || neckMin <= 0.62f
            if (neckGate && neckMin < lowerMid * 0.65f && upperPeak > 0.32f) {
                clubScore += 2.0f
            } else if (neckGate && neckMin < lowerMid * 0.70f && upperPeak > 0.34f) {
                clubScore += 1.5f
            }
            if (lowerMultiRun) clubScore += 1.2f

            return if (clubScore >= 2.0f) {
                "C" to 0.9f
            } else {
                "S" to 0.9f
            }
        }
    }
}

class CapsaAutoTapService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: CapsaAutoTapService? = null
            private set

        @Volatile
        var lastError: String = ""
            private set

        fun isReady(): Boolean = instance != null

        fun tap(x: Float, y: Float, durationMs: Long = 95L): Boolean {
            val svc = instance ?: run {
                lastError = "Layanan Aksesibilitas belum aktif"
                return false
            }
            return svc.performTap(x, y, durationMs)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        lastError = ""
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun performTap(x: Float, y: Float, durationMs: Long = 95L): Boolean {
        val sx = x.coerceAtLeast(4f)
        val sy = y.coerceAtLeast(4f)
        val path = Path().apply { moveTo(sx, sy) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(60L, 220L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val latch = CountDownLatch(1)
        var ok = false
        val dispatchBlock = Runnable {
            try {
                val started = dispatchGesture(gesture, object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        ok = true
                        lastError = ""
                        latch.countDown()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        ok = false
                        lastError = "onCancelled"
                        latch.countDown()
                    }
                }, mainHandler)
                if (!started) {
                    lastError = "dispatchGesture=false"
                    latch.countDown()
                }
            } catch (e: Exception) {
                lastError = e.message ?: "dispatchException"
                latch.countDown()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatchBlock.run()
        } else {
            mainHandler.post(dispatchBlock)
        }
        try {
            if (!latch.await(900L, TimeUnit.MILLISECONDS)) {
                lastError = "timeout"
            }
        } catch (_: InterruptedException) {
        }
        return ok
    }
}

class ScreenScanService : Service() {

    companion object {
        const val DEFAULT_BASE_URL = "https://capsa-susun-scanner.ai.studio"
        const val ACTION_START = "START_SCAN"
        const val ACTION_STOP = "STOP_SCAN"
        const val ACTION_SCAN_NOW = "SCAN_NOW"
        const val ACTION_TOGGLE_STRATEGY = "TOGGLE_STRATEGY"
        const val ACTION_TOGGLE_MODE = "TOGGLE_MODE"
        const val ACTION_STATUS_BROADCAST = "com.capsa.autoreader.STATUS"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_ROOM_CODE = "room_code"
        const val EXTRA_SLOT = "slot"
        const val EXTRA_PLATFORM = "platform"
        const val EXTRA_SERVER_URL = "server_url"
        const val EXTRA_SCAN_ENGINE = "scan_engine"
        const val EXTRA_TRIGGER_MODE = "trigger_mode"
        const val EXTRA_TABLE_MODE = "table_mode"
        const val EXTRA_AUTO_SUSUN = "auto_susun"
        const val EXTRA_AUTO_ENEMY_DETECT = "auto_enemy_detect"
        const val EXTRA_STATUS_MSG = "status_msg"

        private const val CHANNEL_ID = "capsa_screen_scan"
        private const val NOTIF_ID = 101
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var cachedScreenBmp: Bitmap? = null
    private val captureLock = Any()

    private var baseUrl = DEFAULT_BASE_URL
    private var roomCode = "5396"
    private var slot = "p1"
    private var platform = "auto"
    private var scanEngine = "local"
    @Volatile private var triggerMode = "display"
    @Volatile private var tableMode = "lawan"
    @Volatile private var autoSusunEnabled = true
    @Volatile private var autoEnemyDetectEnabled = true
    @Volatile private var lastEnemyDetectAt = 0L
    @Volatile private var lastAutoEnemySwitchAt = 0L
    @Volatile private var lastNaturalTapAt = 0L
    @Volatile private var naturalSeenStreak = 0
    @Volatile private var enemyPresentStreak = 0
    @Volatile private var enemyAbsentStreak = 0
    @Volatile private var lastDetectedOppCount = -1
    @Volatile private var lastEnemyDetectLabel = ""
    @Volatile private var susunTapDelayMs = 220L

    private var capWidth = 720
    private var capHeight = 1280
    private var lastDisplayW = 0
    private var lastDisplayH = 0
    @Volatile private var realDisplayW = 720
    @Volatile private var realDisplayH = 1280
    private var prevThumb: IntArray? = null
    private var lastScanAt = 0L
    private var lastCardsCount = 0
    private var preferredRotationDeg = 0
    private var rotationLocked = false
    private var lastAltRotTryAt = 0L
    private var lastSentSignature = ""
    @Volatile private var roundLocked = false
    @Volatile private var roundFirstSeenAt = 0L
    @Volatile private var lastRoundFirstSeenHandKey = ""
    @Volatile private var seriHoldRemainingSec = -1
    @Volatile private var lastLocalModeChangeAt = 0L
    @Volatile private var targetKonfSecP1 = 9
    @Volatile private var targetKonfSecP2 = 7
    @Volatile private var targetKonfSecP3 = 5
    @Volatile private var lastLockedRoundPeekAt = 0L
    private val roundGeneration = AtomicInteger(0)
    @Volatile private var lastSyncedFullCards: List<String> = emptyList()
    @Volatile private var lastScannedCardScreenPts: Map<String, Pair<Float, Float>> = emptyMap()
    @Volatile private var lastScannedPtsHandKey: String = ""
    @Volatile private var pendingRetryCards: List<String>? = null
    @Volatile private var pendingRetryKeepFull: Boolean = true
    @Volatile private var pendingRetryGen: Int = 0
    private var lastRetryAt = 0L
    private var noCardsStreak = 0
    private var emptyScanStreak = 0
    @Volatile private var lastKnownScanSeq = -1
    @Volatile private var lastKnownResetSeq = -1
    @Volatile private var lastKnownIndukSeq = -1
    @Volatile private var lastKnownModeSeq = -1
    @Volatile private var lastKnownStrategyRev = ""
    @Volatile private var serverSlotEmptySinceAt = 0L
    @Volatile private var lastSelfHealPushAt = 0L
    @Volatile private var currentKingSlot = ""
    @Volatile private var currentStrategyMode = "normal"
    @Volatile private var latestStrategyJson: JSONObject? = null
    @Volatile private var lastAutoSusunKey = ""
    @Volatile private var lastAutoSusunDone = false
    @Volatile private var lastAutoSusunStatus = ""
    @Volatile private var lastSeriPollAt = 0L
    @Volatile private var lastSeriResyncAt = 0L
    @Volatile private var lastSeriFullCount = 0
    @Volatile private var lastStripReadCount = 0
    @Volatile private var lastSeriExactZero = false
    @Volatile private var lastSeriResultSummary = ""
    @Volatile private var lastSeriHttpCode = 0
    @Volatile private var lastSeriHttpErr = ""
    @Volatile private var lastSeriErrToastAt = 0L
    @Volatile private var lastNoAccToastAt = 0L
    @Volatile private var seriSyncStartedAt = 0L
    @Volatile private var seriWaitFor3StartedAt = 0L
    @Volatile private var lastArrangedSeriHandKey = ""
    @Volatile private var seriFailCount = 0
    @Volatile private var lastSeriRetryAt = 0L
    @Volatile private var latestSeriJson: JSONObject? = null
    private val isScanning = AtomicBoolean(false)
    private val isAutoArranging = AtomicBoolean(false)
    @Volatile private var isPausedByUser = false

    private var windowManager: WindowManager? = null
    private var floatingCoinView: TextView? = null
    private var floatingCoinParams: WindowManager.LayoutParams? = null
    private var coinBgDrawable: GradientDrawable? = null
    private var lastCoinText = ""
    private var lastCoinBgHex = ""
    private var lastCoinStrokeHex = ""
    private var lastCoinArranging: Boolean? = null
    private var strategyPanelView: LinearLayout? = null
    private var strategyPanelParams: WindowManager.LayoutParams? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val triggerExecutor = Executors.newSingleThreadExecutor()
    private val seriIoExecutor = Executors.newFixedThreadPool(2)
    private val autoSusunExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var triggerPollingActive = false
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
                isPausedByUser = false
                roundLocked = false
                rotationLocked = false
                prevThumb = null
                pendingRetryCards = null
                updateFloatingCoin(lastCardsCount)
                if (!isScanning.get()) {
                    captureAndSendFrame(force = true, manualTap = true)
                }
                return START_STICKY
            }
            ACTION_TOGGLE_STRATEGY -> {
                mainHandler.post {
                    if (strategyPanelView != null) {
                        removeStrategyPanelImmediate()
                    } else {
                        val cached = latestStrategyJson
                        if (cached != null) {
                            showStrategyPanel(cached)
                        }
                        seriIoExecutor.execute { fetchAndShowStrategy(openPanel = true, userRequestedPanel = true) }
                    }
                }
                return START_STICKY
            }
            ACTION_TOGGLE_MODE -> {
                val nextMode = if (tableMode == "seri") "lawan" else "seri"
                tableMode = nextMode
                if (autoEnemyDetectEnabled) {
                    autoEnemyDetectEnabled = false
                    enemyPresentStreak = 0
                    enemyAbsentStreak = 0
                    getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit().putBoolean("autoEnemyDetect", false).apply()
                }
                lastLocalModeChangeAt = System.currentTimeMillis()
                lastArrangedSeriHandKey = ""
                lastAutoSusunKey = ""
                seriFailCount = 0
                lastSeriRetryAt = 0L
                seriWaitFor3StartedAt = 0L
                seriSyncStartedAt = 0L
                seriHoldRemainingSec = -1
                if (nextMode == "lawan") {
                    roundFirstSeenAt = 0L
                    lastRoundFirstSeenHandKey = ""
                }
                getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit().putString("tableMode", nextMode).apply()
                updateFloatingCoin(lastCardsCount)
                seriIoExecutor.execute {
                    postIdnSeriMode(nextMode)
                    if (nextMode == "seri" && lastSyncedFullCards.size == 13) {
                        pushCardsToIdnSeriRoom(lastSyncedFullCards)
                    }
                }
                mainHandler.post {
                    updateStatus(if (nextMode == "seri") "IDN ANTI-BUST AKTIF (manual)" else "Mode LAWAN AKTIF (manual)")
                }
                return START_STICKY
            }
            ACTION_START -> {
                val prefs = getSharedPreferences("capsa_prefs", MODE_PRIVATE)
                roomCode = intent.getStringExtra(EXTRA_ROOM_CODE) ?: "5396"
                slot = intent.getStringExtra(EXTRA_SLOT) ?: "p1"
                platform = intent.getStringExtra(EXTRA_PLATFORM) ?: "auto"
                scanEngine = intent.getStringExtra(EXTRA_SCAN_ENGINE) ?: "local"
                triggerMode = intent.getStringExtra(EXTRA_TRIGGER_MODE) ?: "display"
                tableMode = intent.getStringExtra(EXTRA_TABLE_MODE) ?: prefs.getString("tableMode", "lawan") ?: "lawan"
                autoSusunEnabled = intent.getBooleanExtra(EXTRA_AUTO_SUSUN, prefs.getBoolean("autoSusun", true))
                autoEnemyDetectEnabled = intent.getBooleanExtra(EXTRA_AUTO_ENEMY_DETECT, prefs.getBoolean("autoEnemyDetect", true))
                enemyPresentStreak = 0
                enemyAbsentStreak = 0
                lastEnemyDetectAt = 0L
                susunTapDelayMs = prefs.getLong("susunTapDelayMs", 220L).coerceIn(110L, 600L)
                val incomingUrl = (intent.getStringExtra(EXTRA_SERVER_URL) ?: "").trim().trimEnd('/')
                baseUrl = if (incomingUrl.isEmpty() || incomingUrl.contains("ais-dev-") || incomingUrl.contains("ais-pre-")) {
                    DEFAULT_BASE_URL
                } else {
                    incomingUrl
                }
                lastLocalModeChangeAt = System.currentTimeMillis()
                seriIoExecutor.execute { postIdnSeriMode(tableMode) }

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
                    val modeLabel = if (triggerMode == "display") "Siaga DISPLAY Induk" else "Otomatis 13 Kartu"
                    startForegroundWithNotif("Aktif ($modeLabel): Kamar $roomCode ($slot)")
                    initMediaProjection(resultCode, resultData)
                    showFloatingCoin()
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

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showFloatingCoin() {
        if (!Settings.canDrawOverlays(this)) return
        mainHandler.post {
            try {
                removeFloatingCoinImmediate()
                val wm = getSystemService(WINDOW_SERVICE) as WindowManager
                windowManager = wm
                val sizePx = dp(58)
                val bg = (GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#D97706"))
                    setStroke(dp(2), Color.parseColor("#FEF3C7"))
                }.mutate()) as GradientDrawable
                coinBgDrawable = bg

                val coin = TextView(this).apply {
                    text = "${slot.uppercase()}\n0/13"
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setBackgroundColor(Color.TRANSPARENT)
                    background = bg
                    elevation = 0f
                    stateListAnimator = null
                    isSoundEffectsEnabled = false
                    isHapticFeedbackEnabled = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    isClickable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        defaultFocusHighlightEnabled = false
                    }
                }

                val params = WindowManager.LayoutParams(
                    sizePx,
                    sizePx,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = dp(14)
                    y = dp(120)
                    windowAnimations = 0
                }

                var startX = 0
                var startY = 0
                var touchX = 0f
                var touchY = 0f
                var moved = false
                var downAt = 0L
                var longPressHandled = false
                val longPressRunnable = Runnable {
                    if (!moved) {
                        longPressHandled = true
                        isPausedByUser = !isPausedByUser
                        updateFloatingCoin(lastCardsCount)
                    }
                }

                coin.setOnTouchListener { v, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            val r = (v.width.coerceAtLeast(1)) * 0.5f
                            val cx = event.x - r
                            val cy = event.y - r
                            if (cx * cx + cy * cy > r * r) {
                                return@setOnTouchListener false
                            }
                            startX = params.x
                            startY = params.y
                            touchX = event.rawX
                            touchY = event.rawY
                            moved = false
                            longPressHandled = false
                            downAt = SystemClock.uptimeMillis()
                            mainHandler.postDelayed(longPressRunnable, 650L)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = (event.rawX - touchX).toInt()
                            val dy = (event.rawY - touchY).toInt()
                            if (abs(dx) > 12 || abs(dy) > 12) {
                                moved = true
                                mainHandler.removeCallbacks(longPressRunnable)
                                params.x = startX + dx
                                params.y = startY + dy
                                try {
                                    wm.updateViewLayout(coin, params)
                                } catch (_: Exception) {
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            mainHandler.removeCallbacks(longPressRunnable)
                            if (!moved && !longPressHandled && SystemClock.uptimeMillis() - downAt < 550L) {
                                val hasReadyStrategy = roundLocked && lastCardsCount >= 13 &&
                                    (latestStrategyJson != null || lastKnownIndukSeq > 0)
                                if (hasReadyStrategy) {
                                    if (strategyPanelView != null) {
                                        removeStrategyPanelImmediate()
                                    } else {
                                        latestStrategyJson?.let { showStrategyPanel(it) }
                                        seriIoExecutor.execute { fetchAndShowStrategy(openPanel = true, userRequestedPanel = true) }
                                    }
                                } else {
                                    isPausedByUser = false
                                    roundLocked = false
                                    rotationLocked = false
                                    emptyScanStreak = 0
                                    prevThumb = null
                                    pendingRetryCards = null
                                    if (lastCardsCount < 13) {
                                        coin.text = "${slot.uppercase()}\nSCAN"
                                    }
                                    captureAndSendFrame(force = true, manualTap = true)
                                }
                            }
                            true
                        }
                        else -> false
                    }
                }

                wm.addView(coin, params)
                floatingCoinView = coin
                floatingCoinParams = params
                updateFloatingCoin(lastCardsCount)
            } catch (_: Exception) {
            }
        }
    }

    private fun updateFloatingCoin(cardCount: Int, pendingSync: Boolean = false) {
        val coin = floatingCoinView ?: return
        val bg = coinBgDrawable ?: return
        val isKing = currentKingSlot.equals(slot, ignoreCase = true)
        val hasInduk = latestStrategyJson?.optBoolean("hasInduk", false) == true
        val arranging = isAutoArranging.get()
        val applyUi = {
            var nextText: String
            var nextBg: String
            var nextStroke: String
            when {
                isPausedByUser -> {
                    nextText = "${slot.uppercase()}\nJEDA"
                    nextBg = "#475569"
                    nextStroke = "#CBD5E1"
                }
                arranging -> {
                    val holdSec = seriHoldRemainingSec
                    nextText = when {
                        tableMode == "seri" && holdSec >= 0 -> "${slot.uppercase()}\nT ${holdSec}d"
                        tableMode == "seri" -> "${slot.uppercase()}\nSERI.."
                        holdSec >= 0 -> "${slot.uppercase()}\nT ${holdSec}d"
                        else -> "${slot.uppercase()}\nTAP.."
                    }
                    nextBg = if (holdSec >= 0) "#4F46E5" else "#7C3AED"
                    nextStroke = if (holdSec in 0..9) "#FDE047" else "#DDD6FE"
                }
                tableMode == "seri" -> {
                    val line2 = when {
                        lastSeriHttpCode in 300..399 -> "LOGIN!"
                        lastSeriHttpErr.isNotEmpty() -> "ERR"
                        autoSusunEnabled && !CapsaAutoTapService.isReady() -> "NO ACC"
                        lastSeriExactZero && cardCount >= 13 -> "SERI 0"
                        cardCount >= 13 -> "AB $lastSeriFullCount/3"
                        cardCount > 0 -> "S $cardCount/13"
                        else -> "AB $lastSeriFullCount/3"
                    }
                    nextText = "${slot.uppercase()}\n$line2"
                    nextBg = when {
                        lastSeriHttpCode in 300..399 || lastSeriHttpErr.isNotEmpty() -> "#B91C1C"
                        autoSusunEnabled && !CapsaAutoTapService.isReady() -> "#B45309"
                        else -> "#6D28D9"
                    }
                    nextStroke = if (lastSeriExactZero) "#6EE7B7" else "#DDD6FE"
                }
                pendingSync && cardCount >= 13 -> {
                    nextText = "${slot.uppercase()}\n13..."
                    nextBg = "#D97706"
                    nextStroke = "#FDE68A"
                }
                isKing && cardCount >= 13 && lastAutoSusunDone -> {
                    nextText = "RAJA\nOK"
                    nextBg = "#B45309"
                    nextStroke = "#FDE047"
                }
                isKing && cardCount >= 13 -> {
                    nextText = "RAJA\n${slot.uppercase()}"
                    nextBg = "#B45309"
                    nextStroke = "#FDE047"
                }
                hasInduk && cardCount >= 13 && lastAutoSusunDone -> {
                    nextText = "${slot.uppercase()}\nOK!"
                    nextBg = "#047857"
                    nextStroke = "#6EE7B7"
                }
                hasInduk && cardCount >= 13 -> {
                    nextText = "${slot.uppercase()}\nSUSUN"
                    nextBg = "#047857"
                    nextStroke = "#6EE7B7"
                }
                cardCount >= 13 -> {
                    nextText = "${slot.uppercase()}\n13/13"
                    nextBg = "#059669"
                    nextStroke = "#A7F3D0"
                }
                cardCount > 0 -> {
                    nextText = "${slot.uppercase()}\n$cardCount/13"
                    nextBg = "#0284C7"
                    nextStroke = "#BAE6FD"
                }
                else -> {
                    nextText = "${slot.uppercase()}\n0/13"
                    nextBg = "#D97706"
                    nextStroke = "#FEF3C7"
                }
            }
            if (nextText != lastCoinText) {
                coin.text = nextText
                lastCoinText = nextText
            }
            if (nextBg != lastCoinBgHex) {
                bg.setColor(Color.parseColor(nextBg))
                lastCoinBgHex = nextBg
            }
            if (nextStroke != lastCoinStrokeHex) {
                bg.setStroke(dp(2), Color.parseColor(nextStroke))
                lastCoinStrokeHex = nextStroke
            }
            if (lastCoinArranging != arranging) {
                lastCoinArranging = arranging
                coin.alpha = if (arranging) 0.45f else 1f
                val lp = floatingCoinParams
                val wm = windowManager
                if (lp != null && wm != null) {
                    val baseFlags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                    lp.flags = if (arranging) {
                        baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    } else {
                        baseFlags
                    }
                    try {
                        wm.updateViewLayout(coin, lp)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyUi()
        } else {
            mainHandler.post(applyUi)
        }
    }

    private fun removeFloatingCoinImmediate() {
        val coin = floatingCoinView
        val wm = windowManager
        floatingCoinView = null
        floatingCoinParams = null
        coinBgDrawable = null
        lastCoinText = ""
        lastCoinBgHex = ""
        lastCoinStrokeHex = ""
        lastCoinArranging = null
        if (coin != null && wm != null) {
            try {
                wm.removeView(coin)
            } catch (_: Exception) {
            }
        }
    }

    private fun removeStrategyPanelImmediate() {
        val panel = strategyPanelView
        val wm = windowManager
        strategyPanelView = null
        if (panel != null && wm != null) {
            try {
                wm.removeView(panel)
            } catch (_: Exception) {
            }
        }
    }

    private fun cardArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optString(i).trim()
            if (v.isNotEmpty()) out.add(v)
        }
        return out
    }

    private fun formatColoredCards(cards: List<String>): SpannableStringBuilder {
        val ssb = SpannableStringBuilder()
        cards.forEachIndexed { idx, raw ->
            if (idx > 0) ssb.append(" ")
            val token = raw.trim().uppercase()
            val suit = token.lastOrNull() ?: ' '
            val rank = if (token.length >= 2) token.dropLast(1) else token
            val suitSym = when (suit) {
                'S' -> "♠"
                'H' -> "♥"
                'D' -> "♦"
                'C' -> "♣"
                else -> suit.toString()
            }
            val display = rank + suitSym
            val start = ssb.length
            ssb.append(display)
            val color = if (suit == 'H' || suit == 'D') {
                Color.parseColor("#FB7185")
            } else {
                Color.parseColor("#F8FAFC")
            }
            ssb.setSpan(ForegroundColorSpan(color), start, ssb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return ssb
    }

    private fun outcomeBadgeText(outcome: String): Pair<String, Int> = when (outcome.uppercase()) {
        "WIN" -> "MENANG" to Color.parseColor("#34D399")
        "DRAW" -> "SERI" to Color.parseColor("#FBBF24")
        else -> "KALAH" to Color.parseColor("#FB7185")
    }

    private fun showStrategyPanel(data: JSONObject) {
        if (!Settings.canDrawOverlays(this)) return
        mainHandler.post {
            try {
                removeStrategyPanelImmediate()
                val wm = (windowManager ?: getSystemService(WINDOW_SERVICE) as WindowManager).also {
                    windowManager = it
                }

                val strat = data.optJSONObject("strategy")
                val autoSusun = data.optJSONObject("autoSusun")
                val stratMode = strat?.optString("strategyMode", data.optString("strategyMode", "normal")) ?: "normal"
                val isKelilingMode = stratMode == "keliling"
                val kingSlot = strat?.optString("kingSlot", "").orEmpty()
                val isKing = kingSlot.equals(slot, ignoreCase = true)
                val kingReason = strat?.optString("kingReason", "").orEmpty()
                val myPlayer = strat?.optJSONObject("players")?.optJSONObject(slot)
                val indukObj = strat?.optJSONObject("induk")
                val iSeq = data.optInt("indukSeq", lastKnownIndukSeq)

                val panelBg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.parseColor("#EB0D1A15"))
                    setStroke(dp(2), Color.parseColor(if (isKing) "#FACC15" else "#10B981"))
                }

                val container = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = panelBg
                    setPadding(dp(11), dp(10), dp(11), dp(10))
                    elevation = 18f
                }

                val header = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(2), dp(2), dp(2), dp(6))
                }

                val modeTag = if (isKelilingMode) "KELILING" else "NORMAL"
                val titleTv = TextView(this).apply {
                    text = when {
                        isKing -> "RAJA ($modeTag): ${slot.uppercase()}"
                        kingSlot.isNotEmpty() -> "RAJA: ${kingSlot.uppercase()} · ${slot.uppercase()} ($modeTag)"
                        else -> "SUSUN ${slot.uppercase()} ($modeTag)"
                    }
                    setTextColor(Color.parseColor(if (isKing) "#FDE047" else "#6EE7B7"))
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                header.addView(titleTv)

                val btnRefresh = TextView(this).apply {
                    text = "Segarkan"
                    setTextColor(Color.parseColor("#E2E8F0"))
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(6).toFloat()
                        setColor(Color.parseColor("#1E293B"))
                    }
                    setOnClickListener {
                        seriIoExecutor.execute { fetchAndShowStrategy(openPanel = true, userRequestedPanel = true) }
                    }
                }
                header.addView(btnRefresh)

                val btnClose = TextView(this).apply {
                    text = "✕"
                    setTextColor(Color.WHITE)
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(9), dp(3), dp(9), dp(3))
                    val lp = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    lp.marginStart = dp(6)
                    layoutParams = lp
                    background = GradientDrawable().apply {
                        cornerRadius = dp(6).toFloat()
                        setColor(Color.parseColor("#7F1D1D"))
                    }
                    setOnClickListener { removeStrategyPanelImmediate() }
                }
                header.addView(btnClose)
                container.addView(header)

                // Quick 1-tap Mode Seri toggle synced across all 3 IDNPoker phones
                val modeBar = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, dp(6))
                }
                modeBar.addView(TextView(this).apply {
                    text = if (tableMode == "seri") "MATIKAN ANTI-BUST → SEMUA LAWAN" else "AKTIFKAN ANTI-BUST"
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(7), dp(8), dp(7))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(7).toFloat()
                        setColor(Color.parseColor(if (tableMode == "seri") "#DC2626" else "#0F766E"))
                    }
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        val next = if (tableMode == "seri") "lawan" else "seri"
                        tableMode = next
                        if (autoEnemyDetectEnabled) {
                            autoEnemyDetectEnabled = false
                            enemyPresentStreak = 0
                            enemyAbsentStreak = 0
                            getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit().putBoolean("autoEnemyDetect", false).apply()
                        }
                        lastLocalModeChangeAt = System.currentTimeMillis()
                        lastArrangedSeriHandKey = ""
                        lastAutoSusunKey = ""
                        seriFailCount = 0
                        lastSeriRetryAt = 0L
                        seriWaitFor3StartedAt = 0L
                        seriSyncStartedAt = 0L
                        seriHoldRemainingSec = -1
                        if (next == "lawan") {
                            roundFirstSeenAt = 0L
                            lastRoundFirstSeenHandKey = ""
                        }
                        getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit().putString("tableMode", next).apply()
                        updateFloatingCoin(lastCardsCount)
                        seriIoExecutor.execute {
                            postIdnSeriMode(next)
                            if (next == "seri" && lastSyncedFullCards.size == 13) {
                                pushCardsToIdnSeriRoom(lastSyncedFullCards)
                            }
                        }
                        mainHandler.post {
                            Toast.makeText(
                                this@ScreenScanService,
                                if (next == "lawan") "Mode LAWAN aktif (manual)" else "Mode ANTI-BUST aktif (manual)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        showStrategyPanel(data)
                    }
                })
                container.addView(modeBar)
                val enemyRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, dp(6))
                }
                val oppBadge = if (lastDetectedOppCount in 0..3) "$lastDetectedOppCount/3" else "-"
                enemyRow.addView(TextView(this).apply {
                    text = if (autoEnemyDetectEnabled) {
                        "DETEKSI MUSUH: ON (Kursi $oppBadge)"
                    } else {
                        "DETEKSI MUSUH: OFF (Manual)"
                    }
                    setTextColor(Color.WHITE)
                    textSize = 10.5f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(5), dp(8), dp(5))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(7).toFloat()
                        setColor(Color.parseColor(if (autoEnemyDetectEnabled) "#B45309" else "#334155"))
                    }
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setOnClickListener {
                        autoEnemyDetectEnabled = !autoEnemyDetectEnabled
                        enemyPresentStreak = 0
                        enemyAbsentStreak = 0
                        lastEnemyDetectAt = 0L
                        getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit().putBoolean("autoEnemyDetect", autoEnemyDetectEnabled).apply()
                        updateStatus(if (autoEnemyDetectEnabled) "Deteksi Musuh Otomatis: AKTIF" else "Deteksi Musuh Otomatis: NONAKTIF (manual)")
                        showStrategyPanel(data)
                    }
                })
                container.addView(enemyRow)
                val diagAcc = if (CapsaAutoTapService.isReady()) "ON" else "OFF!"
                val diagHttp = when {
                    lastSeriHttpCode in 300..399 -> "HTTP$lastSeriHttpCode"
                    lastSeriHttpErr.isNotEmpty() -> "ERR"
                    lastSeriHttpCode in 200..299 -> "OK"
                    else -> "..."
                }
                container.addView(TextView(this).apply {
                    val enemyInfo = if (autoEnemyDetectEnabled && lastEnemyDetectLabel.isNotEmpty()) " · $lastEnemyDetectLabel" else ""
                    val base = "Tim: $lastSeriFullCount/3 · Akses: $diagAcc · Strip: $lastStripReadCount/13 · $diagHttp · v3.15$enemyInfo"
                    text = if (lastAutoSusunStatus.isNotEmpty()) "$base\n$lastAutoSusunStatus" else base
                    setTextColor(Color.parseColor(if (diagAcc == "OFF!" || diagHttp != "OK") "#FDE68A" else "#94A3B8"))
                    textSize = 10f
                    setPadding(dp(4), 0, dp(4), dp(6))
                })
                if (tableMode == "seri" && lastSeriResultSummary.isNotEmpty()) {
                    container.addView(TextView(this).apply {
                        text = lastSeriResultSummary
                        setTextColor(Color.parseColor(if (lastSeriExactZero) "#6EE7B7" else "#DDD6FE"))
                        textSize = 11f
                        setTypeface(null, Typeface.BOLD)
                        setPadding(dp(4), 0, dp(4), dp(6))
                    })
                }

                val dm = resources.displayMetrics
                val maxScrollH = (dm.heightPixels * 0.56f).toInt().coerceAtLeast(dp(230))
                val scroll = object : ScrollView(this) {
                    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                        val capped = MeasureSpec.makeMeasureSpec(maxScrollH, MeasureSpec.AT_MOST)
                        super.onMeasure(widthMeasureSpec, capped)
                    }
                }
                val body = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                }
                scroll.addView(body)
                container.addView(scroll)

                fun addSectionCard(borderColor: String, bgColor: String): LinearLayout {
                    val box = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(8), dp(7), dp(8), dp(7))
                        background = GradientDrawable().apply {
                            cornerRadius = dp(10).toFloat()
                            setColor(Color.parseColor(bgColor))
                            setStroke(dp(1), Color.parseColor(borderColor))
                        }
                        val lp = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                        lp.bottomMargin = dp(7)
                        layoutParams = lp
                    }
                    body.addView(box)
                    return box
                }

                fun addRowLine(
                    parent: LinearLayout,
                    rowLabel: String,
                    handName: String,
                    cards: List<String>,
                    outcome: String? = null
                ) {
                    val topLine = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    topLine.addView(TextView(this).apply {
                        text = "$rowLabel: $handName"
                        setTextColor(Color.parseColor("#CBD5E1"))
                        textSize = 11f
                        setTypeface(null, Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    if (outcome != null) {
                        val (badge, col) = outcomeBadgeText(outcome)
                        topLine.addView(TextView(this).apply {
                            text = badge
                            setTextColor(col)
                            textSize = 10.5f
                            setTypeface(null, Typeface.BOLD)
                        })
                    }
                    parent.addView(topLine)

                    val cardsTv = TextView(this).apply {
                        text = formatColoredCards(cards)
                        textSize = 13.5f
                        setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                        val lp = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                        lp.bottomMargin = dp(4)
                        layoutParams = lp
                    }
                    parent.addView(cardsTv)
                }

                // Auto-Susun control card (Auto Konfirmasi hijau)
                val autoCtrlBox = addSectionCard(
                    if (CapsaAutoTapService.isReady()) "#0EA5E9" else "#EF4444",
                    "#0B1822"
                )
                val accReady = CapsaAutoTapService.isReady()
                val speedText = when {
                    susunTapDelayMs <= 160L -> "Cepat (140ms)"
                    susunTapDelayMs >= 300L -> "Lambat (340ms)"
                    else -> "Normal (220ms)"
                }
                autoCtrlBox.addView(TextView(this).apply {
                    text = if (!accReady) {
                        "AUTO-SUSUN 13 KARTU: Aksesibilitas BELUM AKTIF"
                    } else {
                        "AUTO-SUSUN 13 KARTU: ${if (autoSusunEnabled) "ON" else "OFF"} · Speed: $speedText (Auto Konfirmasi)"
                    }
                    setTextColor(Color.parseColor(if (accReady) "#7DD3FC" else "#FDA4AF"))
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                })
                if (lastAutoSusunStatus.isNotEmpty()) {
                    autoCtrlBox.addView(TextView(this).apply {
                        text = lastAutoSusunStatus
                        setTextColor(Color.parseColor("#A7F3D0"))
                        textSize = 10.5f
                        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        lp.topMargin = dp(2)
                        layoutParams = lp
                    })
                }

                val ctrlBtns = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    lp.topMargin = dp(6)
                    layoutParams = lp
                }
                if (accReady && myPlayer != null) {
                    val bArr = cardArrayToList(myPlayer.optJSONArray("bottom"))
                    val mArr = cardArrayToList(myPlayer.optJSONArray("middle"))
                    val tArr = cardArrayToList(myPlayer.optJSONArray("top"))
                    if (bArr.size == 5 && mArr.size == 5 && tArr.size == 3) {
                        ctrlBtns.addView(TextView(this).apply {
                            text = "Susun 13 Kartu Skrg"
                            setTextColor(Color.parseColor("#052E16"))
                            textSize = 11f
                            setTypeface(null, Typeface.BOLD)
                            setPadding(dp(9), dp(5), dp(9), dp(5))
                            background = GradientDrawable().apply {
                                cornerRadius = dp(7).toFloat()
                                setColor(Color.parseColor("#10B981"))
                            }
                            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            lp.marginEnd = dp(6)
                            layoutParams = lp
                            gravity = Gravity.CENTER
                            setOnClickListener {
                                val key = "${roundGeneration.get()}:$iSeq:$stratMode:${(bArr + mArr + tArr).joinToString(",")}"
                                removeStrategyPanelImmediate()
                                autoSusunExecutor.execute {
                                    runAutoSusunSequence(bArr, mArr, tArr, key, manualTrigger = true)
                                }
                            }
                        })
                    }
                } else if (!accReady) {
                    ctrlBtns.addView(TextView(this).apply {
                        text = "Aktifkan Aksesibilitas"
                        setTextColor(Color.parseColor("#082F49"))
                        textSize = 11f
                        setTypeface(null, Typeface.BOLD)
                        setPadding(dp(9), dp(5), dp(9), dp(5))
                        background = GradientDrawable().apply {
                            cornerRadius = dp(7).toFloat()
                            setColor(Color.parseColor("#38BDF8"))
                        }
                        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        lp.marginEnd = dp(6)
                        layoutParams = lp
                        gravity = Gravity.CENTER
                        setOnClickListener {
                            try {
                                val accIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                startActivity(accIntent)
                            } catch (_: Exception) {
                            }
                        }
                    })
                }
                ctrlBtns.addView(TextView(this).apply {
                    text = if (autoSusunEnabled) "Auto: ON" else "Auto: OFF"
                    setTextColor(Color.WHITE)
                    textSize = 11f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(7).toFloat()
                        setColor(Color.parseColor(if (autoSusunEnabled) "#0284C7" else "#475569"))
                    }
                    setOnClickListener {
                        autoSusunEnabled = !autoSusunEnabled
                        getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit()
                            .putBoolean("autoSusun", autoSusunEnabled)
                            .apply()
                        showStrategyPanel(data)
                    }
                })
                autoCtrlBox.addView(ctrlBtns)

                val speedRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    lp.topMargin = dp(5)
                    layoutParams = lp
                }
                for ((lbl, ms) in listOf("Cepat 140ms" to 140L, "Normal 220ms" to 220L, "Lambat 340ms" to 340L)) {
                    val active = susunTapDelayMs == ms
                    speedRow.addView(TextView(this).apply {
                        text = lbl
                        setTextColor(Color.parseColor(if (active) "#052E16" else "#CBD5E1"))
                        textSize = 10f
                        setTypeface(null, Typeface.BOLD)
                        setPadding(dp(6), dp(4), dp(6), dp(4))
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            cornerRadius = dp(6).toFloat()
                            setColor(Color.parseColor(if (active) "#34D399" else "#1E293B"))
                        }
                        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        lp.marginEnd = dp(4)
                        layoutParams = lp
                        setOnClickListener {
                            susunTapDelayMs = ms
                            getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit()
                                .putLong("susunTapDelayMs", ms)
                                .apply()
                            showStrategyPanel(data)
                        }
                    })
                }
                autoCtrlBox.addView(speedRow)

                if (strat != null) {
                    if (kingReason.isNotEmpty()) {
                        val banner = addSectionCard(
                            if (isKing) "#FACC15" else "#334155",
                            if (isKing) "#3B2F0B" else "#13201B"
                        )
                        banner.addView(TextView(this).apply {
                            val modeBanner = if (isKelilingMode) "[MODE RAJA TEMBAK KELILING]\n" else "[MODE NORMAL V3.8]\n"
                            text = modeBanner + kingReason
                            setTextColor(Color.parseColor(if (isKing) "#FEF08A" else "#E2E8F0"))
                            textSize = 11f
                            setTypeface(null, Typeface.BOLD)
                        })
                    }

                    if (myPlayer != null) {
                        val myBox = addSectionCard("#10B981", "#0F241D")
                        myBox.addView(TextView(this).apply {
                            val sp = myPlayer.optString("specialHand", "")
                            val sum = myPlayer.optString("summary", "")
                            val kelRole = myPlayer.optString("kelilingRole", "")
                            val setorOk = myPlayer.optBoolean("losesToKing3Zero", false)
                            val roleLabel = when {
                                isKelilingMode && (kelRole == "king" || isKing) -> " · RAJA KELILING"
                                isKelilingMode && setorOk -> " · PENDAMPING (Setor 3-0)"
                                isKelilingMode -> " · PENDAMPING"
                                else -> ""
                            }
                            text = "SUSUNAN ${slot.uppercase()} (LAWAN INDUK)" +
                                roleLabel +
                                (if (sp.isNotEmpty()) " · $sp" else "") +
                                (if (sum.isNotEmpty()) "\n$sum" else "")
                            setTextColor(Color.parseColor("#6EE7B7"))
                            textSize = 11.5f
                            setTypeface(null, Typeface.BOLD)
                            val lp = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                            lp.bottomMargin = dp(5)
                            layoutParams = lp
                        })
                        val eb = myPlayer.optJSONObject("eb")?.optString("name", "-") ?: "-"
                        val em = myPlayer.optJSONObject("em")?.optString("name", "-") ?: "-"
                        val et = myPlayer.optJSONObject("et")?.optString("name", "-") ?: "-"
                        addRowLine(myBox, "BAWAH (5)", eb, cardArrayToList(myPlayer.optJSONArray("bottom")), myPlayer.optString("bottomOutcome", ""))
                        addRowLine(myBox, "TENGAH (5)", em, cardArrayToList(myPlayer.optJSONArray("middle")), myPlayer.optString("middleOutcome", ""))
                        addRowLine(myBox, "ATAS (3)", et, cardArrayToList(myPlayer.optJSONArray("top")), myPlayer.optString("topOutcome", ""))
                    } else {
                        val waitBox = addSectionCard("#D97706", "#23190B")
                        waitBox.addView(TextView(this).apply {
                            text = "Kartu ${slot.uppercase()} belum genap 13/13 (baru $lastCardsCount/13). Scan dulu supaya susunan otomatis lawan Induk keluar."
                            setTextColor(Color.parseColor("#FDE68A"))
                            textSize = 11.5f
                        })
                    }

                    if (indukObj != null) {
                        val indukBox = addSectionCard("#F59E0B", "#1F1A10")
                        val isIndukValid = indukObj.optBoolean("valid", true)
                        val foulText = indukObj.optString("foulReason", "")
                        indukBox.addView(TextView(this).apply {
                            text = if (isIndukValid) {
                                "KARTU INDUK (SUDAH DISUSUN)"
                            } else {
                                "KARTU INDUK (FOUL: $foulText)"
                            }
                            setTextColor(Color.parseColor(if (isIndukValid) "#FCD34D" else "#FB7185"))
                            textSize = 11.5f
                            setTypeface(null, Typeface.BOLD)
                            val lp = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                            lp.bottomMargin = dp(5)
                            layoutParams = lp
                        })
                        val ieb = indukObj.optJSONObject("eb")?.optString("name", "-") ?: "-"
                        val iem = indukObj.optJSONObject("em")?.optString("name", "-") ?: "-"
                        val iet = indukObj.optJSONObject("et")?.optString("name", "-") ?: "-"
                        addRowLine(indukBox, "BAWAH (5)", ieb, cardArrayToList(indukObj.optJSONArray("bottom")))
                        addRowLine(indukBox, "TENGAH (5)", iem, cardArrayToList(indukObj.optJSONArray("middle")))
                        addRowLine(indukBox, "ATAS (3)", iet, cardArrayToList(indukObj.optJSONArray("top")))
                    }

                    val rankArr = strat.optJSONArray("ranking")
                    val playersMap = strat.optJSONObject("players")
                    if (rankArr != null && rankArr.length() > 0 && playersMap != null) {
                        val parts = mutableListOf<String>()
                        for (i in 0 until rankArr.length()) {
                            val sKey = rankArr.optString(i)
                            val pObj = playersMap.optJSONObject(sKey)
                            if (pObj != null) {
                                val pts = pObj.optInt("netPoints", 0)
                                val wins = pObj.optInt("wins", 0)
                                val ptsStr = if (pts >= 0) "+$pts" else "$pts"
                                val crown = if (sKey == kingSlot) "RAJA " else ""
                                parts.add("#${i + 1} $crown${sKey.uppercase()} (${wins}/3 · $ptsStr)")
                            }
                        }
                        if (parts.isNotEmpty()) {
                            val rankBox = addSectionCard("#334155", "#0F172A")
                            rankBox.addView(TextView(this).apply {
                                text = parts.joinToString("  |  ")
                                setTextColor(Color.parseColor("#CBD5E1"))
                                textSize = 10.5f
                                setTypeface(null, Typeface.BOLD)
                            })
                        }
                    }
                } else if (autoSusun != null) {
                    val autoBox = addSectionCard("#0284C7", "#0C1E2C")
                    autoBox.addView(TextView(this).apply {
                        text = "SUSUN OTOMATIS ${slot.uppercase()} (Menunggu susunan Induk)"
                        setTextColor(Color.parseColor("#7DD3FC"))
                        textSize = 11.5f
                        setTypeface(null, Typeface.BOLD)
                        val lp = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                        lp.bottomMargin = dp(5)
                        layoutParams = lp
                    })
                    val aeb = autoSusun.optJSONObject("eb")?.optString("name", "-") ?: "-"
                    val aem = autoSusun.optJSONObject("em")?.optString("name", "-") ?: "-"
                    val aet = autoSusun.optJSONObject("et")?.optString("name", "-") ?: "-"
                    addRowLine(autoBox, "BAWAH (5)", aeb, cardArrayToList(autoSusun.optJSONArray("bottom")))
                    addRowLine(autoBox, "TENGAH (5)", aem, cardArrayToList(autoSusun.optJSONArray("middle")))
                    addRowLine(autoBox, "ATAS (3)", aet, cardArrayToList(autoSusun.optJSONArray("top")))
                } else {
                    val emptyBox = addSectionCard("#475569", "#131F1B")
                    emptyBox.addView(TextView(this).apply {
                        text = "Belum ada susunan dari Induk dan kartu ${slot.uppercase()} baru $lastCardsCount/13. Scan 13 kartu dulu atau susun kartu sisa di HP Induk."
                        setTextColor(Color.parseColor("#CBD5E1"))
                        textSize = 11.5f
                    })
                }

                val footer = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.END
                    setPadding(0, dp(2), 0, 0)
                }
                val btnRescan = TextView(this).apply {
                    text = "Scan Ulang 13"
                    setTextColor(Color.parseColor("#0B1310"))
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(10), dp(6), dp(10), dp(6))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(Color.parseColor("#F59E0B"))
                    }
                    setOnClickListener {
                        removeStrategyPanelImmediate()
                        isPausedByUser = false
                        roundLocked = false
                        rotationLocked = false
                        emptyScanStreak = 0
                        prevThumb = null
                        pendingRetryCards = null
                        captureAndSendFrame(force = true, manualTap = true)
                    }
                }
                footer.addView(btnRescan)

                val btnHide = TextView(this).apply {
                    text = "Tutup"
                    setTextColor(Color.WHITE)
                    textSize = 11.5f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    val lp = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    lp.marginStart = dp(8)
                    layoutParams = lp
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(Color.parseColor("#334155"))
                    }
                    setOnClickListener { removeStrategyPanelImmediate() }
                }
                footer.addView(btnHide)
                container.addView(footer)

                val panelW = minOf(dp(344), dm.widthPixels - dp(16))
                val existingParams = strategyPanelParams
                val params = WindowManager.LayoutParams(
                    panelW,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = existingParams?.x ?: dp(8)
                    y = existingParams?.y ?: dp(70)
                }

                var startX = 0
                var startY = 0
                var touchX = 0f
                var touchY = 0f
                header.setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            startX = params.x
                            startY = params.y
                            touchX = event.rawX
                            touchY = event.rawY
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            params.x = startX + (event.rawX - touchX).toInt()
                            params.y = startY + (event.rawY - touchY).toInt()
                            try {
                                wm.updateViewLayout(container, params)
                            } catch (_: Exception) {
                            }
                            true
                        }
                        else -> false
                    }
                }

                wm.addView(container, params)
                strategyPanelView = container
                strategyPanelParams = params
            } catch (_: Exception) {
            }
        }
    }

    private fun fetchAndShowStrategy(
        openPanel: Boolean,
        onlyIfInduk: Boolean = false,
        userRequestedPanel: Boolean = false
    ) {
        try {
            val conn = (URL("$baseUrl/api/room/$roomCode/strategy?slot=$slot").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                val cookie = CookieManager.getInstance().getCookie(baseUrl)
                if (!cookie.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookie)
                }
                instanceFollowRedirects = false
                connectTimeout = 4500
                readTimeout = 4500
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val txt = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = JSONObject(txt)
                val hasInduk = obj.optBoolean("hasInduk", false)
                val iSeq = obj.optInt("indukSeq", lastKnownIndukSeq)
                val stratMode = obj.optString("strategyMode", "normal")
                currentStrategyMode = stratMode
                val strat = obj.optJSONObject("strategy")
                val king = strat?.optString("kingSlot", "").orEmpty()
                currentKingSlot = king
                latestStrategyJson = obj
                updateFloatingCoin(lastCardsCount)

                val myPlayer = strat?.optJSONObject("players")?.optJSONObject(slot)
                val bArr = cardArrayToList(myPlayer?.optJSONArray("bottom"))
                val mArr = cardArrayToList(myPlayer?.optJSONArray("middle"))
                val tArr = cardArrayToList(myPlayer?.optJSONArray("top"))
                val has13Plan = hasInduk && myPlayer != null && bArr.size == 5 && mArr.size == 5 && tArr.size == 3
                val autoKey = if (has13Plan) {
                    "${roundGeneration.get()}:$iSeq:$stratMode:${(bArr + mArr + tArr).joinToString(",")}"
                } else ""

                val canAutoRun = has13Plan &&
                    autoSusunEnabled &&
                    CapsaAutoTapService.isReady() &&
                    !isPausedByUser &&
                    lastCardsCount >= 13 &&
                    !lastAutoSusunDone &&
                    autoKey != lastAutoSusunKey

                if (hasInduk && king.isNotEmpty() && !canAutoRun) {
                    mainHandler.post {
                        val modeLabel = if (stratMode == "keliling") "Keliling" else "Normal"
                        val msg = if (king.equals(slot, ignoreCase = true)) {
                            "KAMU JADI RAJA ($modeLabel · ${slot.uppercase()})!"
                        } else {
                            "Induk disusun ($modeLabel) · RAJA: ${king.uppercase()}"
                        }
                        updateStatus(msg)
                    }
                } else if (!hasInduk && onlyIfInduk) {
                    mainHandler.post { removeStrategyPanelImmediate() }
                }

                if (canAutoRun) {
                    lastAutoSusunKey = autoKey
                    lastAutoSusunDone = false
                    autoSusunExecutor.execute {
                        val arrangedOk = runAutoSusunSequence(bArr, mArr, tArr, autoKey, manualTrigger = false)
                        if (!arrangedOk && openPanel && !lastAutoSusunDone && lastAutoSusunStatus.isNotEmpty() && !lastAutoSusunStatus.startsWith("Sudah disusun")) {
                            showStrategyPanel(obj)
                        }
                    }
                    if (userRequestedPanel) {
                        showStrategyPanel(obj)
                    }
                } else if (openPanel && (userRequestedPanel || !lastAutoSusunDone) && (!onlyIfInduk || hasInduk)) {
                    showStrategyPanel(obj)
                }
            }
            conn.disconnect()
        } catch (_: Exception) {
        }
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
        val toggleStrategyIntent = PendingIntent.getService(
            this, 3,
            Intent(this, ScreenScanService::class.java).apply { action = ACTION_TOGGLE_STRATEGY },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleModeIntent = PendingIntent.getService(
            this, 4,
            Intent(this, ScreenScanService::class.java).apply { action = ACTION_TOGGLE_MODE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 2,
            Intent(this, ScreenScanService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Capsa v3.15 · $slot ($roomCode) · ${if (tableMode == "seri") "ANTI-BUST" else "LAWAN"}")
            .setContentText(text)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_rotate, if (tableMode == "seri") "Ke LAWAN" else "Ke ANTI-BUST", toggleModeIntent)
            .addAction(android.R.drawable.ic_menu_view, "Panel", toggleStrategyIntent)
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

    private fun getRealScreenTriple(): Triple<Int, Int, Int> {
        val dm = DisplayMetrics()
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            Triple(b.width().coerceAtLeast(360), b.height().coerceAtLeast(360), dm.densityDpi)
        } else {
            Triple(dm.widthPixels.coerceAtLeast(360), dm.heightPixels.coerceAtLeast(360), dm.densityDpi)
        }
    }

    private fun getRealDisplayMetrics(): DisplayMetrics {
        val dm = DisplayMetrics()
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return dm
    }

    private fun computeScaledSize(): Pair<Int, Int> {
        val (sw, sh, _) = getRealScreenTriple()
        lastDisplayW = sw
        lastDisplayH = sh
        realDisplayW = sw
        realDisplayH = sh
        val scale = minOf(1f, 1920f / maxOf(sw, sh).toFloat())
        val w = ((sw * scale).toInt().coerceAtLeast(360)) and 1.inv()
        val h = ((sh * scale).toInt().coerceAtLeast(360)) and 1.inv()
        return w to h
    }

    private fun toScreenTapPoint(bx: Int, by: Int, srcW: Int, srcH: Int): Pair<Float, Float> {
        val tx = (bx.toFloat() * realDisplayW.toFloat() / max(1, srcW).toFloat())
            .coerceIn(6f, (realDisplayW - 6).toFloat())
        val ty = (by.toFloat() * realDisplayH.toFloat() / max(1, srcH).toFloat())
            .coerceIn(6f, (realDisplayH - 6).toFloat())
        return tx to ty
    }

    private fun showTapDot(tx: Float, ty: Float, colorHex: String) {
        if (!Settings.canDrawOverlays(this)) return
        mainHandler.post {
            try {
                val wm = windowManager ?: getSystemService(WINDOW_SERVICE) as WindowManager
                val sz = dp(22)
                val dot = View(this).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor(colorHex))
                        setStroke(dp(2), Color.WHITE)
                    }
                }
                val lp = WindowManager.LayoutParams(
                    sz,
                    sz,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (tx - sz / 2f).toInt()
                    y = (ty - sz / 2f).toInt()
                }
                wm.addView(dot, lp)
                mainHandler.postDelayed({
                    try { wm.removeView(dot) } catch (_: Exception) {}
                }, 420L)
            } catch (_: Exception) {
            }
        }
    }

    private fun isIdnCardWhitePixel(p: Int): Boolean {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val mx = maxOf(r, g, b)
        val mn = minOf(r, g, b)
        return r >= 200 && g >= 200 && b >= 200 && (mx - mn) <= 35
    }

    // Detects the bright GREEN active Konfirmasi button in IDNPoker Landscape (x=0.33..0.51, y=0.02..0.18)
    // Calibrated on real 1608x720 screenshots: disabled/empty = 0 hits, active 13/13 = 2795 hits!
    private fun findIdnKonfirmasiButtonCenter(bmp: Bitmap): Pair<Float, Float>? {
        val w = bmp.width
        val h = bmp.height
        if (w <= h || w < 360 || h < 200) return null
        val x0 = (w * 0.33f).toInt().coerceIn(0, w - 1)
        val x1 = (w * 0.51f).toInt().coerceIn(x0, w - 1)
        val y0 = (h * 0.02f).toInt().coerceIn(0, h - 1)
        val y1 = (h * 0.18f).toInt().coerceIn(y0, h - 1)
        var sumX = 0L
        var sumY = 0L
        var hits = 0
        var y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (g >= 120 && g - r >= 25 && g - b >= 45) {
                    sumX += x
                    sumY += y
                    hits += 1
                }
                x += 2
            }
            y += 2
        }
        return if (hits >= 150) {
            (sumX.toFloat() / hits.toFloat()) to (sumY.toFloat() / hits.toFloat())
        } else null
    }

    // Checks whether bottom[0] (x=0.345..0.415, y=0.52..0.70) has received a white card face
    // Calibrated: empty = 0.000, filled = 0.395
    private fun isIdnLandscapeArrangeOpen(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= h || w < 360 || h < 200) return false
        var rg = 0
        var rt = 0
        val rx0 = (w * 0.50f).toInt().coerceIn(0, w - 1)
        val rx1 = (w * 0.66f).toInt().coerceIn(rx0, w - 1)
        val ry0 = (h * 0.03f).toInt().coerceIn(0, h - 1)
        val ry1 = (h * 0.14f).toInt().coerceIn(ry0, h - 1)
        var y = ry0
        while (y <= ry1) {
            var x = rx0
            while (x <= rx1) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                rt += 1
                if (r >= 85 && g >= 85 && b >= 85 && (maxOf(r, g, b) - minOf(r, g, b)) <= 28) rg += 1
                x += 3
            }
            y += 3
        }
        return rt > 0 && (rg.toFloat() / rt.toFloat()) >= 0.35f
    }

    // Detects the bright gold/amber NATURAL special-hand button in IDNPoker Landscape
    // Calibrated on real 1280x576 No Broadway screenshot:
    // resetFrac=0.728, feltFrac=0.000, goldHits=490, amberHits=558, darkAbove=1.000, center=(0.743, 0.594)
    private fun findIdnNaturalButtonCenter(bmp: Bitmap): Pair<Float, Float>? {
        val w = bmp.width
        val h = bmp.height
        if (w <= h || w < 360 || h < 200) return null

        // 1. Verify arranging modal is open (grey Reset button visible)
        if (!isIdnLandscapeArrangeOpen(bmp)) return null

        // 2. Ensure NOT on bright live showdown table felt
        var ft = 0
        var fn = 0
        val fBoxes = arrayOf(
            floatArrayOf(0.34f, 0.25f, 0.43f, 0.42f),
            floatArrayOf(0.57f, 0.25f, 0.66f, 0.42f)
        )
        for (fb in fBoxes) {
            val fx0 = (w * fb[0]).toInt().coerceIn(0, w - 1)
            val fx1 = (w * fb[2]).toInt().coerceIn(fx0, w - 1)
            val fy0 = (h * fb[1]).toInt().coerceIn(0, h - 1)
            val fy1 = (h * fb[3]).toInt().coerceIn(fy0, h - 1)
            var fy = fy0
            while (fy <= fy1) {
                var fx = fx0
                while (fx <= fx1) {
                    val p = bmp.getPixel(fx, fy)
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    fn += 1
                    if (g >= 95 && b >= 75 && g > r + 25 && b > r + 15) ft += 1
                    fx += 6
                }
                fy += 6
            }
        }
        if (fn > 0 && (ft.toFloat() / fn.toFloat()) > 0.15f) return null

        // 3. Locate upper bright gold bar of the NATURAL button
        val gx0 = (w * 0.66f).toInt().coerceIn(0, w - 1)
        val gx1 = (w * 0.85f).toInt().coerceIn(gx0, w - 1)
        val gy0 = (h * 0.50f).toInt().coerceIn(0, h - 1)
        val gy1 = (h * 0.66f).toInt().coerceIn(gy0, h - 1)
        var gHits = 0
        var gMinX = w
        var gMaxX = 0
        var gMinY = h
        var gMaxY = 0
        var gy = gy0
        while (gy <= gy1) {
            var gx = gx0
            while (gx <= gx1) {
                val p = bmp.getPixel(gx, gy)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (r >= 185 && g >= 150 && b <= 110 && (r - b) >= 80 && (g - b) >= 55) {
                    gHits += 1
                    if (gx < gMinX) gMinX = gx
                    if (gx > gMaxX) gMaxX = gx
                    if (gy < gMinY) gMinY = gy
                    if (gy > gMaxY) gMaxY = gy
                }
                gx += 2
            }
            gy += 2
        }
        val scale = (w.toFloat() / 1280f) * (h.toFloat() / 576f)
        val minGoldHits = (180f * scale).toInt().coerceAtLeast(80)
        if (gHits < minGoldHits || gMaxX <= gMinX || gMaxY < gMinY) return null

        // 4. Verify darker amber lower half directly beneath gold bar
        var aHits = 0
        var aMaxY = gMaxY
        val ay0 = gMaxY
        val ay1 = (gMaxY + (h * 0.085f).toInt()).coerceAtMost(h - 1)
        var ay = ay0
        while (ay <= ay1) {
            var ax = gMinX
            while (ax <= gMaxX) {
                val p = bmp.getPixel(ax, ay)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                if (r >= 100 && g >= 80 && b <= 80 && (r - b) >= 40 && (g - b) >= 30) {
                    aHits += 1
                    if (ay > aMaxY) aMaxY = ay
                }
                ax += 2
            }
            ay += 2
        }
        val minAmberHits = (140f * scale).toInt().coerceAtLeast(60)
        if (aHits < minAmberHits) return null

        // 5. Verify dark separation gap directly above button & sane button dimensions
        var dk = 0
        var dkt = 0
        val dy0 = (gMinY - (h * 0.040f).toInt()).coerceAtLeast(0)
        val dy1 = (gMinY - (h * 0.008f).toInt()).coerceAtLeast(dy0)
        var dy = dy0
        while (dy <= dy1) {
            var dx = gMinX
            while (dx <= gMaxX) {
                val p = bmp.getPixel(dx, dy)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                dkt += 1
                if (maxOf(r, g, b) < 75) dk += 1
                dx += 4
            }
            dy += 2
        }
        if (dkt == 0 || (dk.toFloat() / dkt.toFloat()) < 0.60f) return null

        val bw = (gMaxX - gMinX).toFloat() / w.toFloat()
        val bh = (aMaxY - gMinY).toFloat() / h.toFloat()
        if (bw < 0.055f || bw > 0.145f || bh < 0.045f || bh > 0.130f) return null

        return ((gMinX + gMaxX) * 0.5f) to ((gMinY + aMaxY) * 0.5f)
    }

    private fun maybeDetectAndTapNatural(bmp: Bitmap): Boolean {
        if (slot == "induk" || isPausedByUser || !autoSusunEnabled || !CapsaAutoTapService.isReady()) {
            naturalSeenStreak = 0
            return false
        }
        val now = System.currentTimeMillis()
        if (isAutoArranging.get() || now - lastNaturalTapAt < 3500L) return false
        val pt = findIdnNaturalButtonCenter(bmp)
        if (pt == null) {
            naturalSeenStreak = 0
            return false
        }
        naturalSeenStreak += 1
        if (naturalSeenStreak < 2) return true
        naturalSeenStreak = 0
        if (!isAutoArranging.compareAndSet(false, true)) return false
        lastNaturalTapAt = now
        val expectedGen = roundGeneration.get()
        val srcW = bmp.width.coerceAtLeast(1)
        val srcH = bmp.height.coerceAtLeast(1)
        val (nx, ny) = toScreenTapPoint(pt.first.toInt(), pt.second.toInt(), srcW, srcH)
        autoSusunExecutor.execute {
            try {
                mainHandler.post { removeStrategyPanelImmediate() }
                updateFloatingCoin(lastCardsCount)
                showTapDot(nx, ny, "#FACC15")
                CapsaAutoTapService.tap(nx, ny, durationMs = 120L)
                Thread.sleep(450L)
                if (roundGeneration.get() == expectedGen && !isPausedByUser && CapsaAutoTapService.isReady()) {
                    val chk = acquireFrameOrCached(useCacheIfEmpty = false)
                    if (chk != null) {
                        val again = findIdnNaturalButtonCenter(chk)
                        val cw = chk.width.coerceAtLeast(1)
                        val ch = chk.height.coerceAtLeast(1)
                        chk.recycle()
                        if (again != null) {
                            val (rx, ry) = toScreenTapPoint(again.first.toInt(), again.second.toInt(), cw, ch)
                            showTapDot(rx, ry, "#FACC15")
                            CapsaAutoTapService.tap(rx, ry, durationMs = 120L)
                        }
                    }
                }
                lastAutoSusunDone = true
                lastAutoSusunKey = "natural:$expectedGen"
                lastArrangedSeriHandKey = "natural:$expectedGen"
                lastAutoSusunStatus = "Kartu Spesial! Tombol NATURAL ditekan"
                mainHandler.post {
                    updateStatus("Kartu Spesial terdeteksi → Tombol NATURAL ditekan otomatis!")
                }
            } catch (_: Exception) {
            } finally {
                isAutoArranging.set(false)
                updateFloatingCoin(lastCardsCount)
            }
        }
        return true
    }

    private fun isIdnFirstSlotFilled(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= h || w < 360 || h < 200) return false
        val x0 = (w * 0.345f).toInt().coerceIn(0, w - 1)
        val x1 = (w * 0.415f).toInt().coerceIn(x0, w - 1)
        val y0 = (h * 0.52f).toInt().coerceIn(0, h - 1)
        val y1 = (h * 0.70f).toInt().coerceIn(y0, h - 1)
        var wc = 0
        var tot = 0
        var y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                if (isIdnCardWhitePixel(bmp.getPixel(x, y))) wc += 1
                tot += 1
                x += 2
            }
            y += 2
        }
        return tot > 0 && (wc.toFloat() / tot.toFloat()) >= 0.20f
    }

    private fun cardWhiteFracNear(bmp: Bitmap, bmpX: Float, bmpY: Float): Float {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return 0f
        val hw = (w * 0.015f).toInt().coerceAtLeast(6)
        val hh = (h * 0.035f).toInt().coerceAtLeast(6)
        val x0 = (bmpX.toInt() - hw).coerceIn(0, w - 1)
        val x1 = (bmpX.toInt() + hw).coerceIn(x0, w - 1)
        val y0 = (bmpY.toInt() - hh).coerceIn(0, h - 1)
        val y1 = (bmpY.toInt() + hh).coerceIn(y0, h - 1)
        var wc = 0
        var tot = 0
        var y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                if (isIdnCardWhitePixel(bmp.getPixel(x, y))) wc += 1
                tot += 1
                x += 2
            }
            y += 2
        }
        return if (tot > 0) wc.toFloat() / tot.toFloat() else 0f
    }

    // Detects 1..12 remaining cards in the IDNPoker landscape bottom strip (y=0.79..0.94, x=0.10..0.90)
    // Strictly below the arranged 3-5-5 bottom row (y<=0.70), so zero false hits on placed cards!
    private fun detectLeftoverIdnLandscapeCardCenters(bmp: Bitmap): List<Pair<Float, Float>> {
        val w = bmp.width
        val h = bmp.height
        if (w <= h || w < 360 || h < 200) return emptyList()
        val x0 = (w * 0.06f).toInt().coerceIn(0, w - 1)
        val x1 = (w * 0.94f).toInt().coerceIn(x0, w - 1)
        val y0 = (h * 0.76f).toInt().coerceIn(0, h - 1)
        val y1 = (h * 0.96f).toInt().coerceIn(y0, h - 1)
        val bandH = (y1 - y0 + 1).coerceAtLeast(1)
        val minColWhite = (bandH * 0.24f).toInt().coerceAtLeast(5)
        val minSegW = (w * 0.025f).toInt().coerceAtLeast(12)
        val maxGap = (w * 0.006f).toInt().coerceAtLeast(3)

        val colWhite = IntArray(x1 - x0 + 1)
        for (x in x0..x1) {
            var c = 0
            var y = y0
            while (y <= y1) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val mx = maxOf(r, g, b)
                val mn = minOf(r, g, b)
                if (r >= 170 && g >= 170 && b >= 170 && (mx - mn) <= 45) c += 1
                y += 2
            }
            colWhite[x - x0] = c * 2
        }

        val out = mutableListOf<Pair<Float, Float>>()
        var inSeg = false
        var sx = 0
        var gap = 0
        fun flushSeg(ex: Int) {
            val sw = ex - sx + 1
            if (sw < minSegW) return
            val gx0 = x0 + sx
            val gx1 = x0 + ex
            val cy = (y0 + y1) * 0.5f
            val splitThreshold = (w * 0.072f).toInt().coerceAtLeast(36)
            if (sw > splitThreshold) {
                val estCardW = (w * 0.056f).coerceAtLeast(24f)
                val n = Math.round(sw.toFloat() / estCardW).coerceIn(2, 13)
                for (k in 0 until n) {
                    out.add((gx0 + (k + 0.5f) * sw.toFloat() / n.toFloat()) to cy)
                }
            } else {
                out.add(((gx0 + gx1) * 0.5f) to cy)
            }
        }
        for (i in colWhite.indices) {
            if (colWhite[i] >= minColWhite) {
                if (!inSeg) { inSeg = true; sx = i }
                gap = 0
            } else if (inSeg) {
                gap += 1
                if (gap > maxGap) { flushSeg(i - gap); inSeg = false }
            }
        }
        if (inSeg) flushSeg(colWhite.size - 1)
        return out
    }

    private fun runAutoSusunSequence(
        bottom: List<String>,
        middle: List<String>,
        top: List<String>,
        autoKey: String,
        manualTrigger: Boolean,
        isSeriPlan: Boolean = false
    ): Boolean {
        if (bottom.size != 5 || middle.size != 5 || top.size != 3) return false
        if (!CapsaAutoTapService.isReady()) {
            lastAutoSusunStatus = "Aksesibilitas Auto-Susun belum aktif"
            return false
        }
        if (!isAutoArranging.compareAndSet(false, true)) return false
        val expectedGen = roundGeneration.get()
        updateFloatingCoin(lastCardsCount)

        try {
            if (!manualTrigger) {
                Thread.sleep(240L)
            } else {
                Thread.sleep(100L)
            }
            if (roundGeneration.get() != expectedGen || isPausedByUser) return false

            syncDisplayRotationSize()
            // Always hide the floating strategy panel BEFORE capturing so it NEVER blocks the bottom 13-card strip!
            val hadPanelOpen = (strategyPanelView != null)
            if (hadPanelOpen) {
                mainHandler.post { removeStrategyPanelImmediate() }
                Thread.sleep(230L)
            }
            val liveScreenPts = HashMap<String, Pair<Float, Float>>(13)
            val liveBmpPts = HashMap<String, Pair<Float, Float>>(13)
            var liveStripCount = 0
            var liveBmpW = 1
            var liveBmpH = 1
            var sawArrangeModal = false

            for (attempt in 0..1) {
                if (roundGeneration.get() != expectedGen || isPausedByUser) return false
                val liveBmp = acquireFrameOrCached(useCacheIfEmpty = (!hadPanelOpen && attempt == 0))
                if (liveBmp == null) {
                    if (attempt == 0) Thread.sleep(200L)
                    continue
                }
                liveBmpW = liveBmp.width.coerceAtLeast(1)
                liveBmpH = liveBmp.height.coerceAtLeast(1)
                sawArrangeModal = sawArrangeModal || isIdnLandscapeArrangeOpen(liveBmp)
                val natPt = findIdnNaturalButtonCenter(liveBmp)
                if (natPt != null) {
                    val (nx, ny) = toScreenTapPoint(natPt.first.toInt(), natPt.second.toInt(), liveBmpW, liveBmpH)
                    liveBmp.recycle()
                    lastNaturalTapAt = System.currentTimeMillis()
                    mainHandler.post { removeStrategyPanelImmediate() }
                    showTapDot(nx, ny, "#FACC15")
                    CapsaAutoTapService.tap(nx, ny, durationMs = 120L)
                    Thread.sleep(450L)
                    if (roundGeneration.get() == expectedGen && !isPausedByUser && CapsaAutoTapService.isReady()) {
                        val chk = acquireFrameOrCached(useCacheIfEmpty = false)
                        if (chk != null) {
                            val again = findIdnNaturalButtonCenter(chk)
                            val cw = chk.width.coerceAtLeast(1)
                            val ch = chk.height.coerceAtLeast(1)
                            chk.recycle()
                            if (again != null) {
                                val (rx, ry) = toScreenTapPoint(again.first.toInt(), again.second.toInt(), cw, ch)
                                showTapDot(rx, ry, "#FACC15")
                                CapsaAutoTapService.tap(rx, ry, durationMs = 120L)
                            }
                        }
                    }
                    lastAutoSusunKey = autoKey
                    lastAutoSusunDone = true
                    lastAutoSusunStatus = "Kartu Spesial! Tombol NATURAL ditekan"
                    mainHandler.post {
                        updateStatus("Kartu Spesial terdeteksi → Tombol NATURAL ditekan otomatis!")
                    }
                    return true
                }
                liveScreenPts.clear()
                liveBmpPts.clear()
                try {
                    val (liveRes, usedDeg) = LocalCardReader.recognizeStripWithRectsRotationHint(
                        liveBmp,
                        platform,
                        13,
                        preferredRotationDeg,
                        allowFallbackRotations = !rotationLocked
                    )
                    liveStripCount = liveRes.cards.size
                    if (liveRes.cards.size >= 9) {
                        preferredRotationDeg = usedDeg
                        rotationLocked = true
                    }
                    for ((code, rect) in liveRes.cardRects) {
                        liveScreenPts[code] = toScreenTapPoint(
                            rect.centerX(),
                            rect.centerY(),
                            liveRes.bmpW,
                            liveRes.bmpH
                        )
                        liveBmpPts[code] = (rect.exactCenterX() * liveBmpW.toFloat() / max(1, liveRes.bmpW).toFloat()) to
                            (rect.exactCenterY() * liveBmpH.toFloat() / max(1, liveRes.bmpH).toFloat())
                    }
                } finally {
                    liveBmp.recycle()
                }
                if (liveStripCount >= 10) break
                if (attempt == 0) Thread.sleep(220L)
            }

            if (liveStripCount < 10) {
                if (!manualTrigger && liveStripCount == 0 && (lastAutoSusunDone || !sawArrangeModal)) {
                    if (lastAutoSusunStatus.isEmpty() || lastAutoSusunStatus.startsWith("Dilewati:")) {
                        lastAutoSusunStatus = "Sudah disusun / menunggu ronde baru"
                    }
                    return false
                }
                lastAutoSusunStatus = if (manualTrigger) {
                    "Pastikan 13 kartu masih di strip bawah (tekan Reset di meja dulu)"
                } else {
                    "Dilewati: kartu bawah tinggal $liveStripCount/13"
                }
                mainHandler.post {
                    updateStatus(lastAutoSusunStatus)
                    if (manualTrigger) {
                        Toast.makeText(this, lastAutoSusunStatus, Toast.LENGTH_LONG).show()
                    }
                }
                return false
            }

            val cachedPts = if (lastScannedPtsHandKey == (bottom + middle + top).sorted().joinToString(",")) {
                lastScannedCardScreenPts
            } else {
                emptyMap()
            }
            val tapOrder = bottom + middle + top
            val resolvedPts = ArrayList<Pair<Float, Float>>(13)
            val missingCodes = ArrayList<String>()
            for (code in tapOrder) {
                val pt = liveScreenPts[code] ?: cachedPts[code]
                if (pt != null) {
                    resolvedPts.add(pt)
                } else {
                    missingCodes.add(code)
                }
            }

            if (resolvedPts.size != 13) {
                lastAutoSusunStatus = "Koordinat kurang (${resolvedPts.size}/13 · kurang ${missingCodes.joinToString(",")})"
                mainHandler.post {
                    updateStatus(lastAutoSusunStatus)
                    if (manualTrigger) {
                        Toast.makeText(this, lastAutoSusunStatus, Toast.LENGTH_LONG).show()
                    }
                }
                return false
            }

            // Hide floating panel so nothing obstructs bottom strip or 13-slot board while tapping
            mainHandler.post { removeStrategyPanelImmediate() }
            Thread.sleep(90L)

            val isLandscape = realDisplayW > realDisplayH
            val tapDurMs = if (isLandscape) 125L else 95L
            val delayMs = susunTapDelayMs.coerceIn(if (isLandscape) 235L else 110L, 600L)
            val firstBmpPt = liveBmpPts[tapOrder[0]]
            val label = if (isSeriPlan) "ANTI-BUST" else "LAWAN"

            for (idx in resolvedPts.indices) {
                if (roundGeneration.get() != expectedGen || isPausedByUser || !CapsaAutoTapService.isReady()) {
                    lastAutoSusunStatus = "Auto-Susun dihentikan di kartu #${idx + 1}"
                    return false
                }
                val (tx, ty) = resolvedPts[idx]
                val dotColor = when {
                    idx < 5 -> "#FACC15"
                    idx < 10 -> "#38BDF8"
                    else -> "#34D399"
                }
                showTapDot(tx, ty, dotColor)
                CapsaAutoTapService.tap(tx, ty, durationMs = tapDurMs)

                // First-tap verification gate in IDNPoker Landscape (prevents swallowed 1st tap shifting all 12 cards!)
                if (idx == 0 && isLandscape) {
                    for (verifyTry in 0..2) {
                        Thread.sleep(320L)
                        val vBmp = acquireFrameOrCached(useCacheIfEmpty = false) ?: break
                        val slotFilled = isIdnFirstSlotFilled(vBmp)
                        val konfVisible = findIdnKonfirmasiButtonCenter(vBmp) != null
                        val stillWhite = if (firstBmpPt != null) {
                            cardWhiteFracNear(
                                vBmp,
                                firstBmpPt.first * (vBmp.width.toFloat() / liveBmpW.toFloat()),
                                firstBmpPt.second * (vBmp.height.toFloat() / liveBmpH.toFloat())
                            )
                        } else 0f
                        vBmp.recycle()
                        if (slotFilled || konfVisible || stillWhite < 0.35f) break
                        if (verifyTry < 2 && roundGeneration.get() == expectedGen && !isPausedByUser && CapsaAutoTapService.isReady()) {
                            CapsaAutoTapService.tap(tx, ty, durationMs = tapDurMs)
                        }
                    }
                } else if (idx < resolvedPts.size - 1) {
                    Thread.sleep(delayMs)
                }
            }

            // Landscape leftover-card recovery (up to 6 passes): catches stuck cards until Konfirmasi lights up GREEN!
            var konfReady = false
            if (isLandscape) {
                for (recPass in 0..5) {
                    Thread.sleep(if (recPass == 0) 460L else 420L)
                    if (roundGeneration.get() != expectedGen || isPausedByUser || !CapsaAutoTapService.isReady()) break
                    val recBmp = acquireFrameOrCached(useCacheIfEmpty = false) ?: continue
                    val recW = recBmp.width.coerceAtLeast(1)
                    val recH = recBmp.height.coerceAtLeast(1)
                    val kCenter = findIdnKonfirmasiButtonCenter(recBmp)
                    val leftovers = detectLeftoverIdnLandscapeCardCenters(recBmp)
                    recBmp.recycle()
                    if (kCenter != null && leftovers.isEmpty()) {
                        konfReady = true
                        break
                    }
                    if (recPass == 5) {
                        break
                    }
                    if (leftovers.isEmpty() || leftovers.size >= 13) continue
                    lastAutoSusunStatus = "Merapikan ${leftovers.size} kartu sisa ($label)..."
                    mainHandler.post { updateStatus(lastAutoSusunStatus) }
                    for ((rx, ry) in leftovers) {
                        if (roundGeneration.get() != expectedGen || isPausedByUser || !CapsaAutoTapService.isReady()) return false
                        val (sx, sy) = toScreenTapPoint(rx.toInt(), ry.toInt(), recW, recH)
                        showTapDot(sx, sy, "#F472B6")
                        CapsaAutoTapService.tap(sx, sy, durationMs = tapDurMs)
                        Thread.sleep(maxOf(delayMs, 240L))
                    }
                }
            }

            lastAutoSusunKey = autoKey
            lastAutoSusunDone = true

            // BOTH ANTI-BUST and LAWAN modes (v3.12): hold active GREEN Konfirmasi until IDNPoker 45s stopwatch reaches the custom target configured on HP Induk!
            // Re-reads targetKonfSecP1/P2/P3 live every tick so changing seconds on HP Induk takes effect immediately.
            val expectedTableMode = if (isSeriPlan) "seri" else "lawan"
            fun currentTargetSec(): Int = when (slot.lowercase()) {
                "p1" -> targetKonfSecP1
                "p2" -> targetKonfSecP2
                else -> targetKonfSecP3
            }.coerceIn(2, 35)
            // Clamp roundFirstSeenAt so a stale timestamp from the previous round can NEVER trigger an instant Konfirmasi tap!
            val nowStart = System.currentTimeMillis()
            val startRefMs = if (roundFirstSeenAt in (nowStart - 20000L)..nowStart) roundFirstSeenAt else nowStart
            val holdStartedAt = nowStart
            var lowSecStreak = 0
            var konfGoneStreak = 0
            var lastSeenKonf = konfReady
            var lastValidSec: Int? = null
            var lastValidSecAt = 0L
            var monotonicSteps = 0

            val initTarget = currentTargetSec()
            val initFallbackMs = (45 - initTarget).coerceIn(10, 42) * 1000L
            seriHoldRemainingSec = ((initFallbackMs - (nowStart - startRefMs)) / 1000L).toInt().coerceAtLeast(1)
            updateFloatingCoin(lastCardsCount)

            while (roundGeneration.get() == expectedGen && !isPausedByUser && tableMode == expectedTableMode && CapsaAutoTapService.isReady()) {
                val targetSecLeft = currentTargetSec()
                val fallbackElapsedMs = (45 - targetSecLeft).coerceIn(10, 42) * 1000L
                val minHoldElapsedMs = (fallbackElapsedMs - 6000L).coerceAtLeast(6000L)
                val maxHoldCapMs = (fallbackElapsedMs + 2000L).coerceIn(12000L, 43000L)
                val now = System.currentTimeMillis()
                val elapsedRound = now - startRefMs
                val elapsedHold = now - holdStartedAt
                if (elapsedRound >= fallbackElapsedMs || elapsedHold >= maxHoldCapMs) break

                val tBmp = acquireFrameOrCached(useCacheIfEmpty = false)
                if (tBmp != null) {
                    val kNow = findIdnKonfirmasiButtonCenter(tBmp)
                    val secRaw = try {
                        LocalCardReader.readIdnCountdownSeconds(tBmp)
                    } finally {
                        tBmp.recycle()
                    }
                    lastSeenKonf = kNow != null
                    if (kNow == null) {
                        konfGoneStreak += 1
                        if (elapsedHold >= 5000L && konfGoneStreak >= 5) {
                            lastAutoSusunStatus = "Ronde sudah berjalan ($label)"
                            return true
                        }
                    } else {
                        konfGoneStreak = 0
                    }

                    // Validate stopwatch reading monotonically (rejects clipped digits like "35" -> "3" or "5")
                    var acceptedSec: Int? = null
                    if (secRaw != null) {
                        val prevSec = lastValidSec
                        if (prevSec == null) {
                            if (secRaw >= 15 || elapsedRound >= minHoldElapsedMs) {
                                acceptedSec = secRaw
                                lastValidSec = secRaw
                                lastValidSecAt = now
                                monotonicSteps = 1
                            }
                        } else {
                            val dtSec = ((now - lastValidSecAt) / 1000L).toInt().coerceAtLeast(0)
                            val drop = prevSec - secRaw
                            if (drop in 0..(dtSec + 3)) {
                                acceptedSec = secRaw
                                if (drop >= 1) monotonicSteps += 1
                                lastValidSec = secRaw
                                lastValidSecAt = now
                            } else {
                                lowSecStreak = 0
                            }
                        }
                    }

                    if (acceptedSec != null) {
                        seriHoldRemainingSec = acceptedSec
                        val secTxt = "${acceptedSec}d"
                        lastAutoSusunStatus = "Tahan Konfirmasi ($label) · sisa $secTxt (target <= ${targetSecLeft}d)"
                        updateFloatingCoin(lastCardsCount)
                        mainHandler.post {
                            updateStatus("Kartu rapi! Tahan Konfirmasi (${slot.uppercase()}) · sisa $secTxt (target ${targetSecLeft}d)")
                        }
                        val allowOcrBreak = elapsedRound >= minHoldElapsedMs || (monotonicSteps >= 4 && acceptedSec <= targetSecLeft)
                        if (acceptedSec <= targetSecLeft && allowOcrBreak) {
                            lowSecStreak += 1
                            if (lowSecStreak >= 2) break
                        } else if (acceptedSec > targetSecLeft) {
                            lowSecStreak = 0
                        }
                    } else {
                        val estLeft = ((fallbackElapsedMs - elapsedRound) / 1000L).toInt().coerceAtLeast(0)
                        seriHoldRemainingSec = estLeft
                        lastAutoSusunStatus = "Tahan Konfirmasi ($label) · jeda ${estLeft}d (target ${targetSecLeft}d)"
                        updateFloatingCoin(lastCardsCount)
                    }
                } else {
                    val estLeft = ((fallbackElapsedMs - elapsedRound) / 1000L).toInt().coerceAtLeast(0)
                    seriHoldRemainingSec = estLeft
                    updateFloatingCoin(lastCardsCount)
                }
                Thread.sleep(650L)
            }

            seriHoldRemainingSec = -1
            if (tableMode != expectedTableMode) {
                lastAutoSusunStatus = "Mode berubah — Konfirmasi otomatis dibatalkan (cek manual)"
                mainHandler.post {
                    updateStatus(lastAutoSusunStatus)
                    Toast.makeText(this, "Mode berubah — cek Konfirmasi manual!", Toast.LENGTH_SHORT).show()
                }
                return true
            }
            if (roundGeneration.get() != expectedGen || isPausedByUser || !CapsaAutoTapService.isReady()) return true

            val chkBmp = acquireFrameOrCached(useCacheIfEmpty = false)
            val finalKonf = if (chkBmp != null) {
                val fw = chkBmp.width.coerceAtLeast(1)
                val fh = chkBmp.height.coerceAtLeast(1)
                val kc = findIdnKonfirmasiButtonCenter(chkBmp)
                val leftovers = if (isLandscape) detectLeftoverIdnLandscapeCardCenters(chkBmp) else emptyList()
                chkBmp.recycle()
                if (kc != null && leftovers.isEmpty()) toScreenTapPoint(kc.first.toInt(), kc.second.toInt(), fw, fh) else null
            } else if (lastSeenKonf && isLandscape) {
                (realDisplayW * 0.423f) to (realDisplayH * 0.090f)
            } else null

            if (finalKonf != null) {
                showTapDot(finalKonf.first, finalKonf.second, "#22C55E")
                CapsaAutoTapService.tap(finalKonf.first, finalKonf.second, durationMs = 115L)
                val extra = if (lastSeriResultSummary.isNotEmpty()) " · $lastSeriResultSummary" else ""
                lastAutoSusunStatus = "Selesai Konfirmasi ($label)$extra"
                mainHandler.post {
                    updateStatus("Siap! Konfirmasi ditekan ($label)$extra")
                }
            } else {
                lastAutoSusunStatus = "13 kartu ter-tap ($label) — cek tombol Konfirmasi hijau"
                mainHandler.post { updateStatus(lastAutoSusunStatus) }
            }
            return true
        } catch (e: Exception) {
            lastAutoSusunStatus = "Gagal Auto-Susun: ${e.message ?: "Error"}"
            return false
        } finally {
            seriHoldRemainingSec = -1
            isAutoArranging.set(false)
            updateFloatingCoin(lastCardsCount)
        }
    }

    private fun syncDisplayRotationSize() {
        val (sw, sh, dpi) = getRealScreenTriple()
        if (sw == lastDisplayW && sh == lastDisplayH) return
        val vd = virtualDisplay ?: return
        synchronized(captureLock) {
            val (w, h) = computeScaledSize()
            capWidth = w
            capHeight = h
            val oldReader = imageReader
            val newReader = ImageReader.newInstance(capWidth, capHeight, PixelFormat.RGBA_8888, 2)
            imageReader = newReader
            vd.setSurface(newReader.surface)
            vd.resize(capWidth, capHeight, dpi)
            oldReader?.close()
            prevThumb = null
            preferredRotationDeg = 0
            rotationLocked = false
            lastAltRotTryAt = 0L
        }
        mainHandler.postDelayed({
            if (!isScanning.get() && !isPausedByUser) captureAndSendFrame(force = false)
        }, 400L)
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
            getRealDisplayMetrics().densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler
        )

        worker.execute { LocalCardReader.warmUp() }
        startPolling()
        startRoomTriggerLoop()
    }

    private fun startRoomTriggerLoop() {
        triggerPollingActive = true
        lastKnownScanSeq = -1
        lastKnownResetSeq = -1
        lastKnownIndukSeq = -1
        lastKnownStrategyRev = ""
        triggerExecutor.execute {
            while (triggerPollingActive && !Thread.currentThread().isInterrupted) {
                try {
                    val conn = (URL("$baseUrl/api/room/$roomCode/poll").openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        val cookie = CookieManager.getInstance().getCookie(baseUrl)
                        if (!cookie.isNullOrBlank()) {
                            setRequestProperty("Cookie", cookie)
                        }
                        instanceFollowRedirects = false
                        connectTimeout = 4000
                        readTimeout = 4000
                    }
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val txt = conn.inputStream.bufferedReader().use { it.readText() }
                        val obj = JSONObject(txt)
                        val sSeq = obj.optInt("scanSeq", 0)
                        val rSeq = obj.optInt("resetSeq", 0)
                        val iSeq = obj.optInt("indukSeq", 0)
                        val sRev = obj.optString("strategyRev", "")
                        if (lastKnownResetSeq == -1) {
                            lastKnownResetSeq = rSeq
                        } else if (rSeq != lastKnownResetSeq) {
                            lastKnownResetSeq = rSeq
                            lastKnownIndukSeq = iSeq
                            lastKnownStrategyRev = sRev
                            currentKingSlot = ""
                            latestStrategyJson = null
                            lastAutoSusunKey = ""
                            lastAutoSusunDone = false
                            lastAutoSusunStatus = ""
                            lastArrangedSeriHandKey = ""
                            seriFailCount = 0
                            seriWaitFor3StartedAt = 0L
                            seriSyncStartedAt = 0L
                            lastSeriExactZero = false
                            lastSeriFullCount = 0
                            lastScannedCardScreenPts = emptyMap()
                            lastScannedPtsHandKey = ""
                            roundGeneration.incrementAndGet()
                            roundLocked = false
                            roundFirstSeenAt = 0L
                            lastRoundFirstSeenHandKey = ""
                            seriHoldRemainingSec = -1
                            rotationLocked = false
                            emptyScanStreak = 0
                            noCardsStreak = 0
                            lastSentSignature = ""
                            lastCardsCount = 0
                            lastStripReadCount = 0
                            lastSyncedFullCards = emptyList()
                            pendingRetryCards = null
                            prevThumb = null
                            updateFloatingCoin(0)
                            mainHandler.post {
                                removeStrategyPanelImmediate()
                                updateStatus("Meja di-reset, siap ronde baru ($slot)")
                            }
                        }
                        if (lastKnownIndukSeq == -1) {
                            lastKnownIndukSeq = iSeq
                            lastKnownStrategyRev = sRev
                            if (iSeq > 0) {
                                fetchAndShowStrategy(openPanel = lastCardsCount >= 13, onlyIfInduk = true)
                            }
                        } else if (iSeq > 0 && (iSeq != lastKnownIndukSeq || (lastCardsCount >= 13 && sRev.isNotEmpty() && sRev != lastKnownStrategyRev))) {
                            lastKnownIndukSeq = iSeq
                            lastKnownStrategyRev = sRev
                            fetchAndShowStrategy(openPanel = !lastAutoSusunDone, onlyIfInduk = true)
                        } else if (iSeq == 0 && lastKnownIndukSeq > 0) {
                            lastKnownIndukSeq = 0
                            lastKnownStrategyRev = sRev
                            currentKingSlot = ""
                            latestStrategyJson = null
                            lastAutoSusunKey = ""
                            lastAutoSusunDone = false
                            lastAutoSusunStatus = ""
                            updateFloatingCoin(lastCardsCount)
                            mainHandler.post { removeStrategyPanelImmediate() }
                        }
                        if (lastKnownScanSeq == -1) {
                            lastKnownScanSeq = sSeq
                        } else if (sSeq != lastKnownScanSeq) {
                            lastKnownScanSeq = sSeq
                            mainHandler.post {
                                if (!isPausedByUser) {
                                    captureAndSendFrame(force = true, manualTap = false)
                                }
                            }
                        }
                        val slotCountsObj = obj.optJSONObject("slotCounts")
                        val myServerCount = slotCountsObj?.optInt(slot, -1) ?: -1
                        if (myServerCount == 0 && roundLocked && lastSyncedFullCards.size == 13 && pendingRetryCards == null && !isPausedByUser && rSeq == lastKnownResetSeq) {
                            val nowHeal = System.currentTimeMillis()
                            if (serverSlotEmptySinceAt == 0L) {
                                serverSlotEmptySinceAt = nowHeal
                            } else if (nowHeal - serverSlotEmptySinceAt >= 2000L && nowHeal - lastSelfHealPushAt >= 3000L) {
                                lastSelfHealPushAt = nowHeal
                                val healCards = lastSyncedFullCards
                                val healGen = roundGeneration.get()
                                seriIoExecutor.execute {
                                    try {
                                        if (healGen == roundGeneration.get() && roundLocked) {
                                            pushCardsToRoom(healCards, keepFull = true)
                                            serverSlotEmptySinceAt = 0L
                                        }
                                    } catch (_: Exception) {
                                    }
                                }
                            }
                        } else {
                            serverSlotEmptySinceAt = 0L
                        }
                    }
                    conn.disconnect()
                } catch (_: Exception) {
                }
                val nowPoll = System.currentTimeMillis()
                if (nowPoll - lastSeriPollAt >= 450L) {
                    lastSeriPollAt = nowPoll
                    pollIdnSeriRoom()
                }
                try {
                    Thread.sleep(200L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun reportIdnSeriHttpIssue(code: Int, errMsg: String) {
        lastSeriHttpCode = code
        lastSeriHttpErr = errMsg
        val now = System.currentTimeMillis()
        if (now - lastSeriErrToastAt >= 5000L) {
            lastSeriErrToastAt = now
            val msg = when {
                code in 300..399 -> "Server tolak akses (HTTP $code)! Tekan 1. LOGIN atau pakai https://capsa-susun-scanner.ai.studio"
                code > 0 -> "Sinkron Seri IDN gagal (HTTP $code): $errMsg"
                else -> "Sinkron Seri IDN gagal: $errMsg"
            }
            mainHandler.post { updateStatus(msg) }
        }
        updateFloatingCoin(lastCardsCount)
    }

    private fun postIdnSeriMode(mode: String, enableAutoSend: Boolean = false) {
        try {
            val conn = (URL("$baseUrl/api/idn/seri/$roomCode/action").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                val cookie = CookieManager.getInstance().getCookie(baseUrl)
                if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                instanceFollowRedirects = false
                connectTimeout = 2500
                readTimeout = 2500
                doOutput = true
            }
            val body = JSONObject().apply {
                put("type", "mode:set")
                put("mode", mode)
                if (mode == "seri") {
                    put("seriStyle", "antibust")
                } else if (enableAutoSend) {
                    put("enableAutoSend", true)
                }
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
            val code = conn.responseCode
            val respTxt = try {
                (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            } catch (_: Exception) { "" }
            conn.disconnect()
            if (code in 200..299) {
                lastSeriHttpCode = code
                lastSeriHttpErr = ""
                try {
                    val obj = JSONObject(respTxt)
                    val seq = obj.optInt("modeSeq", -1)
                    if (seq >= 0) lastKnownModeSeq = seq
                } catch (_: Exception) {}
            } else {
                reportIdnSeriHttpIssue(code, "mode:set ditolak")
            }
        } catch (e: Exception) {
            reportIdnSeriHttpIssue(0, e.message ?: "koneksi mode gagal")
        }
    }

    private fun postIdnSeriStyle(style: String, activate: Boolean = false) {
        try {
            val conn = (URL("$baseUrl/api/idn/seri/$roomCode/action").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                val cookie = CookieManager.getInstance().getCookie(baseUrl)
                if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                instanceFollowRedirects = false
                connectTimeout = 2500
                readTimeout = 2500
                doOutput = true
            }
            val body = JSONObject().apply {
                put("type", "style:set")
                put("seriStyle", style)
                put("activate", activate)
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
            val code = conn.responseCode
            val respTxt = try {
                (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            } catch (_: Exception) { "" }
            conn.disconnect()
            if (code in 200..299) {
                lastSeriHttpCode = code
                lastSeriHttpErr = ""
                try {
                    val obj = JSONObject(respTxt)
                    val seq = obj.optInt("modeSeq", -1)
                    if (seq >= 0) lastKnownModeSeq = seq
                } catch (_: Exception) {}
            } else {
                reportIdnSeriHttpIssue(code, "style:set ditolak")
            }
        } catch (e: Exception) {
            reportIdnSeriHttpIssue(0, e.message ?: "koneksi style gagal")
        }
    }

    private fun postRoomAction(payload: JSONObject) {
        try {
            val conn = (URL("$baseUrl/api/room/$roomCode/action").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                val cookie = CookieManager.getInstance().getCookie(baseUrl)
                if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                instanceFollowRedirects = false
                connectTimeout = 4500
                readTimeout = 4500
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
            val code = conn.responseCode
            try {
                (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes() }
            } catch (_: Exception) {}
            conn.disconnect()
        } catch (_: Exception) {}
    }

    private fun pollEnemyDetectFromCached() {
        if (!autoEnemyDetectEnabled || slot == "induk" || isPausedByUser || isAutoArranging.get()) return
        val now = System.currentTimeMillis()
        if (now - lastEnemyDetectAt < 250L) return
        val copy = synchronized(captureLock) {
            val c = cachedScreenBmp
            if (c != null && !c.isRecycled) c.copy(Bitmap.Config.ARGB_8888, false) else null
        } ?: return
        try {
            maybeRunAutoEnemyDetect(copy)
            maybeDetectAndTapNatural(copy)
        } finally {
            copy.recycle()
        }
    }

    private fun maybeRunAutoEnemyDetect(bmp: Bitmap) {
        if (!autoEnemyDetectEnabled || slot == "induk") return
        // Skip while the floating strategy panel is open (it covers seats L and T on screen!)
        if (strategyPanelView != null) return
        val now = System.currentTimeMillis()
        if (now - lastEnemyDetectAt < 250L) return
        lastEnemyDetectAt = now

        val res = LocalCardReader.detectIdnEnemyPresence(bmp)
        if (!res.isTableValid) return
        val enemyPresent = res.enemyPresent ?: run {
            // Ignore transient 0/3 or 1/3 frames during dealing/animation without overwriting active seat count
            enemyPresentStreak = 0
            enemyAbsentStreak = 0
            return
        }
        lastDetectedOppCount = res.occupiedCount
        lastEnemyDetectLabel = res.detail

        if (enemyPresent) {
            enemyPresentStreak += 1
            enemyAbsentStreak = 0
            val alreadyLawanKeliling = (tableMode == "lawan" && currentStrategyMode == "keliling")
            if (!alreadyLawanKeliling && enemyPresentStreak >= 2 && !isAutoArranging.get() && now - lastAutoEnemySwitchAt >= 1500L) {
                lastAutoEnemySwitchAt = now
                enemyPresentStreak = 0
                tableMode = "lawan"
                currentStrategyMode = "keliling"
                lastLocalModeChangeAt = now
                if (!lastAutoSusunDone) {
                    lastArrangedSeriHandKey = ""
                    lastAutoSusunKey = ""
                }
                seriFailCount = 0
                lastSeriRetryAt = 0L
                seriWaitFor3StartedAt = 0L
                seriSyncStartedAt = 0L
                seriHoldRemainingSec = -1
                getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit().putString("tableMode", "lawan").apply()
                updateFloatingCoin(lastCardsCount)
                seriIoExecutor.execute {
                    postIdnSeriMode("lawan", enableAutoSend = true)
                    postRoomAction(JSONObject().apply {
                        put("type", "room:setStrategyMode")
                        put("mode", "keliling")
                    })
                    postRoomAction(JSONObject().apply {
                        put("type", "room:setAutoSend")
                        put("autoSend", true)
                    })
                    fetchAndShowStrategy(openPanel = lastCardsCount >= 13 && !lastAutoSusunDone, onlyIfInduk = true)
                }
                mainHandler.post {
                    updateStatus("Musuh masuk (3/3 kursi) → LAWAN + RAJA KELILING + Auto-Kirim ON")
                }
            }
        } else {
            enemyAbsentStreak += 1
            enemyPresentStreak = 0
            val alreadyAntiBust = (tableMode == "seri")
            if (!alreadyAntiBust && enemyAbsentStreak >= 3 && !isAutoArranging.get() && now - lastAutoEnemySwitchAt >= 2000L) {
                lastAutoEnemySwitchAt = now
                enemyAbsentStreak = 0
                tableMode = "seri"
                lastLocalModeChangeAt = now
                if (!lastAutoSusunDone) {
                    lastArrangedSeriHandKey = ""
                    lastAutoSusunKey = ""
                }
                seriFailCount = 0
                lastSeriRetryAt = 0L
                seriWaitFor3StartedAt = 0L
                seriSyncStartedAt = 0L
                seriHoldRemainingSec = -1
                getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit().putString("tableMode", "seri").apply()
                updateFloatingCoin(lastCardsCount)
                seriIoExecutor.execute {
                    postIdnSeriStyle("antibust", activate = true)
                    postRoomAction(JSONObject().apply {
                        put("type", "room:setAutoSend")
                        put("autoSend", false)
                    })
                    postRoomAction(JSONObject().apply {
                        put("type", "induk:clearSusunan")
                    })
                    if (lastSyncedFullCards.size == 13) {
                        pushCardsToIdnSeriRoom(lastSyncedFullCards)
                    }
                }
                mainHandler.post {
                    updateStatus("Tidak ada musuh (2/3 kursi) → Otomatis ANTI-BUST + Auto-Kirim OFF")
                }
            }
        }
    }

    private fun pushCardsToIdnSeriRoom(cards: List<String>) {
        if (cards.size != 13) return
        try {
            val conn = (URL("$baseUrl/api/idn/seri/$roomCode/action").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                val cookie = CookieManager.getInstance().getCookie(baseUrl)
                if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                instanceFollowRedirects = false
                connectTimeout = 4500
                readTimeout = 4500
                doOutput = true
            }
            val body = JSONObject().apply {
                put("type", "slot:set")
                put("slot", slot)
                put("cards", JSONArray(cards))
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
            val code = conn.responseCode
            try { (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes() } } catch (_: Exception) {}
            conn.disconnect()
            if (code in 200..299) {
                lastSeriHttpCode = code
                lastSeriHttpErr = ""
            } else {
                reportIdnSeriHttpIssue(code, "slot:set ditolak")
            }
        } catch (e: Exception) {
            reportIdnSeriHttpIssue(0, e.message ?: "koneksi kirim seri gagal")
        }
    }

    private fun pollIdnSeriRoom() {
        try {
            val conn = (URL("$baseUrl/api/idn/seri/$roomCode").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                val cookie = CookieManager.getInstance().getCookie(baseUrl)
                if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                instanceFollowRedirects = false
                connectTimeout = 3500
                readTimeout = 3500
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val txt = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                lastSeriHttpCode = code
                lastSeriHttpErr = ""
                val obj = JSONObject(txt)
                latestSeriJson = obj
                val serverMode = obj.optString("mode", "lawan")
                val modeSeq = obj.optInt("modeSeq", 0)
                val nowMode = System.currentTimeMillis()
                val inLocalGrace = nowMode - lastLocalModeChangeAt < 2500L
                fun applyRemoteMode(nextM: String) {
                    if (nextM == tableMode) return
                    tableMode = nextM
                    lastArrangedSeriHandKey = ""
                    lastAutoSusunKey = ""
                    seriFailCount = 0
                    seriWaitFor3StartedAt = 0L
                    seriSyncStartedAt = 0L
                    seriHoldRemainingSec = -1
                    if (nextM == "lawan") {
                        roundFirstSeenAt = 0L
                        lastRoundFirstSeenHandKey = ""
                    }
                    getSharedPreferences("capsa_prefs", MODE_PRIVATE).edit().putString("tableMode", nextM).apply()
                    updateFloatingCoin(lastCardsCount)
                    mainHandler.post {
                        val msg = if (nextM == "lawan") {
                            "Mode SERI DIMATIKAN oleh HP lain → semua ikut LAWAN"
                        } else {
                            "Mode ANTI-BUST DIAKTIFKAN oleh HP lain → semua ikut ANTI-BUST"
                        }
                        updateStatus(msg)
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                if (lastKnownModeSeq == -1) {
                    lastKnownModeSeq = modeSeq
                    if (!inLocalGrace && modeSeq > 0 && serverMode != tableMode) {
                        applyRemoteMode(serverMode)
                    }
                } else if (modeSeq != lastKnownModeSeq) {
                    lastKnownModeSeq = modeSeq
                    if (!inLocalGrace && serverMode != tableMode) {
                        applyRemoteMode(serverMode)
                    }
                } else if (!inLocalGrace && modeSeq > 0 && serverMode != tableMode) {
                    applyRemoteMode(serverMode)
                }

                val resObj = obj.optJSONObject("result")
                lastSeriExactZero = resObj?.optBoolean("exactZero", false) == true
                lastSeriResultSummary = resObj?.optString("summary", "").orEmpty()
                val konfObj = obj.optJSONObject("konfirmasiSecBySlot")
                if (konfObj != null) {
                    if (konfObj.has("p1")) targetKonfSecP1 = konfObj.optInt("p1", 9).coerceIn(2, 35)
                    if (konfObj.has("p2")) targetKonfSecP2 = konfObj.optInt("p2", 7).coerceIn(2, 35)
                    if (konfObj.has("p3")) targetKonfSecP3 = konfObj.optInt("p3", 5).coerceIn(2, 35)
                }
                val dupArr = obj.optJSONArray("duplicateCards")
                if (tableMode == "seri" && dupArr != null && dupArr.length() > 0) {
                    val dList = mutableListOf<String>()
                    for (i in 0 until minOf(dupArr.length(), 4)) {
                        val dc = dupArr.optString(i).trim()
                        if (dc.isNotEmpty()) dList.add(dc)
                    }
                    if (dList.isNotEmpty()) {
                        lastSeriResultSummary = "Kartu dobel: ${dList.joinToString(",")}"
                    }
                }
                val fullCount = obj.optInt("fullCount", 0)
                lastSeriFullCount = fullCount

                val now = System.currentTimeMillis()
                val myServerCount = obj.optJSONObject("slotCounts")?.optInt(slot, 0) ?: 0
                if (tableMode == "seri" && slot != "induk" && lastSyncedFullCards.size == 13 && myServerCount < 13 && now - lastSeriResyncAt >= 1500L) {
                    lastSeriResyncAt = now
                    val handCopy = lastSyncedFullCards.toList()
                    seriIoExecutor.execute { pushCardsToIdnSeriRoom(handCopy) }
                }

                if (tableMode == "seri" && autoSusunEnabled && !isPausedByUser && slot != "induk" && lastSyncedFullCards.size == 13) {
                    if (!CapsaAutoTapService.isReady()) {
                        lastAutoSusunStatus = "Izin Aksesibilitas belum aktif!"
                        if (now - lastNoAccToastAt >= 6000L) {
                            lastNoAccToastAt = now
                            mainHandler.post { updateStatus("Auto berhenti: Aktifkan Izin Aksesibilitas 'Capsa Susun 4HP'!") }
                        }
                    } else {
                        val myHandKey = lastSyncedFullCards.sorted().joinToString(",")
                        if (lastArrangedSeriHandKey != myHandKey && seriFailCount < 20 && now - lastSeriRetryAt >= 650L && !isAutoArranging.get()) {
                            var planToRun: JSONObject? = null
                            var planTag = ""
                            if (fullCount >= 3) {
                                seriWaitFor3StartedAt = 0L
                                planToRun = resObj?.optJSONObject("plans")?.optJSONObject(slot)
                                planTag = "seri3"
                            } else if (fullCount == 2) {
                                if (seriWaitFor3StartedAt == 0L) seriWaitFor3StartedAt = now
                                if (now - seriWaitFor3StartedAt >= 5500L) {
                                    planToRun = resObj?.optJSONObject("plans")?.optJSONObject(slot)
                                    planTag = "seri2"
                                } else {
                                    lastAutoSusunStatus = "Sinkron 2/3 HP — menunggu HP ke-3..."
                                }
                            } else if (fullCount == 1) {
                                if (seriSyncStartedAt == 0L) seriSyncStartedAt = now
                                if (now - seriSyncStartedAt >= 6500L) {
                                    planToRun = obj.optJSONObject("singlePlans")?.optJSONObject(slot)
                                    planTag = "seri_fb"
                                } else {
                                    lastAutoSusunStatus = "Sinkron 1/3 HP — menunggu teman..."
                                }
                            }
                            if (planToRun != null) {
                                val bArr = cardArrayToList(planToRun.optJSONArray("bottom"))
                                val mArr = cardArrayToList(planToRun.optJSONArray("middle"))
                                val tArr = cardArrayToList(planToRun.optJSONArray("top"))
                                if (bArr.size == 5 && mArr.size == 5 && tArr.size == 3) {
                                    lastSeriRetryAt = now
                                    val key = "$planTag:${roundGeneration.get()}:$myHandKey"
                                    autoSusunExecutor.execute {
                                        val ok = runAutoSusunSequence(bArr, mArr, tArr, key, manualTrigger = false, isSeriPlan = true)
                                        if (ok) {
                                            lastArrangedSeriHandKey = myHandKey
                                            seriFailCount = 0
                                        } else {
                                            seriFailCount += 1
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                updateFloatingCoin(lastCardsCount)
            } else {
                try { conn.errorStream?.use { it.readBytes() } } catch (_: Exception) {}
                conn.disconnect()
                reportIdnSeriHttpIssue(code, "GET /api/idn/seri/$roomCode ditolak")
            }
        } catch (e: Exception) {
            reportIdnSeriHttpIssue(0, e.message ?: "polling seri IDN gagal")
        }
    }

    private fun flushPendingRetry() {
        val retryCards = pendingRetryCards ?: return
        val retryGen = pendingRetryGen
        if (retryGen != roundGeneration.get()) {
            pendingRetryCards = null
            return
        }
        if (!isScanning.compareAndSet(false, true)) return
        lastRetryAt = System.currentTimeMillis()
        val keepFullFlag = pendingRetryKeepFull
        worker.execute {
            try {
                if (retryGen != roundGeneration.get()) return@execute
                pushCardsToRoom(retryCards, keepFull = keepFullFlag)
                if (retryGen == roundGeneration.get()) {
                    pendingRetryCards = null
                    lastSentSignature = retryCards.joinToString(",")
                    if (retryCards.size >= 13) {
                        roundLocked = true
                        lastSyncedFullCards = retryCards
                    }
                    updateFloatingCoin(retryCards.size, pendingSync = false)
                    mainHandler.post {
                        val tag = if (scanEngine == "local") "Lokal · Cepat" else "AI Server"
                        updateStatus("Terkirim ${retryCards.size}/13 ke Induk ($roomCode · $tag): ${retryCards.joinToString(" ")}")
                    }
                }
            } catch (err: Throwable) {
                if (retryGen == roundGeneration.get()) {
                    updateFloatingCoin(retryCards.size, pendingSync = true)
                    mainHandler.post {
                        updateStatus("Ulang kirim ${retryCards.size}/13: ${err.message ?: "Cek koneksi/Login"}")
                    }
                }
            } finally {
                isScanning.set(false)
            }
        }
    }

    private fun startPolling() {
        val r = object : Runnable {
            override fun run() {
                if (imageReader == null) return
                syncDisplayRotationSize()
                if (pendingRetryCards != null && !isScanning.get() && System.currentTimeMillis() - lastRetryAt >= 600L) {
                    flushPendingRetry()
                }
                if (triggerMode == "auto" || tableMode == "seri") {
                    val stepMs = if (scanEngine == "local") 220L else 500L
                    val minGap = if (scanEngine == "local") 160L else 3800L
                    if (!isPausedByUser && !isScanning.get() && !isAutoArranging.get() && System.currentTimeMillis() - lastScanAt >= minGap) {
                        checkFrameChange()
                    } else if (!isPausedByUser && !isAutoArranging.get()) {
                        pollEnemyDetectFromCached()
                    }
                    mainHandler.postDelayed(this, stepMs)
                } else {
                    if (!isScanning.get() && !isAutoArranging.get()) {
                        refreshCachedScreenFrame()
                    }
                    if (!isPausedByUser && !isAutoArranging.get()) {
                        pollEnemyDetectFromCached()
                    }
                    mainHandler.postDelayed(this, 300L)
                }
            }
        }
        pollRunnable = r
        mainHandler.postDelayed(r, 220L)
    }

    private fun refreshCachedScreenFrame() {
        val fresh = acquireLatestBitmap() ?: return
        synchronized(captureLock) {
            cachedScreenBmp?.recycle()
            cachedScreenBmp = fresh
        }
    }

    private fun acquireFrameOrCached(useCacheIfEmpty: Boolean): Bitmap? {
        val fresh = acquireLatestBitmap()
        if (fresh != null) {
            synchronized(captureLock) {
                cachedScreenBmp?.recycle()
                cachedScreenBmp = fresh.copy(Bitmap.Config.ARGB_8888, false)
            }
            return fresh
        }
        if (!useCacheIfEmpty) return null
        return synchronized(captureLock) {
            val c = cachedScreenBmp
            if (c != null && !c.isRecycled) c.copy(Bitmap.Config.ARGB_8888, false) else null
        }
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
        if (isAutoArranging.get()) return
        val fresh = acquireLatestBitmap()
        if (fresh != null) {
            synchronized(captureLock) {
                cachedScreenBmp?.recycle()
                cachedScreenBmp = fresh.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
        val allowCachedFallback = !roundLocked && (prevThumb == null || (lastCardsCount in 0..12 && System.currentTimeMillis() - lastScanAt >= 280L))
        val bmp = fresh ?: if (allowCachedFallback) {
            synchronized(captureLock) {
                val c = cachedScreenBmp
                if (c != null && !c.isRecycled) c.copy(Bitmap.Config.ARGB_8888, false) else null
            }
        } else {
            null
        }
        if (bmp == null) {
            pollEnemyDetectFromCached()
            return
        }

        val thumb = Bitmap.createScaledBitmap(bmp, 32, 18, false)
        val pixels = IntArray(32 * 18)
        thumb.getPixels(pixels, 0, 32, 0, 0, 32, 18)
        thumb.recycle()

        maybeRunAutoEnemyDetect(bmp)
        if (maybeDetectAndTapNatural(bmp)) {
            bmp.recycle()
            return
        }

        val hasCards = LocalCardReader.hasWhiteCardAreaInThumb(pixels)
        val prev = prevThumb
        prevThumb = pixels
        if (!hasCards) {
            bmp.recycle()
            noCardsStreak += 1
            if (!roundLocked && noCardsStreak >= 3 && lastCardsCount != 0) {
                lastCardsCount = 0
                lastSentSignature = ""
                pendingRetryCards = null
                updateFloatingCoin(0)
            } else if (roundLocked && noCardsStreak >= (if (tableMode == "seri") 4 else 5)) {
                // Automatic round-end unlock if user started new round without pressing Reset Meja
                roundGeneration.incrementAndGet()
                roundLocked = false
                roundFirstSeenAt = 0L
                lastRoundFirstSeenHandKey = ""
                seriHoldRemainingSec = -1
                rotationLocked = false
                emptyScanStreak = 0
                lastCardsCount = 0
                lastStripReadCount = 0
                lastSentSignature = ""
                lastSyncedFullCards = emptyList()
                lastScannedCardScreenPts = emptyMap()
                lastScannedPtsHandKey = ""
                currentKingSlot = ""
                latestStrategyJson = null
                lastAutoSusunKey = ""
                lastAutoSusunDone = false
                lastAutoSusunStatus = ""
                naturalSeenStreak = 0
                lastArrangedSeriHandKey = ""
                seriFailCount = 0
                seriWaitFor3StartedAt = 0L
                seriSyncStartedAt = 0L
                lastSeriExactZero = false
                lastSeriFullCount = 0
                pendingRetryCards = null
                updateFloatingCoin(0)
                mainHandler.post {
                    removeStrategyPanelImmediate()
                    updateStatus("Ronde selesai — reset otomatis, siap ronde baru ($slot)")
                }
            }
            return
        }
        noCardsStreak = 0

        if (roundLocked && pendingRetryCards == null) {
            val nowPeek = System.currentTimeMillis()
            if (!isPausedByUser && !isAutoArranging.get() &&
                nowPeek - lastLockedRoundPeekAt >= 1200L &&
                (roundFirstSeenAt == 0L || nowPeek - roundFirstSeenAt >= 10000L) &&
                isScanning.compareAndSet(false, true)
            ) {
                lastLockedRoundPeekAt = nowPeek
                val peekGen = roundGeneration.get()
                val peekBmp = bmp
                worker.execute {
                    try {
                        val (stripRes, usedDeg) = LocalCardReader.recognizeStripWithRectsRotationHint(
                            peekBmp,
                            platform,
                            13,
                            preferredRotationDeg,
                            allowFallbackRotations = !rotationLocked
                        )
                        if (peekGen == roundGeneration.get() && stripRes.cards.size >= 11) {
                            val prevSet = lastSyncedFullCards.toSet()
                            val diffCount = stripRes.cards.count { it !in prevSet }
                            if (prevSet.size < 13 || diffCount >= 6) {
                                // New round detected natively for BOTH LAWAN and SERI without waiting for Reset Meja!
                                preferredRotationDeg = usedDeg
                                rotationLocked = true
                                val newGen = roundGeneration.incrementAndGet()
                                roundLocked = false
                                currentKingSlot = ""
                                latestStrategyJson = null
                                lastArrangedSeriHandKey = ""
                                lastAutoSusunKey = ""
                                lastAutoSusunDone = false
                                lastAutoSusunStatus = ""
                                seriFailCount = 0
                                seriWaitFor3StartedAt = 0L
                                seriSyncStartedAt = 0L
                                seriHoldRemainingSec = -1
                                lastSeriExactZero = false
                                lastSeriFullCount = 0
                                pendingRetryCards = null
                                lastSentSignature = ""
                                lastCardsCount = stripRes.cards.size
                                lastStripReadCount = stripRes.cards.size
                                val pts = HashMap<String, Pair<Float, Float>>(stripRes.cardRects.size)
                                for ((code, rect) in stripRes.cardRects) {
                                    pts[code] = toScreenTapPoint(
                                        rect.centerX(),
                                        rect.centerY(),
                                        stripRes.bmpW,
                                        stripRes.bmpH
                                    )
                                }
                                lastScannedCardScreenPts = pts
                                lastScannedPtsHandKey = if (stripRes.cards.size >= 13) stripRes.cards.sorted().joinToString(",") else ""
                                mainHandler.post { removeStrategyPanelImmediate() }
                                if (stripRes.cards.size >= 13) {
                                    val handCopy = stripRes.cards.toList()
                                    val handKey = handCopy.sorted().joinToString(",")
                                    lastRoundFirstSeenHandKey = handKey
                                    roundFirstSeenAt = System.currentTimeMillis()
                                    lastSyncedFullCards = handCopy
                                    lastSentSignature = handCopy.joinToString(",")
                                    roundLocked = true
                                    if (tableMode == "seri") {
                                        seriIoExecutor.execute { pushCardsToIdnSeriRoom(handCopy) }
                                        seriIoExecutor.execute {
                                            try {
                                                pushCardsToRoom(handCopy, keepFull = true)
                                            } catch (_: Exception) {
                                            }
                                        }
                                        updateFloatingCoin(13, pendingSync = false)
                                        mainHandler.post {
                                            updateStatus("Ronde baru otomatis! Reset & kirim Seri 13/13 ($roomCode)")
                                        }
                                    } else {
                                        try {
                                            pushCardsToRoom(handCopy, keepFull = true)
                                            updateFloatingCoin(13, pendingSync = false)
                                            mainHandler.post {
                                                updateStatus("Ronde baru otomatis! Reset & kirim 13/13 ($roomCode)")
                                            }
                                        } catch (pushErr: Exception) {
                                            if (newGen == roundGeneration.get()) {
                                                pendingRetryCards = handCopy
                                                pendingRetryKeepFull = true
                                                pendingRetryGen = newGen
                                                lastRetryAt = System.currentTimeMillis()
                                                updateFloatingCoin(13, pendingSync = true)
                                                mainHandler.post {
                                                    updateStatus("Ronde baru — ulang kirim 13/13: ${pushErr.message ?: "Koneksi sibuk"}")
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    lastSyncedFullCards = emptyList()
                                    roundFirstSeenAt = System.currentTimeMillis()
                                    lastRoundFirstSeenHandKey = ""
                                    updateFloatingCoin(stripRes.cards.size, pendingSync = false)
                                    mainHandler.post {
                                        updateStatus("Ronde baru terdeteksi — melengkapi 13 kartu ($slot)")
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {
                    } finally {
                        peekBmp.recycle()
                        isScanning.set(false)
                    }
                }
            } else {
                bmp.recycle()
            }
            return
        }

        if (prev == null) {
            captureAndSendFrame(force = false, manualTap = false, preCapturedBmp = bmp)
            return
        }

        // Ignore top 3 rows (marquee scrolling banner on PKV Games)
        var diffSum = 0L
        val startIdx = 32 * 3
        for (i in startIdx until pixels.size) {
            val c1 = pixels[i]
            val c2 = prev[i]
            diffSum += abs(((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF))
            diffSum += abs(((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF))
            diffSum += abs((c1 and 0xFF) - (c2 and 0xFF))
        }
        val avgDiff = diffSum.toDouble() / ((pixels.size - startIdx) * 3)

        if (avgDiff > 2.6 || (lastCardsCount in 0..12 && System.currentTimeMillis() - lastScanAt >= 280L)) {
            captureAndSendFrame(force = false, manualTap = false, preCapturedBmp = bmp)
        } else {
            bmp.recycle()
        }
    }

    private fun captureAndSendFrame(
        force: Boolean,
        manualTap: Boolean = false,
        preCapturedBmp: Bitmap? = null
    ) {
        val bmp = preCapturedBmp ?: acquireFrameOrCached(useCacheIfEmpty = force) ?: return
        if (!isScanning.compareAndSet(false, true)) {
            bmp.recycle()
            return
        }
        val scanGen = roundGeneration.get()
        lastScanAt = System.currentTimeMillis()

        worker.execute {
            try {
                val cards = if (scanEngine == "local") {
                    try {
                        val now = System.currentTimeMillis()
                        val allowAltRot = !rotationLocked && (force || manualTap || now - lastAltRotTryAt >= 1600L)
                        if (allowAltRot) lastAltRotTryAt = now
                        val (stripRes, usedDeg) = LocalCardReader.recognizeStripWithRectsRotationHint(
                            bmp,
                            platform,
                            13,
                            preferredRotationDeg,
                            allowFallbackRotations = allowAltRot
                        )
                        if (stripRes.cards.size >= 9) {
                            preferredRotationDeg = usedDeg
                            rotationLocked = true
                            emptyScanStreak = 0
                            val pts = HashMap<String, Pair<Float, Float>>(stripRes.cardRects.size)
                            for ((code, rect) in stripRes.cardRects) {
                                pts[code] = toScreenTapPoint(
                                    rect.centerX(),
                                    rect.centerY(),
                                    stripRes.bmpW,
                                    stripRes.bmpH
                                )
                            }
                            lastScannedCardScreenPts = pts
                            lastScannedPtsHandKey = if (stripRes.cards.size >= 13) stripRes.cards.sorted().joinToString(",") else ""
                        } else {
                            emptyScanStreak += 1
                            if (emptyScanStreak >= 2) {
                                rotationLocked = false
                            }
                        }
                        stripRes.cards
                    } finally {
                        bmp.recycle()
                    }
                } else {
                    val base64 = try {
                        val out = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    } finally {
                        bmp.recycle()
                    }
                    callScanCardsApi(base64)
                }

                if (scanGen != roundGeneration.get()) {
                    return@execute
                }

                // If player already started arranging or confirmed hand while Induk pressed DISPLAY,
                // re-push the last verified 13-card snapshot so Induk never stays short.
                if (roundLocked && !manualTap && cards.size < 13) {
                    val cachedFull = lastSyncedFullCards
                    if (force && cachedFull.size == 13) {
                        try {
                            pushCardsToRoom(cachedFull, keepFull = true)
                            pendingRetryCards = null
                            updateFloatingCoin(13, pendingSync = false)
                        } catch (_: Exception) {
                            pendingRetryCards = cachedFull
                            pendingRetryKeepFull = true
                            pendingRetryGen = scanGen
                            lastRetryAt = System.currentTimeMillis()
                            updateFloatingCoin(13, pendingSync = true)
                        }
                    } else {
                        updateFloatingCoin(lastCardsCount)
                    }
                    return@execute
                }

                if (cards.isNotEmpty()) {
                    lastCardsCount = cards.size
                    lastStripReadCount = cards.size
                    val sig = cards.joinToString(",")
                    val shouldPush = force || manualTap || sig != lastSentSignature || (cards.size >= 13 && lastSyncedFullCards.size < 13)
                    if (shouldPush) {
                        if (tableMode == "seri" && cards.size >= 13) {
                            if (scanGen != roundGeneration.get()) return@execute
                            val handCopy = cards.toList()
                            pendingRetryCards = null
                            lastSentSignature = sig
                            roundLocked = true
                            val handKey = handCopy.sorted().joinToString(",")
                            if (handKey != lastRoundFirstSeenHandKey || roundFirstSeenAt == 0L) {
                                lastRoundFirstSeenHandKey = handKey
                                roundFirstSeenAt = System.currentTimeMillis()
                            }
                            lastSyncedFullCards = handCopy
                            seriIoExecutor.execute { pushCardsToIdnSeriRoom(handCopy) }
                            updateFloatingCoin(handCopy.size, pendingSync = false)
                            mainHandler.post {
                                val tag = if (scanEngine == "local") "Lokal · Cepat" else "AI Server"
                                updateStatus("Kirim Seri ${handCopy.size}/13 ($roomCode · $tag): ${handCopy.joinToString(" ")}")
                            }
                            try {
                                pushCardsToRoom(handCopy, keepFull = !manualTap)
                            } catch (_: Exception) {
                            }
                        } else {
                            try {
                                pushCardsToRoom(cards, keepFull = !manualTap)
                                if (scanGen != roundGeneration.get()) return@execute
                                pendingRetryCards = null
                                lastSentSignature = sig
                                if (cards.size >= 13) {
                                    roundLocked = true
                                    val handKey = cards.sorted().joinToString(",")
                                    if (handKey != lastRoundFirstSeenHandKey || roundFirstSeenAt == 0L) {
                                        lastRoundFirstSeenHandKey = handKey
                                        roundFirstSeenAt = System.currentTimeMillis()
                                    }
                                    lastSyncedFullCards = cards
                                } else {
                                    roundLocked = false
                                }
                                updateFloatingCoin(cards.size, pendingSync = false)
                                mainHandler.post {
                                    val tag = if (scanEngine == "local") "Lokal · Cepat" else "AI Server"
                                    val modeTag = if (tableMode == "seri") " · SERI" else ""
                                    updateStatus("Terkirim ${cards.size}/13 ($roomCode · $tag$modeTag): ${cards.joinToString(" ")}")
                                }
                            } catch (pushErr: Exception) {
                                if (scanGen == roundGeneration.get()) {
                                    pendingRetryCards = cards
                                    pendingRetryKeepFull = !manualTap
                                    pendingRetryGen = scanGen
                                    lastRetryAt = System.currentTimeMillis()
                                    updateFloatingCoin(cards.size, pendingSync = true)
                                    mainHandler.post {
                                        updateStatus("Ulang kirim ${cards.size}/13: ${pushErr.message ?: "Koneksi sibuk"}")
                                    }
                                }
                            }
                        }
                    } else {
                        if (cards.size >= 13) {
                            roundLocked = true
                            if (lastSyncedFullCards.size < 13) {
                                lastSyncedFullCards = cards
                            }
                        }
                        updateFloatingCoin(cards.size, pendingSync = false)
                    }
                } else {
                    if (!roundLocked) {
                        lastCardsCount = 0
                        updateFloatingCoin(0)
                    }
                    if (force) {
                        mainHandler.post {
                            updateStatus("Kartu 13 lembar belum tampil di meja ($slot)")
                        }
                    }
                }
            } catch (e: Throwable) {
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

    private fun pushCardsToRoom(cards: List<String>, keepFull: Boolean = true) {
        val conn = (URL("$baseUrl/api/room/$roomCode/action").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            val cookie = CookieManager.getInstance().getCookie(baseUrl)
            if (!cookie.isNullOrBlank()) {
                setRequestProperty("Cookie", cookie)
            }
            instanceFollowRedirects = false
            connectTimeout = 5000
            readTimeout = 6000
            doOutput = true
        }

        try {
            val body = JSONObject().apply {
                put("type", "slot:set")
                put("slot", slot)
                put("cards", JSONArray(cards))
                put("keepFull", keepFull)
            }

            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
            val code = conn.responseCode
            val s = if (code in 200..299) conn.inputStream else conn.errorStream
            val respBody = s?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            if (code in 300..399) {
                throw RuntimeException("Kirim kamar ditolak! Tekan '1. LOGIN SERVER' di APK.")
            }
            if (code !in 200..299) {
                throw RuntimeException("Gagal kirim ke kamar (HTTP $code).")
            }
            if (respBody.isNotBlank()) {
                try {
                    val respObj = JSONObject(respBody)
                    if (respObj.has("accepted") && !respObj.optBoolean("accepted", true)) {
                        val reason = respObj.optString("blockedReason", "ditahan")
                        if (reason == "ghost_guard" || reason == "dup_guard" || reason == "partial_drop") {
                            throw RuntimeException("Sinkron tertahan ($reason), ulang kirim...")
                        }
                    }
                } catch (re: RuntimeException) {
                    throw re
                } catch (_: Exception) {
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun cleanup() {
        triggerPollingActive = false
        roundGeneration.incrementAndGet()
        pendingRetryCards = null
        lastSyncedFullCards = emptyList()
        lastScannedCardScreenPts = emptyMap()
        currentKingSlot = ""
        currentStrategyMode = "normal"
        latestStrategyJson = null
        lastAutoSusunKey = ""
        lastAutoSusunDone = false
        lastAutoSusunStatus = ""
        lastArrangedSeriHandKey = ""
        seriFailCount = 0
        seriWaitFor3StartedAt = 0L
        seriSyncStartedAt = 0L
        roundFirstSeenAt = 0L
        lastRoundFirstSeenHandKey = ""
        seriHoldRemainingSec = -1
        lastLocalModeChangeAt = 0L
        lastKnownModeSeq = -1
        lastStripReadCount = 0
        lastSeriFullCount = 0
        lastSeriExactZero = false
        pollRunnable?.let { mainHandler.removeCallbacks(it) }
        pollRunnable = null
        mainHandler.post {
            removeFloatingCoinImmediate()
            removeStrategyPanelImmediate()
        }
        synchronized(captureLock) {
            cachedScreenBmp?.recycle()
            cachedScreenBmp = null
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
        triggerExecutor.shutdownNow()
        seriIoExecutor.shutdownNow()
        autoSusunExecutor.shutdownNow()
        worker.shutdownNow()
        super.onDestroy()
    }
}
