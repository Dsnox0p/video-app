package com.dsnox.aurix

import android.net.Uri

data class Video(
    val id: Long,
    val uri: Uri,
    val name: String,
    val folder: String,
    val duration: Long,
    val size: Long,
    val added: Long,
    val path: String,
    val width: Int = 0,
    val height: Int = 0,
)
