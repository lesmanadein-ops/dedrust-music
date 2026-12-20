package com.dedrust.music

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

object IslandStateBridge {
    @Volatile var onTogglePlay: (() -> Unit)? = null
    @Volatile var onNext: (() -> Unit)? = null
    @Volatile var title: String = "DedRust"
    @Volatile var isPlaying: Boolean = false
    @Volatile var accentColor: Int = Color.parseColor("#1DB954")
    @Volatile var activeInstance: DynamicIslandService? = null

    fun refresh(newTitle: String, playing: Boolean, hex: String) {
        title = newTitle
        isPlaying = playing
        runCatching { accentColor = Color.parseColor(hex) }
        activeInstance?.updateUi()
    }
}

class DynamicIslandService : Service() {
    private var windowManager: WindowManager? = null
    private var container: LinearLayout? = null
    private var titleView: TextView? = null
    private var playView: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        IslandStateBridge.activeInstance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(30, 16, 24, 16)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 60f
                setColor(Color.parseColor("#E6000000"))
                setStroke(2, Color.parseColor("#44FFFFFF"))
            }
        }

        val tvTitle = TextView(this).apply {
            text = IslandStateBridge.title
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = 340
            setOnClickListener {
                val i = Intent(this@DynamicIslandService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(i)
            }
        }

        val tvPlay = TextView(this).apply {
            text = if (IslandStateBridge.isPlaying) " ❚❚ " else " ▶ "
            setTextColor(IslandStateBridge.accentColor)
            textSize = 13f
            setPadding(18, 0, 10, 0)
            setOnClickListener { IslandStateBridge.onTogglePlay?.invoke() }
        }

        val tvNext = TextView(this).apply {
            text = " ⏭ "
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(6, 0, 8, 0)
            setOnClickListener { IslandStateBridge.onNext?.invoke() }
        }

        val tvClose = TextView(this).apply {
            text = " ✕"
            setTextColor(Color.LTGRAY)
            textSize = 12f
            setPadding(8, 0, 4, 0)
            setOnClickListener { stopSelf() }
        }

        pill.addView(tvTitle)
        pill.addView(tvPlay)
        pill.addView(tvNext)
        pill.addView(tvClose)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 110
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        pill.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    touchX = event.rawX
                    touchY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = startX + (event.rawX - touchX).toInt()
                    lp.y = startY + (event.rawY - touchY).toInt()
                    runCatching { windowManager?.updateViewLayout(pill, lp) }
                    false
                }
                else -> false
            }
        }

        container = pill
        titleView = tvTitle
        playView = tvPlay
        params = lp
        runCatching { windowManager?.addView(pill, lp) }
    }

    fun updateUi() {
        container?.post {
            titleView?.text = IslandStateBridge.title
            playView?.text = if (IslandStateBridge.isPlaying) " ❚❚ " else " ▶ "
            playView?.setTextColor(IslandStateBridge.accentColor)
        }
    }

    override fun onDestroy() {
        IslandStateBridge.activeInstance = null
        container?.let { v ->
            if (v.visibility != View.GONE) {
                runCatching { windowManager?.removeView(v) }
            }
        }
        container = null
        super.onDestroy()
    }
}
