// ==================== PARÇA 1 / 6 BAŞLANGIÇ ====================
package com.ft991a.cockpit

import android.app.Dialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private val actionUsbPerm = "com.ft991a.cockpit.USB_PERMISSION"
    private lateinit var usbManager: UsbManager
    private var serialPort: UsbSerialPort? = null
    private val ioLock = Any()
    private var hafizaOnbellek: List<Triple<Int, String, String>> = emptyList()
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var lblUsb: TextView
    private lateinit var lblAtas: TextView
    private lateinit var lblSaat: TextView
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

    private fun tamEkranUygula(win: android.view.Window?) {
        win ?: return
        win.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 30) {
            win.setDecorFitsSystemWindows(false)
            win.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            win.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
        }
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
// ==================== PARÇA 1 / 6 BİTİŞ ======================
// ==================== PARÇA 2 / 6 BAŞLANGIÇ ====================
    private fun usbTaraVeBaglan() {
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        if (drivers.isEmpty()) {
            lblDurum.text = "USB bekleniyor (1920x1200 yatay kokpit)"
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
            lblUsb.text = "USB BAĞLAN"
            lblUsb.setBackgroundColor(Color.parseColor("#475569"))
        }
    }

    private fun catGonder(cmd: String, yanitBekle: Boolean): String {
        synchronized(ioLock) {
            val p = serialPort ?: return ""
            return try {
                val temiz = if (cmd.endsWith(";")) cmd else "$cmd;"
                p.purgeHwBuffers(true, true)
                p.write(temiz.toByteArray(Charsets.US_ASCII), 250)
                if (!yanitBekle) return "OK"
                val sb = StringBuilder()
                val buf = ByteArray(64)
                val bitis = System.currentTimeMillis() + 140
                while (System.currentTimeMillis() < bitis) {
                    val n = p.read(buf, 20)
                    if (n > 0) {
                        val parca = String(buf, 0, n, Charsets.US_ASCII)
                        sb.append(parca)
                        if (parca.contains(';')) break
                    }
                }
                sb.toString().trim()
            } catch (_: Exception) {
                ""
            }
        }
    }
// ==================== PARÇA 2 / 6 BİTİŞ ======================
// ==================== PARÇA 3 / 6 BAŞLANGIÇ ====================
    private class OlcekliMetreView(ctx: Context) : View(ctx) {
        var sYuzde: Int = 0
        var swrDeger: Double = 1.0
        var yayinda: Boolean = false

        private val bgPaint = Paint().apply { color = Color.parseColor("#1e293b") }
        private val barPaint = Paint()
        private val yaziPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create("calibri", Typeface.BOLD)
            textSize = 22f
        }
        private val etiketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38bdf8")
            typeface = Typeface.create("calibri", Typeface.BOLD)
            textSize = 22f
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val x1 = 135f
            val x2 = (width.toFloat() - 8f).coerceAtLeast(x1 + 10f)

            etiketPaint.color = if (yayinda) Color.parseColor("#ef4444") else Color.parseColor("#38bdf8")
            canvas.drawText(if (yayinda) "PWR" else "S-MTR", 6f, 31f, etiketPaint)
            canvas.drawRect(x1, 6f, x2, 38f, bgPaint)
            val sDol = x1 + (x2 - x1) * (sYuzde.coerceIn(0, 100) / 100f)
            barPaint.color = when {
                yayinda -> Color.parseColor("#ef4444")
                sYuzde < 85 -> Color.parseColor("#f59e0b")
                else -> Color.parseColor("#22c55e")
            }
            canvas.drawRect(x1, 6f, sDol, 38f, barPaint)
            canvas.drawText("S1   S3   S5   S7   S9   +20   +40", x1 + 12f, 30f, yaziPaint)

            etiketPaint.color = if (swrDeger >= 2.0) Color.parseColor("#ef4444") else Color.parseColor("#38bdf8")
            canvas.drawText(String.format(Locale.US, "SWR %.1f", swrDeger), 6f, 71f, etiketPaint)
            canvas.drawRect(x1, 46f, x2, 78f, bgPaint)
            if (yayinda || swrDeger > 1.0) {
                val oran = ((swrDeger - 1.0) / 2.5).toFloat().coerceIn(0f, 1f)
                val swrDol = x1 + (x2 - x1) * oran
                barPaint.color = when {
                    swrDeger < 1.5 -> Color.parseColor("#22c55e")
                    swrDeger < 2.0 -> Color.parseColor("#f59e0b")
                    else -> Color.parseColor("#ef4444")
                }
                canvas.drawRect(x1, 46f, swrDol, 78f, barPaint)
            }
            canvas.drawText("1.0     1.5     2.0     2.5     3.0+", x1 + 12f, 70f, yaziPaint)
        }
    }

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
        val arkaIz = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 0f
            setColor(Color.parseColor("#1a2232"))
            setStroke(1, Color.parseColor("#293548"))
            setSize(0, 22)
        }
        val rayKatman = android.graphics.drawable.LayerDrawable(arrayOf(arkaIz, arkaIz)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
            setLayerHeight(0, 22)
            setLayerHeight(1, 22)
            setLayerGravity(0, Gravity.CENTER_VERTICAL)
            setLayerGravity(1, Gravity.CENTER_VERTICAL)
        }
        val faderGovde = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 1f
            setSize(38, 30)
            setColor(Color.parseColor("#182130"))
            setStroke(2, Color.parseColor("#94a3b8"))
        }
        val ortaCizgi = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            setSize(3, 22)
            setColor(Color.parseColor("#cbd5e1"))
        }
        val modernTutamac = android.graphics.drawable.LayerDrawable(arrayOf(faderGovde, ortaCizgi)).apply {
            setLayerGravity(1, Gravity.CENTER)
            setLayerWidth(1, 3)
            setLayerHeight(1, 22)
        }
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (bas - min).coerceIn(0, max - min)
            minimumHeight = 40
            splitTrack = false
            progressDrawable = rayKatman
            thumb = modernTutamac
            thumbOffset = 19
            setPadding(20, 4, 20, 4)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + min
                    tvVal.text = "$v$birim"
                    if (fromUser) { val simdi = System.currentTimeMillis(); if (simdi - (tag as? Long ?: 0L) >= 60L || p == 0 || p == max) { tag = simdi; thread { onDegis(v) } } }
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
// ==================== PARÇA 3 / 6 BİTİŞ ======================
// ==================== PARÇA 4 / 6 BAŞLANGIÇ ====================
    private fun hafizaKaydet(liste: List<Triple<Int, String, String>>) {
        hafizaOnbellek = liste
        val ham = liste.joinToString("\n") { (ch, ad, alt) ->
            "$ch\t${ad.replace("\t", " ").replace("\n", " ")}\t${alt.replace("\t", " ").replace("\n", " ")}"
        }
        getSharedPreferences("ft991a_hafiza", Context.MODE_PRIVATE)
            .edit()
            .putString("kanallar", ham)
            .apply()
    }

    private fun hafizaYukle(): List<Triple<Int, String, String>> {
        if (hafizaOnbellek.isNotEmpty()) return hafizaOnbellek
        val ham = getSharedPreferences("ft991a_hafiza", Context.MODE_PRIVATE)
            .getString("kanallar", "") ?: ""
        if (ham.isBlank()) return emptyList()
        val cozulmus = ham.lineSequence().mapNotNull { satir ->
            val p = satir.split("\t")
            val ch = p.getOrNull(0)?.toIntOrNull()
            if (p.size >= 3 && ch != null) Triple(ch, p[1], p[2]) else null
        }.toList()
        hafizaOnbellek = cozulmus
        return cozulmus
    }

    private fun kanalAyarPenceresiAc(
        ch: Int,
        mevcutAd: String,
        mevcutAlt: String,
        onKaydedildi: () -> Unit
    ) {
        val mhzEs = Regex("""(\d+\.\d+)""").find(mevcutAlt)?.groupValues?.get(1) ?: "145.500"
        val modEs = Regex("""\[(FM|USB|LSB|C4FM|AM)\b""").find(mevcutAlt)?.groupValues?.get(1) ?: "FM"
        val shEs = when {
            mevcutAlt.contains(" +") -> "+"
            mevcutAlt.contains(" -") -> "-"
            else -> "SIMP"
        }
        val offEs = Regex("""O:(\d+)""").find(mevcutAlt)?.groupValues?.get(1) ?: "600"
        val tonEs = Regex("""T:([0-9.]+|OFF)""").find(mevcutAlt)?.groupValues?.get(1) ?: "OFF"

        val dialog = Dialog(this)
        val kaydir = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0f172a"))
        }
        val kap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0f172a"))
            setPadding(28, 20, 28, 20)
            minimumWidth = 780
        }

        kap.addView(TextView(this).apply {
            text = String.format(Locale.US, "CH-%02d KANAL AYARLARI", ch)
            setTextColor(Color.parseColor("#38bdf8"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 10)
        })

        fun etiket(yazi: String) = TextView(this).apply {
            text = yazi
            setTextColor(Color.parseColor("#cbd5e1"))
            textSize = 13f
            setPadding(0, 6, 0, 3)
        }

        val edtAd = android.widget.EditText(this).apply {
            setText(mevcutAd)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1e293b"))
            setPadding(14, 10, 14, 10)
            isSingleLine = true
        }
        val edtMhz = android.widget.EditText(this).apply {
            setText(mhzEs)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1e293b"))
            setPadding(14, 10, 14, 10)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            isSingleLine = true
        }

        val modSecenek = arrayOf("FM", "USB", "LSB", "C4FM", "AM")
        val spnMod = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, modSecenek)
            setSelection(modSecenek.indexOf(modEs).coerceAtLeast(0))
            setBackgroundColor(Color.parseColor("#1e293b"))
        }

        val shSecenek = arrayOf("SIMP", "+", "-")
        val spnShift = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, shSecenek)
            setSelection(shSecenek.indexOf(shEs).coerceAtLeast(0))
            setBackgroundColor(Color.parseColor("#1e293b"))
        }

        val edtOffsetKhz = android.widget.EditText(this).apply {
            setText(offEs)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1e293b"))
            setPadding(14, 10, 14, 10)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
        }

        val tonSecenek = arrayOf("OFF", "67.0", "71.9", "77.0", "82.5", "88.5", "94.8", "100.0", "110.9", "123.0", "141.3", "156.7")
        val spnTon = android.widget.Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, tonSecenek)
            setSelection(tonSecenek.indexOf(tonEs).coerceAtLeast(0))
            setBackgroundColor(Color.parseColor("#1e293b"))
        }

        kap.addView(etiket("Kanal Adı"))
        kap.addView(edtAd)
        kap.addView(etiket("Frekans (MHz)"))
        kap.addView(edtMhz)
        kap.addView(etiket("Mod"))
        kap.addView(spnMod)
        kap.addView(etiket("Shift (Röle Yönü)"))
        kap.addView(spnShift)
        kap.addView(etiket("Offset (kHz)"))
        kap.addView(edtOffsetKhz)
        kap.addView(etiket("CTCSS Ton (Hz)"))
        kap.addView(spnTon)

        val butonSatir = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 4)
        }
        butonSatir.addView(Button(this).apply {
            text = "İPTAL"
            textSize = 14f
            setAllCaps(false)
            setPadding(4, 4, 4, 4)
            includeFontPadding = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            layoutParams = LinearLayout.LayoutParams(0, 84, 1f).apply { marginEnd = 8 }
            setOnClickListener { dialog.dismiss() }
        })
        butonSatir.addView(Button(this).apply {
            text = "KAYDET VE UYGULA"
            textSize = 14f
            setAllCaps(false)
            setPadding(4, 4, 4, 4)
            includeFontPadding = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#059669"))
            layoutParams = LinearLayout.LayoutParams(0, 84, 1.4f).apply { marginStart = 8 }
            setOnClickListener {
                val yeniAd = edtAd.text.toString().trim().ifEmpty { String.format(Locale.US, "CH-%02d", ch) }
                val mhz = edtMhz.text.toString().trim().replace(',', '.').toDoubleOrNull()
                if (mhz == null || mhz < 0.03 || mhz > 470.0) {
                    lblDurum.text = "Geçersiz frekans (0.030 - 470.000 MHz)"
                    return@setOnClickListener
                }
                val hz = Math.round(mhz * 1_000_000.0)
                val secMod = spnMod.selectedItem.toString()
                val secSh = spnShift.selectedItem.toString()
                val offKhz = edtOffsetKhz.text.toString().trim().toLongOrNull()?.coerceIn(0L, 99_999L) ?: 0L
                val offHz = offKhz * 1_000L
                val secTon = spnTon.selectedItem.toString()
                val tonIdx = tonSecenek.indexOf(secTon)
                val tonEtiket = if (secTon != "OFF") " T:$secTon" else ""
                val offEtiket = if (secSh != "SIMP" && offKhz > 0L) " O:$offKhz" else ""
                val yeniAlt = String.format(Locale.US, "%.3f [%s %s%s%s]", hz / 1_000_000.0, secMod, secSh, offEtiket, tonEtiket)

                val guncelListe = hafizaYukle().toMutableList()
                val idx = guncelListe.indexOfFirst { it.first == ch }
                val kayit = Triple(ch, yeniAd, yeniAlt)
                if (idx >= 0) guncelListe[idx] = kayit else guncelListe.add(kayit)
                guncelListe.sortBy { it.first }
                hafizaKaydet(guncelListe)

                val modKod = mapOf("LSB" to "1", "USB" to "2", "FM" to "4", "AM" to "5", "C4FM" to "E")[secMod] ?: "4"
                val shCmd = when (secSh) {
                    "+" -> "OS01;"
                    "-" -> "OS02;"
                    else -> "OS00;"
                }
                val tonCmd = if (secTon == "OFF") "CT00;" else String.format(Locale.US, "CT02;CN00%02d;", (tonIdx - 1).coerceAtLeast(0))
                thread {
                    catGonder(String.format(Locale.US, "FA%09d;MD0%s;%sEX092%08d;%s", hz, modKod, shCmd, offHz, tonCmd), false)
                }
                lblDurum.text = String.format(Locale.US, "CH-%02d kaydedildi: %s (%s)", ch, yeniAd, yeniAlt)
                dialog.dismiss()
                onKaydedildi()
            }
        })
        kap.addView(butonSatir)
        kaydir.addView(kap)
        dialog.setContentView(kaydir)
        dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        dialog.show()
        tamEkranUygula(dialog.window)
        dialog.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    }
    private fun hafizaPenceresiAc(zorlaOku: Boolean = false) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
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
            text = "FT-991A HAFIZA KANALLARI"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnYenile = Button(this).apply {
            text = "↻ YENİLE"
            setAllCaps(false)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0284c7"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 8 }
        }
        val btnKapat = Button(this).apply {
            text = "GERİ DÖN"
            setAllCaps(false)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#dc2626"))
            setOnClickListener { dialog.dismiss() }
        }
        baslik.addView(tvBaslik)
        baslik.addView(btnYenile)
        baslik.addView(btnKapat)
        kap.addView(baslik)

        val kaydir = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = 10 }
        }
        val izgara = GridLayout(this).apply { columnCount = 4 }
        kaydir.addView(izgara)
        kap.addView(kaydir)
        dialog.setContentView(kap)
        dialog.show()

        fun listeyiCiz(liste: List<Triple<Int, String, String>>, kaynakEtiket: String) {
            izgara.removeAllViews()
            tvBaslik.text = "HAFIZA (${liste.size} kanal - $kaynakEtiket) • Uzun bas / ⚙: Ayar"
            liste.forEach { (ch, ad, alt) ->
                val kart = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundColor(Color.parseColor("#1e293b"))
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 445
                        height = 110
                        setMargins(6, 6, 6, 6)
                    }
                }
                val secBtn = Button(this).apply {
                    text = String.format(Locale.US, "CH-%02d  %s\n%s", ch, ad.take(11), alt)
                    textSize = 12f
                    setAllCaps(false)
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.TRANSPARENT)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                    setOnClickListener {
                        val mhz = Regex("""(\d+\.\d+)""").find(alt)?.groupValues?.get(1)?.toDoubleOrNull()
                        val modEs = Regex("""\[(FM|USB|LSB|C4FM|AM)\b""").find(alt)?.groupValues?.get(1) ?: "FM"
                        val modKod = mapOf("LSB" to "1", "USB" to "2", "FM" to "4", "AM" to "5", "C4FM" to "E")[modEs] ?: "4"
                        val shCmd = when {
                            alt.contains(" +]") -> "OS01;"
                            alt.contains(" -]") -> "OS02;"
                            else -> "OS00;"
                        }
                        thread {
                            if (mhz != null) {
                                val hz = Math.round(mhz * 1_000_000.0)
                                catGonder(String.format(Locale.US, "FA%09d;MD0%s;%s", hz, modKod, shCmd), false)
                            } else {
                                catGonder(String.format(Locale.US, "MC%03d;", ch), false)
                            }
                        }
                        lblDurum.text = String.format(Locale.US, "CH-%02d (yerel liste): %s (%s)", ch, ad, alt)
                        dialog.dismiss()
                    }
                    setOnLongClickListener {
                        kanalAyarPenceresiAc(ch, ad, alt) {
                            listeyiCiz(hafizaYukle(), "kayıtlı")
                        }
                        true
                    }
                }
                val ayarBtn = Button(this).apply {
                    text = "⚙"
                    textSize = 16f
                    setTextColor(Color.parseColor("#38bdf8"))
                    setBackgroundColor(Color.parseColor("#0f172a"))
                    layoutParams = LinearLayout.LayoutParams(68, LinearLayout.LayoutParams.MATCH_PARENT)
                    setOnClickListener {
                        kanalAyarPenceresiAc(ch, ad, alt) {
                            listeyiCiz(hafizaYukle(), "kayıtlı")
                        }
                    }
                }
                kart.addView(secBtn)
                kart.addView(ayarBtn)
                izgara.addView(kart)
            }
        }

        fun telsizdenTara() {
            tvBaslik.text = "Telsizden hafıza okunuyor (MT001-MT117)..."
            thread {
                val modHarita = mapOf(
                    '1' to "LSB", '2' to "USB", '3' to "CW", '4' to "FM", '5' to "AM",
                    '6' to "RTTY-L", '7' to "CW-R", '8' to "DATA-L", '9' to "RTTY-U",
                    'A' to "DATA-FM", 'B' to "FM-N", 'C' to "DATA-U", 'D' to "AM-N", 'E' to "C4FM"
                )
                val shiftHarita = mapOf('0' to "SIMP", '1' to "+", '2' to "-")
                val esnekDesen = Regex("MT(\\d{3})(\\d{9})(.*)")
                val okunan = mutableListOf<Triple<Int, String, String>>()

                if (serialPort != null) {
                    for (ch in 1..117) {
                        val mt = catGonder(String.format(Locale.US, "MT%03d;", ch), true).trim().trimEnd(';')
                        if (!mt.contains("MT") || mt.contains("?")) continue
                        val m = esnekDesen.find(mt) ?: continue
                        val hz = m.groupValues[2].toLongOrNull() ?: continue
                        if (hz <= 0L) continue
                        val kuyruk = m.groupValues[3]
                        val mod = modHarita[kuyruk.getOrNull(7) ?: '4'] ?: "FM"
                        val sh = shiftHarita[kuyruk.getOrNull(12) ?: '0'] ?: "SIMP"
                        val etiketHam = if (kuyruk.length > 14) kuyruk.substring(14).trim() else ""
                        val ad = etiketHam.ifEmpty { String.format(Locale.US, "CH-%02d", ch) }
                        val alt = String.format(Locale.US, "%.3f [%s %s]", hz / 1_000_000.0, mod, sh)
                        okunan.add(Triple(ch, ad, alt))
                    }
                }

                if (okunan.isNotEmpty()) {
                    hafizaKaydet(okunan)
                    ui.post { listeyiCiz(okunan, "kayıtlı") }
                } else {
                    val mevcut = hafizaYukle()
                    val gosterilecek = mevcut.ifEmpty {
                        listOf(
                            Triple(1, "2M ÇAĞRI", "145.500 [FM SIMP]"),
                            Triple(2, "70CM ÇAĞRI", "433.500 [FM SIMP]"),
                            Triple(3, "ANKARA R1", "145.625 [FM -]"),
                            Triple(4, "ANKARA R3", "145.675 [FM -]")
                        )
                    }
                    if (mevcut.isEmpty()) hafizaKaydet(gosterilecek)
                    ui.post { listeyiCiz(gosterilecek, "kayıtlı") }
                }
            }
        }

        btnYenile.setOnClickListener { telsizdenTara() }

        val kayitli = hafizaYukle()
        if (!zorlaOku && kayitli.isNotEmpty()) {
            listeyiCiz(kayitli, "kayıtlı")
        } else {
            telsizdenTara()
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
        fun ustTusOlcu(solBosluk: Int = 10) = LinearLayout.LayoutParams(195, 56).apply {
            marginStart = solBosluk
        }
        lblUsb = TextView(this).apply {
            text = "USB BAĞLAN"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            layoutParams = ustTusOlcu(6)
            setOnClickListener { usbTaraVeBaglan() }
        }
        ust.addView(lblUsb)
        lblAtas = TextView(this).apply {
            text = "ATAS ?"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            layoutParams = ustTusOlcu()
        }
        ust.addView(lblAtas)
        var hafizaModu = true
        val btnVfoMem = TextView(this).apply {
            text = "HAFIZA (MEM)"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#059669"))
            layoutParams = ustTusOlcu()
            setOnClickListener {
                hafizaModu = !hafizaModu
                text = if (hafizaModu) "HAFIZA (MEM)" else "SERBEST (VFO)"
                setBackgroundColor(Color.parseColor(if (hafizaModu) "#059669" else "#d97706"))
                thread { catGonder("VM;", false) }
            }
        }
        ust.addView(btnVfoMem)
        ust.addView(TextView(this).apply {
            text = "OTOMATİK"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#cbd5e1"))
            setBackgroundColor(Color.parseColor("#1e293b"))
            layoutParams = LinearLayout.LayoutParams(160, 56).apply { marginStart = 10 }
            setOnClickListener { usbTaraVeBaglan() }
        })
        ust.addView(TextView(this).apply {
            text = "↻"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1e293b"))
            layoutParams = LinearLayout.LayoutParams(56, 56).apply { marginStart = 6 }
            setOnClickListener { usbTaraVeBaglan() }
        })
        ust.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        lblSaat = TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            setTextColor(Color.parseColor("#fbbf24"))
            typeface = Typeface.MONOSPACE
            textSize = 20f
        }
        ust.addView(lblSaat)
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

        val metreView = OlcekliMetreView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 86
            ).apply { bottomMargin = 6 }
        }
        solPanel.addView(metreView)

        surguEkle(solPanel, "RF", 5, 100, 5, "W") { w -> catGonder(String.format(Locale.US, "PC%03d;", w), false) }
        surguEkle(solPanel, "SES", 0, 255, 80, "") { v -> catGonder(String.format(Locale.US, "AG0%03d;", v), false) }
        surguEkle(solPanel, "RFG", 0, 255, 255, "") { v -> catGonder(String.format(Locale.US, "RG0%03d;", v), false) }
        surguEkle(solPanel, "SQL", 0, 100, 30, "%") { v -> catGonder(String.format(Locale.US, "SQ0%03d;", v), false) }
        surguEkle(solPanel, "MIC", 0, 100, 50, "%") { v -> catGonder(String.format(Locale.US, "MG%03d;", v), false) }

        val rozetSatir = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 6, 4, 2)
        }
        val lblChRozet = TextView(this).apply {
            text = "VFO-A"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#7c3aed"))
            typeface = Typeface.MONOSPACE
            textSize = 13f
            setPadding(12, 4, 12, 4)
        }
        val lblShiftRozet = TextView(this).apply {
            text = "SIMP"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setPadding(10, 4, 10, 4)
        }
// ==================== PARÇA 5 / 6 BİTİŞ ======================
// ==================== PARÇA 6A / 2 BAŞLANGIÇ ====================
        val lblTonRozet = TextView(this).apply {
            text = "TON OFF"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#475569"))
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setPadding(10, 4, 10, 4)
        }
        val lblModRozet = TextView(this).apply {
            text = "FM"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#0284c7"))
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setPadding(12, 4, 12, 4)
        }
        val frqKart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#0b1220"))
                setStroke(2, Color.parseColor("#334155"))
            }
            setPadding(12, 8, 12, 8)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply {
                topMargin = 8
                bottomMargin = 8
            }
        }
        val lblKanalAdi = TextView(this).apply {
            text = "2M ÇAĞRI"
            setTextColor(Color.parseColor("#38bdf8"))
            typeface = Typeface.DEFAULT_BOLD
            textSize = 14f
            setPadding(10, 0, 0, 0)
        }
        rozetSatir.addView(lblChRozet)
        rozetSatir.addView(lblKanalAdi)
        rozetSatir.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        rozetSatir.addView(lblShiftRozet)
        rozetSatir.addView(lblTonRozet)
        rozetSatir.addView(lblModRozet)
        frqKart.addView(rozetSatir)

        val frqSatir = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val lblFrekans = TextView(this).apply {
            text = "145.500"
            setTextColor(Color.parseColor("#cbd5e1"))
            textSize = 100f
            typeface = Typeface.create("calibri", Typeface.BOLD)
            includeFontPadding = false
        }
        val lblFrekansAlt = TextView(this).apply {
            text = "00"
            setTextColor(Color.parseColor("#cbd5e1"))
            textSize = 60f
            typeface = Typeface.create("calibri", Typeface.BOLD)
            includeFontPadding = false
            setPadding(6, 26, 0, 0)
        }
        frqSatir.addView(lblFrekans)
        frqSatir.addView(lblFrekansAlt)
        frqKart.addView(frqSatir)
        solPanel.addView(frqKart)

        val adimSatir = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 74).apply { bottomMargin = 8 }
        }
        val adimSecenek = listOf("5 kHz" to 5_000L, "12.5 kHz" to 12_500L, "25 kHz" to 25_000L, "100 kHz" to 100_000L, "1 MHz" to 1_000_000L)
        var adimIdx = 2
        var aktifHz = 145_500_000L

        fun adimButon(yazi: String, yon: Int, sagBosluk: Int, solBosluk: Int) = Button(this).apply {
            text = yazi
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setAllCaps(false)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1e293b"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.15f).apply {
                marginEnd = sagBosluk
                marginStart = solBosluk
            }
            setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.setBackgroundColor(Color.parseColor("#0284c7"))
                        if (hafizaModu) {
                            thread { catGonder(if (yon < 0) "DN;" else "UP;", false) }
                        } else {
                            aktifHz = (aktifHz + yon * adimSecenek[adimIdx].second).coerceIn(30_000L, 470_000_000L)
                            val s9 = String.format(Locale.US, "%09d", aktifHz)
                            lblFrekans.text = "${s9.substring(0, 3).trimStart('0').ifEmpty { "0" }}.${s9.substring(3, 6)}"
                            lblFrekansAlt.text = s9.substring(6, 8)
                            thread { catGonder("FA$s9;", false) }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.setBackgroundColor(Color.parseColor("#1e293b"))
                    }
                }
                true
            }
        }

        val btnGeriAdim = adimButon("◀  KANAL -", -1, 5, 0)
        val btnOrtaAdim = Button(this).apply {
            text = "TÜM CH\nLİSTESİ"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setAllCaps(false)
            setPadding(2, 2, 2, 2)
            includeFontPadding = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#6d28d9"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.85f).apply {
                marginStart = 4
                marginEnd = 4
            }
            setOnClickListener {
                if (hafizaModu) {
                    hafizaPenceresiAc()
                } else {
                    adimIdx = (adimIdx + 1) % adimSecenek.size
                    text = "ADIM\n${adimSecenek[adimIdx].first}"
                }
            }
        }
        val btnIleriAdim = adimButon("KANAL +  ▶", 1, 0, 5)
        adimSatir.addView(btnGeriAdim)
        adimSatir.addView(btnOrtaAdim)
        adimSatir.addView(btnIleriAdim)

        btnVfoMem.setOnClickListener {
            hafizaModu = !hafizaModu
            btnVfoMem.text = if (hafizaModu) "HAFIZA (MEM)" else "SERBEST (VFO)"
            btnVfoMem.setBackgroundColor(Color.parseColor(if (hafizaModu) "#059669" else "#d97706"))
            btnGeriAdim.text = if (hafizaModu) "◀  KANAL -" else "◀  FREKANS -"
            btnIleriAdim.text = if (hafizaModu) "KANAL +  ▶" else "FREKANS +  ▶"
            btnOrtaAdim.text = if (hafizaModu) "TÜM CH\nLİSTESİ" else "ADIM\n${adimSecenek[adimIdx].first}"
            btnOrtaAdim.setBackgroundColor(Color.parseColor(if (hafizaModu) "#6d28d9" else "#0f766e"))
            thread { catGonder("VM;", false) }
        }
        solPanel.addView(adimSatir)

        var moniAcik = false
        val pttSatir = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 124)
        }
        pttSatir.addView(Button(this).apply {
            text = "PTT (MANDAL)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#16a34a"))
            textSize = 20f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.7f).apply { marginEnd = 6 }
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
        })
        pttSatir.addView(Button(this).apply {
            text = "MONİ / SQL\nNORMAL"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1e293b"))
            textSize = 13f
            setAllCaps(false)
            setPadding(2, 2, 2, 2)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginStart = 6 }
            setOnClickListener {
                moniAcik = !moniAcik
                text = if (moniAcik) "MONİ / SQL\nAÇIK" else "MONİ / SQL\nNORMAL"
                setBackgroundColor(Color.parseColor(if (moniAcik) "#d97706" else "#1e293b"))
                thread { catGonder(if (moniAcik) "SQ0000;" else "SQ0030;", false) }
            }
        })
        solPanel.addView(pttSatir)
// ==================== PARÇA 6A / 2 BİTİŞ ======================
// ==================== PARÇA 6B / 2 BAŞLANGIÇ ====================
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

        fun uzunBasma(btn: Button, kisa: () -> Unit, uzun: () -> Unit) {
            var tetiklendi = false
            val r = Runnable { tetiklendi = true; uzun() }
            btn.setOnTouchListener { _, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { tetiklendi = false; ui.postDelayed(r, 650) }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        ui.removeCallbacks(r)
                        if (e.action == MotionEvent.ACTION_UP && !tetiklendi) kisa()
                    }
                }
                true
            }
        }

        val btnGir = Button(this).apply {
            text = "GİR (MHz -> VFO)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#059669"))
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 86).apply { topMargin = 8 }
            setOnClickListener {
                val mhz = girisTampon.trimEnd('.').toDoubleOrNull()
                if (mhz != null) {
                    val hz = Math.round(mhz * 1_000_000.0)
                    if (hz in 30_000L..470_000_000L) {
                        lblFrekans.text = String.format(Locale.US, "%.3f", hz / 1_000_000.0)
                        thread { catGonder(String.format(Locale.US, "FA%09d;", hz), false) }
                    }
                }
                girisTampon = ""
                text = "GİR (MHz -> VFO)"
            }
        }
        val tusGrid = GridLayout(this).apply {
            columnCount = 4
            rowCount = 3
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        listOf("7", "8", "9", "⌫", "4", "5", "6", ".", "1", "2", "3", "0").forEach { t ->
            tusGrid.addView(Button(this).apply {
                text = t
                textSize = 24f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(if (t == "⌫" || t == ".") "#475569" else "#1e293b"))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0; height = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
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

        val altAyar = GridLayout(this).apply {
            columnCount = 3
            rowCount = 2
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 224).apply { topMargin = 10 }
        }
        fun hucre(b: Button) {
            b.setTextColor(Color.WHITE)
            b.textSize = 13f
            b.setAllCaps(false)
            b.setPadding(2, 2, 2, 2)
            b.includeFontPadding = false
            b.layoutParams = GridLayout.LayoutParams().apply {
                width = 0; height = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(5, 5, 5, 5)
            }
            altAyar.addView(b)
        }
        val btnMod = Button(this).apply {
            text = "MOD\nFM"
            setBackgroundColor(Color.parseColor("#1d4ed8"))
            setOnClickListener {
                modIdx = (modIdx + 1) % modlar.size
                val (ad, kod) = modlar[modIdx]
                text = "MOD\n$ad"
                lblModRozet.text = ad
                thread { catGonder("MD0$kod;", false) }
            }
        }
        val btnScan = Button(this).apply {
            text = "SCAN\nKAPALI"
            setBackgroundColor(Color.parseColor("#0284c7"))
            setOnClickListener {
                scanAktif = !scanAktif
                text = if (scanAktif) "SCAN\nAÇIK" else "SCAN\nKAPALI"
                setBackgroundColor(Color.parseColor(if (scanAktif) "#dc2626" else "#0284c7"))
                thread { catGonder(if (scanAktif) "SC1;" else "SC0;", false) }
            }
        }
        val btnShift = Button(this).apply { text = "SHIFT\nSIMP"; setBackgroundColor(Color.parseColor("#475569")) }
        uzunBasma(
            btnShift,
            kisa = {
                shiftIdx = (shiftIdx + 1) % shiftler.size
                val (ad, cmd) = shiftler[shiftIdx]
                btnShift.text = "SHIFT\n$ad"
                lblShiftRozet.text = ad
                thread { catGonder(cmd, false) }
            },
            uzun = { shiftIdx = 0; btnShift.text = "SHIFT\nSIMP"; lblShiftRozet.text = "SIMP"; thread { catGonder("OS00;", false) } }
        )
        val btnOffset = Button(this).apply { text = "OFFSET\n600k"; setBackgroundColor(Color.parseColor("#334155")) }
        uzunBasma(
            btnOffset,
            kisa = {
                offsetHz = offsetler[(offsetler.indexOf(offsetHz) + 1) % offsetler.size]
                btnOffset.text = "OFFSET\n${offsetHz / 1000}k"
                thread { catGonder(String.format(Locale.US, "EX092%08d;", offsetHz), false) }
            },
            uzun = { offsetHz = 0L; btnOffset.text = "OFFSET\nOFF"; thread { catGonder("EX09200000000;", false) } }
        )
        val btnTon = Button(this).apply { text = "TON\nOFF"; setBackgroundColor(Color.parseColor("#475569")) }
        uzunBasma(
            btnTon,
            kisa = {
                tonIdx = (tonIdx + 1) % tonlar.size
                val t = tonlar[tonIdx]
                btnTon.text = "TON\n$t"
                lblTonRozet.text = if (t == "OFF") "TON OFF" else "TON $t"
                val cmd = if (t == "OFF") "CT00;" else String.format(Locale.US, "CT02;CN00%02d;", (tonIdx - 1).coerceAtLeast(0))
                thread { catGonder(cmd, false) }
            },
            uzun = { tonIdx = 0; btnTon.text = "TON\nOFF"; lblTonRozet.text = "TON OFF"; thread { catGonder("CT00;", false) } }
        )
        val btnSwr = Button(this).apply {
            text = "5W SWR\nTEST"
            setBackgroundColor(Color.parseColor("#0f766e"))
            setOnClickListener { lblDurum.text = "ATAS motoru için telsizdeki fiziksel TUNE tuşuna basın" }
        }
        hucre(btnMod); hucre(btnScan); hucre(btnShift); hucre(btnOffset); hucre(btnTon); hucre(btnSwr)
        sagPanel.addView(altAyar)

        lblDurum = TextView(this).apply {
            text = "FT-991A 1920x1200 Yatay Kokpit Hazır"
            setTextColor(Color.parseColor("#38bdf8"))
            typeface = Typeface.MONOSPACE
            textSize = 13f
            setPadding(4, 10, 4, 0)
        }
        kok.addView(lblDurum)
        setContentView(kok)

        thread {
            while (!isFinishing) {
                val saatStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                if (serialPort != null) {
                    val fa = catGonder("IF;", true)
                    val rm5 = catGonder("RM5;", true)
                    val rm6 = catGonder("RM6;", true)
                    val sm0 = catGonder("SM0;", true)
                    fun degerCek(yanit: String, onek: String): Int {
                        val m = Regex(onek + """(\d{3})""").find(yanit)
                        return m?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    }
                    val pwrHam = degerCek(rm5, "RM5")
                    val swrHam = degerCek(rm6, "RM6")
                    val smHam = degerCek(sm0, "SM0")
                    val swr = swrKalibre(swrHam)
                    ui.post {
                        lblSaat.text = saatStr
                        val ifEslesme = Regex("IF\\d{3}(\\d{9})").find(fa)
                        val faFallback = if (ifEslesme == null) catGonder("FA;", true) else ""
                        val hzStr = ifEslesme?.groupValues?.get(1) ?: Regex("FA(\\d{9})").find(faFallback)?.groupValues?.get(1)
                        if (hzStr != null) {
                            hzStr.toLongOrNull()?.let { hz ->
                                if (hz > 0) { val s9 = String.format(Locale.US, "%09d", hz); lblFrekans.text = "${s9.substring(0, 3).trimStart('0').ifEmpty { "0" }}.${s9.substring(3, 6)}"; lblFrekansAlt.text = s9.substring(6, 8) }
                            }
                        }
                        metreView.sYuzde = ((if (pwrHam > 0) pwrHam else smHam) * 100 / 255).coerceIn(0, 100)
                        metreView.swrDeger = swr
                        metreView.yayinda = pwrHam > 0 || swrHam > 0
                        metreView.invalidate()
                    }
                } else {
                    ui.post { lblSaat.text = saatStr }
                }
                Thread.sleep(120)
            }
        }
    }
}
// ==================== PARÇA 6B / 2 BİTİŞ ======================

















