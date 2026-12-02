package com.titankeys.keyboard

import android.util.Log
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.Window
import android.view.WindowManager

/** Lets [touchpad] and [keys] take events at the window, before view dispatch drops them. */
class TouchpadWindowCallback(
    private val window: Window.Callback,
    private val keys: (KeyEvent) -> Boolean = { false },
    private val gone: (IllegalArgumentException) -> Unit = { Log.w("TitanKeys", "The keyboard's window was gone as it changed size", it) },
    private val touchpad: (MotionEvent) -> Boolean,
) : Window.Callback by window {
    override fun dispatchKeyEvent(event: KeyEvent) = keys(event) || window.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent) = touchpad(event) || window.dispatchGenericMotionEvent(event)

    override fun dispatchTouchEvent(event: MotionEvent) = touchpad(event) || window.dispatchTouchEvent(event)

    /**
     * A window that Android removed underneath, as when Android Auto connects, throws as it changes size, which crashed the keyboard
     * (#141). The resize is skipped: the window keeps its new size settings, and Android uses them when it shows the window again.
     */
    override fun onWindowAttributesChanged(attrs: WindowManager.LayoutParams?) {
        try {
            window.onWindowAttributesChanged(attrs)
        } catch (error: IllegalArgumentException) {
            gone(error)
        }
    }

    // Kotlin delegation skips Java default methods, so these are passed on by hand.
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) =
        window.onProvideKeyboardShortcuts(data, menu, deviceId)

    override fun onPointerCaptureChanged(hasCapture: Boolean) = window.onPointerCaptureChanged(hasCapture)
}
