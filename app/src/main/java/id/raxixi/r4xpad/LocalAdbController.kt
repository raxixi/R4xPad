package id.raxixi.r4xpad

import android.content.Context
import android.util.Log
import dadb.AdbKeyPair
import dadb.AdbStream
import dadb.Dadb
import java.io.File
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class TargetDisplay(
    val id: Int,
    val label: String,
    val width: Int,
    val height: Int
)

class LocalAdbController(
    private val context: Context,
    private val onStatus: (connected: Boolean, msg: String) -> Unit
) {
    companion object {
        private const val TAG = "R4xPad"
    }

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "r4xpad-adb").apply { isDaemon = true }
    }
    private val connected = AtomicBoolean(false)
    private var dadb: Dadb? = null
    private var shellStream: AdbStream? = null
    @Volatile private var shellOut: OutputStream? = null
    @Volatile var targetDisplayId: Int = 0
    @Volatile var targetWidth: Int = 1920
    @Volatile var targetHeight: Int = 1080
    @Volatile private var cursorX: Float = 960f
    @Volatile private var cursorY: Float = 540f

    private fun loadOrCreateKeyPair(): AdbKeyPair {
        val priv = File(context.filesDir, "adbkey")
        val pub = File(context.filesDir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) {
            AdbKeyPair.generate(priv, pub)
        }
        return AdbKeyPair.read(priv, pub)
    }

    fun connect(host: String = "127.0.0.1", port: Int = 5555, onDisplays: ((List<TargetDisplay>) -> Unit)? = null) {
        executor.execute {
            try {
                closeInternal()
                val kp = loadOrCreateKeyPair()
                val conn = Dadb.create(host, port, kp)
                dadb = conn

                val displays = parseDisplays(conn)
                val dex = displays.firstOrNull { it.id != 0 } ?: displays.firstOrNull()
                if (dex != null) {
                    targetDisplayId = dex.id
                    targetWidth = dex.width
                    targetHeight = dex.height
                    cursorX = dex.width / 2f
                    cursorY = dex.height / 2f
                }

                val st = conn.open("shell:sh")
                shellStream = st
                shellOut = st.sink.outputStream()
                connected.set(true)

                val label = if (targetDisplayId != 0) "DeX #$targetDisplayId" else "Main #0"
                onStatus(true, "ADB OK · $label")
                onDisplays?.invoke(displays)
            } catch (e: Exception) {
                Log.e(TAG, "Connect failed", e)
                connected.set(false)
                onStatus(false, "ADB Error: ${e.javaClass.simpleName}")
            }
        }
    }

    fun refreshDisplays(onDisplays: (List<TargetDisplay>) -> Unit) {
        executor.execute {
            val conn = dadb ?: return@execute
            try {
                val list = parseDisplays(conn)
                onDisplays(list)
            } catch (e: Exception) {
                Log.w(TAG, "Refresh displays error: ${e.message}")
            }
        }
    }

    private fun parseDisplays(conn: Dadb): List<TargetDisplay> {
        val out = conn.shell("dumpsys display").output
        val list = mutableListOf<TargetDisplay>()
        val regex = Regex("""mBaseDisplayInfo=DisplayInfo\{"([^"]+)",\s*displayId\s+(\d+).*?real\s+(\d+)\s*x\s*(\d+)""")
        for (line in out.lineSequence()) {
            val m = regex.find(line) ?: continue
            val name = m.groupValues[1]
            val id = m.groupValues[2].toIntOrNull() ?: continue
            val w = m.groupValues[3].toIntOrNull() ?: 1920
            val h = m.groupValues[4].toIntOrNull() ?: 1080
            val label = if (id == 0) "Main #0 (${w}x${h})" else "DeX #$id · $name (${w}x${h})"
            if (list.none { it.id == id }) {
                list.add(TargetDisplay(id, label, w, h))
            }
        }
        if (list.isEmpty()) {
            list.add(TargetDisplay(0, "Main #0 (1080x2400)", 1080, 2400))
        }
        return list.sortedByDescending { it.id }
    }

    fun selectDisplay(display: TargetDisplay) {
        targetDisplayId = display.id
        targetWidth = display.width
        targetHeight = display.height
        cursorX = display.width / 2f
        cursorY = display.height / 2f
        val lbl = if (display.id != 0) "DeX #${display.id}" else "Main #0"
        onStatus(connected.get(), "ADB OK · $lbl")
    }

    private fun sendShellLine(cmd: String) {
        if (!connected.get()) return
        executor.execute {
            val out = shellOut ?: return@execute
            try {
                out.write((cmd + "\n").toByteArray())
                out.flush()
            } catch (e: Exception) {
                Log.w(TAG, "Shell write error: ${e.message}")
                connected.set(false)
                onStatus(false, "ADB Terputus")
            }
        }
    }

    fun sendKey(keyCode: Int) {
        sendShellLine("input -d $targetDisplayId keyevent $keyCode")
    }

    fun tapAtCursor() {
        sendShellLine("input -d $targetDisplayId tap ${cursorX.toInt()} ${cursorY.toInt()}")
    }

    fun sendSwipeDelta(dx: Float, dy: Float) {
        val d = targetDisplayId
        val cx = (targetWidth / 2f).toInt()
        val cy = (targetHeight / 2f).toInt()
        val ex = (cx + dx).toInt().coerceIn(0, targetWidth)
        val ey = (cy + dy).toInt().coerceIn(0, targetHeight)
        sendShellLine("input -d $d swipe $cx $cy $ex $ey 120")
    }

    fun sendText(text: String) {
        val escaped = text.replace(" ", "%s").replace("'", "")
        if (escaped.isNotEmpty()) {
            sendShellLine("input -d $targetDisplayId text '$escaped'")
        }
    }

    private fun closeInternal() {
        connected.set(false)
        shellOut = null
        runCatching { shellStream?.close() }
        runCatching { dadb?.close() }
        shellStream = null
        dadb = null
    }

    fun close() {
        executor.execute { closeInternal() }
        executor.shutdown()
    }
}
