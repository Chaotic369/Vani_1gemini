package com.example.voiceassistant.automation

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.example.voiceassistant.service.AutomationAccessibilityService

data class DumpNode(
    val index: Int,
    val className: String,
    val idSuffix: String?,
    val text: String?,
    val desc: String?,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val bounds: Rect,
    val treePath: String,
    val node: AccessibilityNodeInfo
) {
    val label: String
        get() = text ?: desc ?: idSuffix ?: className
}

object NodeTreeDumper {

    fun snapshot(svc: AutomationAccessibilityService, maxNodes: Int = 200): List<DumpNode> {
        val roots = svc.allRoots()
        if (roots.isEmpty()) return emptyList()
        val result = ArrayList<DumpNode>(minOf(maxNodes, 64))
        for (root in roots) {
            if (result.size >= maxNodes) break
            collect(root, "", result, maxNodes)
        }
        return result
    }

    fun flatten(root: AccessibilityNodeInfo?, maxNodes: Int = 200): List<DumpNode> {
        if (root == null) return emptyList()
        val result = ArrayList<DumpNode>(minOf(maxNodes, 64))
        collect(root, "", result, maxNodes)
        return result
    }

    fun signature(svc: AutomationAccessibilityService): String {
        val nodes = snapshot(svc, maxNodes = 80)
        return buildString {
            append(svc.currentPackage.orEmpty()).append('#').append(nodes.size)
            for (n in nodes.take(30)) {
                append('|').append(n.idSuffix.orEmpty())
                append(':').append(n.text?.take(16).orEmpty())
                append(':').append(n.bounds.left).append(',').append(n.bounds.top)
            }
        }
    }

    fun format(nodes: List<DumpNode>, maxItems: Int = 60): String {
        if (nodes.isEmpty()) return "(empty screen)"
        return nodes.take(maxItems).joinToString(separator = "\n") { n ->
            buildString {
                append(n.index)
                append('|').append(n.className)
                append('|').append(n.idSuffix.orEmpty())
                append('|').append(n.text?.replace('\n', ' ')?.take(48).orEmpty())
                append('|').append(n.desc?.replace('\n', ' ')?.take(48).orEmpty())
                append('|')
                if (n.clickable) append('c')
                if (n.editable) append('e')
                if (n.scrollable) append('s')
            }
        }
    }

    private fun collect(
        node: AccessibilityNodeInfo?,
        path: String,
        result: MutableList<DumpNode>,
        maxNodes: Int
    ) {
        if (node == null || result.size >= maxNodes) return
        val simpleClass = node.className?.toString()?.substringAfterLast('.') ?: "View"
        val currentPath = if (path.isEmpty()) simpleClass else "$path/$simpleClass"
        val idSuffix = node.viewIdResourceName?.substringAfterLast('/')
        val text = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val desc = node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val bounds = Rect().also { node.getBoundsInScreen(it) }

        val interesting = node.isClickable || node.isEditable || node.isScrollable ||
            text != null || desc != null || idSuffix != null
        if (interesting && !bounds.isEmpty && node.isVisibleToUser) {
            result.add(
                DumpNode(
                    index = result.size,
                    className = simpleClass,
                    idSuffix = idSuffix,
                    text = text,
                    desc = desc,
                    clickable = node.isClickable,
                    editable = node.isEditable,
                    scrollable = node.isScrollable,
                    bounds = bounds,
                    treePath = currentPath,
                    node = node
                )
            )
        }
        for (i in 0 until node.childCount) {
            if (result.size >= maxNodes) break
            node.getChild(i)?.let { child ->
                collect(child, "$currentPath[$i]", result, maxNodes)
            }
        }
    }
}
