package com.gigaflow.voice.overlay

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gigaflow.voice.data.SettingsStore
import com.gigaflow.voice.dictation.DictationController
import com.gigaflow.voice.dictation.DictationState
import com.gigaflow.voice.ui.overlay.OverlayContent
import com.gigaflow.voice.ui.theme.QuadricepsFlowTheme
import com.gigaflow.voice.withAppLanguage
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
    private var yFraction = 0.5f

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
                val state by dictation.state.collectAsStateWithLifecycle()
                val context = remember(state) { service.withAppLanguage() }
                CompositionLocalProvider(LocalContext provides context) {
                    QuadricepsFlowTheme {
                        OverlayContent(
                            state = dictation.state,
                            amplitude = dictation.amplitude,
                            warnAfterMs = DictationController.WARN_AFTER_MS,
                            onStart = dictation::start,
                            onCancel = dictation::cancel,
                            onFinish = dictation::finish,
                            onDrag = ::onDrag,
                            onDragEnd = ::onDragEnd,
                        )
                    }
                }
            }
        }
        lifecycleOwner.onCreate()
        lifecycleOwner.attachTo(content)

        scope.launch {
            val settings = settingsStore.settings.first()
            bubbleOnRight = settings.bubbleOnRight
            yFraction = settings.bubbleYFraction
            layoutParams.gravity = edgeGravity()
            layoutParams.y = (screenHeight() * yFraction).roundToInt()

            windowManager.addView(content, layoutParams)
            view = content
            observeVisibility()
        }
    }

    fun destroy() {
        scope.cancel()
        view?.let { if (it.isAttachedToWindow) windowManager.removeViewImmediate(it) }
        view = null
        lifecycleOwner.onDestroy()
    }

    /** After rotation the old pixel offset can lie outside the screen. */
    fun restorePosition() {
        val v = view ?: return
        layoutParams.y = (screenHeight() * yFraction).roundToInt()
        windowManager.updateViewLayout(v, layoutParams)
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
        layoutParams.gravity = edgeGravity()
        layoutParams.x = 0
        windowManager.updateViewLayout(v, layoutParams)

        yFraction = layoutParams.y.toFloat() / screenHeight()
        scope.launch { settingsStore.setBubblePosition(bubbleOnRight, yFraction) }
    }

    // Drag offsets are physical pixels, so the edge must not flip in right-to-left languages.
    @SuppressLint("RtlHardcoded")
    private fun edgeGravity(): Int = Gravity.TOP or (if (bubbleOnRight) Gravity.RIGHT else Gravity.LEFT)

    private fun screenWidth(): Int = service.resources.displayMetrics.widthPixels

    private fun screenHeight(): Int = service.resources.displayMetrics.heightPixels
}
