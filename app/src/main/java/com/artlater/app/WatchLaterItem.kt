package com.artlater.app

data class WatchLaterItem(
    val id: Long,
    val workId: String,
    val imageUri: String,
    val createdAt: Long,
    val isViewed: Boolean,
    val note: String
)

enum class FilterMode {
    ALL, UNVIEWED, VIEWED
}
