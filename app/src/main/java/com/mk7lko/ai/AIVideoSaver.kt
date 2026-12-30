package com.mk7lko.ai

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream

object AIVideoSaver {

    fun saveToGalleryUri(
        context: Context,
        source: Uri
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(
                MediaStore.Video.Media.DISPLAY_NAME,
                "MK7LKO_AI_${System.currentTimeMillis()}.mp4"
            )
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                "Movies/MK7LKO AI"
            )
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }

        val destination = resolver.insert(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            values
        ) ?: error("تعذر إنشاء ملف في المعرض")

        try {
            resolver.openInputStream(source)?.use { input ->
                resolver.openOutputStream(destination)?.use { output ->
                    input.copyTo(output)
                } ?: error("تعذر الكتابة إلى المعرض")
            } ?: error("تعذر قراءة الفيديو")

            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(destination, values, null, null)
            return destination
        } catch (e: Exception) {
            resolver.delete(destination, null, null)
            throw e
        }
    }


    fun saveToGallery(
        context: Context,
        source: File
    ): Uri {

        require(source.exists() && source.length() > 0) {
            "ملف الفيديو غير موجود أو فارغ"
        }

        val values = ContentValues().apply {
            put(
                MediaStore.Video.Media.DISPLAY_NAME,
                "MK7LKO_AI_${System.currentTimeMillis()}.mp4"
            )
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                "Movies/MK7LKO AI"
            )
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            values
        ) ?: error("تعذر إنشاء ملف الفيديو")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                FileInputStream(source).use { input ->
                    input.copyTo(output)
                }
            } ?: error("تعذر الكتابة إلى معرض الهاتف")

            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)

            return uri

        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }
}
