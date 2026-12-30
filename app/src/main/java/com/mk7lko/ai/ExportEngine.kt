package com.mk7lko.ai

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.Transformer
import java.io.File

object ExportEngine {

    fun trimVideo(
        context: Context,
        uri: Uri,
        startMs: Long,
        endMs: Long,
        outputFile: File,
        onComplete: (Result<File>) -> Unit
    ) {
        if (startMs < 0 || endMs <= startMs) {
            onComplete(
                Result.failure(
                    IllegalArgumentException("وقت القص غير صحيح")
                )
            )
            return
        }

        try {
            val mediaItem = MediaItem.Builder()
                .setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs)
                        .setEndPositionMs(endMs)
                        .build()
                )
                .build()

            val editedItem = EditedMediaItem.Builder(mediaItem)
                .build()

            outputFile.parentFile?.mkdirs()

            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {

                    override fun onCompleted(
                        composition: Composition,
                        exportResult: ExportResult
                    ) {
                        onComplete(Result.success(outputFile))
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        onComplete(Result.failure(exportException))
                    }
                })
                .build()

            transformer.start(
                editedItem,
                outputFile.absolutePath
            )

        } catch (error: Exception) {
            onComplete(Result.failure(error))
        }
    }
}
