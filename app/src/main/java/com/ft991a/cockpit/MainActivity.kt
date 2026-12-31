// ==================== PARÇA 1 / 3 BAŞLANGIÇ ====================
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
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val actionUsbPerm = "com.ft991a.cockpit.USB_PERMISSION"
    private lateinit var usbManager: UsbManager
    private var serialPort: UsbSerialPort? = null
    private val ioLock = Any()
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var lblUsb: TextView
    private lateinit var lblAtas: TextView
    private lateinit var lblDurum: TextView
    private lateinit var solPanel: LinearLayout
    private lateinit var sagPanel: LinearLayout

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                actionUsbPerm -> {
                    val dev: UsbDevice? = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && dev != null) {
                        baglan(dev)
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
        iskeletOlustur()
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
// ==================== PARÇA 1 / 3 BİTİŞ ======================
// ==================== PARÇA 2 / 3 BAŞLANGIÇ ====================
    private fun usbTaraVeBaglan() {
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        if (drivers.isEmpty()) {
            lblDurum.text = "USB bekleniyor (1920x1200 yatay iskelet)"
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
// ==================== PARÇA 2 / 3 BİTİŞ ======================
// ==================== PARÇA 3 / 3 BAŞLANGIÇ ====================
    private fun swrKalibre(ham: Int): Double = when {
        ham <= 64 -> 1.0 + (ham / 64.0) * 0.5
        ham <= 128 -> 1.5 + ((ham - 64) / 64.0) * 0.5
        ham <= 192 -> 2.0 + ((ham - 128) / 64.0) * 1.0
        else -> 3.0 + ((ham - 192) / 63.0) * 2.0
    }

    private fun surguEkle(
        kap: LinearLayout,
        etiket: String,
        min: Int,
        max: Int,
        bas: Int,
        birim: String,
        onDegis: (Int) -> Unit
    ) {
        val satir = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 2, 4, 2)
        }
        val tvAd = TextView(this).apply {
            text = etiket
            setTextColor(Color.parseColor("#38bdf8"))
            typeface = Typeface.MONOSPACE
            textSize = 13f
            width = 96
        }
        val tvVal = TextView(this).apply {
            text = "$bas$birim"
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
            textSize = 13f
            gravity = Gravity.END
            width = 110
        }
        val sb = android.widget.SeekBar(this).apply {
            this.max = max - min
            progress = (bas - min).coerceIn(0, max - min)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + min
                    tvVal.text = "$v$birim"
                    if (fromUser) thread { onDegis(v) }
                }
                override fun onStartTrackingTouch(s: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(s: android.widget.SeekBar?) {}
            })
        }
        satir.addView(tvAd)
        satir.addView(sb)
        satir.addView(tvVal)
        kap.addView(satir)
    }

    private fun hafizaPenceresiAc() {
        val dialog = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val kap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#060911"))
            setPadding(16, 12, 16, 12)
        }
        val baslik = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1e1b4b"))
            setPadding(14, 10, 14, 10)
        }
        val tvBaslik = TextView(this).apply {
            text = "FT-991A HAFIZA KANALLARI (MT001-MT117)"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnKapat = android.widget.Button(this).apply {
            text = "GERİ DÖN"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#dc2626"))
            setOnClickListener { dialog.dismiss() }
        }
        baslik.addView(tvBaslik)
        baslik.addView(btnKapat)
        kap.addView(baslik)

        val kaydir = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = 10 }
        }
        val izgara = android.widget.GridLayout(this).apply {
            columnCount = 4
        }
        kaydir.addView(izgara)
        kap.addView(kaydir)
        dialog.setContentView(kap)
        dialog.show()

        thread {
            val modHarita = mapOf(
                '1' to "LSB", '2' to "USB", '3' to "CW", '4' to "FM", '5' to "AM",
                '6' to "RTTY-L", '7' to "CW-R", '8' to "DATA-L", '9' to "RTTY-U",
                'A' to "DATA-FM", 'B' to "FM-N", 'C' to "DATA-U", 'D' to "AM-N", 'E' to "C4FM"
            )
            val shiftHarita = mapOf('0' to "SIMP", '1' to "+", '2' to "-")
            val desen = Regex("""^MT(\d{3})(\d{9})([+-]\d{4})(\d)(\d)([0-9A-E])(\d)(\d)(\d{2})([012])(\d)(.*)$""")
            val liste = mutableListOf<Triple<Int, String, String>>()

            if (serialPort != null) {
                for (ch in 1..117) {
                    val mt = catGonder(String.format(java.util.Locale.US, "MT%03d;", ch), true).trimEnd(';')
                    val m = desen.matchEntire(mt) ?: continue
                    val hz = m.groupValues[2].toLongOrNull() ?: continue
                    if (hz <= 0L) continue
                    val mod = modHarita[m.groupValues[6].first()] ?: "FM"
                    val sh = shiftHarita[m.groupValues[10].first()] ?: "SIMP"
                    val ad = m.groupValues[12].trim().ifEmpty { String.format(java.util.Locale.US, "CH-%02d", ch) }
                    val alt = String.format(java.util.Locale.US, "%.3f [%s %s]", hz / 1_000_000.0, mod, sh)
                    liste.add(Triple(ch, ad, alt))
                }
            }

            if (liste.isEmpty()) {
                liste.addAll(
                    listOf(
                        Triple(1, "2M ÇAĞRI", "145.500 [FM SIMP]"),
                        Triple(2, "70CM ÇAĞRI", "433.500 [FM SIMP]"),
                        Triple(3, "ANKARA R1", "145.625 [FM -]"),
                        Triple(4, "ANKARA R3", "145.675 [FM -]")
                    )
                )
            }

            ui.post {
                tvBaslik.text = "HAFIZA KANALLARI (${liste.size} kanal)"
                liste.forEach { (ch, ad, alt) ->
                    val kart = android.widget.Button(this).apply {
                        text = String.format(java.util.Locale.US, "CH-%02d  %s\n%s", ch, ad.take(12), alt)
                        textSize = 12f
                        setTextColor(Color.WHITE)
                        setBackgroundColor(Color.parseColor("#1e293b"))
                        layoutParams = android.widget.GridLayout.LayoutParams().apply {
                            width = 445
                            height = 110
                            setMargins(6, 6, 6, 6)
                        }
                        setOnClickListener {
                            thread { catGonder(String.format(java.util.Locale.US, "MC%03d;", ch), false) }
                            lblDurum.text = String.format(java.util.Locale.US, "CH-%02d seçildi: %s (%s)", ch, ad, alt)
                            dialog.dismiss()
                        }
                    }
                    izgara.addView(kart)
                }
            }
        }
    }

    private fun iskeletOlustur() {
        val kok = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#060911"))
            setPadding(16, 12, 16, 12)
        }

        val ust = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#0f172a"))
            setPadding(16, 10, 16, 10)
        }
        ust.addView(TextView(this).apply {
            text = "FT-991A  "
            setTextColor(Color.parseColor("#38bdf8"))
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
        })
        lblUsb = TextView(this).apply {
            text = "USB YOK"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            setPadding(18, 8, 18, 8)
            setOnClickListener { usbTaraVeBaglan() }
        }
        ust.addView(lblUsb)
        lblAtas = TextView(this).apply {
            text = "ATAS ?"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            setPadding(18, 8, 18, 8)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = 12 }
        }
        ust.addView(lblAtas)
        val btnHafiza = android.widget.Button(this).apply {
            text = "HAFIZA (CH)"
            textSize = 13f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#6d28d9"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = 12 }
            setOnClickListener { hafizaPenceresiAc() }
        }
        ust.addView(btnHafiza)
        kok.addView(ust)

        val govde = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = 12 }
        }
        solPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0f172a"))
            setPadding(14, 14, 14, 14)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.15f).apply {
                marginEnd = 10
            }
        }
        sagPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0f172a"))
            setPadding(14, 14, 14, 14)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = 10
            }
        }
        govde.addView(solPanel)
        govde.addView(sagPanel)
        kok.addView(govde)

        val lblBar = TextView(this).apply {
            text = "S:0  |  SWR:1.0"
            setTextColor(Color.parseColor("#38bdf8"))
            typeface = Typeface.MONOSPACE
            textSize = 14f
        }
        val barS = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val barSwr = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        solPanel.addView(lblBar)
        solPanel.addView(barS)
        solPanel.addView(barSwr)

        surguEkle(solPanel, "RF", 5, 100, 5, "W") { w -> catGonder(String.format(java.util.Locale.US, "PC%03d;", w), false) }
        surguEkle(solPanel, "SES", 0, 255, 80, "") { v -> catGonder(String.format(java.util.Locale.US, "AG0%03d;", v), false) }
        surguEkle(solPanel, "RFG", 0, 255, 255, "") { v -> catGonder(String.format(java.util.Locale.US, "RG0%03d;", v), false) }
        surguEkle(solPanel, "SQL", 0, 100, 30, "%") { v -> catGonder(String.format(java.util.Locale.US, "SQ0%03d;", v), false) }
        surguEkle(solPanel, "MIC", 0, 100, 50, "%") { v -> catGonder(String.format(java.util.Locale.US, "MG%03d;", v), false) }

        val lblFrekans = TextView(this).apply {
            text = "145.500"
            setTextColor(Color.parseColor("#cbd5e1"))
            textSize = 72f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        solPanel.addView(lblFrekans)
        val adimSatir = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 76
            ).apply { bottomMargin = 8 }
        }
        val btnChEksi = android.widget.Button(this).apply {
            text = "◀  KANAL -"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1e293b"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = 6 }
            setOnClickListener { thread { catGonder("DN;", false) } }
        }
        val btnChArti = android.widget.Button(this).apply {
            text = "KANAL +  ▶"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1e293b"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = 6 }
            setOnClickListener { thread { catGonder("UP;", false) } }
        }
        adimSatir.addView(btnChEksi)
        adimSatir.addView(btnChArti)
        solPanel.addView(adimSatir)

        val btnPtt = android.widget.Button(this).apply {
            text = "PTT (MANDAL)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#16a34a"))
            textSize = 22f
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 128)
            setOnTouchListener { v, e ->
                when (e.action) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        v.setBackgroundColor(Color.parseColor("#dc2626"))
                        thread { catGonder("TX1;", false) }
                    }
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                        v.setBackgroundColor(Color.parseColor("#16a34a"))
                        thread { catGonder("TX0;", false) }
                    }
                }
                true
            }
        }
        solPanel.addView(btnPtt)

        var girisTampon = ""
        val modlar = listOf("FM" to "4", "USB" to "2", "LSB" to "1", "C4FM" to "E", "AM" to "5")
        var modIdx = 0
        val shiftler = listOf("SIMP" to "OS00;", "+" to "OS01;", "-" to "OS02;")
        var shiftIdx = 0
        val offsetler = listOf(100_000L, 600_000L, 1_600_000L, 5_000_000L, 7_600_000L)
        var offsetHz = 600_000L
        val tonlar = listOf("OFF", "67.0", "71.9", "77.0", "82.5", "88.5", "94.8", "100.0", "110.9", "123.0", "141.3", "156.7")
        var tonIdx = 0
        var scanAktif = false

        fun uzunBasma(btn: android.widget.Button, kisa: () -> Unit, uzun: () -> Unit) {
            var tetiklendi = false
            val r = Runnable {
                tetiklendi = true
                uzun()
            }
            btn.setOnTouchListener { _, e ->
                when (e.action) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        tetiklendi = false
                        ui.postDelayed(r, 650)
                    }
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                        ui.removeCallbacks(r)
                        if (e.action == android.view.MotionEvent.ACTION_UP && !tetiklendi) kisa()
                    }
                }
                true
            }
        }

        val btnGir = android.widget.Button(this).apply {
            text = "GİR (MHz -> VFO)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#059669"))
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 86
            ).apply { topMargin = 8 }
            setOnClickListener {
                val mhz = girisTampon.trimEnd('.').toDoubleOrNull()
                if (mhz != null) {
                    val hz = Math.round(mhz * 1_000_000.0)
                    if (hz in 30_000L..470_000_000L) {
                        lblFrekans.text = String.format(java.util.Locale.US, "%.3f", hz / 1_000_000.0)
                        thread { catGonder(String.format(java.util.Locale.US, "FA%09d;", hz), false) }
                    }
                }
                girisTampon = ""
                text = "GİR (MHz -> VFO)"
            }
        }

        val tusGrid = android.widget.GridLayout(this).apply {
            columnCount = 4
            rowCount = 3
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        listOf("7", "8", "9", "⌫", "4", "5", "6", ".", "1", "2", "3", "0").forEach { t ->
            tusGrid.addView(android.widget.Button(this).apply {
                text = t
                textSize = 24f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(if (t == "⌫" || t == ".") "#475569" else "#1e293b"))
                layoutParams = android.widget.GridLayout.LayoutParams().apply {
                    width = 0
                    height = 0
                    columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f)
                    rowSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f)
                    setMargins(5, 5, 5, 5)
                }
                setOnClickListener {
                    girisTampon = if (t == "⌫") girisTampon.dropLast(1) else girisTampon + t
                    btnGir.text = if (girisTampon.isEmpty()) "GİR (MHz -> VFO)" else "GİR: $girisTampon MHz"
                }
            })
        }
        sagPanel.addView(tusGrid)
        sagPanel.addView(btnGir)

        val altAyar = android.widget.GridLayout(this).apply {
            columnCount = 3
            rowCount = 2
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 224
            ).apply { topMargin = 10 }
        }
        fun hucre(b: android.widget.Button) {
            b.setTextColor(Color.WHITE)
            b.textSize = 14f
            b.layoutParams = android.widget.GridLayout.LayoutParams().apply {
                width = 0
                height = 0
                columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f)
                rowSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f)
                setMargins(5, 5, 5, 5)
            }
            altAyar.addView(b)
        }

        val btnMod = android.widget.Button(this).apply {
            text = "MOD\nFM"
            setBackgroundColor(Color.parseColor("#1d4ed8"))
            setOnClickListener {
                modIdx = (modIdx + 1) % modlar.size
                val (ad, kod) = modlar[modIdx]
                text = "MOD\n$ad"
                thread { catGonder("MD0$kod;", false) }
            }
        }
        val btnScan = android.widget.Button(this).apply {
            text = "SCAN\nKAPALI"
            setBackgroundColor(Color.parseColor("#0284c7"))
            setOnClickListener {
                scanAktif = !scanAktif
                text = if (scanAktif) "SCAN\nAÇIK" else "SCAN\nKAPALI"
                setBackgroundColor(Color.parseColor(if (scanAktif) "#dc2626" else "#0284c7"))
                thread { catGonder(if (scanAktif) "SC1;" else "SC0;", false) }
            }
        }
        val btnShift = android.widget.Button(this).apply {
            text = "SHIFT\nSIMP"
            setBackgroundColor(Color.parseColor("#475569"))
        }
        uzunBasma(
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
        val btnOffset = android.widget.Button(this).apply {
            text = "OFFSET\n600k"
            setBackgroundColor(Color.parseColor("#334155"))
        }
        uzunBasma(
            btnOffset,
            kisa = {
                offsetHz = offsetler[(offsetler.indexOf(offsetHz) + 1) % offsetler.size]
                btnOffset.text = "OFFSET\n${offsetHz / 1000}k"
                thread { catGonder(String.format(java.util.Locale.US, "EX092%08d;", offsetHz), false) }
            },
            uzun = {
                offsetHz = 0L
                btnOffset.text = "OFFSET\nOFF"
                thread { catGonder("EX09200000000;", false) }
            }
        )
        val btnTon = android.widget.Button(this).apply {
            text = "TON\nOFF"
            setBackgroundColor(Color.parseColor("#475569"))
        }
        uzunBasma(
            btnTon,
            kisa = {
                tonIdx = (tonIdx + 1) % tonlar.size
                val t = tonlar[tonIdx]
                btnTon.text = "TON\n$t"
                val cmd = if (t == "OFF") "CT00;" else String.format(java.util.Locale.US, "CT02;CN00%02d;", (tonIdx - 1).coerceAtLeast(0))
                thread { catGonder(cmd, false) }
            },
            uzun = {
                tonIdx = 0
                btnTon.text = "TON\nOFF"
                thread { catGonder("CT00;", false) }
            }
        )
        val btnSwr = android.widget.Button(this).apply {
            text = "5W SWR\nTEST"
            setBackgroundColor(Color.parseColor("#0f766e"))
            setOnClickListener {
                lblDurum.text = "ATAS motoru için telsizdeki fiziksel TUNE tuşuna basın"
            }
        }
        hucre(btnMod)
        hucre(btnScan)
        hucre(btnShift)
        hucre(btnOffset)
        hucre(btnTon)
        hucre(btnSwr)
        sagPanel.addView(altAyar)

        lblDurum = TextView(this).apply {
            text = "Adım 2 hazır: Sol panel aktif (1920x1200)"
            setTextColor(Color.parseColor("#38bdf8"))
            typeface = Typeface.MONOSPACE
            textSize = 13f
            setPadding(4, 10, 4, 0)
        }
        kok.addView(lblDurum)
        setContentView(kok)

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
                                if (hz > 0) lblFrekans.text = String.format(java.util.Locale.US, "%.3f", hz / 1_000_000.0)
                            }
                        }
                        barS.progress = ((if (pwrHam > 0) pwrHam else smHam) * 100 / 255).coerceIn(0, 100)
                        barSwr.progress = (((swr - 1.0) / 4.0) * 100).toInt().coerceIn(0, 100)
                        lblBar.text = String.format(java.util.Locale.US, "S:%d  |  SWR:%.1f", barS.progress, swr)
                    }
                }
                Thread.sleep(200)
            }
        }
    }
}



