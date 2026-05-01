package com.example.screensemanticscanner.scanner

import android.os.SystemClock
import android.util.Log
import com.example.screensemanticscanner.BuildConfig
import com.example.screensemanticscanner.accessibility.ScreenAccessibilityService
import com.example.screensemanticscanner.model.ScanResult
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

object ScannerCommandBus {
    private const val TAG = "ScreenScanner"
    private const val SCAN_DEBOUNCE_MS = 800L
    private const val SCAN_TIMEOUT_MS = 2_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val scanMutex = Mutex()

    private var serviceRef: WeakReference<ScreenAccessibilityService>? = null
    private var lastScanRequestAt: Long = 0L

    private val _lastResult = MutableStateFlow<ScanResult?>(null)
    val lastResult: StateFlow<ScanResult?> = _lastResult.asStateFlow()

    private val _scannerPaused = MutableStateFlow(false)
    val scannerPaused: StateFlow<Boolean> = _scannerPaused.asStateFlow()

    private val _scanInProgress = MutableStateFlow(false)
    val scanInProgress: StateFlow<Boolean> = _scanInProgress.asStateFlow()

    private val _overlayRunning = MutableStateFlow(false)
    val overlayRunning: StateFlow<Boolean> = _overlayRunning.asStateFlow()

    private val _accessibilityServiceConnected = MutableStateFlow(false)
    val accessibilityServiceConnected: StateFlow<Boolean> = _accessibilityServiceConnected.asStateFlow()

    private val _currentPackageName = MutableStateFlow<String?>(null)
    val currentPackageName: StateFlow<String?> = _currentPackageName.asStateFlow()

    fun registerAccessibilityService(service: ScreenAccessibilityService) {
        serviceRef = WeakReference(service)
        _accessibilityServiceConnected.value = true
    }

    fun unregisterAccessibilityService(service: ScreenAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
            _accessibilityServiceConnected.value = false
        }
    }

    fun updateCurrentPackage(packageName: String?) {
        _currentPackageName.value = packageName
    }

    fun setOverlayRunning(running: Boolean) {
        _overlayRunning.value = running
    }

    fun setPaused(paused: Boolean) {
        _scannerPaused.value = paused
    }

    fun togglePaused(): Boolean {
        val newValue = !_scannerPaused.value
        _scannerPaused.value = newValue
        return newValue
    }

    fun clearLastResult() {
        _lastResult.value = null
    }

    fun requestScan() {
        scope.launch {
            requestScanAwait()
        }
    }

    suspend fun requestScanAwait(): ScanResult {
        if (_scannerPaused.value) {
            return publish(ScanResult.Error("Scanner is paused"))
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastScanRequestAt < SCAN_DEBOUNCE_MS) {
            return ScanResult.Error("Scan request ignored by debounce")
        }

        if (scanMutex.isLocked) {
            return ScanResult.Error("Scan already in progress")
        }

        return scanMutex.withLock {
            lastScanRequestAt = now
            _scanInProgress.value = true
            try {
                val service = serviceRef?.get()
                    ?: return@withLock publish(ScanResult.Error("Accessibility service is not enabled"))
                val result = withTimeout(SCAN_TIMEOUT_MS) {
                    service.scanCurrentScreen()
                }
                publish(result)
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                publish(ScanResult.Error("Scan timed out"))
            } catch (error: Throwable) {
                publish(ScanResult.Error(error.message ?: "Scan failed"))
            } finally {
                _scanInProgress.value = false
            }
        }
    }

    private fun publish(result: ScanResult): ScanResult {
        _lastResult.value = result
        if (result is ScanResult.Success) {
            logSuccessfulScan(result)
        }
        return result
    }

    private fun logSuccessfulScan(result: ScanResult.Success) {
        if (!BuildConfig.DEBUG) return

        val context = result.context
        if (DebugConfig.logSuccessfulScanSummary) {
            val messageCount = context.conversation?.messages?.size ?: 0
            val mainTextCount = context.webPage?.mainTexts?.size ?: 0
            Log.d(
                TAG,
                "Scan success: scanStatus=${context.scanStatus}, " +
                    "screenType=${context.screenType}, " +
                    "confidence=${context.confidence}, " +
                    "packageName=${context.packageName}, " +
                    "blocks=${context.blocks.size}, " +
                    "messages=$messageCount, " +
                    "webMainTexts=$mainTextCount, " +
                    "privacyLevel=${context.privacy.privacyLevel}, " +
                    "redacted=${context.privacy.redacted}",
            )
        }

        if (DebugConfig.logSuccessfulScanJson) {
            if (DebugConfig.logSensitiveText) {
                Log.d(TAG, "Scan JSON:\n${result.json.take(DebugConfig.maxLoggedJsonLength)}")
            } else {
                Log.d(TAG, "Full scan JSON logging skipped because DebugConfig.logSensitiveText=false")
            }
        }
    }
}
