package com.titankeys.keyboard

import android.view.Window
import java.lang.reflect.Proxy

/** #141: a window that Android took away underneath must not crash the keyboard as it changes size. */
fun main() {
    aGoneWindowDoesNotCrash()
    otherErrorsStillShow()
    println("Window callback checks passed")
}

/** A window callback whose size change throws [error], as Dialog's does once its view has left the window manager. */
private fun throwing(error: RuntimeException): Window.Callback =
    Proxy.newProxyInstance(Window.Callback::class.java.classLoader, arrayOf(Window.Callback::class.java)) { _, method, _ ->
        if (method.name == "onWindowAttributesChanged") throw error
        if (method.returnType == java.lang.Boolean.TYPE) false else null
    } as Window.Callback

private fun aGoneWindowDoesNotCrash() {
    var heard: IllegalArgumentException? = null
    val error = IllegalArgumentException("View not attached to window manager")
    val callback = TouchpadWindowCallback(throwing(error), gone = { heard = it }) { false }
    callback.onWindowAttributesChanged(null)
    if (heard !== error) throw AssertionError("The lost window's error must be kept and logged, not thrown")
}

private fun otherErrorsStillShow() {
    val callback = TouchpadWindowCallback(throwing(IllegalStateException("something else")), gone = {}) { false }
    try {
        callback.onWindowAttributesChanged(null)
        throw AssertionError("Only a lost window is skipped: another error must still show")
    } catch (expected: IllegalStateException) {
    }
}
