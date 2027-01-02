package id.raxixi.r4xpad

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity() {

    private lateinit var pad: UhidGamepadController
    private lateinit var tvStatus: TextView
    private val prefs by lazy { getSharedPreferences("r4xpad_prefs", Context.MODE_PRIVATE) }
    @Volatile private var scanning = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        hideSystemUi()
        UpdateChecker.check(this)
        findViewById<Button>(R.id.btnCheckUpdate).setOnClickListener {
            UpdateChecker.check(this, manual = true)
        }

        tvStatus = findViewById(R.id.tvStatus)
        val btnTarget = findViewById<Button>(R.id.btnDisplay)
        val btnModePad = findViewById<Button>(R.id.btnModePad)
        val btnModeTouch = findViewById<Button>(R.id.btnModeTouch)
        val layoutGamepad = findViewById<LinearLayout>(R.id.layoutGamepad)
        val layoutTouchpad = findViewById<LinearLayout>(R.id.layoutTouchpad)

        btnTarget.text = "Scan / Target"

        pad = UhidGamepadController(this) { ok, msg ->
            runOnUiThread {
                tvStatus.text = msg
                tvStatus.setTextColor(if (ok) 0xFF4ADE80.toInt() else 0xFFF87171.toInt())
            }
        }
        pad.invertLeftY = prefs.getBoolean("invert_left_y", false)
        pad.invertRightY = prefs.getBoolean("invert_right_y", false)

        // Jangan otomatis konek ke 127.0.0.1 agar tidak salah nge-pad layar sendiri
        val savedHost = prefs.getString("target_host", "")?.trim().orEmpty()
        val savedPort = prefs.getInt("target_port", 5555)
        if (savedHost.isNotEmpty() && savedHost != "127.0.0.1") {
            pad.connect(savedHost, savedPort)
        } else {
            tvStatus.text = "Belum terhubung · Tap Scan / Target"
            tvStatus.setTextColor(0xFFFBBF24.toInt())
            tvStatus.post { showTargetDialog() }
        }

        btnTarget.setOnClickListener { showTargetDialog() }
        tvStatus.setOnClickListener { showTargetDialog() }

        fun setMode(gamepad: Boolean) {
            btnModePad.isSelected = gamepad
            btnModeTouch.isSelected = !gamepad
            layoutGamepad.visibility = if (gamepad) View.VISIBLE else View.GONE
            layoutTouchpad.visibility = if (gamepad) View.GONE else View.VISIBLE
        }
        setMode(true)
        btnModePad.setOnClickListener { setMode(true) }
        btnModeTouch.setOnClickListener { setMode(false) }

        fun bindHoldButton(id: Int, bit: Int) {
            val v = findViewById<View>(id)
            v.setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        view.isPressed = true
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        pad.setButton(bit, true)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        view.isPressed = false
                        pad.setButton(bit, false)
                        true
                    }
                    else -> false
                }
            }
        }

        fun bindHoldDpad(id: Int, dir: String) {
            val v = findViewById<View>(id)
            v.setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        view.isPressed = true
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        pad.setDpad(dir, true)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        view.isPressed = false
                        pad.setDpad(dir, false)
                        true
                    }
                    else -> false
                }
            }
        }

        // D-Pad (real Hat Switch hold)
        bindHoldDpad(R.id.btnUp, "up")
        bindHoldDpad(R.id.btnDown, "down")
        bindHoldDpad(R.id.btnLeft, "left")
        bindHoldDpad(R.id.btnRight, "right")

        // PlayStation Face Buttons (real press/release hold)
        bindHoldButton(R.id.btnCross, UhidGamepadController.BTN_CROSS)
        bindHoldButton(R.id.btnCircle, UhidGamepadController.BTN_CIRCLE)
        bindHoldButton(R.id.btnSquare, UhidGamepadController.BTN_SQUARE)
        bindHoldButton(R.id.btnTriangle, UhidGamepadController.BTN_TRIANGLE)

        // Shoulders & Triggers (real hold + analog L2/R2 0..255)
        bindHoldButton(R.id.btnL1, UhidGamepadController.BTN_L1)
        bindHoldButton(R.id.btnR1, UhidGamepadController.BTN_R1)
        bindHoldButton(R.id.btnL2, UhidGamepadController.BTN_L2)
        bindHoldButton(R.id.btnR2, UhidGamepadController.BTN_R2)

        // Select / Start / Home / Back
        bindHoldButton(R.id.btnSelect, UhidGamepadController.BTN_SELECT)
        bindHoldButton(R.id.btnStart, UhidGamepadController.BTN_START)
        findViewById<View>(R.id.btnHome).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            pad.sendKeyTap(KeyEvent.KEYCODE_HOME)
        }
        findViewById<View>(R.id.btnBack).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            pad.sendKeyTap(KeyEvent.KEYCODE_BACK)
        }

        // True 360° Analog Sticks
        findViewById<JoystickView>(R.id.joyLeft).onMove = { dx, dy, active ->
            if (active) pad.setLeftStick(dx, dy) else pad.setLeftStick(0f, 0f)
        }
        findViewById<JoystickView>(R.id.joyRight).onMove = { dx, dy, active ->
            if (active) pad.setRightStick(dx, dy) else pad.setRightStick(0f, 0f)
        }

        // Touchpad tab simple controls
        val tvTouch = findViewById<TextView>(R.id.tvTouchSurface)
        tvTouch.text = "Gunakan mode Stik PS untuk analog 360° UHID asli\nTombol di bawah untuk navigasi cepat di target/DeX"
        findViewById<View>(R.id.btnTpTap).setOnClickListener { pad.sendKeyTap(KeyEvent.KEYCODE_DPAD_CENTER) }
        findViewById<View>(R.id.btnTpBack).setOnClickListener { pad.sendKeyTap(KeyEvent.KEYCODE_BACK) }
        findViewById<View>(R.id.btnTpHome).setOnClickListener { pad.sendKeyTap(KeyEvent.KEYCODE_HOME) }
        findViewById<View>(R.id.btnTpText).visibility = View.GONE
    }

    private fun showTargetDialog() {
        val actions = mutableListOf<String>()
        actions.add("Scan Device di Wi-Fi (port 5555)")
        actions.add("Input IP : Port manual")
        if (pad.availableDisplays.size > 1) {
            actions.add("Pilih Layar Target (Main / DeX)")
        }
        val lastHost = prefs.getString("target_host", "")?.trim().orEmpty()
        val lastPort = prefs.getInt("target_port", 5555)
        if (lastHost.isNotEmpty() && lastHost != "127.0.0.1") {
            actions.add("Reconnect terakhir: $lastHost:$lastPort")
        }
        actions.add("Gunakan HP ini (127.0.0.1:5555 · DeX lokal)")
        val invL = if (pad.invertLeftY) "ON" else "OFF"
        val invR = if (pad.invertRightY) "ON" else "OFF"
        actions.add("Invert Y Analog Kiri: $invL")
        actions.add("Invert Y Analog Kanan: $invR")
        actions.add("Cek Update (raxixi.loc.cc)")

        AlertDialog.Builder(this)
            .setTitle("Pilih Target R4xPad")
            .setItems(actions.toTypedArray()) { _, idx ->
                val choice = actions[idx]
                when {
                    choice.startsWith("Scan Device") -> scanWifiAndPick(5555)
                    choice.startsWith("Input IP") -> showManualIpDialog()
                    choice.startsWith("Pilih Layar") -> showDisplayPicker()
                    choice.startsWith("Reconnect terakhir") -> connectAndSave(lastHost, lastPort)
                    choice.startsWith("Gunakan HP ini") -> connectAndSave("127.0.0.1", 5555)
                    choice.startsWith("Invert Y Analog Kiri") -> {
                        pad.invertLeftY = !pad.invertLeftY
                        prefs.edit().putBoolean("invert_left_y", pad.invertLeftY).apply()
                        Toast.makeText(this, "Invert Y Analog Kiri: ${if (pad.invertLeftY) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
                    }
                    choice.startsWith("Invert Y Analog Kanan") -> {
                        pad.invertRightY = !pad.invertRightY
                        prefs.edit().putBoolean("invert_right_y", pad.invertRightY).apply()
                        Toast.makeText(this, "Invert Y Analog Kanan: ${if (pad.invertRightY) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
                    }
                    choice.startsWith("Cek Update") -> UpdateChecker.check(this, manual = true)
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun connectAndSave(host: String, port: Int) {
        prefs.edit().putString("target_host", host).putInt("target_port", port).apply()
        pad.connect(host, port)
    }

    private fun showManualIpDialog() {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val et = EditText(this).apply {
            hint = "Contoh: 192.168.8.12:5555"
            inputType = InputType.TYPE_CLASS_TEXT
            val lastHost = prefs.getString("target_host", "").orEmpty()
            val lastPort = prefs.getInt("target_port", 5555)
            if (lastHost.isNotEmpty() && lastHost != "127.0.0.1") {
                setText("$lastHost:$lastPort")
            }
        }
        wrap.addView(et)

        AlertDialog.Builder(this)
            .setTitle("Input IP Target ADB")
            .setView(wrap)
            .setPositiveButton("Connect") { _, _ ->
                val raw = et.text.toString().trim()
                if (raw.isEmpty()) return@setPositiveButton
                val host = raw.substringBefore(":").trim()
                val port = raw.substringAfter(":", "5555").trim().toIntOrNull() ?: 5555
                if (host.isNotEmpty()) {
                    connectAndSave(host, port)
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showDisplayPicker() {
        val displays = pad.availableDisplays
        if (displays.isEmpty()) {
            Toast.makeText(this, "Belum ada daftar layar", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = displays.map { it.second }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Pilih Layar Target (HOME/BACK)")
            .setItems(labels) { _, idx ->
                val sel = displays[idx]
                pad.selectDisplay(sel.first)
                Toast.makeText(this, "Target layar: ${sel.second}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun getLocalPrefix(): Pair<String, String>? {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip.substringBeforeLast(".") to ip
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun scanWifiAndPick(port: Int) {
        if (scanning) {
            Toast.makeText(this, "Scan Wi-Fi masih berjalan...", Toast.LENGTH_SHORT).show()
            return
        }
        val info = getLocalPrefix()
        if (info == null) {
            Toast.makeText(this, "Tidak terhubung ke Wi-Fi / LAN", Toast.LENGTH_SHORT).show()
            return
        }
        scanning = true
        val (prefix, myIp) = info
        tvStatus.text = "Scanning Wi-Fi $prefix.0/24:$port..."
        tvStatus.setTextColor(0xFFFBBF24.toInt())

        val pool = Executors.newFixedThreadPool(40)
        val found = java.util.Collections.synchronizedList(mutableListOf<String>())
        val remaining = AtomicInteger(254)

        for (i in 1..254) {
            val ip = "$prefix.$i"
            pool.execute {
                try {
                    if (ip != myIp) {
                        Socket().use { sock ->
                            sock.connect(InetSocketAddress(ip, port), 260)
                            found.add("$ip:$port")
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    if (remaining.decrementAndGet() == 0) {
                        pool.shutdown()
                        val sorted = found.toList().sorted()
                        runOnUiThread {
                            scanning = false
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            if (sorted.isEmpty()) {
                                tvStatus.text = "Tidak ada device ADB di Wi-Fi"
                                tvStatus.setTextColor(0xFFF87171.toInt())
                                Toast.makeText(this, "Tidak ada device ADB ditemukan di $prefix.0/24:$port", Toast.LENGTH_LONG).show()
                            } else {
                                tvStatus.text = "Ditemukan ${sorted.size} device · pilih target"
                                tvStatus.setTextColor(0xFF4ADE80.toInt())
                                AlertDialog.Builder(this)
                                    .setTitle("Pilih Device Target")
                                    .setItems(sorted.toTypedArray()) { _, idx ->
                                        val sel = sorted[idx]
                                        val h = sel.substringBefore(":")
                                        val p = sel.substringAfter(":", "5555").toIntOrNull() ?: 5555
                                        connectAndSave(h, p)
                                    }
                                    .setNegativeButton("Batal", null)
                                    .show()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun hideSystemUi() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }

    override fun onDestroy() {
        pad.close()
        super.onDestroy()
    }
}
