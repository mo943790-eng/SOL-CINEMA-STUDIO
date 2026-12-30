package com.solcinema.studio

import android.content.Context
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Build
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private val Night = Color(0xFF090B10)
private val Panel = Color(0xFF171B24)
private val Gold = Color(0xFFD6AD55)
private val Muted = Color(0xFFAAB1BF)
private val White = Color(0xFFF7F7F7)

data class StudioProject(val name: String, val kind: String, val created: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SolCinemaApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SolCinemaApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sol_studio", Context.MODE_PRIVATE) }
    var tab by remember { mutableStateOf("الرئيسية") }
    var projects by remember { mutableStateOf(loadProjects(prefs)) }
    var selectedProject by remember { mutableStateOf<StudioProject?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var projectName by remember { mutableStateOf("") }
    var projectType by remember { mutableStateOf("فيديو سينمائي") }
    var selectedUri by remember { mutableStateOf(prefs.getString("selected_reference_uri", null)?.let { Uri.parse(it) }) }
    var prompt by remember { mutableStateOf("") }
    var backendUrl by remember { mutableStateOf(prefs.getString("backend_url", "") ?: "") }
    var aiResult by remember { mutableStateOf("") }
    var generatedImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var generatedImageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var imageBusy by remember { mutableStateOf(false) }
    var referenceBusy by remember { mutableStateOf(false) }
    var referenceAnalysis by remember { mutableStateOf("") }
    var imageStatus by remember { mutableStateOf("جاهز لتوليد الصور") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("جاهز للعمل") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            selectedUri = uri
            prefs.edit().putString("selected_reference_uri", uri.toString()).apply()
            status = "تم اختيار الصورة وحفظ مرجعها على الهاتف."
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            selectedUri = uri
            prefs.edit().putString("selected_reference_uri", uri.toString()).apply()
            status = "تم اختيار الفيديو وحفظ مرجعه على الهاتف."
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Gold, secondary = Gold, background = Night, surface = Panel,
        onPrimary = Night, onBackground = White, onSurface = White
    )) {
        Scaffold(
            containerColor = Night,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("SOL CINEMA STUDIO", color = Gold, fontWeight = FontWeight.Black, fontSize = 18.sp)
                            Text("استوديو الإنتاج السينمائي", color = Muted, fontSize = 11.sp)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Night)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Panel, contentColor = Gold) {
                    listOf("الرئيسية", "مشاريعي", "الاستوديو", "الإعدادات").forEach { label ->
                        NavigationBarItem(
                            selected = tab == label,
                            onClick = { tab = label },
                            icon = {
                                Icon(
                                    when (label) {
                                        "الرئيسية" -> Icons.Default.Home
                                        "مشاريعي" -> Icons.Default.Folder
                                        "الاستوديو" -> Icons.Default.Movie
                                        else -> Icons.Default.Settings
                                    }, contentDescription = label
                                )
                            },
                            label = { Text(label, fontSize = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Gold, selectedTextColor = Gold,
                                indicatorColor = Color(0xFF3A3020), unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                when (tab) {
                    "الرئيسية" -> HomeContent(
                        projects.size,
                        onCreate = { showCreate = true },
                        onStudio = { tab = "الاستوديو" }
                    )
                    "مشاريعي" -> ProjectsContent(projects) { project ->
                        selectedProject = project
                        tab = "الاستوديو"
                    }
                    "الاستوديو" -> StudioContent(
                        projectName = selectedProject?.name,
                        selectedUri = selectedUri,
                        prompt = prompt,
                        onPrompt = { prompt = it },
                        onPickImage = { imagePicker.launch(arrayOf("image/*")) },
                        onPickVideo = { videoPicker.launch(arrayOf("video/*")) },
                        onAnalyzeReference = {
                            val uri = selectedUri
                            if (backendUrl.isBlank()) {
                                status = "أدخل رابط الخادم من الإعدادات أولاً."
                            } else if (uri == null) {
                                status = "اختر صورة مرجعية أولاً."
                            } else {
                                referenceBusy = true
                                status = "جارٍ تحليل الصورة المرجعية..."
                                analyzeReference(context, backendUrl, uri) { result, error ->
                                    referenceBusy = false
                                    referenceAnalysis = result.orEmpty()
                                    status = error ?: "اكتمل تحليل الصورة المرجعية."
                                }
                            }
                        },
                        referenceBusy = referenceBusy,
                        referenceAnalysis = referenceAnalysis,
                        onGenerateImage = {
                            if (backendUrl.isBlank()) {
                                imageStatus = "أدخل رابط الخادم من الإعدادات أولاً."
                            } else if (prompt.isBlank()) {
                                imageStatus = "اكتب وصف الصورة أولاً."
                            } else {
                                imageBusy = true
                                imageStatus = "جارٍ توليد الصورة السينمائية..."
                                callAiImage(backendUrl, prompt) { encoded, error ->
                                    imageBusy = false
                                    if (error != null) {
                                        imageStatus = error
                                    } else {
                                        try {
                                            val bytes = Base64.decode(encoded, Base64.DEFAULT)
                                            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                            if (bitmap == null) {
                                                imageStatus = "تعذر قراءة الصورة الناتجة."
                                            } else {
                                                generatedImage = bitmap.asImageBitmap()
                                                generatedImageBytes = bytes
                                                imageStatus = "تم توليد الصورة بنجاح."
                                            }
                                        } catch (e: Exception) {
                                            imageStatus = "خطأ في عرض الصورة: ${e.localizedMessage}"
                                        }
                                    }
                                }
                            }
                        },
                        imageBusy = imageBusy,
                        generatedImage = generatedImage,
                        imageStatus = imageStatus,
                        onSaveImage = {
                            val bytes = generatedImageBytes
                            if (bytes == null) imageStatus = "لا توجد صورة لحفظها."
                            else {
                                val saved = saveImageToGallery(context, bytes)
                                imageStatus = if (saved != null) "تم حفظ الصورة في معرض الهاتف." else "تعذر حفظ الصورة. تحقق من مساحة التخزين."
                            }
                        },
                        onGenerate = {
                            if (backendUrl.isBlank()) {
                                status = "أدخل رابط خادم الذكاء الاصطناعي من الإعدادات أولاً."
                            } else if (prompt.isBlank()) {
                                status = "اكتب وصفاً قبل الإرسال."
                            } else {
                                busy = true
                                status = "جارٍ الاتصال بخدمة الذكاء الاصطناعي..."
                                callAi(backendUrl, prompt) { result, error ->
                                    busy = false
                                    aiResult = result ?: ""
                                    status = error ?: "اكتمل الطلب."
                                }
                            }
                        },
                        busy = busy,
                        result = aiResult,
                        status = status
                    )
                    else -> SettingsContent(
                        backendUrl = backendUrl,
                        onUrlChange = {
                            backendUrl = it
                            prefs.edit().putString("backend_url", it).apply()
                        }
                    )
                }
            }
        }

        if (showCreate) {
            AlertDialog(
                onDismissRequest = { showCreate = false },
                containerColor = Panel,
                title = { Text("إنشاء مشروع جديد", color = Gold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = projectName, onValueChange = { projectName = it },
                            label = { Text("اسم المشروع") }, singleLine = true
                        )
                        Text("نوع المشروع", color = Muted)
                        listOf("فيديو سينمائي", "إعلان تجاري", "قصة قصيرة", "مشروع صور").forEach {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = projectType == it, onClick = { projectType = it })
                                Text(it, color = White, modifier = Modifier.clickable { projectType = it })
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (projectName.isNotBlank()) {
                            projects = projects + StudioProject(projectName.trim(), projectType, System.currentTimeMillis())
                            saveProjects(prefs, projects)
                            projectName = ""
                            showCreate = false
                            tab = "مشاريعي"
                            status = "تم حفظ المشروع على الهاتف."
                        }
                    }) { Text("إنشاء", color = Gold) }
                },
                dismissButton = { TextButton(onClick = { showCreate = false }) { Text("إلغاء") } }
            )
        }
    }
}

@Composable
private fun HomeContent(count: Int, onCreate: () -> Unit, onStudio: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("اصنع مشاهدك بطريقتك", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("أدوات صناعة المحتوى السينمائي مع تحكم كامل بملفاتك ومراجعك.", color = Muted)
                Button(onClick = onCreate, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Gold)) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("إنشاء مشروع", color = Night)
                }
                OutlinedButton(onClick = onStudio, modifier = Modifier.fillMaxWidth()) { Text("فتح الاستوديو") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("مشاريعي", count.toString(), Modifier.weight(1f))
            StatCard("حماية الملفات", "مفعّلة", Modifier.weight(1f))
        }
        Text("مساحة العمل", color = Gold, fontWeight = FontWeight.Bold)
        listOf("اختيار الصور والفيديو", "كتابة وصف المشهد", "إرسال الطلب إلى خادم الذكاء الاصطناعي").forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CheckCircle, null, tint = Gold)
                Spacer(Modifier.width(10.dp))
                Text("${i + 1}. $s", color = White)
            }
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = Muted, fontSize = 12.sp)
            Text(value, color = Gold, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
    }
}

@Composable
private fun ProjectsContent(projects: List<StudioProject>, onOpen: (StudioProject) -> Unit) {
    Text("مشاريعي", color = Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
    if (projects.isEmpty()) {
        Text("لا توجد مشاريع بعد. أنشئ مشروعك الأول من الصفحة الرئيسية.", color = Muted)
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(projects.reversed()) { project ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Movie, null, tint = Gold)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(project.name, color = White, fontWeight = FontWeight.Bold)
                                Text(project.kind, color = Muted, fontSize = 12.sp)
                            }
                        }
                        Button(
                            onClick = { onOpen(project) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Gold)
                        ) {
                            Text("فتح المشروع", color = Night, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioContent(
    projectName: String?,
    selectedUri: Uri?, prompt: String, onPrompt: (String) -> Unit,
    onPickImage: () -> Unit, onPickVideo: () -> Unit,
    onGenerate: () -> Unit, onGenerateImage: () -> Unit,
    onAnalyzeReference: () -> Unit, referenceBusy: Boolean, referenceAnalysis: String,
    imageBusy: Boolean, generatedImage: ImageBitmap?, imageStatus: String, onSaveImage: () -> Unit,
    busy: Boolean, result: String, status: String
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("الاستوديو الذكي", color = Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        if (!projectName.isNullOrBlank()) item {
            Text("المشروع الحالي: $projectName", color = White, fontWeight = FontWeight.Bold)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ملفاتك المرجعية", color = White, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onPickImage, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Image, null); Text(" صورة")
                        }
                        OutlinedButton(onClick = onPickVideo, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.VideoLibrary, null); Text(" فيديو")
                        }
                    }
                    Text(selectedUri?.lastPathSegment ?: "لم يتم اختيار ملف", color = Muted, fontSize = 12.sp)
                    Text("يُحفظ مرجع الملف المختار للعودة إليه بعد إغلاق التطبيق. لا يتم تعديل الأصل أو رفعه إلى الخادم حالياً.", color = Muted, fontSize = 11.sp)
                    OutlinedButton(
                        onClick = onAnalyzeReference,
                        enabled = !referenceBusy && selectedUri != null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (referenceBusy) CircularProgressIndicator(Modifier.size(18.dp), color = Gold)
                        else Icon(Icons.Default.Visibility, null, tint = Gold)
                        Spacer(Modifier.width(8.dp))
                        Text(if (referenceBusy) "جارٍ تحليل المرجع..." else "تحليل الصورة المرجعية", color = Gold)
                    }
                    if (referenceAnalysis.isNotBlank()) {
                        Text("تحليل المرجع", color = Gold, fontWeight = FontWeight.Bold)
                        Text(referenceAnalysis, color = White, fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = prompt, onValueChange = onPrompt,
                modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp),
                label = { Text("اكتب وصف المشهد أو طلب الذكاء الاصطناعي") },
                placeholder = { Text("مثال: اكتب سيناريو إعلان سينمائي فاخر مدته 30 ثانية...") }
            )
        }
        item {
            Button(onClick = onGenerate, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Gold)) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Night)
                else Icon(Icons.Default.AutoAwesome, null, tint = Night)
                Spacer(Modifier.width(8.dp))
                Text(if (busy) "جارٍ التنفيذ..." else "إرسال إلى الذكاء الاصطناعي", color = Night)
            }
        }
        item { Text(status, color = Muted, fontSize = 12.sp) }

        item {
            OutlinedButton(
                onClick = onGenerateImage,
                enabled = !imageBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (imageBusy) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Gold)
                } else {
                    Icon(Icons.Default.Image, null, tint = Gold)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (imageBusy) "جارٍ توليد الصورة..." else "توليد صورة سينمائية",
                    color = Gold
                )
            }
        }

        item { Text(imageStatus, color = Muted, fontSize = 12.sp) }

        if (generatedImage != null) item {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(12.dp)) {
                    Text("الصورة السينمائية الناتجة", color = Gold, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Image(
                        bitmap = generatedImage,
                        contentDescription = "الصورة المولدة بالذكاء الاصطناعي",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        contentScale = ContentScale.Fit
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onSaveImage, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold)) {
                        Icon(Icons.Default.Download, null, tint = Night)
                        Spacer(Modifier.width(8.dp))
                        Text("حفظ الصورة على الهاتف", color = Night)
                    }
                }
            }
        }

        if (result.isNotBlank()) item {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(14.dp)) {
                    Text("النتيجة", color = Gold, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(result, color = White)
                }
            }
        }
    }
}

@Composable
private fun SettingsContent(backendUrl: String, onUrlChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("الإعدادات", color = Gold, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("رابط خادم الذكاء الاصطناعي", color = White)
        OutlinedTextField(
            value = backendUrl, onValueChange = onUrlChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("https://your-secure-api.example.com") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true
        )
        Text("لا تضع مفتاح Gemini أو أي سر API هنا. يوضع المفتاح على الخادم فقط.", color = Muted, fontSize = 12.sp)
        Text("الإصدار 1.0.0 • SOL CINEMA STUDIO", color = Muted, fontSize = 12.sp)
    }
}

private fun saveImageToGallery(context: Context, bytes: ByteArray): Uri? {
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "SOL_CINEMA_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SOL CINEMA STUDIO")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        val stream = resolver.openOutputStream(uri)
        if (stream == null) {
            resolver.delete(uri, null, null)
            return null
        }
        stream.use { it.write(bytes) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val completed = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, completed, null, null)
        }
        uri
    } catch (_: Exception) { null }
}

private fun loadProjects(prefs: android.content.SharedPreferences): List<StudioProject> {
    return try {
        val array = JSONArray(prefs.getString("projects", "[]"))
        (0 until array.length()).map { i ->
            val item = array.getJSONObject(i)
            StudioProject(item.getString("name"), item.getString("kind"), item.getLong("created"))
        }
    } catch (_: Exception) { emptyList() }
}

private fun saveProjects(prefs: android.content.SharedPreferences, projects: List<StudioProject>) {
    val array = JSONArray()
    projects.forEach {
        array.put(JSONObject().put("name", it.name).put("kind", it.kind).put("created", it.created))
    }
    prefs.edit().putString("projects", array.toString()).apply()
}

private fun callAi(baseUrl: String, prompt: String, callback: (String?, String?) -> Unit) {
    val mainHandler = Handler(Looper.getMainLooper())
    val url = baseUrl.trimEnd('/') + "/v1/generate-text"
    val json = JSONObject().put("prompt", prompt).toString()
    val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
    val request = Request.Builder().url(url).post(body).build()
    val client = OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build()
    client.newCall(request).enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            mainHandler.post {
                callback(null, "تعذر الاتصال بالخادم: ${e.localizedMessage ?: "تحقق من الإنترنت والرابط"}")
            }
        }
        override fun onResponse(call: Call, response: Response) {
            response.use {
                val text = it.body?.string().orEmpty()
                if (!it.isSuccessful) {
                    mainHandler.post {
                        callback(null, "الخادم أعاد خطأ HTTP ${it.code}: $text")
                    }
                } else {
                    try {
                        val generatedText = JSONObject(text).optString("text", text)
                        mainHandler.post { callback(generatedText, null) }
                    } catch (_: Exception) {
                        mainHandler.post { callback(text, null) }
                    }
                }
            }
        }
    })
}



private fun analyzeReference(
    context: Context,
    baseUrl: String,
    uri: Uri,
    callback: (String?, String?) -> Unit
) {
    val handler = Handler(Looper.getMainLooper())
    Thread {
        try {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            if (!mime.startsWith("image/")) {
                handler.post { callback(null, "التحليل متاح للصور فقط حالياً.") }
                return@Thread
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IOException("تعذر قراءة الصورة المختارة.")
            if (bytes.size > 8 * 1024 * 1024) {
                handler.post { callback(null, "حجم الصورة أكبر من 8 ميغابايت.") }
                return@Thread
            }
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val json = JSONObject()
                .put("imageBase64", encoded)
                .put("mimeType", mime)
                .put("instruction", "اكتب التحليل باللغة العربية، والتزم بما يظهر في الصورة فقط.")
                .toString()
            val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/v1/analyze-reference")
                .post(body)
                .build()
            val response = OkHttpClient.Builder().callTimeout(120, TimeUnit.SECONDS).build()
                .newCall(request).execute()
            response.use {
                val responseText = it.body?.string().orEmpty()
                if (!it.isSuccessful) throw IOException("HTTP ${it.code}: $responseText")
                val result = JSONObject(responseText).optString("text")
                handler.post { callback(result, null) }
            }
        } catch (e: Exception) {
            handler.post { callback(null, "تعذر تحليل الصورة: ${e.localizedMessage ?: "خطأ غير معروف"}") }
        }
    }.start()
}

private fun callAiImage(
    baseUrl: String,
    prompt: String,
    callback: (String?, String?) -> Unit
) {
    val mainHandler = Handler(Looper.getMainLooper())
    val url = baseUrl.trimEnd('/') + "/v1/generate-image"
    val json = JSONObject()
        .put("prompt", prompt)
        .put("aspectRatio", "16:9")
        .toString()

    val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
    val request = Request.Builder().url(url).post(body).build()
    val client = OkHttpClient.Builder()
        .callTimeout(180, TimeUnit.SECONDS)
        .build()

    client.newCall(request).enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            mainHandler.post {
                callback(null, "تعذر الاتصال بالخادم: ${e.localizedMessage}")
            }
        }

        override fun onResponse(call: Call, response: Response) {
            response.use {
                val text = it.body?.string().orEmpty()
                if (!it.isSuccessful) {
                    mainHandler.post {
                        callback(null, "خطأ HTTP ${it.code}: $text")
                    }
                } else {
                    try {
                    val responseJson = JSONObject(text)
                    val encoded = responseJson.optString("imageBase64").ifBlank { responseJson.optString("image") }
                        if (encoded.isBlank()) {
                            mainHandler.post {
                                callback(null, "لم تصل صورة من الخادم.")
                            }
                        } else {
                            mainHandler.post { callback(encoded, null) }
                        }
                    } catch (e: Exception) {
                        mainHandler.post {
                            callback(null, "تعذر قراءة استجابة الصورة.")
                        }
                    }
                }
            }
        }
    })
}
