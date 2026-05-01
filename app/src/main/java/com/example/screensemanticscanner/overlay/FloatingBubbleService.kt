package com.example.screensemanticscanner.overlay

import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.screensemanticscanner.MainActivity
import com.example.screensemanticscanner.model.ScanResult
import com.example.screensemanticscanner.model.ScanStatus
import com.example.screensemanticscanner.scanner.ScannerCommandBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FloatingBubbleService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var menuView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Overlay permission is not enabled", Toast.LENGTH_SHORT).show()
            stopSelf()
            return
        }

        windowManager = getSystemService(WindowManager::class.java)
        addBubble()
        ScannerCommandBus.setOverlayRunning(true)
    }

    override fun onDestroy() {
        removeMenu()
        bubbleView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        bubbleView = null
        ScannerCommandBus.setOverlayRunning(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun addBubble() {
        val size = dp(58)
        val bubble = TextView(this).apply {
            text = "SS"
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = "Screen scanner bubble"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(20, 92, 168))
            }
            elevation = dp(8).toFloat()
            setOnClickListener { toggleMenu() }
        }

        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size - dp(16)
            y = dp(180)
        }

        bubble.setOnTouchListener(DragTouchListener(params))
        bubbleParams = params
        bubbleView = bubble
        windowManager.addView(bubble, params)
    }

    private fun toggleMenu() {
        if (menuView != null) {
            removeMenu()
        } else {
            showMenu()
        }
    }

    private fun showMenu() {
        val currentBubbleParams = bubbleParams ?: return
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), Color.rgb(215, 221, 229))
            }
            elevation = dp(10).toFloat()
        }

        menu.addMenuItem("Scan current screen") {
            removeMenu()
            scanCurrentScreen()
        }
        menu.addMenuItem("Copy last JSON") {
            copyLastJson()
            removeMenu()
        }
        menu.addMenuItem("Show last result") {
            openMainApp()
            removeMenu()
        }
        menu.addMenuItem("Open app") {
            openMainApp()
            removeMenu()
        }
        menu.addMenuItem(if (ScannerCommandBus.scannerPaused.value) "Resume" else "Pause") {
            val paused = ScannerCommandBus.togglePaused()
            Toast.makeText(
                this,
                if (paused) "Scanner paused" else "Scanner resumed",
                Toast.LENGTH_SHORT,
            ).show()
            removeMenu()
        }
        menu.addMenuItem("Close bubble") {
            removeMenu()
            stopSelf()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (currentBubbleParams.x - dp(220)).coerceAtLeast(dp(8))
            y = (currentBubbleParams.y + dp(64)).coerceAtLeast(dp(8))
        }

        menuView = menu
        windowManager.addView(menu, params)
    }

    private fun removeMenu() {
        menuView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        menuView = null
    }

    private fun scanCurrentScreen() {
        scope.launch {
            val result = ScannerCommandBus.requestScanAwait()
            when (result) {
                is ScanResult.Success -> {
                    Toast.makeText(
                        this@FloatingBubbleService,
                        result.context.scanStatus.toToastMessage(),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                is ScanResult.Error -> {
                    Toast.makeText(
                        this@FloatingBubbleService,
                        "Cannot scan. ${result.message}",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    private fun copyLastJson() {
        val result = ScannerCommandBus.lastResult.value
        if (result is ScanResult.Success) {
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(
                ClipData.newPlainText("Screen Semantic Scanner JSON", result.json),
            )
            Toast.makeText(this, "Last JSON copied", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "No successful scan result yet", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun ScanStatus.toToastMessage(): String {
        return when (this) {
            ScanStatus.SUPPORTED_DIRECT_CONVERSATION -> "Scan completed: direct conversation"
            ScanStatus.UNSUPPORTED_GROUP_CHAT -> "Tính năng quét nhóm chat đang trong quá trình phát triển"
            ScanStatus.NOT_CONVERSATION -> "Không phải màn hình hội thoại"
        }
    }

    private fun LinearLayout.addMenuItem(
        label: String,
        onClick: () -> Unit,
    ) {
        val item = TextView(this@FloatingBubbleService).apply {
            text = label
            textSize = 15f
            setTextColor(Color.rgb(23, 37, 52))
            gravity = Gravity.CENTER_VERTICAL
            minWidth = dp(208)
            minHeight = dp(44)
            setPadding(dp(12), 0, dp(12), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(Color.TRANSPARENT)
            }
            setOnClickListener { onClick() }
        }
        addView(item)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private inner class DragTouchListener(
        private val params: WindowManager.LayoutParams,
    ) : View.OnTouchListener {
        private var initialX = 0
        private var initialY = 0
        private var initialTouchX = 0f
        private var initialTouchY = 0f
        private var moved = false

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (kotlin.math.abs(dx) > dp(6) || kotlin.math.abs(dy) > dp(6)) {
                        moved = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        windowManager.updateViewLayout(view, params)
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) view.performClick()
                    return true
                }
            }
            return false
        }
    }
}
