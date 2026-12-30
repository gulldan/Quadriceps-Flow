package com.gigaflow.voice.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.gigaflow.voice.QuadricepsFlowApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * System integration point (similar to Wispr Flow):
 *  - draws the floating dictation bubble (TYPE_ACCESSIBILITY_OVERLAY, so the
 *    "draw over other apps" permission is not required);
 *  - shows it while the keyboard is visible and hides it in password fields;
 *  - inserts recognized text into the active field (see [TextInserter]).
 */
class FlowAccessibilityService : AccessibilityService() {

    private var overlay: OverlayController? = null
    private var overlayStart: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (instance === this) return
        instance?.teardown()
        instance = this
        _connected.value = true
        val app = QuadricepsFlowApp.from(this)
        overlayStart = CoroutineScope(Dispatchers.Main.immediate).launch {
            // The service can be enabled directly in Android settings. Nothing on screen
            // is read until the user accepts the disclosure in the app.
            app.settingsStore.settings.first { it.accessibilityConsent }
            overlay = OverlayController(
                service = this@FlowAccessibilityService,
                dictation = app.dictationController,
                settingsStore = app.settingsStore,
            ).also { it.show() }
            refreshContext()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.restorePosition()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // accessibility_service_config subscribes to window and input-focus changes.
        refreshContext()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        if (instance === this) {
            instance = null
            _connected.value = false
            QuadricepsFlowApp.from(this).dictationController.onServiceDisconnected()
        }
        overlayStart?.cancel()
        overlay?.destroy()
        overlay = null
    }

    /** Recomputes bubble visibility context: keyboard visible and focus not in a password field. */
    private fun refreshContext() {
        val overlay = overlay ?: return
        // The focus lookup is a call into the foreground app. Skip it while no keyboard is open.
        overlay.setKeyboardContextVisible(
            windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } &&
                findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isPassword != true,
        )
    }

    companion object {
        private val _connected = MutableStateFlow(false)
        val connected = _connected.asStateFlow()

        @Volatile
        var instance: FlowAccessibilityService? = null
            private set
    }
}
