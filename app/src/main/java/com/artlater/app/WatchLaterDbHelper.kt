package com.artlater.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class WatchLaterDbHelper private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        val sql = "CREATE TABLE $TABLE_NAME (" +
            "$COL_ID INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "$COL_WORK_ID TEXT NOT NULL UNIQUE, " +
            "$COL_IMAGE_URI TEXT NOT NULL, " +
            "$COL_CREATED_AT INTEGER NOT NULL, " +
            "$COL_IS_VIEWED INTEGER NOT NULL DEFAULT 0, " +
            "$COL_NOTE TEXT NOT NULL DEFAULT ''" +
            ")"
        db.execSQL(sql)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Reserved for future schema updates
    }

    fun existsByWorkId(workId: String): Boolean {
        readableDatabase.query(
            TABLE_NAME,
            arrayOf(COL_ID),
            "$COL_WORK_ID = ?",
            arrayOf(workId),
            null,
            null,
            null,
            "1"
        ).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    fun insert(workId: String, imageUri: String, createdAt: Long = System.currentTimeMillis()): Long {
        val values = ContentValues().apply {
            put(COL_WORK_ID, workId)
            put(COL_IMAGE_URI, imageUri)
            put(COL_CREATED_AT, createdAt)
            put(COL_IS_VIEWED, 0)
            put(COL_NOTE, "")
        }
        return writableDatabase.insert(TABLE_NAME, null, values)
    }

    fun getItems(filter: FilterMode): List<WatchLaterItem> {
        val selection = when (filter) {
            FilterMode.ALL -> null
            FilterMode.UNVIEWED -> "$COL_IS_VIEWED = 0"
            FilterMode.VIEWED -> "$COL_IS_VIEWED = 1"
        }
        val list = mutableListOf<WatchLaterItem>()
        readableDatabase.query(
            TABLE_NAME,
            null,
            selection,
            null,
            null,
            null,
            "$COL_CREATED_AT DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(cursor.toItem())
            }
        }
        return list
    }

    fun getById(id: Long): WatchLaterItem? {
        readableDatabase.query(
            TABLE_NAME,
            null,
            "$COL_ID = ?",
            arrayOf(id.toString()),
            null,
            null,
            null,
            "1"
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toItem() else null
        }
    }

    fun getCounts(): Pair<Int, Int> {
        var unviewed = 0
        var viewed = 0
        readableDatabase.rawQuery(
            "SELECT $COL_IS_VIEWED, COUNT(*) FROM $TABLE_NAME GROUP BY $COL_IS_VIEWED",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val flag = cursor.getInt(0)
                val count = cursor.getInt(1)
                if (flag == 0) unviewed = count else viewed = count
            }
        }
        return Pair(unviewed, viewed)
    }

    fun setViewed(id: Long, viewed: Boolean) {
        val values = ContentValues().apply {
            put(COL_IS_VIEWED, if (viewed) 1 else 0)
        }
        writableDatabase.update(TABLE_NAME, values, "$COL_ID = ?", arrayOf(id.toString()))
    }

    fun updateNote(id: Long, note: String) {
        val values = ContentValues().apply {
            put(COL_NOTE, note)
        }
        writableDatabase.update(TABLE_NAME, values, "$COL_ID = ?", arrayOf(id.toString()))
    }

    fun deleteById(id: Long): Int {
        return writableDatabase.delete(TABLE_NAME, "$COL_ID = ?", arrayOf(id.toString()))
    }

    private fun Cursor.toItem(): WatchLaterItem {
        return WatchLaterItem(
            id = getLong(getColumnIndexOrThrow(COL_ID)),
            workId = getString(getColumnIndexOrThrow(COL_WORK_ID)),
            imageUri = getString(getColumnIndexOrThrow(COL_IMAGE_URI)),
            createdAt = getLong(getColumnIndexOrThrow(COL_CREATED_AT)),
            isViewed = getInt(getColumnIndexOrThrow(COL_IS_VIEWED)) == 1,
            note = getString(getColumnIndexOrThrow(COL_NOTE))
        )
    }

    companion object {
        private const val DB_NAME = "art_later.db"
        private const val DB_VERSION = 1
        private const val TABLE_NAME = "watch_later"

        private const val COL_ID = "id"
        private const val COL_WORK_ID = "work_id"
        private const val COL_IMAGE_URI = "image_uri"
        private const val COL_CREATED_AT = "created_at"
        private const val COL_IS_VIEWED = "is_viewed"
        private const val COL_NOTE = "note"

        @Volatile
        private var instance: WatchLaterDbHelper? = null

        fun getInstance(context: Context): WatchLaterDbHelper {
            return instance ?: synchronized(this) {
                instance ?: WatchLaterDbHelper(context).also { instance = it }
            }
        }
    }
}
