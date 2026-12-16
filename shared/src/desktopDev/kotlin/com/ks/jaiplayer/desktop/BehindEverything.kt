package com.ks.jaiplayer.desktop

import com.sun.jna.Callback
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.awt.Window
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Keeps a window below every other one from its first moment on screen, never focused (the owner may be working). */
internal object BehindEverything {
    /** Call before [window] is shown. */
    fun keep(window: Window) {
        window.isAutoRequestFocus = false
        window.addNotify() // the native window, still hidden
        if (System.getProperty("os.name").startsWith("Mac")) lowerMacWindows()
    }

    fun interface MainQueueTask : Callback {
        fun run(context: Pointer?)
    }

    /** `[window setLevel:NSNormalWindowLevel - 1]` for this app's windows: showing one puts it behind all normal windows. */
    private fun lowerMacWindows() {
        val objc = NativeLibrary.getInstance("objc")
        val send = objc.getFunction("objc_msgSend")
        fun selector(name: String) = objc.getFunction("sel_registerName").invokePointer(arrayOf(name))
        val done = CountDownLatch(1)
        var lowered = 0L
        val task = MainQueueTask {
            val app = send.invokePointer(arrayOf(objc.getFunction("objc_getClass").invokePointer(arrayOf("NSApplication")), selector("sharedApplication")))
            val windows = send.invokePointer(arrayOf(app, selector("windows")))
            lowered = send.invokeLong(arrayOf(windows, selector("count")))
            for (i in 0 until lowered) {
                val window = send.invokePointer(arrayOf(windows, selector("objectAtIndex:"), i))
                send.invokeVoid(arrayOf(window, selector("setLevel:"), -1L))
            }
            done.countDown()
        }
        // AppKit takes window calls on the process's main thread only.
        val system = NativeLibrary.getInstance("System")
        system.getFunction("dispatch_async_f").invokeVoid(arrayOf(system.getGlobalVariableAddress("_dispatch_main_q"), null, task))
        check(done.await(5, TimeUnit.SECONDS) && lowered > 0) { "the window could not be put behind the others" }
    }
}
