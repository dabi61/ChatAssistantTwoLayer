package com.example.screensemanticscanner.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.screensemanticscanner.model.ScanResult
import com.example.screensemanticscanner.scanner.ScanCurrentScreenUseCase
import com.example.screensemanticscanner.scanner.ScannerCommandBus

class ScreenAccessibilityService : AccessibilityService() {
    private var latestPackageName: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        ScannerCommandBus.registerAccessibilityService(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Privacy rule: only keep lightweight metadata here. Full node collection
        // happens exclusively from scanCurrentScreen(), triggered by user action.
        latestPackageName = event?.packageName?.toString()
        ScannerCommandBus.updateCurrentPackage(latestPackageName)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        ScannerCommandBus.unregisterAccessibilityService(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        ScannerCommandBus.unregisterAccessibilityService(this)
        super.onDestroy()
    }

    suspend fun scanCurrentScreen(): ScanResult {
        val root = rootInActiveWindow
            ?: return ScanResult.Error("No active window available")
        val packageName = try {
            root.packageName?.toString()
        } catch (_: RuntimeException) {
            null
        } ?: latestPackageName ?: "unknown"

        val (screenWidth, screenHeight) = readDisplaySize()
        return ScanCurrentScreenUseCase(applicationContext).execute(
            root = root,
            packageName = packageName,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
        )
    }

    private fun readDisplaySize(): Pair<Int, Int> {
        val windowManager = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val display = windowManager.defaultDisplay
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }
}
