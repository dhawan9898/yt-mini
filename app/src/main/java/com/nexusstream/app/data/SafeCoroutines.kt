package com.nexusstream.app.data

import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * A last line of defence for the app's long-lived background scopes (playback service, library
 * sync, avatar lookups, precaching). Without it, one unexpected exception in a fire-and-forget
 * coroutine reaches the thread's uncaught-exception handler and takes the whole app down, music
 * included. With it the failure is logged and that one job ends; everything else keeps running.
 * Cancellation never reaches a handler, so it is unaffected.
 */
object SafeCoroutines {
    fun handler(tag: String): CoroutineExceptionHandler = CoroutineExceptionHandler { _, error ->
        // Errors (out of memory, a broken VM) are not something to continue after.
        if (error is Error && error !is NotImplementedError) throw error
        runCatching { android.util.Log.w(tag, "Background job failed", error) }
    }
}
