package com.quadricepsflow.voice.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.quadricepsflow.voice.data.SettingsStore
import com.quadricepsflow.voice.dictation.DictationController
import com.quadricepsflow.voice.dictation.DictationState
import com.quadricepsflow.voice.ui.overlay.OverlayContent
import com.quadricepsflow.voice.ui.theme.QuadricepsFlowTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Manages the bubble window: add/remove via WindowManager, visibility,
 * and dragging with edge snapping and position persistence.
 */
internal class OverlayController(
    private val service: AccessibilityService,
    private val dictation: DictationController,
    private val settingsStore: SettingsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val lifecycleOwner = OverlayLifecycleOwner()

    private var view: ComposeView? = null
    private var bubbleOnRight = true

    /** Keyboard visible and focus not in a password field (updated by the service). */
    private val keyboardContextVisible = MutableStateFlow(false)

    private val layoutParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    )

    fun show() {
        if (view != null) return

        val content = ComposeView(service).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                QuadricepsFlowTheme {
                    OverlayContent(
                        state = dictation.state,
                        amplitude = dictation.amplitude,
                        warnAfterMs = DictationController.WARN_AFTER_MS,
                        onToggle = dictation::toggle,
                        onCancel = dictation::cancel,
                        onFinish = dictation::finish,
                        onDrag = ::onDrag,
                        onDragEnd = ::onDragEnd,
                    )
                }
            }
        }
        lifecycleOwner.onCreate()
        lifecycleOwner.attachTo(content)

        scope.launch {
            val settings = settingsStore.settings.first()
            bubbleOnRight = settings.bubbleOnRight
            layoutParams.gravity =
                Gravity.TOP or (if (bubbleOnRight) Gravity.END else Gravity.START)
            layoutParams.x = 0
            layoutParams.y = (screenHeight() * settings.bubbleYFraction).roundToInt()

            windowManager.addView(content, layoutParams)
            view = content
            observeVisibility()
        }
    }

    fun destroy() {
        view?.let { v ->
            runCatching { windowManager.removeViewImmediate(v) }
        }
        view = null
        lifecycleOwner.onDestroy()
        scope.cancel()
    }

    fun setKeyboardContextVisible(visible: Boolean) {
        keyboardContextVisible.value = visible
    }

    /** The bubble is shown when the keyboard is open, "always visible" is enabled, or a dictation is in progress. */
    private fun observeVisibility() {
        scope.launch {
            combine(
                keyboardContextVisible,
                settingsStore.settings,
                dictation.state,
            ) { keyboard, settings, state ->
                keyboard || settings.bubbleAlwaysVisible || state !is DictationState.Idle
            }.collect { visible ->
                view?.visibility = if (visible) View.VISIBLE else View.GONE
            }
        }
    }

    private fun onDrag(dxPx: Float, dyPx: Float) {
        val v = view ?: return
        layoutParams.x =
            (layoutParams.x + (if (bubbleOnRight) -dxPx else dxPx)).roundToInt().coerceAtLeast(0)
        layoutParams.y = (layoutParams.y + dyPx).roundToInt()
            .coerceIn(0, screenHeight() - v.height)
        windowManager.updateViewLayout(v, layoutParams)
    }

    /** Snap to the nearest edge and persist the position (like the Wispr Flow bubble). */
    private fun onDragEnd() {
        val v = view ?: return
        val screenWidth = screenWidth()
        val centerX = if (bubbleOnRight) {
            screenWidth - layoutParams.x - v.width / 2f
        } else {
            layoutParams.x + v.width / 2f
        }
        bubbleOnRight = centerX > screenWidth / 2f
        layoutParams.gravity = Gravity.TOP or (if (bubbleOnRight) Gravity.END else Gravity.START)
        layoutParams.x = 0
        windowManager.updateViewLayout(v, layoutParams)

        val yFraction = layoutParams.y.toFloat() / screenHeight()
        scope.launch { settingsStore.setBubblePosition(bubbleOnRight, yFraction) }
    }

    private fun screenWidth(): Int = service.resources.displayMetrics.widthPixels

    private fun screenHeight(): Int = service.resources.displayMetrics.heightPixels
}
