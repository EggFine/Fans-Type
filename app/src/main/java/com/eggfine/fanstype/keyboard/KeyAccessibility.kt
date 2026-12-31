package com.eggfine.fanstype.keyboard

import android.graphics.Matrix
import android.graphics.Rect
import android.os.Bundle
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.Button

/** Shows every key to a screen reader as a button of its own, although [KeyboardView] draws them all itself. */
internal class KeyAccessibility(private val view: KeyboardView) : AccessibilityNodeProvider() {
    private val manager = view.context.getSystemService(AccessibilityManager::class.java)

    /** Ids of virtual views: positions in [KeyboardView.keys], counted from [KeyboardView.firstKeyId]. */
    private var hovered = HOST_VIEW_ID
    private var focused = HOST_VIEW_ID

    private fun placedKey(id: Int) = view.keys.getOrNull(id - view.firstKeyId)

    override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
        if (id == HOST_VIEW_ID) {
            val host = AccessibilityNodeInfo(view)
            view.onInitializeAccessibilityNodeInfo(host)
            for (index in view.keys.indices) host.addChild(view, view.firstKeyId + index)
            return host
        }
        val placed = placedKey(id) ?: return null
        return AccessibilityNodeInfo(view, id).apply {
            setParent(view)
            packageName = view.context.packageName
            className = Button::class.java.name
            contentDescription = view.describe(placed.key)
            stateDescription = view.describeState(placed.key)
            isTextEntryKey = true // lets the user type by lifting the finger, without a double tap
            isEnabled = true
            isSelected = id - view.firstKeyId == view.picked
            isClickable = true
            isVisibleToUser = view.isShown
            isAccessibilityFocused = id == focused
            addAction(AccessibilityAction.ACTION_CLICK)
            if (view.heldOf(placed.key).isNotEmpty()) {
                isLongClickable = true
                addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, view.heldOf(placed.key).first()))
            }
            addAction(
                if (id == focused) AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                else AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS,
            )
            setBoundsInScreen(boundsOnScreen(placed))
        }
    }

    /** The settings may show the keyboard smaller than it is. */
    private fun boundsOnScreen(key: PlacedKey): Rect {
        val (x, y) = IntArray(2).also(view::getLocationOnScreen)
        val corners = floatArrayOf(key.left, key.top, key.right, key.bottom)
        Matrix().also(view::transformMatrixToGlobal).mapVectors(corners)
        val (left, top, right, bottom) = corners.map(Float::toInt)
        return Rect(x + left, y + top, x + right, y + bottom)
    }

    override fun performAction(id: Int, action: Int, arguments: Bundle?): Boolean {
        if (id == HOST_VIEW_ID) return view.performAccessibilityAction(action, arguments)
        val key = placedKey(id)?.key ?: return false
        when (action) {
            AccessibilityNodeInfo.ACTION_CLICK -> {
                send(id, AccessibilityEvent.TYPE_VIEW_CLICKED) // first, as the key may bring up other keys
                view.type(key)
                if (view.describeState(key) != null) {
                    contentChanged(AccessibilityEvent.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION, id)
                }
            }
            AccessibilityNodeInfo.ACTION_LONG_CLICK -> {
                view.onSymbol(view.heldOf(key).firstOrNull() ?: return false)
                send(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED)
            }
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                if (focused == id) return false
                focused = id
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
            }
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                if (focused != id) return false
                focused = HOST_VIEW_ID
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
            }
            else -> return false
        }
        return true
    }

    /** While a screen reader explores by touch, a finger on the screen arrives as a hovering one. */
    fun hover(event: MotionEvent): Boolean {
        if (!manager.isTouchExplorationEnabled) return false
        val under = when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                val key = view.keys.keyAt(event.x, event.y)
                if (key == null) HOST_VIEW_ID else view.firstKeyId + view.keys.indexOfFirst { it === key }
            }
            else -> HOST_VIEW_ID
        }
        if (under == hovered) return true
        val left = hovered
        hovered = under
        send(under, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
        send(left, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
        return true
    }

    /** Other keys have taken the place of those the screen reader knows. */
    fun keysChanged() {
        hovered = HOST_VIEW_ID
        val lost = focused
        focused = HOST_VIEW_ID
        send(lost, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
        labelsChanged()
    }

    /** The keys are where they were, but stand for something else. */
    fun labelsChanged() = contentChanged(AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE, HOST_VIEW_ID)

    private fun contentChanged(types: Int, id: Int) {
        if (!manager.isEnabled) return
        val event = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        event.contentChangeTypes = types
        event.setSource(view, id)
        view.parent?.requestSendAccessibilityEvent(view, event)
    }

    private fun send(id: Int, type: Int) {
        if (id == HOST_VIEW_ID || !manager.isEnabled) return
        val event = AccessibilityEvent(type)
        event.packageName = view.context.packageName
        event.className = Button::class.java.name
        event.contentDescription = placedKey(id)?.let { view.describe(it.key) }
        event.setSource(view, id)
        view.parent?.requestSendAccessibilityEvent(view, event)
    }
}
