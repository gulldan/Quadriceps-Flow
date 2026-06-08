package com.quadricepsflow.voice.overlay

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.quadricepsflow.voice.data.Settings
import com.quadricepsflow.voice.dictation.TranscriptFormatter

/**
 * Inserts recognized text into the active text field via the Accessibility API
 * (as Wispr Flow does). Fallback cascade: cursor-aware ACTION_SET_TEXT →
 * paste from clipboard (ACTION_PASTE) → plain clipboard.
 */
object TextInserter {

    enum class Outcome { INSERTED, PASTED, CLIPBOARD }

    fun insert(service: AccessibilityService, text: String, settings: Settings): Outcome {
        val node = findEditableTarget(service)
        if (node != null) {
            if (trySetText(node, text, settings)) return Outcome.INSERTED
            if (tryPaste(service, node, text)) return Outcome.PASTED
        }
        copyToClipboard(service, text)
        return Outcome.CLIPBOARD
    }

    private fun findEditableTarget(service: AccessibilityService): AccessibilityNodeInfo? {
        val direct = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (direct.isUsableTarget()) return direct
        val fromRoot = service.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (fromRoot.isUsableTarget()) return fromRoot
        return null
    }

    private fun AccessibilityNodeInfo?.isUsableTarget(): Boolean =
        this != null && isEditable && isEnabled && !isPassword

    private fun trySetText(
        node: AccessibilityNodeInfo,
        text: String,
        settings: Settings,
    ): Boolean {
        // Empty fields often expose their hint as text.
        val existing = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()

        val insertion = TranscriptFormatter.compose(
            fieldText = existing,
            selectionStart = node.textSelectionStart,
            selectionEnd = node.textSelectionEnd,
            recognized = text,
            autoSpace = settings.autoSpace,
            autoCapitalize = settings.autoCapitalize,
        ) ?: return true

        val setArgs = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                insertion.newFieldText,
            )
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)) {
            Log.w(TAG, "ACTION_SET_TEXT rejected by target node")
            return false
        }

        // Place the cursor after the inserted fragment (SET_TEXT would leave it at the end of the field).
        val selectionArgs = Bundle().apply {
            putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,
                insertion.cursorPosition,
            )
            putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,
                insertion.cursorPosition,
            )
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selectionArgs)
        return true
    }

    private fun tryPaste(
        service: AccessibilityService,
        node: AccessibilityNodeInfo,
        text: String,
    ): Boolean {
        copyToClipboard(service, text)
        return node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    fun copyToClipboard(context: Context, text: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("Quadriceps Flow", text))
    }

    private const val TAG = "TextInserter"
}
