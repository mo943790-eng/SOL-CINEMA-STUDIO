package com.mk7lko.ai

import android.net.Uri
import android.media.MediaPlayer
import android.os.Bundle
import android.widget.ImageView
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
    val title: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Mk7lkoEditorApp() }
    }
}

@Composable
private fun Mk7lkoEditorApp() {
    val context = LocalContext.current
    val clips = remember { mutableStateListOf<EditorClip>() }
    var selectedClipId by remember { mutableStateOf<Long?>(null) }
    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var audioPlaying by remember { mutableStateOf(false) }
    var textLayer by remember { mutableStateOf("") }
    var showTextDialog by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("ابدأ بإضافة فيديو أو صورة إلى مشروعك.") }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val clip = EditorClip(System.currentTimeMillis(), uri, MediaKind.VIDEO, "فيديو ${clips.count { it.kind == MediaKind.VIDEO } + 1}")
            clips.add(clip)
            selectedClipId = clip.id
            playing = false
            notice = "تمت إضافة الفيديو إلى الخط الزمني."
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val clip = EditorClip(System.currentTimeMillis(), uri, MediaKind.IMAGE, "صورة ${clips.count { it.kind == MediaKind.IMAGE } + 1}")
            clips.add(clip)
            selectedClipId = clip.id
            notice = "تمت إضافة الصورة إلى الخط الزمني."
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val clip = EditorClip(System.currentTimeMillis(), uri, MediaKind.AUDIO, "صوت ${clips.count { it.kind == MediaKind.AUDIO } + 1}")
            clips.add(clip)
            selectedClipId = clip.id
            notice = "تمت إضافة ملف الصوت إلى مسار الصوت."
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
                TextButton(onClick = { notice = "التصدير النهائي سيُربط بمحرك Media3 Transformer بعد استكمال إعدادات القص والطبقات." }) {
                    Text("تصدير", color = GoldAccent, fontWeight = FontWeight.Bold)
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
                        runCatching { audioPicker.launch("audio/*") }
                            .onFailure { error ->
                                notice = "تعذر فتح ملفات الصوت: ${error.localizedMessage ?: "خطأ غير معروف"}"
                            }
                    }
                    ToolChip("＋ نص") { showTextDialog = true }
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
                            onMoveDown = { moveClipWithinTrack(clips, clip, 1) }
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
                                onMoveDown = { moveClipWithinTrack(clips, clip, 1) }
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
    onMoveDown: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(if (selected) Color(0xFF49402D) else Color(0xFF292932), RoundedCornerShape(8.dp))
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 9.dp),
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
        Text(clip.title, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(
            onClick = onMoveUp,
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
        ) {
            Text("↑", color = GoldAccent, fontSize = 16.sp)
        }
        TextButton(
            onClick = onMoveDown,
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)
        ) {
            Text("↓", color = GoldAccent, fontSize = 16.sp)
        }
        TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
            Text("حذف", color = Color(0xFFFF8A80), fontSize = 11.sp)
        }
    }
}
