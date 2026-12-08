package com.artlater.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.view.Display
import android.view.accessibility.AccessibilityEvent

class CaptureAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Purely on-demand screenshot service
    }

    override fun onInterrupt() {
        // Nothing to interrupt
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun captureScreen(onResult: (Bitmap?, String?) -> Unit) {
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hardwareBuffer = screenshot.hardwareBuffer
                        val colorSpace = screenshot.colorSpace
                        var softBitmap: Bitmap? = null
                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                            if (hwBitmap != null) {
                                softBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap.recycle()
                            }
                        } catch (_: Exception) {
                            softBitmap = null
                        } finally {
                            hardwareBuffer.close()
                        }

                        if (softBitmap != null) {
                            onResult(softBitmap, null)
                        } else {
                            onResult(null, "截屏图像转换失败")
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        val msg = when (errorCode) {
                            ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "截屏太快，请间隔 1 秒再试"
                            ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "无障碍截屏权限异常，请重新开启"
                            ERROR_TAKE_SCREENSHOT_INVALID_WINDOW -> "当前画面无法截屏"
                            else -> "截屏失败（错误码：$errorCode）"
                        }
                        onResult(null, msg)
                    }
                }
            )
        } catch (e: Exception) {
            onResult(null, "截屏异常：${e.message}")
        }
    }

    companion object {
        @Volatile
        var instance: CaptureAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }
}
