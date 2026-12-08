package com.artlater.app

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class FloatingWindowService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: View
    private lateinit var floatingBall: FrameLayout
    private lateinit var floatingPill: LinearLayout
    private lateinit var layoutParams: WindowManager.LayoutParams

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var isExpanded = false
    private var isCapturing = false
    private var dockedOnRight = true
    private var lastBallY = 0
    private var touchSlop = 10

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        startForegroundSafely()
        setupFloatingView()

        isRunning = true
        AppEvents.notifyServiceStateChanged(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        AppEvents.notifyServiceStateChanged(false)
        serviceScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        if (::overlayView.isInitialized && overlayView.isAttachedToWindow) {
            try {
                windowManager.removeView(overlayView)
            } catch (_: Exception) {
            }
        }
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "稍后再看悬浮窗",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "保持悬浮球在后台稳定运行"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingWindowService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("稍后再看悬浮窗运行中")
            .setContentText("点击悬浮球 → 粘贴，即可截图并保存作品 ID")
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .addAction(0, "关闭悬浮窗", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun setupFloatingView() {
        val inflater = LayoutInflater.from(this)
        overlayView = inflater.inflate(R.layout.layout_floating_widget, null)
        floatingBall = overlayView.findViewById(R.id.floatingBall)
        floatingPill = overlayView.findViewById(R.id.floatingPill)

        val metrics = resources.displayMetrics
        val marginPx = dp(10)
        val ballSizePx = dp(46)
        lastBallY = (metrics.heightPixels * 0.38f).toInt()

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - ballSizePx - marginPx
            y = lastBallY
        }

        floatingBall.alpha = 0.88f
        setupBallDragAndClick()
        setupPillButtons()

        overlayView.setOnTouchListener { _, event ->
            if (isExpanded && event.action == MotionEvent.ACTION_OUTSIDE) {
                collapseToBall()
                true
            } else {
                false
            }
        }

        windowManager.addView(overlayView, layoutParams)
    }

    private fun setupBallDragAndClick() {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        floatingBall.setOnTouchListener { _, event ->
            if (isCapturing) return@setOnTouchListener true
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    floatingBall.alpha = 1.0f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                    }
                    if (moved) {
                        val metrics = resources.displayMetrics
                        val maxX = metrics.widthPixels - floatingBall.width
                        val maxY = metrics.heightPixels - floatingBall.height - dp(24)
                        layoutParams.x = (initialX + dx).coerceIn(0, maxX.coerceAtLeast(0))
                        layoutParams.y = (initialY + dy).coerceIn(dp(28), maxY.coerceAtLeast(dp(28)))
                        lastBallY = layoutParams.y
                        safeUpdateLayout()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    floatingBall.alpha = 0.88f
                    if (!moved && event.action == MotionEvent.ACTION_UP) {
                        expandToPill()
                    } else {
                        snapBallToEdge()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun setupPillButtons() {
        val btnPaste = overlayView.findViewById<TextView>(R.id.btnFloatPaste)
        val btnList = overlayView.findViewById<TextView>(R.id.btnFloatList)
        val btnClose = overlayView.findViewById<View>(R.id.btnFloatClose)

        btnPaste.setOnClickListener {
            onPasteClicked()
        }

        btnList.setOnClickListener {
            collapseToBall()
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
        }

        btnClose.setOnClickListener {
            stopSelf()
        }
    }

    private fun expandToPill() {
        if (isExpanded || isCapturing) return
        isExpanded = true

        floatingBall.visibility = View.GONE
        floatingPill.visibility = View.VISIBLE

        floatingPill.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val pillWidth = floatingPill.measuredWidth
        val screenWidth = resources.displayMetrics.widthPixels
        val marginPx = dp(10)

        layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        layoutParams.x = if (dockedOnRight) {
            (screenWidth - pillWidth - marginPx).coerceAtLeast(marginPx)
        } else {
            marginPx
        }
        layoutParams.y = lastBallY
        safeUpdateLayout()
    }

    private fun collapseToBall() {
        isExpanded = false
        floatingPill.visibility = View.GONE
        floatingBall.visibility = View.VISIBLE

        val screenWidth = resources.displayMetrics.widthPixels
        val marginPx = dp(10)
        val ballSizePx = dp(46)

        layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        layoutParams.x = if (dockedOnRight) {
            screenWidth - ballSizePx - marginPx
        } else {
            marginPx
        }
        layoutParams.y = lastBallY
        safeUpdateLayout()
    }

    private fun snapBallToEdge() {
        val screenWidth = resources.displayMetrics.widthPixels
        val marginPx = dp(10)
        val ballWidth = if (floatingBall.width > 0) floatingBall.width else dp(46)
        val centerX = layoutParams.x + ballWidth / 2
        dockedOnRight = centerX >= screenWidth / 2

        val startX = layoutParams.x
        val endX = if (dockedOnRight) screenWidth - ballWidth - marginPx else marginPx

        ValueAnimator.ofInt(startX, endX).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                layoutParams.x = anim.animatedValue as Int
                safeUpdateLayout()
            }
            start()
        }
    }

    private fun onPasteClicked() {
        if (isCapturing) return

        val captureService = CaptureAccessibilityService.instance
        if (captureService == null) {
            collapseToBall()
            showToast("请先开启「无障碍静默截屏」服务")
            return
        }

        isCapturing = true
        isExpanded = false

        // 1. Completely hide overlay so screenshot has 0% obstruction
        overlayView.visibility = View.GONE
        floatingPill.visibility = View.GONE
        floatingBall.visibility = View.VISIBLE
        layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        safeUpdateLayout()

        // 2. Wait 150ms for screen refresh, then silently capture screenshot
        mainHandler.postDelayed({
            captureService.captureScreen { bitmap, error ->
                if (bitmap == null) {
                    restoreBallAfterCapture(success = false)
                    showToast(error ?: "截屏失败")
                    return@captureScreen
                }

                // 3. Read clipboard AFTER screenshot so system paste toast never enters the image
                ClipboardProxyActivity.requestClipboard(this) { rawClip ->
                    val trimmed = rawClip?.trim().orEmpty()
                    if (trimmed.isEmpty()) {
                        bitmap.recycle()
                        restoreBallAfterCapture(success = false)
                        showToast("剪贴板为空，请先复制作品 ID")
                        return@requestClipboard
                    }

                    if (!NUMERIC_REGEX.matches(trimmed)) {
                        bitmap.recycle()
                        restoreBallAfterCapture(success = false)
                        showToast("剪贴板不是纯数字 ID")
                        return@requestClipboard
                    }

                    // 4. Validate duplicate & persist to dedicated gallery album + SQLite
                    serviceScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            try {
                                val db = WatchLaterDbHelper.getInstance(applicationContext)
                                if (db.existsByWorkId(trimmed)) {
                                    return@withContext SaveResult.Duplicate
                                }

                                val uri = MediaStoreHelper.saveScreenshot(applicationContext, trimmed, bitmap)
                                    ?: return@withContext SaveResult.SaveFailed

                                val rowId = db.insert(trimmed, uri.toString())
                                if (rowId <= 0L) {
                                    MediaStoreHelper.deleteImage(applicationContext, uri.toString())
                                    return@withContext SaveResult.SaveFailed
                                }
                                SaveResult.Success
                            } finally {
                                if (!bitmap.isRecycled) {
                                    bitmap.recycle()
                                }
                            }
                        }

                        when (result) {
                            SaveResult.Success -> {
                                AppEvents.notifyDataChanged()
                                restoreBallAfterCapture(success = true)
                                showToast("已存：$trimmed")
                            }
                            SaveResult.Duplicate -> {
                                restoreBallAfterCapture(success = false)
                                showToast("ID $trimmed 已在列表中")
                            }
                            SaveResult.SaveFailed -> {
                                restoreBallAfterCapture(success = false)
                                showToast("保存截图失败，请重试")
                            }
                        }
                    }
                }
            }
        }, 150L)
    }

    private fun restoreBallAfterCapture(success: Boolean) {
        isCapturing = false
        overlayView.visibility = View.VISIBLE
        collapseToBall()

        if (success) {
            floatingBall.setBackgroundResource(R.drawable.bg_floating_ball_success)
            mainHandler.postDelayed({
                if (::floatingBall.isInitialized) {
                    floatingBall.setBackgroundResource(R.drawable.bg_floating_ball)
                }
            }, 650L)
        }
    }

    private fun safeUpdateLayout() {
        if (::overlayView.isInitialized && overlayView.isAttachedToWindow) {
            try {
                windowManager.updateViewLayout(overlayView, layoutParams)
            } catch (_: Exception) {
            }
        }
    }

    private fun showToast(message: String) {
        mainHandler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private enum class SaveResult {
        Success, Duplicate, SaveFailed
    }

    companion object {
        private const val CHANNEL_ID = "art_later_floating_channel"
        private const val NOTIFICATION_ID = 1001
        private val NUMERIC_REGEX = Regex("^\\d+$")
        const val ACTION_STOP = "com.artlater.app.ACTION_STOP_FLOATING"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, FloatingWindowService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingWindowService::class.java)
            context.stopService(intent)
        }
    }
}
