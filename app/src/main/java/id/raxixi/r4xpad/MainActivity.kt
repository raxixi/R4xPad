package id.raxixi.r4xpad

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var pad: UhidGamepadController

    @SuppressLint("ClickableViewAccessibility")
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

        btnDisplay.text = "Reconnect"

        pad = UhidGamepadController(this) { ok, msg ->
            runOnUiThread {
                tvStatus.text = msg
                tvStatus.setTextColor(if (ok) 0xFF4ADE80.toInt() else 0xFFF87171.toInt())
            }
        }
        pad.connect("127.0.0.1", 5555)

        btnDisplay.setOnClickListener {
            pad.connect("127.0.0.1", 5555)
        }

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
        tvTouch.text = "Gunakan mode Stik PS untuk analog 360° UHID asli\nTombol di bawah untuk navigasi cepat"
        findViewById<View>(R.id.btnTpTap).setOnClickListener { pad.sendKeyTap(KeyEvent.KEYCODE_DPAD_CENTER) }
        findViewById<View>(R.id.btnTpBack).setOnClickListener { pad.sendKeyTap(KeyEvent.KEYCODE_BACK) }
        findViewById<View>(R.id.btnTpHome).setOnClickListener { pad.sendKeyTap(KeyEvent.KEYCODE_HOME) }
        findViewById<View>(R.id.btnTpText).visibility = View.GONE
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
