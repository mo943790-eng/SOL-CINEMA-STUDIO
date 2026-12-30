package com.mk7lko.ai

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File

object ExportEngine {
    @OptIn(UnstableApi::class)
    fun exportProject(context: Context, clips: List<EditorClip>, outputFile: File, onComplete: (Result<File>) -> Unit) {
        val visuals = clips.filter { it.kind == MediaKind.VIDEO || it.kind == MediaKind.IMAGE }
        val audio = clips.filter { it.kind == MediaKind.AUDIO }
        if (visuals.isEmpty()) {
            onComplete(Result.failure(IllegalArgumentException("أضف فيديو أو صورة قبل التصدير.")))
            return
        }
        try {
            val visualItems = visuals.map { clip ->
                require(clip.trimEndMs > clip.trimStartMs) { "مدة المقطع " + clip.title + " غير صحيحة." }
                val builder = MediaItem.Builder().setUri(clip.uri)
                if (clip.kind == MediaKind.IMAGE) {
                    builder.setImageDurationMs((clip.trimEndMs - clip.trimStartMs).coerceAtLeast(500L))
                } else {
                    builder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.trimStartMs)
                            .setEndPositionMs(clip.trimEndMs)
                            .build()
                    )
                }
                EditedMediaItem.Builder(builder.build()).build()
            }
            val sequences = mutableListOf<EditedMediaItemSequence>()
            // Keep both video and its original audio; withVideoFrom alone drops source audio.
            sequences.add(EditedMediaItemSequence.withAudioAndVideoFrom(visualItems))
            if (audio.isNotEmpty()) {
                val audioItems = audio.map { clip ->
                    require(clip.trimEndMs > clip.trimStartMs) { "مدة ملف الصوت غير صحيحة." }
                    val item = MediaItem.Builder().setUri(clip.uri)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(clip.trimStartMs)
                                .setEndPositionMs(clip.trimEndMs)
                                .build()
                        ).build()
                    EditedMediaItem.Builder(item).build()
                }
                sequences.add(EditedMediaItemSequence.withAudioFrom(audioItems))
            }
            outputFile.parentFile?.mkdirs()
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (outputFile.exists() && outputFile.length() > 0L) onComplete(Result.success(outputFile))
                        else onComplete(Result.failure(IllegalStateException("انتهى التصدير دون إنشاء ملف صالح.")))
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        onComplete(Result.failure(exportException))
                    }
                }).build()
            transformer.start(Composition.Builder(sequences).build(), outputFile.absolutePath)
        } catch (error: Exception) {
            onComplete(Result.failure(error))
        }
    }

    @OptIn(UnstableApi::class)
    fun trimVideo(context: Context, uri: Uri, startMs: Long, endMs: Long, outputFile: File, onComplete: (Result<File>) -> Unit) {
        if (startMs < 0 || endMs <= startMs) {
            onComplete(Result.failure(IllegalArgumentException("وقت القص غير صحيح")))
            return
        }
        try {
            val mediaItem = MediaItem.Builder().setUri(uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs).setEndPositionMs(endMs).build()
                ).build()
            val editedItem = EditedMediaItem.Builder(mediaItem).build()
            outputFile.parentFile?.mkdirs()
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        onComplete(Result.success(outputFile))
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        onComplete(Result.failure(exportException))
                    }
                }).build()
            transformer.start(editedItem, outputFile.absolutePath)
        } catch (error: Exception) {
            onComplete(Result.failure(error))
        }
    }
}
