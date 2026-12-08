package com.artlater.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity

class ClipboardProxyActivity : AppCompatActivity() {

    private var handled = false
    private val timeoutHandler = Handler(Looper.getMainLooper())
    private val timeoutRunnable = Runnable {
        if (!handled) {
            deliverAndFinish(readClipboardText())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableTransition()
        timeoutHandler.postDelayed(timeoutRunnable, 1200L)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !handled) {
            deliverAndFinish(readClipboardText())
        }
    }

    override fun onDestroy() {
        timeoutHandler.removeCallbacks(timeoutRunnable)
        if (!handled) {
            handled = true
            val cb = pendingCallback
            pendingCallback = null
            cb?.invoke(null)
        }
        super.onDestroy()
    }

    private fun readClipboardText(): String? {
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip
            if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(this)?.toString()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun deliverAndFinish(text: String?) {
        if (handled) return
        handled = true
        timeoutHandler.removeCallbacks(timeoutRunnable)
        val cb = pendingCallback
        pendingCallback = null
        finish()
        disableTransition()
        cb?.invoke(text)
    }

    @Suppress("DEPRECATION")
    private fun disableTransition() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        @Volatile
        private var pendingCallback: ((String?) -> Unit)? = null

        fun requestClipboard(context: Context, onResult: (String?) -> Unit) {
            pendingCallback = onResult
            val intent = Intent(context, ClipboardProxyActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                pendingCallback = null
                onResult(null)
            }
        }
    }
}
