package com.dsnox.aurix

import android.app.Application
import android.content.ContentUris
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    val videos = MutableLiveData<List<Video>>(emptyList())
    val error = MutableLiveData<String?>(null)

    fun load() {
        viewModelScope.launch {
            try {
                videos.value = withContext(Dispatchers.IO) { query() }
                error.value = null
            } catch (e: RuntimeException) {
                error.value = "Could not read the videos: ${e.message}"
            }
        }
    }

    private fun query(): List<Video> {
        val m = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT,
        )
        val found = mutableListOf<Video>()
        getApplication<Application>().contentResolver.query(m, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                found += Video(id, ContentUris.withAppendedId(m, id), c.getString(1) ?: "video",
                    c.getString(2) ?: "Storage", c.getLong(3), c.getLong(4), c.getLong(5), c.getString(6) ?: "",
                    c.getInt(7), c.getInt(8))
            }
        }
        return found
    }
}
