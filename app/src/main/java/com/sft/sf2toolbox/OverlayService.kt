package com.sft.sf2toolbox

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ServiceCompat

/**
 * Floating toolbox drawn above the game (SYSTEM_ALERT_WINDOW). Features:
 *  - drag by the title bar or the bubble,
 *  - minimize to a small "SF" bubble, tap it to expand,
 *  - transparency + width sliders (saved),
 *  - hide / show (also from the notification),
 *  - close = stops only this overlay service; the game is never touched or closed.
 *
 * The window is FLAG_NOT_FOCUSABLE so the game keeps receiving keyboard/back input.
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_SHOW = "com.sft.sf2toolbox.OVERLAY_SHOW"
        const val ACTION_HIDE = "com.sft.sf2toolbox.OVERLAY_HIDE"
        const val ACTION_CLOSE = "com.sft.sf2toolbox.OVERLAY_CLOSE"
        private const val NOTIF_ID = 1

        @Volatile
        var running = false
            private set
    }

    private lateinit var wm: WindowManager
    private lateinit var ctx: Context
    private lateinit var root: FrameLayout
    private lateinit var panel: LinearLayout
    private lateinit var bubble: TextView
    private lateinit var body: LinearLayout
    private lateinit var statusTv: TextView
    private lateinit var targetTv: TextView
    private lateinit var moneySwitch: Switch
    private lateinit var params: WindowManager.LayoutParams
    private var attached = false
    private var hidden = false
    private var ignoreSwitch = false

    private val statusListener: (MonStatus) -> Unit = { s ->
        if (attached) {
            statusTv.text = StatusBus.text(s)
            ignoreSwitch = true
            moneySwitch.isChecked = Prefs.moneyEnabled
            ignoreSwitch = false
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        ctx = ContextThemeWrapper(this, R.style.Theme_SFT)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Overlay permission is missing.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        goForeground()
        when (intent?.action) {
            ACTION_CLOSE -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_HIDE -> {
                ensureView()
                setHidden(true)
            }
            else -> {
                ensureView()
                setHidden(false)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        StatusBus.remove(statusListener)
        if (attached) {
            try {
                wm.removeView(root)
            } catch (e: Exception) {
            }
            attached = false
        }
        super.onDestroy()
    }

    private fun goForeground() {
        val toggleAction = if (hidden) ACTION_SHOW else ACTION_HIDE
        val actions = listOf(
            (if (hidden) "Show" else "Hide") to Notif.serviceIntent(this, OverlayService::class.java, toggleAction, 21),
            "Close toolbox" to Notif.serviceIntent(this, OverlayService::class.java, ACTION_CLOSE, 22)
        )
        val n = Notif.build(this, "Floating toolbox is running (the game is not affected by closing it).", actions)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, n, type)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun roundBg(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun smallBtn(text: String, onClick: () -> Unit) = Button(ctx).apply {
        this.text = text
        isAllCaps = false
        textSize = 12f
        setTextColor(Color.WHITE)
        background = roundBg(0xFF2B303A.toInt(), 8)
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(10), dp(6), dp(10), dp(6))
        setOnClickListener { onClick() }
    }

    private fun label(text: String) = TextView(ctx).apply {
        this.text = text
        setTextColor(0xFFB8BEC9.toInt())
        textSize = 11f
    }

    private fun ensureView() {
        if (attached) return

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = Prefs.overlayX
            y = Prefs.overlayY
        }

        root = FrameLayout(ctx)

        // ---------- expanded panel ----------
        panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(0xF2161A21.toInt(), 14)
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        val titleBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(ctx).apply {
            text = "☰  SF2 Toolbox"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, dp(4), dp(8), dp(4))
        }
        titleBar.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        titleBar.addView(smallBtn("–") { setMinimized(true) })
        titleBar.addView(smallBtn("×") { stopSelf() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(6) })
        panel.addView(titleBar)
        attachDrag(title)

        body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        moneySwitch = Switch(ctx).apply {
            text = "Infinite Money"
            setTextColor(Color.WHITE)
            isChecked = Prefs.moneyEnabled
            setOnCheckedChangeListener { _, on ->
                if (!ignoreSwitch) {
                    val r = InfiniteMoneyModule.setEnabled(ctx, on)
                    if (!r.ok) {
                        Toast.makeText(ctx, r.message, Toast.LENGTH_LONG).show()
                        ignoreSwitch = true
                        isChecked = false
                        ignoreSwitch = false
                    }
                }
            }
        }
        body.addView(moneySwitch)

        val targetRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        targetTv = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
        }
        fun refreshTarget() {
            targetTv.text = "Target " + "%,d".format(Prefs.targetMoney)
        }
        refreshTarget()
        targetRow.addView(smallBtn("−100k") {
            Prefs.targetMoney = (Prefs.targetMoney - 100_000).coerceAtLeast(1_000)
            refreshTarget()
        })
        targetRow.addView(targetTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        targetRow.addView(smallBtn("+100k") {
            Prefs.targetMoney = (Prefs.targetMoney + 100_000).coerceAtMost(1_000_000_000)
            refreshTarget()
        })
        body.addView(targetRow)

        statusTv = TextView(ctx).apply {
            setTextColor(0xFF9FD6A8.toInt())
            textSize = 11f
            text = StatusBus.text()
            setPadding(0, dp(6), 0, dp(6))
        }
        body.addView(statusTv)

        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(smallBtn("FIX") { InfiniteMoneyModule.fix(ctx) })
        actions.addView(smallBtn("Hide") {
            setHidden(true)
            goForeground()
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(6) })
        body.addView(actions)

        body.addView(label("Transparency"))
        body.addView(SeekBar(ctx).apply {
            max = 70
            progress = (Prefs.overlayAlphaPct - 30).coerceIn(0, 70)
            setOnSeekBarChangeListener(simpleSeek { p ->
                Prefs.overlayAlphaPct = p + 30
                root.alpha = (p + 30) / 100f
            })
        })
        body.addView(label("Size"))
        body.addView(SeekBar(ctx).apply {
            max = 160
            progress = (Prefs.overlayWidthDp - 200).coerceIn(0, 160)
            setOnSeekBarChangeListener(simpleSeek { p ->
                Prefs.overlayWidthDp = p + 200
                applyWidth()
            })
        })
        panel.addView(body)

        // ---------- minimized bubble ----------
        bubble = TextView(ctx).apply {
            text = "SF"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            background = roundBg(0xF2E0533D.toInt(), 22)
            visibility = View.GONE
        }
        attachDrag(bubble, onTap = { setMinimized(false) })

        root.addView(panel, FrameLayout.LayoutParams(dp(Prefs.overlayWidthDp), FrameLayout.LayoutParams.WRAP_CONTENT))
        root.addView(bubble, FrameLayout.LayoutParams(dp(44), dp(44)))
        root.alpha = Prefs.overlayAlphaPct / 100f

        wm.addView(root, params)
        attached = true
        StatusBus.add(statusListener)
    }

    private fun applyWidth() {
        val lp = panel.layoutParams
        lp.width = dp(Prefs.overlayWidthDp)
        panel.layoutParams = lp
    }

    private fun setMinimized(min: Boolean) {
        panel.visibility = if (min) View.GONE else View.VISIBLE
        bubble.visibility = if (min) View.VISIBLE else View.GONE
        wm.updateViewLayout(root, params)
    }

    private fun setHidden(h: Boolean) {
        hidden = h
        root.visibility = if (h) View.GONE else View.VISIBLE
        goForeground()
    }

    private fun simpleSeek(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
            if (fromUser) onChange(p)
        }

        override fun onStartTrackingTouch(s: SeekBar) {}
        override fun onStopTrackingTouch(s: SeekBar) {}
    }

    /** Drag the whole overlay by touching [handle]. A short tap (no movement) calls [onTap]. */
    private fun attachDrag(handle: View, onTap: (() -> Unit)? = null) {
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        val slop = dp(8)
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = e.rawX
                    touchY = e.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - touchX).toInt()
                    val dy = (e.rawY - touchY).toInt()
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true
                    if (moved) {
                        params.x = startX + dx
                        params.y = startY + dy
                        wm.updateViewLayout(root, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        Prefs.overlayX = params.x
                        Prefs.overlayY = params.y
                    } else {
                        onTap?.invoke()
                    }
                    true
                }
                else -> false
            }
        }
    }
}
