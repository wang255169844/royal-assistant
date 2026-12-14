package com.royalassistant.app.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.royalassistant.core.logging.LogEntry
import com.royalassistant.core.logging.LogLevel
import com.royalassistant.core.scheduler.EngineSnapshot

/**
 * Lightweight, draggable floating control + real-time log overlay window.
 */
class FloatingLogOverlay(
    private val context: Context,
    private val onToggleRun: () -> Unit,
    private val onCloseOverlay: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private lateinit var statusText: TextView
    private lateinit var battleText: TextView
    private lateinit var toggleBtn: Button
    private lateinit var collapseBtn: Button
    private lateinit var logScroll: ScrollView
    private lateinit var logText: TextView

    private var collapsed = false

    fun show() {
        if (rootView != null || !Settings.canDrawOverlays(context)) return

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            dp(260),
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(120)
        }
        layoutParams = params

        val container = buildView(params)
        rootView = container
        windowManager.addView(container, params)
    }

    fun updateSnapshot(snapshot: EngineSnapshot, showBattleCounter: Boolean) {
        if (rootView == null) return
        statusText.text = snapshot.state.label
        battleText.visibility = if (showBattleCounter) View.VISIBLE else View.GONE
        battleText.text = "对局: ${snapshot.battleCount} | 槽位: #${snapshot.currentAccountSlot}"
        toggleBtn.text = if (snapshot.running) "停止" else "启动"
    }

    fun updateLogs(entries: List<LogEntry>) {
        if (rootView == null || collapsed) return
        val recent = entries.takeLast(12)
        val formatted = recent.joinToString("\n") { e ->
            val prefix = when (e.level) {
                LogLevel.INFO -> ""
                LogLevel.WARN -> "[!]"
                LogLevel.ERROR -> "[ERR]"
            }
            "${e.formattedTime} $prefix${e.message}"
        }
        logText.text = formatted.ifEmpty { "等待日志输出..." }
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    fun hide() {
        rootView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        rootView = null
        layoutParams = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildView(params: WindowManager.LayoutParams): LinearLayout {
        val bg = GradientDrawable().apply {
            setColor(0xD91A1D24.toInt())
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), 0x55FFFFFF)
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        statusText = TextView(context).apply {
            text = "待机中"
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        toggleBtn = Button(context).apply {
            text = "启动"
            textSize = 11f
            setOnClickListener { onToggleRun() }
        }

        collapseBtn = Button(context).apply {
            text = "收起"
            textSize = 11f
            setOnClickListener {
                collapsed = !collapsed
                text = if (collapsed) "展开" else "收起"
                logScroll.visibility = if (collapsed) View.GONE else View.VISIBLE
            }
        }

        val closeBtn = Button(context).apply {
            text = "×"
            textSize = 12f
            setOnClickListener { onCloseOverlay() }
        }

        header.addView(statusText)
        header.addView(toggleBtn)
        header.addView(collapseBtn)
        header.addView(closeBtn)

        battleText = TextView(context).apply {
            text = "对局: 0 | 槽位: #1"
            setTextColor(0xFF93C5FD.toInt())
            textSize = 11f
            setPadding(0, dp(2), 0, dp(4))
        }

        logText = TextView(context).apply {
            text = "等待日志输出..."
            setTextColor(0xFFE5E7EB.toInt())
            textSize = 10.5f
        }

        logScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(130)
            )
            addView(logText)
        }

        root.addView(header)
        root.addView(battleText)
        root.addView(logScroll)

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - touchX).toInt()
                    params.y = startY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(root, params)
                    true
                }
                else -> false
            }
        }

        return root
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
