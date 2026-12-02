package com.example.voiceassistant.automation

import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.App
import com.example.voiceassistant.bridge.ShizukuBridge
import com.example.voiceassistant.service.AutomationAccessibilityService

sealed class StepOutcome {
    class Ok(val detail: String = "") : StepOutcome()
    data class Failed(val reason: String) : StepOutcome()
    data class Halted(val reason: String) : StepOutcome()
    data class Declined(val reason: String) : StepOutcome()
}

class ActionDispatcher(private val service: AutomationAccessibilityService) {

    fun clickDump(n: DumpNode): StepOutcome {
        return clickNode(n.node, n.label, n.bounds)
    }

    fun clickTarget(target: ResolvedTarget): StepOutcome {
        if (target.node != null) {
            val res = clickNode(target.node, target.label)
            if (res is StepOutcome.Ok || res is StepOutcome.Halted) return res
        }
        if (target.x != null && target.y != null) {
            if (service.gestures.tap(target.x, target.y)) {
                return StepOutcome.Ok("tapped (${target.x.toInt()},${target.y.toInt()})")
            }
            if (ShizukuBridge.tap(target.x.toInt(), target.y.toInt())) {
                return StepOutcome.Ok("shizuku_tap (${target.x.toInt()},${target.y.toInt()})")
            }
        }
        return StepOutcome.Failed("Unable to tap target (${target.stageUsed})")
    }

    fun doubleTapTarget(target: ResolvedTarget): StepOutcome {
        val x = target.x ?: target.node?.let {
            Rect().also { r -> it.getBoundsInScreen(r) }.exactCenterX()
        }
        val y = target.y ?: target.node?.let {
            Rect().also { r -> it.getBoundsInScreen(r) }.exactCenterY()
        }
        if (x != null && y != null && service.gestures.doubleTap(x, y)) {
            return StepOutcome.Ok("double_tap")
        }
        return StepOutcome.Failed("Unable to double tap target")
    }

    fun clickNode(
        node: AccessibilityNodeInfo?,
        labelHint: String = "",
        fallbackBounds: Rect? = null
    ): StepOutcome {
        if (node == null) return StepOutcome.Failed("Target node is null")
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return StepOutcome.Ok(labelHint)
        }
        var parent = node.parent
        var hops = 0
        while (parent != null && hops < 5) {
            if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return StepOutcome.Ok(labelHint)
            }
            parent = parent.parent
            hops++
        }
        val rect = fallbackBounds ?: Rect().also { node.getBoundsInScreen(it) }
        if (!rect.isEmpty) {
            val cx = rect.exactCenterX()
            val cy = rect.exactCenterY()
            if (service.gestures.tap(cx, cy)) return StepOutcome.Ok("gesture_tap")
            if (ShizukuBridge.tap(cx.toInt(), cy.toInt())) return StepOutcome.Ok("shizuku_tap")
        }
        return StepOutcome.Failed("Unable to click node \"$labelHint\"")
    }

    fun clickByText(text: String): StepOutcome {
        val q = text.trim().lowercase()
        if (q.isEmpty()) return StepOutcome.Failed("Empty target text")
        val nodes = NodeTreeDumper.snapshot(service, maxNodes = 200)
        val hit = nodes.firstOrNull {
            it.text?.equals(q, ignoreCase = true) == true ||
                it.desc?.equals(q, ignoreCase = true) == true
        } ?: nodes.firstOrNull {
            it.text?.lowercase()?.contains(q) == true ||
                it.desc?.lowercase()?.contains(q) == true
        } ?: return StepOutcome.Failed("Couldn't find \"$text\" on screen")
        return clickDump(hit)
    }

    fun typeInto(node: AccessibilityNodeInfo?, text: String): StepOutcome {
        val target = node ?: findFocusedEditable(service.activeRoot())
            ?: return StepOutcome.Failed("No editable input field found")
        if (App.instance.safetyGuard.isSensitiveInput(target)) {
            return StepOutcome.Halted("Blocked autofill on password/PIN/OTP field. Please enter it yourself.")
        }
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return StepOutcome.Ok("typed")
        }
        if (ShizukuBridge.typeText(text)) {
            return StepOutcome.Ok("shizuku_typed")
        }
        return StepOutcome.Failed("Could not type text into field")
    }

    fun imeEnter(node: AccessibilityNodeInfo?): StepOutcome {
        val target = node ?: findFocusedEditable(service.activeRoot())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && target != null) {
            if (target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                return StepOutcome.Ok("ime_enter")
            }
        }
        if (ShizukuBridge.sendKeyEvent(KeyEvent.KEYCODE_ENTER)) {
            return StepOutcome.Ok("key_enter")
        }
        return StepOutcome.Failed("Could not send IME enter")
    }

    fun sendKeyAction(keyName: String): StepOutcome {
        val code = when (keyName.uppercase()) {
            "ENTER", "SEARCH", "GO" -> KeyEvent.KEYCODE_ENTER
            "BACK" -> return if (service.performGlobal("BACK")) StepOutcome.Ok("back") else StepOutcome.Failed("Back failed")
            "HOME" -> return if (service.performGlobal("HOME")) StepOutcome.Ok("home") else StepOutcome.Failed("Home failed")
            "DEL", "BACKSPACE" -> KeyEvent.KEYCODE_DEL
            "TAB" -> KeyEvent.KEYCODE_TAB
            "SPACE" -> KeyEvent.KEYCODE_SPACE
            "VOLUME_UP" -> KeyEvent.KEYCODE_VOLUME_UP
            "VOLUME_DOWN" -> KeyEvent.KEYCODE_VOLUME_DOWN
            else -> keyName.toIntOrNull() ?: KeyEvent.KEYCODE_ENTER
        }
        return if (ShizukuBridge.sendKeyEvent(code)) {
            StepOutcome.Ok("key_$code")
        } else {
            StepOutcome.Failed("Key action \"$keyName\" requires Shizuku")
        }
    }

    fun readText(target: ResolvedTarget): StepOutcome {
        val n = target.node
        val txt = (n?.text ?: n?.contentDescription)?.toString()?.trim().orEmpty()
        if (txt.isNotEmpty()) return StepOutcome.Ok(txt)
        val snap = NodeTreeDumper.snapshot(service, maxNodes = 80)
        val combined = snap.mapNotNull { it.text }.take(12).joinToString(" • ")
        return if (combined.isNotEmpty()) StepOutcome.Ok(combined) else StepOutcome.Failed("No readable text found")
    }

    private fun findFocusedEditable(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused
        fun dfs(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (n.isEditable && (n.isFocused || n.isAccessibilityFocused)) return n
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { child -> dfs(child)?.let { return it } }
            }
            return null
        }
        return dfs(root) ?: findFirstEditable(root)
    }

    private fun findFirstEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isEditable) return root
        for (i in 0 until root.childCount) {
            root.getChild(i)?.let { child -> findFirstEditable(child)?.let { return it } }
        }
        return null
    }
}
