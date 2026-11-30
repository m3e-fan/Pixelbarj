package com.example.iosbar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StatusBarView(context: Context) : View(context) {

    private val d = resources.displayMetrics.density
    private val pad = 22f * d

    // Formato igual ao da imagem: 9:30 Tue, Nov 5
    private val fmt = SimpleDateFormat("h:mm EEE, MMM d", Locale.US)

    private var timeText = ""
    private var level = 100
    private var charging = false
    private var wifiOn = false
    private var wifiLevel = 3

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 15.5f * d
        typeface = loadFont()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }

    private fun loadFont(): Typeface = try {
        Typeface.Builder(context.assets, "GoogleSansFlex.ttf")
            .setFontVariationSettings("'wght' 600, 'ROND' 100")
            .build() ?: Typeface.DEFAULT_BOLD
    } catch (e: Exception) {
        Typeface.DEFAULT_BOLD
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_BATTERY_CHANGED) readBattery(i)
            refresh()
        }
    }

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) {
            post { refresh() }
        }

        override fun onLost(n: Network) {
            post { refresh() }
        }
    }

    private fun refresh() {
        timeText = fmt.format(Date())
        updateWifi()
        invalidate()
    }

    private fun readBattery(i: Intent) {
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
        val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        level = if (s > 0) l * 100 / s else 100
        charging = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ==
            BatteryManager.BATTERY_STATUS_CHARGING
    }

    private fun updateWifi() {
        try {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            wifiOn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            if (wifiOn) {
                val wm = context.applicationContext.getSystemService(WifiManager::class.java)
                @Suppress("DEPRECATION")
                val rssi = wm.connectionInfo.rssi
                @Suppress("DEPRECATION")
                wifiLevel = WifiManager.calculateSignalLevel(rssi, 4).coerceAtLeast(1)
            }
        } catch (e: Exception) {
            wifiOn = false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val sticky = if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, f)
        }
        sticky?.let { readBattery(it) }
        try {
            context.getSystemService(ConnectivityManager::class.java)
                .registerDefaultNetworkCallback(netCallback)
        } catch (e: Exception) {
        }
        refresh()
    }

    override fun onDetachedFromWindow() {
        try {
            context.unregisterReceiver(receiver)
            context.getSystemService(ConnectivityManager::class.java)
                .unregisterNetworkCallback(netCallback)
        } catch (e: Exception) {
        }
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val cy = height / 2f
        val fm = textPaint.fontMetrics
        c.drawText(timeText, pad, cy - (fm.ascent + fm.descent) / 2f, textPaint)

        var x = width - pad
        x = drawBattery(c, x, cy) - 8f * d
        if (wifiOn) x = drawWifi(c, x, cy) - 8f * d
        drawSignal(c, x, cy)
    }

    /** Desenha a bateria encostada em [right]; devolve a borda esquerda. */
    private fun drawBattery(c: Canvas, right: Float, cy: Float): Float {
        val w = 25f * d
        val h = 12f * d
        val nubW = 2f * d
        val gap = 1f * d
        val bodyRight = right - nubW - gap
        val bodyLeft = bodyRight - w
        val top = cy - h / 2f

        // ponta da bateria
        fill.color = Color.argb(110, 255, 255, 255)
        c.drawRoundRect(
            RectF(bodyRight + gap, cy - 2f * d, right, cy + 2f * d),
            d, d, fill
        )

        // contorno
        stroke.color = Color.argb(110, 255, 255, 255)
        stroke.strokeWidth = d
        c.drawRoundRect(RectF(bodyLeft, top, bodyRight, top + h), 3.5f * d, 3.5f * d, stroke)

        // preenchimento
        val inset = 1.8f * d
        val fw = (w - 2 * inset) * level / 100f
        fill.color = when {
            charging -> 0xFF34C759.toInt()
            level <= 20 -> 0xFFFF3B30.toInt()
            else -> Color.WHITE
        }
        c.drawRoundRect(
            RectF(bodyLeft + inset, top + inset, bodyLeft + inset + fw, top + h - inset),
            2f * d, 2f * d, fill
        )
        fill.color = Color.WHITE
        return bodyLeft
    }

    private fun drawWifi(c: Canvas, right: Float, cy: Float): Float {
        val width = 17f * d
        val cx = right - width / 2f
        val py = cy + 6f * d
        stroke.strokeWidth = 2f * d
        val radii = floatArrayOf(5f * d, 8.5f * d, 12f * d)
        for (i in radii.indices) {
            val r = radii[i]
            stroke.color = if (i < wifiLevel) Color.WHITE else Color.argb(90, 255, 255, 255)
            c.drawArc(RectF(cx - r, py - r, cx + r, py + r), 225f, 90f, false, stroke)
        }
        fill.color = Color.WHITE
        c.drawCircle(cx, py - 1f * d, 1.7f * d, fill)
        return right - width
    }

    // Sinal da operadora: fixo em 4 barras cheias
    private fun drawSignal(c: Canvas, right: Float, cy: Float) {
        val barW = 3f * d
        val gap = 1.5f * d
        val heights = floatArrayOf(4f * d, 6.5f * d, 9f * d, 11.5f * d)
        val total = 4 * barW + 3 * gap
        val left = right - total
        val bottom = cy + 5.75f * d
        fill.color = Color.WHITE
        for (i in heights.indices) {
            val x0 = left + i * (barW + gap)
            c.drawRoundRect(RectF(x0, bottom - heights[i], x0 + barW, bottom), d, d, fill)
        }
    }
} 
