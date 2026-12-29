package id.raxixi.r4xpad

import android.app.AlertDialog
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var adb: LocalAdbController
    private var lastLeftDir = 0
    private var lastRightDir = 0
    private var tpStartX = 0f
    private var tpStartY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        hideSystemUi()

        val tvStatus = findViewById<TextView>(R.id.tvStatus)
        val btnDisplay = findViewById<Button>(R.id.btnDisplay)
        val btnModePad = findViewById<Button>(R.id.btnModePad)
        val btnModeTouch = findViewById<Button>(R.id.btnModeTouch)
        val layoutGamepad = findViewById<LinearLayout>(R.id.layoutGamepad)
        val layoutTouchpad = findViewById<LinearLayout>(R.id.layoutTouchpad)

        adb = LocalAdbController(this) { ok, msg ->
            runOnUiThread {
                tvStatus.text = msg
                tvStatus.setTextColor(if (ok) 0xFF38BDF8.toInt() else 0xFFF87171.toInt())
            }
        }
        adb.connect("127.0.0.1", 5555)

        fun setMode(gamepad: Boolean) {
            btnModePad.isSelected = gamepad
            btnModeTouch.isSelected = !gamepad
            layoutGamepad.visibility = if (gamepad) View.VISIBLE else View.GONE
            layoutTouchpad.visibility = if (gamepad) View.GONE else View.VISIBLE
        }
        setMode(true)
        btnModePad.setOnClickListener { setMode(true) }
        btnModeTouch.setOnClickListener { setMode(false) }

        btnDisplay.setOnClickListener {
            adb.refreshDisplays { list ->
                runOnUiThread {
                    val items = list.map { it.label }.toTypedArray()
                    AlertDialog.Builder(this)
                        .setTitle("Pilih Layar Target")
                        .setItems(items) { _, idx -> adb.selectDisplay(list[idx]) }
                        .setNeutralButton("Reconnect ADB") { _, _ -> adb.connect("127.0.0.1", 5555) }
                        .setNegativeButton("Batal", null)
                        .show()
                }
            }
        }

        fun bindKey(id: Int, keyCode: Int) {
            val v = findViewById<View>(id)
            v.setOnClickListener {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                adb.sendKey(keyCode)
            }
        }

        bindKey(R.id.btnUp, KeyEvent.KEYCODE_DPAD_UP)
        bindKey(R.id.btnDown, KeyEvent.KEYCODE_DPAD_DOWN)
        bindKey(R.id.btnLeft, KeyEvent.KEYCODE_DPAD_LEFT)
        bindKey(R.id.btnRight, KeyEvent.KEYCODE_DPAD_RIGHT)
        bindKey(R.id.btnCross, KeyEvent.KEYCODE_BUTTON_A)
        bindKey(R.id.btnCircle, KeyEvent.KEYCODE_BUTTON_B)
        bindKey(R.id.btnSquare, KeyEvent.KEYCODE_BUTTON_X)
        bindKey(R.id.btnTriangle, KeyEvent.KEYCODE_BUTTON_Y)
        bindKey(R.id.btnL1, KeyEvent.KEYCODE_BUTTON_L1)
        bindKey(R.id.btnR1, KeyEvent.KEYCODE_BUTTON_R1)
        bindKey(R.id.btnL2, KeyEvent.KEYCODE_BUTTON_L2)
        bindKey(R.id.btnR2, KeyEvent.KEYCODE_BUTTON_R2)
        bindKey(R.id.btnSelect, KeyEvent.KEYCODE_BUTTON_SELECT)
        bindKey(R.id.btnStart, KeyEvent.KEYCODE_BUTTON_START)
        bindKey(R.id.btnHome, KeyEvent.KEYCODE_HOME)
        bindKey(R.id.btnBack, KeyEvent.KEYCODE_BACK)

        findViewById<JoystickView>(R.id.joyLeft).onMove = { dx, dy, active ->
            val dir = when {
                !active || (abs(dx) < 0.45f && abs(dy) < 0.45f) -> 0
                abs(dx) > abs(dy) -> if (dx > 0) KeyEvent.KEYCODE_D else KeyEvent.KEYCODE_A
                else -> if (dy > 0) KeyEvent.KEYCODE_S else KeyEvent.KEYCODE_W
            }
            if (dir != 0 && dir != lastLeftDir) adb.sendKey(dir)
            lastLeftDir = dir
        }

        findViewById<JoystickView>(R.id.joyRight).onMove = { dx, dy, active ->
            val dir = when {
                !active || (abs(dx) < 0.45f && abs(dy) < 0.45f) -> 0
                abs(dx) > abs(dy) -> if (dx > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                else -> if (dy > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
            }
            if (dir != 0 && dir != lastRightDir) adb.sendKey(dir)
            lastRightDir = dir
        }

        val tvTouch = findViewById<TextView>(R.id.tvTouchSurface)
        tvTouch.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { tpStartX = event.x; tpStartY = event.y; true }
                MotionEvent.ACTION_UP -> {
                    val dx = (event.x - tpStartX) * 2.2f
                    val dy = (event.y - tpStartY) * 2.2f
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    if (abs(dx) < 25f && abs(dy) < 25f) adb.tapAtCursor() else adb.sendSwipeDelta(dx, dy)
                    true
                }
                else -> false
            }
        }

        bindKey(R.id.btnTpTap, KeyEvent.KEYCODE_DPAD_CENTER)
        bindKey(R.id.btnTpBack, KeyEvent.KEYCODE_BACK)
        bindKey(R.id.btnTpHome, KeyEvent.KEYCODE_HOME)
        findViewById<Button>(R.id.btnTpText).setOnClickListener {
            val et = EditText(this).apply { hint = "Ketik teks untuk dikirim ke DeX..." }
            AlertDialog.Builder(this)
                .setTitle("Kirim Teks ke DeX")
                .setView(et)
                .setPositiveButton("Kirim") { _, _ -> adb.sendText(et.text.toString()) }
                .setNegativeButton("Batal", null)
                .show()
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
        adb.close()
        super.onDestroy()
    }
}
