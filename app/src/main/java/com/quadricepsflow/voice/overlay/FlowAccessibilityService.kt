package com.quadricepsflow.voice.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.quadricepsflow.voice.QuadricepsFlowApp

/**
 * System integration point (similar to Wispr Flow):
 *  - draws the floating dictation bubble (TYPE_ACCESSIBILITY_OVERLAY, so the
 *    "draw over other apps" permission is not required);
 *  - shows it while the keyboard is visible and hides it in password fields;
 *  - inserts recognized text into the active field (see [TextInserter]).
 */
class FlowAccessibilityService : AccessibilityService() {

    private var overlay: OverlayController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        val app = QuadricepsFlowApp.from(this)
        overlay = OverlayController(
            service = this,
            dictation = app.dictationController,
            settingsStore = app.settingsStore,
        ).also { it.show() }
        refreshContext()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_VIEW_FOCUSED,
            -> refreshContext()
        }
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
        instance = null
        overlay?.destroy()
        overlay = null
    }

    /** Recomputes bubble visibility context: keyboard visible and focus not in a password field. */
    private fun refreshContext() {
        val imeVisible = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val passwordFocused =
            findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isPassword == true
        overlay?.setKeyboardContextVisible(imeVisible && !passwordFocused)
    }

    companion object {
        @Volatile
        var instance: FlowAccessibilityService? = null
            private set
    }
}
