package com.mk7lko.ai

import android.os.Handler
import android.os.Looper
import androidx.compose.ui.text.input.PasswordVisualTransformation

import android.net.Uri
import android.media.MediaPlayer
import android.media.MediaMetadataRetriever
import android.os.Bundle
import java.io.File
import android.widget.ImageView
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private val AppBg = Color(0xFF101014)
private val PanelBg = Color(0xFF1D1D24)
private val GoldAccent = Color(0xFFD8B45A)
private val MutedText = Color(0xFFB8B8C2)
private val TrackVideo = Color(0xFF393047)
private val TrackAudio = Color(0xFF203A32)
private val TrackText = Color(0xFF302B43)

private enum class MediaKind { VIDEO, IMAGE, AUDIO }

private data class EditorClip(
    val id: Long,
    val uri: Uri,
    val kind: MediaKind,
    val title: String,
    val durationMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = durationMs,
    val volume: Float = 1f
)


private fun createEditorClip(
    context: android.content.Context,
    id: Long,
    uri: Uri,
    kind: MediaKind,
    title: String
): EditorClip {
    val duration = if (kind == MediaKind.IMAGE) 5000L else runCatching {
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L
        }
    }.getOrDefault(0L)

    return EditorClip(
        id = id,
        uri = uri,
        kind = kind,
        title = title,
        durationMs = duration,
        trimStartMs = 0L,
        trimEndMs = duration,
        volume = 1f
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Mk7lkoEditorApp() }
    }
}

@Composable
private fun Mk7lkoEditorApp() {
    val context = LocalContext.current
    val clips = remember {
        mutableStateListOf<EditorClip>().apply { addAll(loadEditorClips(context)) }
    }
    val clipsSnapshot = clips.toList()
    LaunchedEffect(clipsSnapshot) { saveEditorClips(context, clipsSnapshot) }
    var selectedClipId by remember { mutableStateOf<Long?>(null) }
    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var audioPlaying by remember { mutableStateOf(false) }
    var textLayer by remember { mutableStateOf(context.getSharedPreferences("mk7lko_editor_project", android.content.Context.MODE_PRIVATE).getString("text_layer", "") ?: "") }
    LaunchedEffect(textLayer) { context.getSharedPreferences("mk7lko_editor_project", android.content.Context.MODE_PRIVATE).edit().putString("text_layer", textLayer).apply() }
    var showTextDialog by remember { mutableStateOf(false) }
    var showAiStudioDialog by remember { mutableStateOf(false) }
    var aiPrompt by remember { mutableStateOf("") }
    var aiMode by remember { mutableStateOf("تحويل النص إلى فيديو") }
    // إعداد افتراضي لخدمة Gemini النصية ذات الحصة المجانية عند توفر الأهلية.
    var magicHourBackendUrl by remember { mutableStateOf("") }
    var aiEndpoint by remember {
        mutableStateOf("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions")
    }
    var aiModel by remember { mutableStateOf("gemini-3.8-flash") }
    var aiApiKey by remember { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }
    var aiResult by remember { mutableStateOf("") }
    var generatedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var generatedImageUri by remember { mutableStateOf<Uri?>(null) }
    var aiSourceImageUri by remember { mutableStateOf<Uri?>(null) }

    var notice by remember { mutableStateOf("ابدأ بإضافة فيديو أو صورة إلى مشروعك.") }
    var showExportDialog by remember { mutableStateOf(false) }
    var trimStartSeconds by remember { mutableStateOf("0") }
    var trimEndSeconds by remember { mutableStateOf("10") }
    var exporting by remember { mutableStateOf(false) }


    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val clip = createEditorClip(context, System.currentTimeMillis(), uri, MediaKind.VIDEO, "فيديو ${clips.count { it.kind == MediaKind.VIDEO } + 1}")
            clips.add(clip)
            selectedClipId = clip.id
            playing = false
            notice = "تمت إضافة الفيديو إلى الخط الزمني."
        }
    }
    val aiVideoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            generatedVideoUri = uri
            aiResult = "تم اختيار فيديو AI. يمكنك معاينته أو حفظه أو إضافته للمونتاج."
        }
    }
    val aiImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            aiSourceImageUri = uri
            aiResult = "تم اختيار الصورة المرجعية. اكتب التعديلات المطلوبة ثم نفذ الأمر."
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val clip = createEditorClip(context, System.currentTimeMillis(), uri, MediaKind.IMAGE, "صورة ${clips.count { it.kind == MediaKind.IMAGE } + 1}")
            clips.add(clip)
            selectedClipId = clip.id
            notice = "تمت إضافة الصورة إلى الخط الزمني."
        }
    }
    // استخدام منتقي الملفات العام للمحتوى الصوتي؛ بعض تطبيقات الملفات لا تعرض
    // ACTION_OPEN_DOCUMENT مع audio/* على كل الأجهزة.
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val clip = createEditorClip(context, System.currentTimeMillis(), uri, MediaKind.AUDIO, "ملف صوت")
                clips.add(clip)
                selectedClipId = clip.id
                notice = "تمت إضافة ملف الصوت إلى مسار الصوت."
            }.onFailure { error ->
                notice = "تعذر إضافة ملف الصوت: ${error.localizedMessage ?: "خطأ غير معروف"}"
            }
        } else {
            notice = "لم يتم اختيار ملف صوت."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { audioPlayer?.release() }
            audioPlayer = null
        }
    }

    val selected = clips.firstOrNull { it.id == selectedClipId }
    val preview = selected?.takeIf { it.kind != MediaKind.AUDIO }
        ?: clips.firstOrNull { it.kind == MediaKind.VIDEO || it.kind == MediaKind.IMAGE }

    MaterialTheme(colorScheme = darkColorScheme(
        background = AppBg,
        surface = PanelBg,
        primary = GoldAccent,
        onPrimary = Color.Black,
        onBackground = Color.White,
        onSurface = Color.White
    )) {
        Column(
            modifier = Modifier.fillMaxSize().background(AppBg)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("MK7LKO AI", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("استوديو تحرير الفيديو", color = MutedText, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    if (selected?.kind == MediaKind.VIDEO) {
                        showExportDialog = true
                    } else {
                        notice = "اختر مقطع فيديو أولاً للتصدير."
                    }
                }, enabled = !exporting) {
                    Text(if (exporting) "جارٍ التصدير..." else "تصدير", color = GoldAccent, fontWeight = FontWeight.Bold)
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth().weight(0.42f).padding(horizontal = 14.dp)
                    .background(Color.Black, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                when (preview?.kind) {
                    MediaKind.VIDEO -> {
                        val videoClip = preview!!
                        key(videoClip.id) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { viewContext ->
                                    VideoView(viewContext).apply {
                                        setVideoURI(videoClip.uri)
                                        setOnPreparedListener { player ->
                                            player.isLooping = true
                                            start()
                                            videoView = this
                                            playing = true
                                        }
                                        setOnErrorListener { _, _, _ ->
                                            notice = "تعذر تشغيل هذا الفيديو. جرّب ملف MP4 مدعوماً."
                                            true
                                        }
                                    }
                                },
                                update = { videoView = it }
                            )
                        }
                    }
                    MediaKind.IMAGE -> {
                        val imageClip = preview!!
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { viewContext ->
                                ImageView(viewContext).apply {
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    setImageURI(imageClip.uri)
                                }
                            },
                            update = { it.setImageURI(imageClip.uri) }
                        )
                    }
                    else -> Text("أضف فيديو أو صورة للمعاينة", color = MutedText)
                }
                if (!textLayer.isBlank()) {
                    Text(
                        text = textLayer,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        modifier = Modifier.align(Alignment.Center)
                            .background(Color(0x66000000), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    videoView?.seekTo(0)
                    notice = "عاد مؤشر معاينة الفيديو إلى البداية."
                }) { Text("↶ إعادة", color = GoldAccent) }
                Button(
                    onClick = {
                        val audioClip = selected?.takeIf { it.kind == MediaKind.AUDIO }
                        if (audioClip != null) {
                            val current = audioPlayer
                            if (current != null) {
                                runCatching {
                                    if (current.isPlaying) {
                                        current.pause()
                                        audioPlaying = false
                                    } else {
                                        current.start()
                                        audioPlaying = true
                                    }
                                }.onFailure {
                                    notice = "تعذر تشغيل الصوت: ${it.localizedMessage ?: "خطأ غير معروف"}"
                                }
                            } else {
                                runCatching {
                                    val player = MediaPlayer()
                                    player.setDataSource(context, audioClip.uri)
                                    player.setOnPreparedListener { ready ->
                                        ready.start()
                                        audioPlaying = true
                                        notice = "يتم تشغيل ${audioClip.title}."
                                    }
                                    player.setOnCompletionListener {
                                        audioPlaying = false
                                        notice = "انتهى تشغيل الصوت."
                                    }
                                    player.setOnErrorListener { _, _, _ ->
                                        audioPlaying = false
                                        notice = "تعذر تشغيل هذا الملف الصوتي. جرّب MP3 أو M4A."
                                        true
                                    }
                                    audioPlayer = player
                                    notice = "جارٍ تجهيز الصوت..."
                                    player.prepareAsync()
                                }.onFailure {
                                    audioPlaying = false
                                    notice = "تعذر فتح الصوت: ${it.localizedMessage ?: "خطأ غير معروف"}"
                                }
                            }
                        } else {
                            val v = videoView
                            if (v != null) {
                                if (playing) v.pause() else v.start()
                                playing = !playing
                            } else notice = "اختر مقطع فيديو أولاً لتشغيله."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black)
                ) {
                    Text(when {
                        selected?.kind == MediaKind.AUDIO && audioPlaying -> "إيقاف الصوت"
                        selected?.kind == MediaKind.AUDIO -> "تشغيل الصوت"
                        playing -> "إيقاف مؤقت"
                        else -> "تشغيل"
                    })
                }
                TextButton(onClick = { notice = "المعاينة الحالية تعرض الملف المحدد دون تعديل الملف الأصلي." }) {
                    Text("＋ إضافة", color = GoldAccent)
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().weight(0.58f)
                    .background(PanelBg)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("الخط الزمني", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("${clips.size} عنصر", color = MutedText, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ToolChip("＋ فيديو") { videoPicker.launch(arrayOf("video/*")) }
                    ToolChip("＋ صورة") { imagePicker.launch(arrayOf("image/*")) }
                    ToolChip("＋ صوت") {
                        notice = "جارٍ فتح ملفات الصوت..."
                        runCatching { audioPicker.launch(arrayOf("audio/*")) }
                            .onFailure { error ->
                                notice = "تعذر فتح ملفات الصوت: ${error.localizedMessage ?: "خطأ غير معروف"}"
                            }
                    }
                    ToolChip("＋ نص") { showTextDialog = true }
                    ToolChip("✨ استوديو AI") { showAiStudioDialog = true }
                }
                Spacer(Modifier.height(12.dp))

                TrackHeader("مسار الفيديو والصور", TrackVideo)
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(clips.filter { it.kind != MediaKind.AUDIO }, key = { it.id }) { clip ->
                        ClipRow(
                            clip = clip,
                            selected = clip.id == selectedClipId,
                            onSelect = {
                                selectedClipId = clip.id
                                if (clip.kind != MediaKind.AUDIO) {
                                    runCatching { audioPlayer?.pause() }
                                    audioPlaying = false
                                }
                                if (clip.kind == MediaKind.VIDEO) {
                                    playing = false
                                    notice = "تم تحديد ${clip.title} للمعاينة."
                                } else notice = "تم تحديد ${clip.title}."
                            },
                            onDelete = {
                                if (selectedClipId == clip.id) selectedClipId = null
                                clips.remove(clip)
                                notice = "تم حذف العنصر من المشروع فقط. الملف الأصلي لم يُحذف."
                            },
                            onMoveUp = { moveClipWithinTrack(clips, clip, -1) },
                            onMoveDown = { moveClipWithinTrack(clips, clip, 1) },
                            onSplit = { splitClipInTimeline(clips, clip) { notice = it } },
                            onTrimChange = { start, end ->
                                val index = clips.indexOfFirst { it.id == clip.id }
                                if (index >= 0) clips[index] = clips[index].copy(trimStartMs = start, trimEndMs = end)
                            },
                            onVolumeChange = { volume ->
                                val index = clips.indexOfFirst { it.id == clip.id }
                                if (index >= 0) clips[index] = clips[index].copy(volume = volume)
                            }
                        )
                    }
                    item {
                        TrackHeader("مسار الصوت", TrackAudio)
                        clips.filter { it.kind == MediaKind.AUDIO }.forEach { clip ->
                            ClipRow(
                                clip = clip,
                                selected = clip.id == selectedClipId,
                                onSelect = { selectedClipId = clip.id },
                                onDelete = {
                                    clips.remove(clip)
                                    notice = "تم حذف مسار الصوت من المشروع."
                                },
                                onMoveUp = { moveClipWithinTrack(clips, clip, -1) },
                                onMoveDown = { moveClipWithinTrack(clips, clip, 1) },
                                onSplit = { splitClipInTimeline(clips, clip) { notice = it } },
                            onTrimChange = { start, end ->
                                val index = clips.indexOfFirst { it.id == clip.id }
                                if (index >= 0) {
                                    clips[index] = clips[index].copy(trimStartMs = start, trimEndMs = end)
                                }
                            },
                            onVolumeChange = { volume ->
                                val index = clips.indexOfFirst { it.id == clip.id }
                                if (index >= 0) clips[index] = clips[index].copy(volume = volume)
                            }
                            )
                        }
                    }
                    item {
                        TrackHeader("مسار النصوص", TrackText)
                        if (textLayer.isBlank()) {
                            Text("＋ أضف طبقة نص من الأدوات أعلاه", color = MutedText, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                        } else {
                            Text(
                                textLayer,
                                color = Color.White,
                                modifier = Modifier.fillMaxWidth().padding(8.dp)
                                    .background(TrackText, RoundedCornerShape(8.dp)).padding(12.dp)
                            )
                        }
                    }
                }
                if (notice.isNotBlank()) {
                    Text(notice, color = MutedText, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
        }
    }

    if (showTextDialog) {
        var draft by remember { mutableStateOf(textLayer) }
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text("إضافة طبقة نص") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("اكتب النص") },
                    singleLine = false
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    textLayer = draft
                    showTextDialog = false
                    notice = "تم تحديث طبقة النص في المعاينة."
                }) { Text("إضافة") }
            },
            dismissButton = {
                TextButton(onClick = { showTextDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showAiStudioDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!aiBusy) showAiStudioDialog = false
            },
            title = {
                Text("✨ استوديو MK7LKO AI", color = GoldAccent)
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text("اتصال محركات الذكاء الاصطناعي", color = GoldAccent)
                    Text(
                        "النص والصور والفيديو تمر عبر خادم MK7LKO AI. ضع مفاتيح المزود في أسرار الخادم فقط، ولا تضعها داخل التطبيق.",
                        color = MutedText,
                        fontSize = 11.sp
                    )
                    if (aiMode == "تعديل وتحسين الفيديو") {
                        OutlinedTextField(
                            value = aiEndpoint,
                            onValueChange = { aiEndpoint = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("رابط API لتحليل الفيديو") },
                            placeholder = { Text("https://.../v1/chat/completions") },
                            singleLine = true,
                            enabled = !aiBusy
                        )
                        OutlinedTextField(
                            value = aiModel,
                            onValueChange = { aiModel = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("اسم النموذج") },
                            singleLine = true,
                            enabled = !aiBusy
                        )
                        OutlinedTextField(
                            value = aiApiKey,
                            onValueChange = { aiApiKey = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("مفتاح API") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !aiBusy
                        )
                    }

                    if (aiResult.isNotBlank()) {
                        Text(aiResult, color = GoldAccent, fontSize = 12.sp)
                    }

                    HorizontalDivider()

                    Text(
                        "اختر المهمة المطلوبة",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )

                    listOf(
                        "تحويل النص إلى فيديو",
                        "تحويل الصورة إلى فيديو",
                        "تعديل وتحسين الصور",
                        "تعديل وتحسين الفيديو"
                    ).forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !aiBusy) {
                                    aiMode = mode
                                }
                                .background(
                                    if (aiMode == mode) Color(0xFF49402D)
                                    else PanelBg,
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = aiMode == mode,
                                onClick = {
                                    if (!aiBusy) aiMode = mode
                                },
                                enabled = !aiBusy
                            )
                            Text(mode, color = Color.White, fontSize = 13.sp)
                        }
                    }

                    if (aiMode == "تعديل وتحسين الصور" || aiMode == "تحويل الصورة إلى فيديو") {
                        OutlinedButton(onClick = { aiImagePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp", "image/*")) }, modifier = Modifier.fillMaxWidth(), enabled = !aiBusy) {
                            Text(if (aiSourceImageUri == null) "اختيار الصورة المرجعية" else "تغيير الصورة المرجعية")
                        }
                        if (aiSourceImageUri != null) Text("تم اختيار الصورة المرجعية. لن يرفع التطبيق صورة أخرى بدلاً منها.", color = GoldAccent, fontSize = 11.sp)
                    }
                    if (aiMode == "تحويل النص إلى فيديو" || aiMode == "تحويل الصورة إلى فيديو" || aiMode == "تعديل وتحسين الصور") {
                        OutlinedTextField(
                            value = magicHourBackendUrl,
                            onValueChange = { magicHourBackendUrl = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("رابط خادم MK7LKO AI (HTTPS)") },
                            placeholder = { Text("https://your-backend.example.com") },
                            singleLine = true,
                            enabled = !aiBusy
                        )
                        Text(
                            when (aiMode) {
                                "تحويل النص إلى فيديو" -> "أضف GEMINI_API_KEY إلى أسرار الخادم."
                                "تعديل وتحسين الصور" -> "أضف GEMINI_API_KEY إلى أسرار الخادم لتوليد الصورة أو تعديلها."
                                else -> "أضف MAGIC_HOUR_API_KEY إلى أسرار الخادم لتوليد الفيديو."
                            },
                            color = MutedText,
                            fontSize = 11.sp
                        )
                    }
                    OutlinedTextField(
                        value = aiPrompt,
                        onValueChange = { aiPrompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("وصفك أو أوامرك") },
                        placeholder = {
                            Text("اكتب وصف المشهد أو التعديل...")
                        },
                        minLines = 3,
                        enabled = !aiBusy
                    )

                    if (aiBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = GoldAccent
                        )
                        Text("جارٍ الاتصال بخدمة AI...", color = GoldAccent)
                    }

                    if (aiResult.isNotBlank()) {
                        Text(
                            aiResult,
                            color = Color.White,
                            fontSize = 12.sp
                        )
                    }

                    HorizontalDivider()

                    if (generatedImageUri != null) {
                        Text("الصورة الناتجة من AI", color = GoldAccent, fontWeight = FontWeight.Bold)
                        Button(onClick = {
                            val uri = generatedImageUri
                            if (uri != null) {
                                val clip = createEditorClip(context, System.currentTimeMillis(), uri, MediaKind.IMAGE, "صورة مولدة بالذكاء الاصطناعي")
                                clips.add(clip)
                                selectedClipId = clip.id
                                aiResult = "تمت إضافة الصورة المولدة إلى الخط الزمني."
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("إضافة الصورة إلى الخط الزمني") }
                        Button(onClick = {
                            runCatching {
                                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(generatedImageUri, "image/png").addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                context.startActivity(intent)
                            }.onFailure { aiResult = "تعذرت معاينة الصورة: ${it.message}" }
                        }, modifier = Modifier.fillMaxWidth()) { Text("معاينة الصورة الناتجة") }
                    }
                    Text(
                        "إدارة فيديو الذكاء الاصطناعي",
                        color = GoldAccent,
                        fontWeight = FontWeight.Bold
                    )

                    Button(
                        onClick = {
                            aiVideoPicker.launch(arrayOf("video/mp4", "video/*"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("اختيار فيديو AI من الهاتف")
                    }

                    if (generatedVideoUri != null) {
                        Text(
                            "فيديو جاهز للإدارة",
                            color = Color(0xFF81C784)
                        )

                        Button(
                            onClick = {
                                runCatching {
                                    val intent = android.content.Intent(
                                        android.content.Intent.ACTION_VIEW
                                    ).apply {
                                        setDataAndType(
                                            generatedVideoUri,
                                            "video/mp4"
                                        )
                                        addFlags(
                                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        )
                                    }
                                    context.startActivity(intent)
                                }.onFailure {
                                    aiResult = "تعذرت معاينة الفيديو: ${it.message}"
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("▶ معاينة الفيديو")
                        }

                        Button(
                            onClick = {
                                val uri = generatedVideoUri
                                Thread {
                                    val result = runCatching {
                                        AIVideoSaver.saveToGalleryUri(context, uri!!)
                                    }
                                    Handler(Looper.getMainLooper()).post {
                                        aiResult = result.fold(
                                            { "تم حفظ الفيديو في Movies/MK7LKO AI" },
                                            { "فشل الحفظ: ${it.message}" }
                                        )
                                    }
                                }.start()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("حفظ الفيديو في معرض الهاتف")
                        }

                        Button(
                            onClick = {
                                val uri = generatedVideoUri
                                if (uri != null) {
                                    val clip = createEditorClip(
                                        context,
                                        System.currentTimeMillis(),
                                        uri,
                                        MediaKind.VIDEO,
                                        "فيديو AI"
                                    )
                                    clips.add(clip)
                                    selectedClipId = clip.id
                                    playing = false
                                    notice = "تمت إضافة فيديو AI إلى الخط الزمني."
                                    aiResult = notice
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("إضافة إلى الخط الزمني")
                        }

                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val intent = android.content.Intent(
                                        android.content.Intent.ACTION_SEND
                                    ).apply {
                                        type = "video/mp4"
                                        putExtra(
                                            android.content.Intent.EXTRA_STREAM,
                                            generatedVideoUri
                                        )
                                        addFlags(
                                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        )
                                    }
                                    context.startActivity(
                                        android.content.Intent.createChooser(
                                            intent,
                                            "مشاركة فيديو MK7LKO AI"
                                        )
                                    )
                                }.onFailure {
                                    aiResult = "تعذرت المشاركة: ${it.message}"
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("مشاركة الفيديو")
                        }
                    }

                    Text(
                        "المحرك الحالي ينفذ طلبات AI النصية المتوافقة مع واجهة Chat Completions. توليد الصور والفيديو يحتاج واجهات مزود متخصصة.",
                        color = MutedText,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !aiBusy,
                    onClick = {
                        val imageToVideoMode = aiMode == "تحويل الصورة إلى فيديو"
                        val textToVideoMode = aiMode == "تحويل النص إلى فيديو"
                        val imageEditMode = aiMode == "تعديل وتحسين الصور"
                        if (aiPrompt.isBlank() ||
                            (imageToVideoMode && (magicHourBackendUrl.isBlank() || aiSourceImageUri == null)) ||
                            (textToVideoMode && magicHourBackendUrl.isBlank()) ||
                            (imageEditMode && magicHourBackendUrl.isBlank()) ||
                            (aiMode == "تعديل وتحسين الفيديو" && (aiEndpoint.isBlank() || aiModel.isBlank() || aiApiKey.isBlank()))
                        ) {
                            aiResult = when {
                                imageToVideoMode -> "اختر صورة مرجعية، واكتب وصف الحركة، وأدخل رابط خادم MK7LKO AI المنشور."
                                textToVideoMode -> "اكتب وصف الفيديو وأدخل رابط خادم MK7LKO AI المنشور."
                                else -> "يرجى إدخال رابط AI والنموذج والمفتاح والأمر."
                            }
                        } else {
                            aiBusy = true
                            aiResult = when {
                                imageToVideoMode -> "جارٍ رفع الصورة وإرسال طلب الفيديو إلى Magic Hour..."
                                imageEditMode -> "جارٍ إرسال طلب توليد أو تعديل الصورة إلى Gemini..."
                                else -> "جارٍ الاتصال بخدمة AI..."
                            }

                            val config = AIConfig(
                                endpoint = aiEndpoint.trim(),
                                apiKey = aiApiKey.trim(),
                                model = aiModel.trim()
                            )
                            val prompt = "$aiMode\n\n${aiPrompt.trim()}"
                            val sourceImage = aiSourceImageUri
                            val backendUrl = magicHourBackendUrl.trim()

                            Thread {
                                val imageMode = aiMode == "تعديل وتحسين الصور"
                                val result = runCatching {
                                    if (imageToVideoMode) {
                                        val created = MagicHourVideoService.createFromImage(
                                            context = context,
                                            backendBaseUrl = backendUrl,
                                            imageUri = sourceImage ?: throw Exception("اختر صورة مرجعية أولاً."),
                                            prompt = aiPrompt.trim(),
                                            durationSeconds = 3,
                                            model = "minimax-h3",
                                            resolution = "480p",
                                            audio = false
                                        )
                                        val projectId = created.optString("projectId")
                                        if (projectId.isBlank()) throw Exception("لم يرجع الخادم معرّف مشروع الفيديو.")
                                        var downloadUrl = ""
                                        var finalStatus = "queued"
                                        for (attempt in 0 until 36) {
                                            Thread.sleep(5000)
                                            val state = MagicHourVideoService.getVideoStatus(backendUrl, projectId)
                                            finalStatus = state.optString("status", "processing")
                                            if (finalStatus.equals("complete", ignoreCase = true)) {
                                                downloadUrl = state.optString("downloadUrl")
                                                break
                                            }
                                            if (finalStatus.equals("failed", ignoreCase = true) || finalStatus.equals("error", ignoreCase = true)) {
                                                throw Exception(state.optString("error", "فشل توليد الفيديو لدى مزود الخدمة."))
                                            }
                                        }
                                        if (downloadUrl.isBlank()) throw Exception("لم يكتمل الفيديو خلال المهلة المحددة. حالة المشروع: $finalStatus")
                                        val output = File(context.cacheDir, "mk7lko_magic_${System.currentTimeMillis()}.mp4")
                                        MagicHourVideoService.downloadVideo(downloadUrl, output).absolutePath
                                    } else if (imageMode) {
                                        val output = File(context.filesDir, "ai_image_${System.currentTimeMillis()}.png")
                                        GeminiBackendService.generateImage(
                                            context = context,
                                            backendBaseUrl = backendUrl,
                                            prompt = aiPrompt.trim(),
                                            sourceImage = sourceImage,
                                            outputFile = output
                                        ).absolutePath
                                    } else if (textToVideoMode) {
                                        GeminiBackendService.generateText(
                                            backendBaseUrl = backendUrl,
                                            prompt = "اكتب تصوراً إنتاجياً لفيديو قصير قابل للتنفيذ من الوصف التالي. أعطني المشاهد، حركة الكاميرا، الإضاءة، والمؤثرات الصوتية بشكل واضح:\n" + aiPrompt.trim()
                                        )
                                    } else {
                                        AIEngine.execute(config, prompt)
                                    }
                                }

                                Handler(Looper.getMainLooper()).post {
                                    aiBusy = false
                                    aiResult = result.fold(
                                        { value ->
                                            when {
                                                imageToVideoMode -> {
                                                    generatedVideoUri = Uri.fromFile(File(value))
                                                    "اكتمل توليد الفيديو عبر Magic Hour. يمكنك معاينته أو حفظه أو إضافته إلى الخط الزمني."
                                                }
                                                imageMode -> {
                                                    generatedImageUri = Uri.fromFile(File(value))
                                                    "تم توليد الصورة وحفظها داخل التطبيق. يمكنك إضافتها إلى الخط الزمني."
                                                }
                                                textToVideoMode -> "تم إنشاء خطة الفيديو بالذكاء الاصطناعي:\n$value\n\nهذه خطة نصية؛ إنشاء ملف الفيديو الفعلي يحتاج محرك توليد فيديو مفعّلاً."
                                                else -> "رد الذكاء الاصطناعي:\n$value"
                                            }
                                        },
                                        { "تعذر تنفيذ الطلب:\n${it.message ?: "خطأ غير معروف"}" }
                                    )
                                }
                            }.start()
                        }
                    }
                ) {
                    Text("تنفيذ أمر AI")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !aiBusy,
                    onClick = { showAiStudioDialog = false }
                ) {
                    Text("إغلاق")
                }
            }
        )
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { if (!exporting) showExportDialog = false },
            title = { Text("قص وتصدير الفيديو") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("أدخل بداية ونهاية المقطع بالثواني.")
                    OutlinedTextField(
                        value = trimStartSeconds,
                        onValueChange = { trimStartSeconds = it },
                        label = { Text("بداية القص بالثواني") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = trimEndSeconds,
                        onValueChange = { trimEndSeconds = it },
                        label = { Text("نهاية القص بالثواني") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val manualStart = trimStartSeconds.toDoubleOrNull()
                    val manualEnd = trimEndSeconds.toDoubleOrNull()
                    val video = selected
                    val startMs = if (video != null && video.durationMs > 0L) {
                        video.trimStartMs
                    } else {
                        ((manualStart ?: -1.0) * 1000).toLong()
                    }
                    val endMs = if (video != null && video.durationMs > 0L) {
                        video.trimEndMs
                    } else {
                        ((manualEnd ?: -1.0) * 1000).toLong()
                    }
                    if (video?.kind != MediaKind.VIDEO || startMs < 0L || endMs <= startMs) {
                        notice = "أدخل أوقات قص صحيحة."
                    } else {
                        exporting = true
                        showExportDialog = false
                        val output = File(
                            context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES),
                            "MK7LKO_${System.currentTimeMillis()}.mp4"
                        )
                        ExportEngine.trimVideo(
                            context, video.uri,
                            startMs,
                            endMs,
                            output
                        ) { result ->
                            exporting = false
                            result.fold(
                                onSuccess = { notice = "تم التصدير: ${it.absolutePath}" },
                                onFailure = { notice = "فشل التصدير: ${it.message ?: "خطأ غير معروف"}" }
                            )
                        }
                        notice = "جارٍ تجهيز الفيديو للتصدير..."
                    }
                }) {
                    Text("ابدأ التصدير")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExportDialog = false },
                    enabled = !exporting
                ) { Text("إلغاء") }
            }
        )
    }

}


private fun saveEditorClips(context: android.content.Context, clips: List<EditorClip>) {
    val array = org.json.JSONArray()
    clips.forEach { clip ->
        array.put(org.json.JSONObject().apply {
            put("id", clip.id); put("uri", clip.uri.toString()); put("kind", clip.kind.name)
            put("title", clip.title); put("durationMs", clip.durationMs)
            put("trimStartMs", clip.trimStartMs); put("trimEndMs", clip.trimEndMs)
            put("volume", clip.volume.toDouble())
        })
    }
    context.getSharedPreferences("mk7lko_editor_project", android.content.Context.MODE_PRIVATE).edit().putString("clips_json", array.toString()).apply()
}

private fun loadEditorClips(context: android.content.Context): List<EditorClip> {
    val raw = context.getSharedPreferences("mk7lko_editor_project", android.content.Context.MODE_PRIVATE).getString("clips_json", null) ?: return emptyList()
    return runCatching {
        val array = org.json.JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val duration = item.optLong("durationMs", 0L)
                add(EditorClip(item.getLong("id"), Uri.parse(item.getString("uri")), MediaKind.valueOf(item.getString("kind")), item.optString("title", "وسيط"), duration, item.optLong("trimStartMs", 0L).coerceIn(0L, duration), item.optLong("trimEndMs", duration).coerceIn(0L, duration), item.optDouble("volume", 1.0).toFloat()))
            }
        }
    }.getOrElse { emptyList() }
}
private fun splitClipInTimeline(
    clips: androidx.compose.runtime.snapshots.SnapshotStateList<EditorClip>,
    clip: EditorClip,
    onMessage: (String) -> Unit
) {
    val start = clip.trimStartMs.coerceAtLeast(0L)
    val end = clip.trimEndMs.coerceAtMost(clip.durationMs)
    val middle = start + (end - start) / 2L

    if (clip.durationMs <= 1L || middle <= start || middle >= end) {
        onMessage("مدة المقطع قصيرة جدًا لتقسيمها.")
        return
    }

    val index = clips.indexOfFirst { it.id == clip.id }
    if (index < 0) {
        onMessage("تعذر العثور على المقطع في الخط الزمني.")
        return
    }

    val first = clip.copy(
        title = "${clip.title} - الجزء 1",
        trimEndMs = middle
    )
    val second = clip.copy(
        id = System.nanoTime(),
        title = "${clip.title} - الجزء 2",
        trimStartMs = middle
    )

    clips[index] = first
    clips.add(index + 1, second)
    onMessage("تم تقسيم المقطع إلى جزأين داخل الخط الزمني. الملف الأصلي لم يتغير.")
}

private fun moveClipWithinTrack(
    clips: androidx.compose.runtime.snapshots.SnapshotStateList<EditorClip>,
    clip: EditorClip,
    direction: Int
) {
    val trackItems = clips.filter { it.kind == clip.kind }
    val trackIndex = trackItems.indexOfFirst { it.id == clip.id }
    val targetTrackIndex = trackIndex + direction
    if (trackIndex < 0 || targetTrackIndex !in trackItems.indices) return

    val otherClip = trackItems[targetTrackIndex]
    val firstIndex = clips.indexOfFirst { it.id == clip.id }
    val secondIndex = clips.indexOfFirst { it.id == otherClip.id }
    if (firstIndex < 0 || secondIndex < 0) return

    clips[firstIndex] = otherClip
    clips[secondIndex] = clip
}

@Composable
private fun ToolChip(label: String, onClick: () -> Unit) {
    Surface(
        color = Color(0xFF302B24),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(label, color = GoldAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp))
    }
}

@Composable
private fun TrackHeader(title: String, color: Color) {
    Text(
        title,
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 5.dp)
            .background(color, RoundedCornerShape(7.dp)).padding(horizontal = 10.dp, vertical = 7.dp)
    )
}

@Composable
private fun ClipRow(
    clip: EditorClip,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSplit: () -> Unit,
    onTrimChange: (Long, Long) -> Unit,
    onVolumeChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .background(
                if (selected) Color(0xFF49402D) else Color(0xFF292932),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                when (clip.kind) {
                    MediaKind.VIDEO -> "▶"
                    MediaKind.IMAGE -> "▧"
                    MediaKind.AUDIO -> "♫"
                },
                color = GoldAccent,
                fontSize = 17.sp
            )
            Spacer(Modifier.width(9.dp))
            Text(
                clip.title,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = onMoveUp, contentPadding = PaddingValues(2.dp)) {
                Text("↑", color = GoldAccent, fontSize = 16.sp)
            }
            TextButton(onClick = onMoveDown, contentPadding = PaddingValues(2.dp)) {
                Text("↓", color = GoldAccent, fontSize = 16.sp)
            }
            TextButton(onClick = onSplit, enabled = clip.durationMs > 1L && clip.trimEndMs - clip.trimStartMs > 1L, contentPadding = PaddingValues(2.dp)) {
                Text("تقسيم", color = GoldAccent, fontSize = 10.sp)
            }
            TextButton(onClick = onDelete, contentPadding = PaddingValues(4.dp)) {
                Text("حذف", color = Color(0xFFFF8A80), fontSize = 11.sp)
            }
        }

        if (clip.durationMs > 0L) {
            val duration = clip.durationMs.toFloat()
            val start = clip.trimStartMs.coerceIn(0L, clip.durationMs).toFloat()
            val end = clip.trimEndMs.coerceIn(clip.trimStartMs.coerceIn(0L, clip.durationMs), clip.durationMs).toFloat()

            Text(
                "اسحب المقبضين لتحديد القص",
                color = MutedText,
                fontSize = 10.sp
            )
            RangeSlider(
                value = start..end,
                onValueChange = { range ->
                    val newStart = range.start.toLong().coerceIn(0L, clip.durationMs)
                    val newEnd = range.endInclusive.toLong().coerceIn(newStart, clip.durationMs)
                    onTrimChange(newStart, newEnd)
                },
                valueRange = 0f..duration,
                modifier = Modifier.fillMaxWidth().height(34.dp)
            )
            if (clip.kind == MediaKind.AUDIO) {
                Text("مستوى الصوت: ${(clip.volume * 100).toInt()}%", color = GoldAccent, fontSize = 10.sp)
                Slider(value = clip.volume.coerceIn(0f, 1f), onValueChange = onVolumeChange, valueRange = 0f..1f, modifier = Modifier.fillMaxWidth().height(30.dp))
            }
            Text(
                "البداية: ${clip.trimStartMs / 1000.0} ث  |  النهاية: ${clip.trimEndMs / 1000.0} ث",
                color = GoldAccent,
                fontSize = 10.sp
            )
        } else {
            Text(
                "مدة المقطع غير متاحة للقص حاليًا",
                color = MutedText,
                fontSize = 10.sp
            )
        }
    }
}
