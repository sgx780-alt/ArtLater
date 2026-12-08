package com.artlater.app

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

object AppEvents {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val dataListeners = CopyOnWriteArrayList<() -> Unit>()
    private val serviceStateListeners = CopyOnWriteArrayList<(Boolean) -> Unit>()

    fun addDataListener(listener: () -> Unit) {
        dataListeners.add(listener)
    }

    fun removeDataListener(listener: () -> Unit) {
        dataListeners.remove(listener)
    }

    fun notifyDataChanged() {
        mainHandler.post {
            for (listener in dataListeners) {
                listener()
            }
        }
    }

    fun addServiceStateListener(listener: (Boolean) -> Unit) {
        serviceStateListeners.add(listener)
    }

    fun removeServiceStateListener(listener: (Boolean) -> Unit) {
        serviceStateListeners.remove(listener)
    }

    fun notifyServiceStateChanged(running: Boolean) {
        mainHandler.post {
            for (listener in serviceStateListeners) {
                listener(running)
            }
        }
    }
}
