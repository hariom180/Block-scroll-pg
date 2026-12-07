package com.ruko.app.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.ruko.app.core.Detection
import com.ruko.app.core.TargetApp

/** Walks the screen of a target app and says whether a short-video player is open. */
object ScreenScanner {

    private const val MAX_NODES = 2000

    /** The app whose short-video player fills the screen, or null. Reads view IDs, descriptions and sizes only. */
    fun playerOnScreen(root: AccessibilityNodeInfo): TargetApp? {
        val app = TargetApp.fromPackage(root.packageName?.toString().orEmpty()) ?: return null
        val screen = Rect().also { root.getBoundsInScreen(it) }
        val bounds = Rect()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        var found = false

        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++
            if (!node.isVisibleToUser) continue

            val kind = Detection.classify(
                app,
                node.viewIdResourceName.orEmpty(),
                node.contentDescription?.toString().orEmpty()
            )
            if (kind == Detection.Kind.SAFE) return null
            if (kind == Detection.Kind.PLAYER && !found) {
                node.getBoundsInScreen(bounds)
                found = Detection.fillsScreen(bounds.width(), bounds.height(), screen.width(), screen.height())
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return if (found) app else null
    }
}
