package id.raxixi.r4xpad

import android.content.Context
import android.os.SystemClock
import android.util.Log
import dadb.AdbKeyPair
import dadb.AdbStream
import dadb.Dadb
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlin.random.Random

class UhidGamepadController(
    private val context: Context,
    private val onStatus: (connected: Boolean, msg: String) -> Unit
) {
    companion object {
        private const val TAG = "R4xPad"
        private const val SCRCPY_VERSION = "5.0.1"
        private const val REMOTE_SERVER = "/data/local/tmp/r4xpad-server.jar"

        private const val TYPE_INJECT_KEYCODE = 0
        private const val TYPE_UHID_CREATE = 12
        private const val TYPE_UHID_INPUT = 13
        private const val TYPE_UHID_DESTROY = 14
        private const val GAMEPAD_ID = 1

        // Standard 9-byte HID Gamepad Report Descriptor:
        // [0..1]: 16 buttons (little-endian bitmask)
        // [2]:    Hat switch (D-Pad): 0=N,1=NE,2=E,3=SE,4=S,5=SW,6=W,7=NW, 8=Neutral
        // [3]:    X  (Left Stick X,  0..255, 128=center)
        // [4]:    Y  (Left Stick Y,  0..255, 128=center)
        // [5]:    Z  (Right Stick X, 0..255, 128=center)
        // [6]:    Rz (Right Stick Y, 0..255, 128=center)
        // [7]:    Brake (L2, 0..255)
        // [8]:    Gas   (R2, 0..255)
        private val HID_REPORT_DESC = intArrayOf(
            0x05, 0x01,       // Usage Page (Generic Desktop)
            0x09, 0x05,       // Usage (Game Pad)
            0xA1, 0x01,       // Collection (Application)
            0xA1, 0x00,       //   Collection (Physical)
            // 16 Buttons
            0x05, 0x09,       //     Usage Page (Button)
            0x19, 0x01,       //     Usage Minimum (Button 1)
            0x29, 0x10,       //     Usage Maximum (Button 16)
            0x15, 0x00,       //     Logical Minimum (0)
            0x25, 0x01,       //     Logical Maximum (1)
            0x95, 0x10,       //     Report Count (16)
            0x75, 0x01,       //     Report Size (1)
            0x81, 0x02,       //     Input (Data,Var,Abs)
            // Hat Switch (D-Pad, 4 bits + 4 bits pad)
            0x05, 0x01,       //     Usage Page (Generic Desktop)
            0x09, 0x39,       //     Usage (Hat switch)
            0x15, 0x00,       //     Logical Minimum (0)
            0x25, 0x07,       //     Logical Maximum (7)
            0x35, 0x00,       //     Physical Minimum (0)
            0x46, 0x3B, 0x01, //     Physical Maximum (315)
            0x65, 0x14,       //     Unit (Eng Rot: Angular Pos)
            0x75, 0x04,       //     Report Size (4)
            0x95, 0x01,       //     Report Count (1)
            0x81, 0x42,       //     Input (Data,Var,Abs,Null)
            0x75, 0x04,       //     Report Size (4)
            0x95, 0x01,       //     Report Count (1)
            0x81, 0x03,       //     Input (Const,Var,Abs)
            // 4 Analog Axes: X, Y, Z, Rz (0..255)
            0x05, 0x01,       //     Usage Page (Generic Desktop)
            0x09, 0x30,       //     Usage (X)
            0x09, 0x31,       //     Usage (Y)
            0x09, 0x32,       //     Usage (Z)
            0x09, 0x35,       //     Usage (Rz)
            0x15, 0x00,       //     Logical Minimum (0)
            0x26, 0xFF, 0x00, //     Logical Maximum (255)
            0x75, 0x08,       //     Report Size (8)
            0x95, 0x04,       //     Report Count (4)
            0x81, 0x02,       //     Input (Data,Var,Abs)
            // Analog Triggers: Brake (L2) & Accelerator (R2)
            0x05, 0x02,       //     Usage Page (Simulation Controls)
            0x09, 0xC5,       //     Usage (Brake)
            0x09, 0xC4,       //     Usage (Accelerator)
            0x15, 0x00,       //     Logical Minimum (0)
            0x26, 0xFF, 0x00, //     Logical Maximum (255)
            0x75, 0x08,       //     Report Size (8)
            0x95, 0x02,       //     Report Count (2)
            0x81, 0x02,       //     Input (Data,Var,Abs)
            0xC0,             //   End Collection
            0xC0              // End Collection
        ).map { it.toByte() }.toByteArray()

        // Button bit indices (Linux/Android standard gamepad mapping)
        const val BTN_CROSS = 0    // A / Cross
        const val BTN_CIRCLE = 1   // B / Circle
        const val BTN_SQUARE = 3   // X / Square
        const val BTN_TRIANGLE = 4 // Y / Triangle
        const val BTN_L1 = 6
        const val BTN_R1 = 7
        const val BTN_L2 = 8
        const val BTN_R2 = 9
        const val BTN_SELECT = 10
        const val BTN_START = 11
        const val BTN_HOME = 12
    }

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "r4xpad-uhid").apply { isDaemon = true }
    }
    private val connected = AtomicBoolean(false)
    private var dadb: Dadb? = null
    private var serverStream: AdbStream? = null
    private var controlStream: AdbStream? = null
    @Volatile private var controlOut: DataOutputStream? = null
    @Volatile var currentHost: String = ""
    @Volatile var currentPort: Int = 5555
    @Volatile var targetDisplayId: Int = 0
    @Volatile var availableDisplays: List<Pair<Int, String>> = emptyList()

    // Gamepad state
    private val stateLock = Any()
    @Volatile private var buttonsMask = 0
    @Volatile private var dpadUp = false
    @Volatile private var dpadDown = false
    @Volatile private var dpadLeft = false
    @Volatile private var dpadRight = false
    @Volatile private var lx = 128
    @Volatile private var ly = 128
    @Volatile private var rx = 128
    @Volatile private var ry = 128
    @Volatile private var lt = 0
    @Volatile private var rt = 0
    @Volatile var invertLeftY = false
    @Volatile var invertRightY = false

    private fun loadOrCreateKeyPair(): AdbKeyPair {
        val priv = File(context.filesDir, "adbkey")
        val pub = File(context.filesDir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) {
            AdbKeyPair.generate(priv, pub)
        }
        return AdbKeyPair.read(priv, pub)
    }

    fun connect(host: String, port: Int = 5555) {
        executor.execute {
            try {
                closeInternal()
                currentHost = host
                currentPort = port
                onStatus(false, "Menghubungkan ke $host:$port...")
                val kp = loadOrCreateKeyPair()
                val conn = Dadb.create(host, port, kp)
                dadb = conn

                // Deteksi display virtual/DeX agar HOME/BACK tidak salah sasaran ke layar utama
                val displays = parseDisplays(conn)
                availableDisplays = displays
                val dex = displays.firstOrNull { it.first != 0 }
                targetDisplayId = dex?.first ?: 0

                val localJar = File(context.cacheDir, "r4xpad-server.jar")
                context.assets.open("scrcpy-server.jar").use { input ->
                    localJar.outputStream().use { output -> input.copyTo(output) }
                }
                conn.push(localJar, REMOTE_SERVER)

                val scid = Random.nextInt(1, 0x7FFFFFFF)
                val scidHex = String.format("%08x", scid)
                val socketName = "localabstract:scrcpy_$scidHex"

                val cmd = listOf(
                    "CLASSPATH=$REMOTE_SERVER",
                    "app_process", "/", "com.genymobile.scrcpy.Server", SCRCPY_VERSION,
                    "scid=$scidHex",
                    "tunnel_forward=true",
                    "send_dummy_byte=true",
                    "send_device_meta=false",
                    "video=false",
                    "audio=false",
                    "control=true",
                    "cleanup=false",
                    "log_level=warn"
                ).joinToString(" ")

                serverStream = conn.open("shell:$cmd")

                var cs: AdbStream? = null
                var lastErr: Exception? = null
                for (i in 0 until 25) {
                    try {
                        cs = conn.open(socketName)
                        break
                    } catch (e: Exception) {
                        lastErr = e
                        SystemClock.sleep(200)
                    }
                }
                if (cs == null) {
                    throw IOException("Gagal membuka control socket: ${lastErr?.message}")
                }
                controlStream = cs
                // Consume dummy byte
                cs.source.inputStream().read()
                val out = DataOutputStream(cs.sink.outputStream())
                controlOut = out

                // Register real virtual HID gamepad via /dev/uhid
                // Gunakan VID:PID netral (0x1209:0x5234) agar Android memakai Generic.kl
                // (TIDAK pakai 0x045E:0x02E0 yang memicu Vendor_045e_Product_02e0.kl & mengacak tombol/axis!)
                val devName = "R4xPad Gamepad".toByteArray(Charsets.UTF_8)
                out.writeByte(TYPE_UHID_CREATE)
                out.writeShort(GAMEPAD_ID)
                out.writeShort(0x1209) // pid.codes generic VID -> Generic.kl
                out.writeShort(0x5234) // R4xPad PID
                out.writeByte(devName.size)
                out.write(devName)
                out.writeShort(HID_REPORT_DESC.size)
                out.write(HID_REPORT_DESC)
                out.flush()

                connected.set(true)
                resetState()
                sendReportNow()
                val dispLabel = if (targetDisplayId != 0) "DeX #$targetDisplayId" else "Main #0"
                onStatus(true, "UHID OK · $host:$port ($dispLabel)")
            } catch (e: Exception) {
                Log.e(TAG, "UHID connect failed", e)
                connected.set(false)
                onStatus(false, "Gagal $host:$port: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun parseDisplays(conn: Dadb): List<Pair<Int, String>> {
        return try {
            val out = conn.shell("dumpsys display").output
            val list = mutableListOf<Pair<Int, String>>()
            val regex = Regex("""mBaseDisplayInfo=DisplayInfo\{"([^"]+)",\s*displayId\s+(\d+).*?real\s+(\d+)\s*x\s*(\d+)""")
            for (line in out.lineSequence()) {
                val m = regex.find(line) ?: continue
                val name = m.groupValues[1]
                val id = m.groupValues[2].toIntOrNull() ?: continue
                val w = m.groupValues[3]
                val h = m.groupValues[4]
                if (list.none { it.first == id }) {
                    val label = if (id == 0) "Main #0 (${w}x${h})" else "DeX #$id · $name (${w}x${h})"
                    list.add(id to label)
                }
            }
            if (list.isEmpty()) list.add(0 to "Main #0")
            list.sortedByDescending { it.first }
        } catch (_: Exception) {
            listOf(0 to "Main #0")
        }
    }

    fun selectDisplay(displayId: Int) {
        targetDisplayId = displayId
        val dispLabel = if (displayId != 0) "DeX #$displayId" else "Main #0"
        if (connected.get()) {
            onStatus(true, "UHID OK · $currentHost:$currentPort ($dispLabel)")
        }
    }

    private fun hatValue(): Int {
        return when {
            dpadUp && dpadRight -> 1
            dpadDown && dpadRight -> 3
            dpadDown && dpadLeft -> 5
            dpadUp && dpadLeft -> 7
            dpadUp -> 0
            dpadRight -> 2
            dpadDown -> 4
            dpadLeft -> 6
            else -> 8 // neutral
        }
    }

    private fun sendReportNow() {
        val out = controlOut ?: return
        val report = synchronized(stateLock) {
            val mask = buttonsMask
            byteArrayOf(
                (mask and 0xFF).toByte(),
                ((mask ushr 8) and 0xFF).toByte(),
                (hatValue() and 0x0F).toByte(),
                (lx and 0xFF).toByte(),
                (ly and 0xFF).toByte(),
                (rx and 0xFF).toByte(),
                (ry and 0xFF).toByte(),
                (lt and 0xFF).toByte(),
                (rt and 0xFF).toByte()
            )
        }
        try {
            out.writeByte(TYPE_UHID_INPUT)
            out.writeShort(GAMEPAD_ID)
            out.writeShort(report.size)
            out.write(report)
            out.flush()
        } catch (e: Exception) {
            Log.w(TAG, "UHID write error: ${e.message}")
            connected.set(false)
            onStatus(false, "UHID Terputus")
        }
    }

    private fun resetState() {
        synchronized(stateLock) {
            buttonsMask = 0
            dpadUp = false
            dpadDown = false
            dpadLeft = false
            dpadRight = false
            lx = 128
            ly = 128
            rx = 128
            ry = 128
            lt = 0
            rt = 0
        }
    }

    private fun scheduleReport() {
        if (!connected.get() || executor.isShutdown) return
        runCatching { executor.execute { sendReportNow() } }
    }

    fun setButton(bit: Int, pressed: Boolean) {
        synchronized(stateLock) {
            buttonsMask = if (pressed) {
                buttonsMask or (1 shl bit)
            } else {
                buttonsMask and (1 shl bit).inv()
            }
            if (bit == BTN_L2) lt = if (pressed) 255 else 0
            if (bit == BTN_R2) rt = if (pressed) 255 else 0
        }
        scheduleReport()
    }

    fun setDpad(dir: String, pressed: Boolean) {
        synchronized(stateLock) {
            when (dir) {
                "up" -> dpadUp = pressed
                "down" -> dpadDown = pressed
                "left" -> dpadLeft = pressed
                "right" -> dpadRight = pressed
            }
        }
        scheduleReport()
    }

    fun setLeftStick(dx: Float, dy: Float) {
        val adjY = if (invertLeftY) -dy else dy
        synchronized(stateLock) {
            lx = ((dx.coerceIn(-1f, 1f) + 1f) * 127.5f).roundToInt().coerceIn(0, 255)
            ly = ((adjY.coerceIn(-1f, 1f) + 1f) * 127.5f).roundToInt().coerceIn(0, 255)
        }
        scheduleReport()
    }

    fun setRightStick(dx: Float, dy: Float) {
        val adjY = if (invertRightY) -dy else dy
        synchronized(stateLock) {
            rx = ((dx.coerceIn(-1f, 1f) + 1f) * 127.5f).roundToInt().coerceIn(0, 255)
            ry = ((adjY.coerceIn(-1f, 1f) + 1f) * 127.5f).roundToInt().coerceIn(0, 255)
        }
        scheduleReport()
    }

    fun sendKeyTap(keyCode: Int) {
        if (!connected.get() || executor.isShutdown) return
        val dispId = targetDisplayId
        runCatching { executor.execute {
            val conn = dadb
            if (conn != null && dispId != 0) {
                try {
                    conn.shell("input -d $dispId keyevent $keyCode")
                    return@execute
                } catch (_: Exception) { }
            }
            val out = controlOut ?: return@execute
            try {
                out.writeByte(TYPE_INJECT_KEYCODE)
                out.writeByte(0) // ACTION_DOWN
                out.writeInt(keyCode)
                out.writeInt(0)
                out.writeInt(0)
                out.writeByte(TYPE_INJECT_KEYCODE)
                out.writeByte(1) // ACTION_UP
                out.writeInt(keyCode)
                out.writeInt(0)
                out.writeInt(0)
                out.flush()
            } catch (_: Exception) { }
        } }
    }

    private fun closeInternal() {
        val out = controlOut
        if (out != null && connected.get()) {
            runCatching {
                out.writeByte(TYPE_UHID_DESTROY)
                out.writeShort(GAMEPAD_ID)
                out.flush()
            }
        }
        connected.set(false)
        controlOut = null
        runCatching { controlStream?.close() }
        runCatching { serverStream?.close() }
        runCatching { dadb?.close() }
        controlStream = null
        serverStream = null
        dadb = null
    }

    fun close() {
        runCatching {
            if (!executor.isShutdown) executor.execute { closeInternal() }
        }
        executor.shutdown()
    }
}
