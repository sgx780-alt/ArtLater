package com.artlater.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DetailActivity : AppCompatActivity() {

    private lateinit var detailRoot: View
    private lateinit var detailTopBar: View
    private lateinit var detailBottomBar: View
    private lateinit var btnBack: ImageView
    private lateinit var tvDetailWorkId: TextView
    private lateinit var tvDetailTime: TextView
    private lateinit var tvDetailStatus: TextView
    private lateinit var ivFullImage: ZoomableImageView
    private lateinit var tvDetailMissing: TextView
    private lateinit var tvDetailNote: TextView

    private lateinit var btnCopyId: TextView
    private lateinit var btnMarkViewed: TextView
    private lateinit var btnEditNote: TextView
    private lateinit var btnDelete: TextView

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    private var currentItem: WatchLaterItem? = null

    private val deletePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            finalizeDbDeletion()
        } else {
            Toast.makeText(this, "已取消删除", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_detail)

        bindViews()
        applyEdgeToEdgeInsets()
        setupClicks()

        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        if (itemId <= 0L) {
            finish()
            return
        }
        loadItem(itemId)
    }

    override fun onDestroy() {
        uiScope.cancel()
        super.onDestroy()
    }

    private fun bindViews() {
        detailRoot = findViewById(R.id.detailRoot)
        detailTopBar = findViewById(R.id.detailTopBar)
        detailBottomBar = findViewById(R.id.detailBottomBar)
        btnBack = findViewById(R.id.btnBack)
        tvDetailWorkId = findViewById(R.id.tvDetailWorkId)
        tvDetailTime = findViewById(R.id.tvDetailTime)
        tvDetailStatus = findViewById(R.id.tvDetailStatus)
        ivFullImage = findViewById(R.id.ivFullImage)
        tvDetailMissing = findViewById(R.id.tvDetailMissing)
        tvDetailNote = findViewById(R.id.tvDetailNote)

        btnCopyId = findViewById(R.id.btnCopyId)
        btnMarkViewed = findViewById(R.id.btnMarkViewed)
        btnEditNote = findViewById(R.id.btnEditNote)
        btnDelete = findViewById(R.id.btnDelete)
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTopPad = detailTopBar.paddingTop
        val baseBottomPad = detailBottomBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(detailRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            detailTopBar.setPadding(
                detailTopBar.paddingLeft,
                baseTopPad + bars.top,
                detailTopBar.paddingRight,
                detailTopBar.paddingBottom
            )
            detailBottomBar.setPadding(
                detailBottomBar.paddingLeft,
                detailBottomBar.paddingTop,
                detailBottomBar.paddingRight,
                baseBottomPad + bars.bottom
            )
            insets
        }
    }

    private fun setupClicks() {
        btnBack.setOnClickListener { finish() }

        btnCopyId.setOnClickListener {
            val item = currentItem ?: return@setOnClickListener
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("work_id", item.workId))
            Toast.makeText(this, "已复制 ID：${item.workId}", Toast.LENGTH_SHORT).show()
        }

        btnMarkViewed.setOnClickListener {
            toggleViewed()
        }

        btnEditNote.setOnClickListener {
            showNoteDialog()
        }

        tvDetailNote.setOnClickListener {
            showNoteDialog()
        }

        btnDelete.setOnClickListener {
            confirmDelete()
        }
    }

    private fun loadItem(itemId: Long) {
        uiScope.launch {
            val item = withContext(Dispatchers.IO) {
                WatchLaterDbHelper.getInstance(applicationContext).getById(itemId)
            }
            if (item == null) {
                finish()
                return@launch
            }
            currentItem = item
            renderItemMeta(item)

            val bitmap = ImageLoader.loadFullImage(applicationContext, item.imageUri)
            if (bitmap != null) {
                ivFullImage.setImageBitmap(bitmap)
                tvDetailMissing.visibility = View.GONE
            } else {
                ivFullImage.setImageBitmap(null)
                tvDetailMissing.visibility = View.VISIBLE
            }
        }
    }

    private fun renderItemMeta(item: WatchLaterItem) {
        tvDetailWorkId.text = "ID: ${item.workId}"
        tvDetailTime.text = dateFormat.format(Date(item.createdAt))

        if (item.isViewed) {
            tvDetailStatus.text = "已看"
            tvDetailStatus.setTextColor(ContextCompat.getColor(this, R.color.status_green))
            btnMarkViewed.text = "标为待看"
        } else {
            tvDetailStatus.text = "待评鉴"
            tvDetailStatus.setTextColor(ContextCompat.getColor(this, R.color.blue_primary))
            btnMarkViewed.text = "标为已看"
        }

        if (item.note.isNotBlank()) {
            tvDetailNote.text = "备注：${item.note}"
            tvDetailNote.visibility = View.VISIBLE
        } else {
            tvDetailNote.visibility = View.GONE
        }
    }

    private fun toggleViewed() {
        val item = currentItem ?: return
        val newViewed = !item.isViewed
        uiScope.launch {
            withContext(Dispatchers.IO) {
                WatchLaterDbHelper.getInstance(applicationContext).setViewed(item.id, newViewed)
            }
            val updated = item.copy(isViewed = newViewed)
            currentItem = updated
            renderItemMeta(updated)
            AppEvents.notifyDataChanged()
        }
    }

    private fun showNoteDialog() {
        val item = currentItem ?: return
        val margin = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(this).apply {
            setPadding(margin, margin / 2, margin, 0)
        }
        val editText = EditText(this).apply {
            setText(item.note)
            hint = "写一句简短备注..."
        }
        container.addView(editText)

        AlertDialog.Builder(this)
            .setTitle("作品备注")
            .setView(container)
            .setPositiveButton("保存") { _, _ ->
                val newNote = editText.text.toString().trim()
                uiScope.launch {
                    withContext(Dispatchers.IO) {
                        WatchLaterDbHelper.getInstance(applicationContext).updateNote(item.id, newNote)
                    }
                    val updated = item.copy(note = newNote)
                    currentItem = updated
                    renderItemMeta(updated)
                    AppEvents.notifyDataChanged()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDelete() {
        val item = currentItem ?: return
        AlertDialog.Builder(this)
            .setTitle("删除稍后再看")
            .setMessage("删除 ID ${item.workId} 后，系统相册「稍后再看」中的对应截图也会同步删除。")
            .setPositiveButton("确认删除") { _, _ ->
                executeDelete(item)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun executeDelete(item: WatchLaterItem) {
        uiScope.launch {
            val result = withContext(Dispatchers.IO) {
                MediaStoreHelper.deleteImage(applicationContext, item.imageUri)
            }
            when (result) {
                is MediaDeleteResult.Deleted -> finalizeDbDeletion()
                is MediaDeleteResult.NeedPermission -> {
                    deletePermissionLauncher.launch(
                        IntentSenderRequest.Builder(result.intentSender).build()
                    )
                }
                is MediaDeleteResult.Failed -> {
                    finalizeDbDeletion()
                }
            }
        }
    }

    private fun finalizeDbDeletion() {
        val item = currentItem ?: return
        uiScope.launch {
            withContext(Dispatchers.IO) {
                WatchLaterDbHelper.getInstance(applicationContext).deleteById(item.id)
            }
            ImageLoader.evict(item.imageUri)
            AppEvents.notifyDataChanged()
            Toast.makeText(this@DetailActivity, "已删除待办与相册原图", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    companion object {
        const val EXTRA_ITEM_ID = "extra_item_id"
    }
}
