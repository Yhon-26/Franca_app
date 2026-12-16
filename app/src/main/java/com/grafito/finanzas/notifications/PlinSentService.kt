package com.grafito.finanzas.notifications

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.grafito.finanzas.R
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.data.YapeInbox
import com.grafito.finanzas.data.YapeSuggestion
import com.grafito.finanzas.model.PlinSentParser
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PlinSentService : AccessibilityService() {
    private val source by lazy { getString(R.string.interbank_package) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val windows = Channel<Int>(Channel.CONFLATED)

    override fun onServiceConnected() {
        current = WeakReference(this)
        active.value = true
        scope.launch {
            var last: String? = null
            for (window in windows) {
                try {
                    val payment = inspect(window) ?: continue
                    if (payment.fingerprint == last || !active.value) continue
                    val notice = YapeSuggestion(YapeSuggestion.PLIN_PREFIX + payment.fingerprint,
                        payment.cents, payment.time, outgoing = true)
                    if (YapeInbox(FinanceDatabase.get(applicationContext)).record(notice)) {
                        YapeAlerts.show(applicationContext, notice)
                    }
                    last = payment.fingerprint
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // A disappearing window or locked storage must not stop later receipts.
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName?.toString() == source && active.value) windows.trySend(event.windowId)
    }

    private fun inspect(window: Int): PlinSentParser.Payment? {
        val root = rootInActiveWindow ?: return null
        try {
            if (root.windowId != window || root.packageName?.toString() != source) return null
            val lines = mutableListOf<String>()
            var remaining = 180
            fun visit(node: AccessibilityNodeInfo, depth: Int) {
                if (depth > 24 || remaining-- <= 0 || node.isPassword || node.isEditable) return
                if (node.isVisibleToUser && node.packageName?.toString() == source) {
                    val text = node.text?.take(100)?.toString()?.trim()
                    if (!text.isNullOrEmpty()) {
                        if (lines.isEmpty() && text != "Plineo exitoso") {
                            remaining = 0
                            return
                        }
                        lines.add(text)
                    }
                }
                for (index in 0 until node.childCount) {
                    if (remaining <= 0) break
                    val child = node.getChild(index) ?: continue
                    try { visit(child, depth + 1) } finally { release(child) }
                }
            }
            visit(root, 0)
            return PlinSentParser.read(lines)
        } finally {
            release(root)
        }
    }

    @Suppress("DEPRECATION")
    private fun release(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < 33) node.recycle()
    }

    override fun onInterrupt() {
        windows.tryReceive()
    }

    private fun disconnect() {
        if (current?.get() === this) {
            current = null
            active.value = false
        }
        scope.cancel()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    internal companion object {
        private var current: WeakReference<PlinSentService>? = null
        private val active = MutableStateFlow(false)
        val connected = active.asStateFlow()

        fun disable() {
            current?.get()?.disableSelf()
        }
    }
}
