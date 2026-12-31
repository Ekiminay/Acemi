// ==================== PARÇA 1 / 4 BAŞLANGIÇ ====================
package com.ft991a.cockpit

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private val actionUsbPerm = "com.ft991a.cockpit.USB_PERMISSION"
    private lateinit var usbManager: UsbManager
    private var serialPort: UsbSerialPort? = null
    private val ioLock = Any()
    private val ui = Handler(Looper.getMainLooper())

    private var frekansHz: Long = 145_500_000L
    private var girisTampon = ""
    private var modIdx = 0
    private val modlar = listOf("FM" to "4", "USB" to "2", "LSB" to "1", "C4FM" to "E", "AM" to "5")
    private var shiftIdx = 0
    private val shiftler = listOf("SIMP" to "OS00;", "+" to "OS01;", "-" to "OS02;")
    private val offsetler = listOf(100_000L, 600_000L, 1_600_000L, 5_000_000L, 7_600_000L)
    private var offsetHz = 600_000L
    private val tonlar = listOf("OFF", "67.0", "71.9", "77.0", "82.5", "88.5", "94.8", "100.0", "110.9", "123.0", "141.3", "156.7")
    private var tonIdx = 0
    private var scanAktif = false

    private lateinit var lblUsb: TextView
    private lateinit var lblAtas: TextView
    private lateinit var lblBar: TextView
    private lateinit var barS: ProgressBar
    private lateinit var barSwr: ProgressBar
    private lateinit var lblFrekans: TextView
    private lateinit var lblDurum: TextView
    private lateinit var btnGir: Button
    private lateinit var btnMod: Button
    private lateinit var btnScan: Button
    private lateinit var btnShift: Button
    private lateinit var btnOffset: Button
    private lateinit var btnTon: Button

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                actionUsbPerm -> {
                    val device: UsbDevice? = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && device != null) {
                        baglan(device)
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> usbTaraVeBaglan()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> baglantiyiKapat()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        arayuzOlustur()
        tamEkranYap()

        val filter = IntentFilter().apply {
            addAction(actionUsbPerm)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(usbReceiver, filter)
        }

        usbTaraVeBaglan()
        canliDonguBaslat()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        baglantiyiKapat()
        unregisterReceiver(usbReceiver)
        super.onDestroy()
    }

    private fun tamEkranYap() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
        }
    }
// ==================== PARÇA 1 / 4 BİTİŞ ======================
// ==================== PARÇA 2 / 4 BAŞLANGIÇ ====================
    private fun usbTaraVeBaglan() {
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        if (drivers.isEmpty()) {
            lblDurum.text = "FT-991A USB bekleniyor (Simülasyon)"
            return
        }
        val dev = drivers.first().device
        if (usbManager.hasPermission(dev)) {
            baglan(dev)
        } else {
            val pi = PendingIntent.getBroadcast(
                this, 0, Intent(actionUsbPerm),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            usbManager.requestPermission(dev, pi)
        }
    }

    private fun baglan(device: UsbDevice) {
        thread {
            val driver = UsbSerialProber.getDefaultProber().probeDevice(device) ?: return@thread
            val conn = usbManager.openDevice(device) ?: return@thread
            for (port in driver.ports) {
                try {
                    port.open(conn)
                    port.setParameters(38400, 8, UsbSerialPort.STOPBITS_2, UsbSerialPort.PARITY_NONE)
                    port.dtr = true
                    port.rts = true
                    Thread.sleep(100)
                    port.write("ID;".toByteArray(Charsets.US_ASCII), 300)
                    val buf = ByteArray(32)
                    val n = port.read(buf, 400)
                    val yanit = String(buf, 0, n.coerceAtLeast(0), Charsets.US_ASCII)
                    if (yanit.contains("ID0670") || yanit.contains("ID0570")) {
                        synchronized(ioLock) { serialPort = port }
                        catGonder("PC005;", false)
                        val ex141 = catGonder("EX141;", true)
                        ui.post {
                            lblUsb.text = "USB OK"
                            lblUsb.setBackgroundColor(Color.parseColor("#0284c7"))
                            lblAtas.text = if (ex141.startsWith("EX1413")) "ATAS OK" else "ATAS ?"
                            lblAtas.setBackgroundColor(
                                Color.parseColor(if (ex141.startsWith("EX1413")) "#059669" else "#475569")
                            )
                            lblDurum.text = "FT-991A Bağlandı @ 38400 (5W)"
                        }
                        return@thread
                    }
                    port.close()
                } catch (_: Exception) {
                    try { port.close() } catch (_: Exception) {}
                }
            }
        }
    }

    private fun baglantiyiKapat() {
        synchronized(ioLock) {
            try { serialPort?.write("TX0;".toByteArray(Charsets.US_ASCII), 150) } catch (_: Exception) {}
            try { serialPort?.close() } catch (_: Exception) {}
            serialPort = null
        }
        ui.post {
            lblUsb.text = "USB YOK"
            lblUsb.setBackgroundColor(Color.parseColor("#475569"))
        }
    }

    private fun catGonder(cmd: String, yanitBekle: Boolean): String {
        synchronized(ioLock) {
            val p = serialPort ?: return ""
            return try {
                val temiz = if (cmd.endsWith(";")) cmd else "$cmd;"
                p.purgeHwBuffers(true, false)
                p.write(temiz.toByteArray(Charsets.US_ASCII), 250)
                if (!yanitBekle) return "OK"
                val sb = StringBuilder()
                val tek = ByteArray(1)
                val bitis = System.currentTimeMillis() + 250
                while (System.currentTimeMillis() < bitis) {
                    val n = p.read(tek, 60)
                    if (n > 0) {
                        val c = tek[0].toInt().toChar()
                        sb.append(c)
                        if (c == ';') break
                    }
                }
                sb.toString().trim()
            } catch (_: Exception) {
                ""
            }
        }
    }

    private fun swrKalibre(ham: Int): Double = when {
        ham <= 64 -> 1.0 + (ham / 64.0) * 0.5
        ham <= 128 -> 1.5 + ((ham - 64) / 64.0) * 0.5
        ham <= 192 -> 2.0 + ((ham - 128) / 64.0) * 1.0
        else -> 3.0 + ((ham - 192) / 63.0) * 2.0
    }

    private fun canliDonguBaslat() {
        thread {
            while (!isFinishing) {
                if (serialPort != null) {
                    val fa = catGonder("FA;", true)
                    val rm5 = catGonder("RM5;", true)
                    val rm6 = catGonder("RM6;", true)
                    val sm0 = catGonder("SM0;", true)
                    val pwrHam = rm5.drop(3).take(3).toIntOrNull() ?: 0
                    val swrHam = rm6.drop(3).take(3).toIntOrNull() ?: 0
                    val smHam = sm0.drop(3).take(3).toIntOrNull() ?: 0
                    val swr = swrKalibre(swrHam)
                    ui.post {
                        if (fa.startsWith("FA") && fa.length >= 11) {
                            fa.substring(2, 11).toLongOrNull()?.let { hz ->
                                if (hz > 0) {
                                    frekansHz = hz
                                    lblFrekans.text = String.format(Locale.US, "%.3f", hz / 1_000_000.0)
                                }
                            }
                        }
                        barS.progress = ((if (pwrHam > 0) pwrHam else smHam) * 100 / 255).coerceIn(0, 100)
                        barSwr.progress = (((swr - 1.0) / 4.0) * 100).roundToInt().coerceIn(0, 100)
                        lblBar.text = String.format(Locale.US, "S:%d  |  SWR:%.1f", barS.progress, swr)
                    }
                }
                Thread.sleep(200)
            }
        }
    }
// ==================== PARÇA 2 / 4 BİTİŞ ======================
// ==================== PARÇA 3 / 4 BAŞLANGIÇ ====================
    private fun surguEkle(kap: LinearLayout, etiket: String, min: Int, max: Int, bas: Int, birim: String, onDegis: (Int) -> Unit) {
        val satir = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 2, 8, 2)
        }
        val tvAd = TextView(this).apply {
            text = etiket
            setTextColor(Color.parseColor("#38bdf8"))
            typeface = Typeface.MONOSPACE
            textSize = 11f
            width = 96
        }
        val tvVal = TextView(this).apply {
            text = "$bas$birim"
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
            textSize = 11f
            gravity = Gravity.END
            width = 110
        }
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (bas - min).coerceIn(0, max - min)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + min
                    tvVal.text = "$v$birim"
                    if (fromUser) thread { onDegis(v) }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        satir.addView(tvAd)
        satir.addView(sb)
        satir.addView(tvVal)
        kap.addView(satir)
    }

    private fun uzunBasmaBagla(btn: Button, kisa: () -> Unit, uzun: () -> Unit) {
        var tetiklendi = false
        val runnable = Runnable {
            tetiklendi = true
            uzun()
        }
        btn.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    tetiklendi = false
                    ui.postDelayed(runnable, 650)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(runnable)
                    if (e.action == MotionEvent.ACTION_UP && !tetiklendi) kisa()
                }
            }
            true
        }
    }

    private fun arayuzOlustur() {
        val kok = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#060911"))
            setPadding(12, 12, 12, 12)
        }

        val ust = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0f172a"))
            setPadding(12, 8, 12, 8)
        }
        ust.addView(TextView(this).apply {
            text = "FT-991A  "
            setTextColor(Color.parseColor("#38bdf8"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        })
        lblUsb = TextView(this).apply {
            text = "USB YOK"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            setPadding(14, 6, 14, 6)
            setOnClickListener { usbTaraVeBaglan() }
        }
        ust.addView(lblUsb)
        lblAtas = TextView(this).apply {
            text = "ATAS ?"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            setPadding(14, 6, 14, 6)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = 10
            }
        }
        ust.addView(lblAtas)
        kok.addView(ust)

        val metreKart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0f172a"))
            setPadding(8, 8, 8, 8)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 8
            }
        }
        lblBar = TextView(this).apply {
            text = "S:0  |  SWR:1.0"
            setTextColor(Color.parseColor("#38bdf8"))
            typeface = Typeface.MONOSPACE
            textSize = 12f
        }
        barS = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        barSwr = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        metreKart.addView(lblBar)
        metreKart.addView(barS)
        metreKart.addView(barSwr)

        surguEkle(metreKart, "RF", 5, 100, 5, "W") { w -> catGonder(String.format(Locale.US, "PC%03d;", w), false) }
        surguEkle(metreKart, "SES", 0, 255, 80, "") { v -> catGonder(String.format(Locale.US, "AG0%03d;", v), false) }
        surguEkle(metreKart, "RFG", 0, 255, 255, "") { v -> catGonder(String.format(Locale.US, "RG0%03d;", v), false) }
        surguEkle(metreKart, "SQL", 0, 100, 30, "%") { v -> catGonder(String.format(Locale.US, "SQ0%03d;", v), false) }
// ==================== PARÇA 3 / 4 BİTİŞ ======================
// ==================== PARÇA 4 / 4 BAŞLANGIÇ ====================
        surguEkle(metreKart, "MIC", 0, 100, 50, "%") { v -> catGonder(String.format(Locale.US, "MG%03d;", v), false) }
        kok.addView(metreKart)

        lblFrekans = TextView(this).apply {
            text = "145.500"
            setTextColor(Color.parseColor("#cbd5e1"))
            setBackgroundColor(Color.parseColor("#0f172a"))
            textSize = 48f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 20)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 8
            }
        }
        kok.addView(lblFrekans)

        val btnPtt = Button(this).apply {
            text = "PTT (MANDAL)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#16a34a"))
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 120).apply {
                topMargin = 8
            }
            setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.setBackgroundColor(Color.parseColor("#dc2626"))
                        thread { catGonder("TX1;", false) }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.setBackgroundColor(Color.parseColor("#16a34a"))
                        thread { catGonder("TX0;", false) }
                    }
                }
                true
            }
        }
        kok.addView(btnPtt)

        val tusGrid = GridLayout(this).apply {
            columnCount = 4
            rowCount = 3
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = 8
            }
        }
        val tuslar = listOf("7", "8", "9", "⌫", "4", "5", "6", ".", "1", "2", "3", "0")
        tuslar.forEach { t ->
            tusGrid.addView(Button(this).apply {
                text = t
                textSize = 20f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(if (t == "⌫" || t == ".") "#475569" else "#1e293b"))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(4, 4, 4, 4)
                }
                setOnClickListener {
                    girisTampon = if (t == "⌫") girisTampon.dropLast(1) else girisTampon + t
                    btnGir.text = if (girisTampon.isEmpty()) "GİR (MHz -> VFO)" else "GİR: $girisTampon MHz"
                }
            })
        }
        kok.addView(tusGrid)

        btnGir = Button(this).apply {
            text = "GİR (MHz -> VFO)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#059669"))
            textSize = 15f
            setOnClickListener {
                val mhz = girisTampon.trimEnd('.').toDoubleOrNull()
                if (mhz != null) {
                    val hz = (mhz * 1_000_000.0).roundToInt().toLong()
                    if (hz in 30_000L..470_000_000L) {
                        frekansHz = hz
                        lblFrekans.text = String.format(Locale.US, "%.3f", hz / 1_000_000.0)
                        thread { catGonder(String.format(Locale.US, "FA%09d;", hz), false) }
                    }
                }
                girisTampon = ""
                text = "GİR (MHz -> VFO)"
            }
        }
        kok.addView(btnGir)

        val altAyar = GridLayout(this).apply {
            columnCount = 3
            rowCount = 2
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 180).apply {
                topMargin = 6
            }
        }
        fun hucreEkle(btn: Button) {
            btn.setTextColor(Color.WHITE)
            btn.textSize = 12f
            btn.layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                height = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(4, 4, 4, 4)
            }
            altAyar.addView(btn)
        }

        btnMod = Button(this).apply {
            text = "MOD\nFM"
            setBackgroundColor(Color.parseColor("#1d4ed8"))
            setOnClickListener {
                modIdx = (modIdx + 1) % modlar.size
                val (ad, kod) = modlar[modIdx]
                text = "MOD\n$ad"
                thread { catGonder("MD0$kod;", false) }
            }
        }
        btnScan = Button(this).apply {
            text = "SCAN\nKAPALI"
            setBackgroundColor(Color.parseColor("#0284c7"))
            setOnClickListener {
                scanAktif = !scanAktif
                text = if (scanAktif) "SCAN\nAÇIK" else "SCAN\nKAPALI"
                setBackgroundColor(Color.parseColor(if (scanAktif) "#dc2626" else "#0284c7"))
                thread { catGonder(if (scanAktif) "SC1;" else "SC0;", false) }
            }
        }
        btnShift = Button(this).apply {
            text = "SHIFT\nSIMP"
            setBackgroundColor(Color.parseColor("#475569"))
        }
        uzunBasmaBagla(
            btnShift,
            kisa = {
                shiftIdx = (shiftIdx + 1) % shiftler.size
                val (ad, cmd) = shiftler[shiftIdx]
                btnShift.text = "SHIFT\n$ad"
                thread { catGonder(cmd, false) }
            },
            uzun = {
                shiftIdx = 0
                btnShift.text = "SHIFT\nSIMP"
                thread { catGonder("OS00;", false) }
            }
        )
        btnOffset = Button(this).apply {
            text = "OFFSET\n600k"
            setBackgroundColor(Color.parseColor("#334155"))
        }
        uzunBasmaBagla(
            btnOffset,
            kisa = {
                val next = (offsetler.indexOf(offsetHz) + 1) % offsetler.size
                offsetHz = offsetler[next]
                btnOffset.text = "OFFSET\n${offsetHz / 1000}k"
                thread { catGonder(String.format(Locale.US, "EX092%08d;", offsetHz), false) }
            },
            uzun = {
                offsetHz = 0L
                btnOffset.text = "OFFSET\nOFF"
                thread { catGonder("EX09200000000;", false) }
            }
        )
        btnTon = Button(this).apply {
            text = "TON\nOFF"
            setBackgroundColor(Color.parseColor("#475569"))
        }
        uzunBasmaBagla(
            btnTon,
            kisa = {
                tonIdx = (tonIdx + 1) % tonlar.size
                val t = tonlar[tonIdx]
                btnTon.text = "TON\n$t"
                val cmd = if (t == "OFF") "CT00;" else String.format(Locale.US, "CT02;CN00%02d;", (tonIdx - 1).coerceAtLeast(0))
                thread { catGonder(cmd, false) }
            },
            uzun = {
                tonIdx = 0
                btnTon.text = "TON\nOFF"
                thread { catGonder("CT00;", false) }
            }
        )

        hucreEkle(btnMod)
        hucreEkle(btnScan)
        hucreEkle(btnShift)
        hucreEkle(btnOffset)
        hucreEkle(btnTon)
        kok.addView(altAyar)

        lblDurum = TextView(this).apply {
            text = "FT-991A Android Kokpit Hazır"
            setTextColor(Color.parseColor("#38bdf8"))
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setPadding(4, 8, 4, 0)
        }
        kok.addView(lblDurum)

        setContentView(kok)
    }
}
// ==================== PARÇA 4 / 4 BİTİŞ ======================
