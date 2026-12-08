package com.artlater.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var mainRoot: View
    private lateinit var mainTopBar: View
    private lateinit var tvStats: TextView
    private lateinit var btnToggleOverlay: TextView
    private lateinit var layoutSetupCard: LinearLayout
    private lateinit var tvOverlayStatus: TextView
    private lateinit var btnGrantOverlay: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var btnGrantAccessibility: TextView
    private lateinit var btnAppInfo: TextView

    private lateinit var tabAll: TextView
    private lateinit var tabUnviewed: TextView
    private lateinit var tabViewed: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var layoutEmpty: LinearLayout

    private lateinit var adapter: WatchLaterAdapter
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var currentFilter = FilterMode.ALL

    private val dataListener: () -> Unit = { loadList() }
    private val serviceStateListener: (Boolean) -> Unit = { updateOverlayButton() }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        startFloatingIfReady()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        bindViews()
        applyEdgeToEdgeInsets()
        setupRecycler()
        setupClicks()

        AppEvents.addDataListener(dataListener)
        AppEvents.addServiceStateListener(serviceStateListener)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionCard()
        updateOverlayButton()
        loadList()
    }

    override fun onDestroy() {
        AppEvents.removeDataListener(dataListener)
        AppEvents.removeServiceStateListener(serviceStateListener)
        uiScope.cancel()
        super.onDestroy()
    }

    private fun bindViews() {
        mainRoot = findViewById(R.id.mainRoot)
        mainTopBar = findViewById(R.id.mainTopBar)
        tvStats = findViewById(R.id.tvStats)
        btnToggleOverlay = findViewById(R.id.btnToggleOverlay)
        layoutSetupCard = findViewById(R.id.layoutSetupCard)
        tvOverlayStatus = findViewById(R.id.tvOverlayStatus)
        btnGrantOverlay = findViewById(R.id.btnGrantOverlay)
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        btnGrantAccessibility = findViewById(R.id.btnGrantAccessibility)
        btnAppInfo = findViewById(R.id.btnAppInfo)

        tabAll = findViewById(R.id.tabAll)
        tabUnviewed = findViewById(R.id.tabUnviewed)
        tabViewed = findViewById(R.id.tabViewed)
        recyclerView = findViewById(R.id.recyclerView)
        layoutEmpty = findViewById(R.id.layoutEmpty)
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTopPad = mainTopBar.paddingTop
        val baseListBottomPad = recyclerView.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(mainRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            mainTopBar.setPadding(
                mainTopBar.paddingLeft,
                baseTopPad + bars.top,
                mainTopBar.paddingRight,
                mainTopBar.paddingBottom
            )
            recyclerView.setPadding(
                recyclerView.paddingLeft,
                recyclerView.paddingTop,
                recyclerView.paddingRight,
                baseListBottomPad + bars.bottom
            )
            insets
        }
    }

    private fun setupRecycler() {
        adapter = WatchLaterAdapter(
            scope = uiScope,
            onItemClick = { item ->
                val intent = Intent(this, DetailActivity::class.java).apply {
                    putExtra(DetailActivity.EXTRA_ITEM_ID, item.id)
                }
                startActivity(intent)
            },
            onCopyClick = { item ->
                copyWorkId(item.workId)
            }
        )
        recyclerView.layoutManager = GridLayoutManager(this, 2)
        recyclerView.adapter = adapter
    }

    private fun setupClicks() {
        btnToggleOverlay.setOnClickListener {
            if (FloatingWindowService.isRunning) {
                FloatingWindowService.stop(this)
            } else {
                requestStartFloating()
            }
        }

        btnGrantOverlay.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        btnGrantAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnAppInfo.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        tabAll.setOnClickListener { selectFilter(FilterMode.ALL) }
        tabUnviewed.setOnClickListener { selectFilter(FilterMode.UNVIEWED) }
        tabViewed.setOnClickListener { selectFilter(FilterMode.VIEWED) }
    }

    private fun requestStartFloating() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先开启悬浮窗权限", Toast.LENGTH_SHORT).show()
            btnGrantOverlay.performClick()
            return
        }
        if (!CaptureAccessibilityService.isRunning()) {
            Toast.makeText(this, "请先开启「稍后再看」无障碍截屏服务", Toast.LENGTH_SHORT).show()
            btnGrantAccessibility.performClick()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        startFloatingIfReady()
    }

    private fun startFloatingIfReady() {
        FloatingWindowService.start(this)
        updateOverlayButton()
        Toast.makeText(this, "悬浮窗已开启", Toast.LENGTH_SHORT).show()
    }

    private fun refreshPermissionCard() {
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasAccessibility = CaptureAccessibilityService.isRunning()

        if (hasOverlay && hasAccessibility) {
            layoutSetupCard.visibility = View.GONE
            return
        }

        layoutSetupCard.visibility = View.VISIBLE
        if (hasOverlay) {
            tvOverlayStatus.text = "1. 悬浮窗权限（已开启）"
            btnGrantOverlay.visibility = View.GONE
        } else {
            tvOverlayStatus.text = "1. 悬浮窗权限（未开启）"
            btnGrantOverlay.visibility = View.VISIBLE
        }

        if (hasAccessibility) {
            tvAccessibilityStatus.text = "2. 无障碍静默截屏（已开启）"
            btnGrantAccessibility.visibility = View.GONE
        } else {
            tvAccessibilityStatus.text = "2. 无障碍静默截屏（未开启）"
            btnGrantAccessibility.visibility = View.VISIBLE
        }
    }

    private fun updateOverlayButton() {
        if (FloatingWindowService.isRunning) {
            btnToggleOverlay.text = "关闭悬浮窗"
            btnToggleOverlay.setBackgroundResource(R.drawable.bg_btn_tint_pill)
            btnToggleOverlay.setTextColor(ContextCompat.getColor(this, R.color.blue_primary))
        } else {
            btnToggleOverlay.text = "开启悬浮窗"
            btnToggleOverlay.setBackgroundResource(R.drawable.bg_btn_blue_pill)
            btnToggleOverlay.setTextColor(ContextCompat.getColor(this, R.color.white))
        }
    }

    private fun selectFilter(mode: FilterMode) {
        currentFilter = mode
        updateTabStyle(tabAll, mode == FilterMode.ALL)
        updateTabStyle(tabUnviewed, mode == FilterMode.UNVIEWED)
        updateTabStyle(tabViewed, mode == FilterMode.VIEWED)
        loadList()
    }

    private fun updateTabStyle(view: TextView, active: Boolean) {
        if (active) {
            view.setBackgroundResource(R.drawable.bg_btn_blue_pill)
            view.setTextColor(ContextCompat.getColor(this, R.color.white))
        } else {
            view.setBackgroundResource(R.drawable.bg_btn_outline_pill)
            view.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
    }

    private fun loadList() {
        uiScope.launch {
            val (items, counts) = withContext(Dispatchers.IO) {
                val db = WatchLaterDbHelper.getInstance(applicationContext)
                Pair(db.getItems(currentFilter), db.getCounts())
            }
            tvStats.text = "待评鉴 ${counts.first} · 已看 ${counts.second}"
            adapter.submitList(items)
            layoutEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            recyclerView.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun copyWorkId(workId: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("work_id", workId))
        Toast.makeText(this, "已复制 ID：$workId", Toast.LENGTH_SHORT).show()
    }
}
