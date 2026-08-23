package com.gigaflow.voice.overlay

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.gigaflow.voice.data.Settings
import com.gigaflow.voice.dictation.TranscriptFormatter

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
        val field = resolveEditableField(
            rawText = node.text?.toString(),
            hintText = node.hintText?.toString(),
            isShowingHintText = node.isShowingHintText,
            selectionStart = node.textSelectionStart,
            selectionEnd = node.textSelectionEnd,
        ) ?: run {
            // Some custom fields expose a placeholder (for example, "Message") as
            // regular text and provide no selection. Replacing the full node text in
            // that state would make the placeholder part of the user's message.
            Log.d(TAG, "Target text is ambiguous; falling back to ACTION_PASTE")
            return false
        }

        val insertion = TranscriptFormatter.compose(
            fieldText = field.text,
            selectionStart = field.selectionStart,
            selectionEnd = field.selectionEnd,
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

/** A trustworthy snapshot of an editable accessibility node. */
internal data class EditableField(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
)

/**
 * Normalizes the inconsistent ways Android and custom UI toolkits expose an empty field.
 * Returns null when non-empty node text cannot be distinguished safely from a placeholder;
 * callers should use cursor-aware ACTION_PASTE instead of replacing the whole field.
 */
internal fun resolveEditableField(
    rawText: String?,
    hintText: String?,
    isShowingHintText: Boolean,
    selectionStart: Int,
    selectionEnd: Int,
): EditableField? {
    val text = rawText.orEmpty()
    val hint = hintText.orEmpty()
    val hintMatchesEmptySelection =
        hint.isNotEmpty() && text == hint && selectionStart <= 0 && selectionEnd <= 0

    if (isShowingHintText || hintMatchesEmptySelection) {
        return EditableField(text = "", selectionStart = 0, selectionEnd = 0)
    }

    if (text.isNotEmpty() && (selectionStart < 0 || selectionEnd < 0)) {
        return null
    }

    return EditableField(text, selectionStart, selectionEnd)
}
