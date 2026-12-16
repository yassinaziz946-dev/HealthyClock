package com.healthyclock.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthyclock.core.Prefs
import com.healthyclock.core.Scheduler
import com.healthyclock.data.DB
import com.healthyclock.data.DoseLog
import com.healthyclock.data.Medicine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date

object L { var lang by mutableStateOf("ar") }
fun t(ar: String, en: String) = if (L.lang == "ar") ar else en
fun fmt(c: Context, ms: Long): String = DateFormat.getTimeFormat(c).format(Date(ms))

// هوية HealthClock الذهبية الداكنة المطابقة للموقع
val BG_LIGHT = Color(0xFF050505)
val SURFACE_CARD = Color(0xFF101010)
val TEXT_PRIMARY = Color(0xFFF5F5F5)
val TEXT_MUTED = Color(0xFFB8B8B8)
val BORDER_SUBTLE = Color(0x24FFFFFF)

val GOLD = Color(0xFFD4AF37)
val GOLD_LIGHT = Color(0xFFF1D56B)
val GOLD_SOFT = Color(0x1FD4AF37)

val BLUE = GOLD
val GREEN = Color(0xFF58C98A)
val RED = Color(0xFFE74C3C)

private val ModernColorScheme = darkColorScheme(
    primary = GOLD,
    onPrimary = Color(0xFF050505),
    primaryContainer = GOLD_SOFT,
    onPrimaryContainer = GOLD_LIGHT,
    secondary = GOLD_LIGHT,
    onSecondary = Color(0xFF050505),
    background = BG_LIGHT,
    onBackground = TEXT_PRIMARY,
    surface = SURFACE_CARD,
    onSurface = TEXT_PRIMARY,
    surfaceVariant = Color(0xFF161616),
    onSurfaceVariant = TEXT_MUTED,
    outline = BORDER_SUBTLE
)

private object AuthStore {
    private const val PREF_NAME = "healthclock_auth_store"
    private const val KEY_ACTIVE_USER = "active_user"
    private const val KEY_USERS_RAW = "users_raw"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun activeUser(ctx: Context): String? =
        prefs(ctx).getString(KEY_ACTIVE_USER, null)?.trim()?.takeIf { it.isNotEmpty() }

    fun setActiveUser(ctx: Context, username: String?) {
        prefs(ctx).edit().putString(KEY_ACTIVE_USER, username).apply()
    }

    private fun readUsers(ctx: Context): MutableMap<String, String> {
        val raw = prefs(ctx).getString(KEY_USERS_RAW, "") ?: ""
        val map = mutableMapOf<String, String>()
        if (raw.isNotBlank()) {
            raw.split(";;").forEach { entry ->
                val parts = entry.split("::")
                if (parts.size == 2 && parts[0].isNotBlank()) {
                    map[parts[0]] = parts[1]
                }
            }
        }
        return map
    }

    private fun writeUsers(ctx: Context, map: Map<String, String>) {
        val raw = map.entries.joinToString(";;") { "${it.key}::${it.value}" }
        prefs(ctx).edit().putString(KEY_USERS_RAW, raw).apply()
    }

    fun register(ctx: Context, username: String, password: String): Pair<Boolean, String> {
        val u = username.trim()
        val p = password.trim()
        if (u.isEmpty() || p.isEmpty()) {
            return false to t("الرجاء إدخال اسم المستخدم وكلمة المرور!", "Please enter username and password!")
        }
        if (u.contains("::") || u.contains(";;")) {
            return false to t("اسم المستخدم يحتوي على رموز غير مسموحة.", "Username contains invalid characters.")
        }
        val users = readUsers(ctx)
        if (users.keys.any { it.equals(u, ignoreCase = true) }) {
            return false to t("⚠️ عذراً، اسم المستخدم ($u) موجود بالفعل!", "⚠️ Username ($u) already exists!")
        }
        users[u] = p
        writeUsers(ctx, users)
        return true to t("✅ تم إنشاء الحساب بنجاح! يمكنك تسجيل الدخول الآن.", "✅ Account created! You can log in now.")
    }

    fun login(ctx: Context, username: String, password: String): Pair<Boolean, String> {
        val u = username.trim()
        val p = password.trim()
        if (u.isEmpty() || p.isEmpty()) {
            return false to t("الرجاء إدخال اسم المستخدم وكلمة المرور!", "Please enter username and password!")
        }
        val users = readUsers(ctx)
        val matchedKey = users.keys.firstOrNull { it.equals(u, ignoreCase = true) }
            ?: return false to t("❌ اسم المستخدم غير مسجل! قم بإنشاء حساب جديد أولاً.", "❌ Username not found! Create an account first.")
        if (users[matchedKey] != p) {
            return false to t("❌ كلمة المرور غير صحيحة! يرجى المحاولة مرة أخرى.", "❌ Incorrect password! Please try again.")
        }
        setActiveUser(ctx, matchedKey)
        Prefs.save(ctx, L.lang, matchedKey, Prefs.phone(ctx), Prefs.apiKey(ctx), Prefs.onboarded(ctx))
        return true to ""
    }
}

@Composable
private fun AppCard(
    modifier: Modifier = Modifier,
    containerColor: Color = SURFACE_CARD,
    contentColor: Color = TEXT_PRIMARY,
    accentColor: Color = GOLD,
    border: BorderStroke? = BorderStroke(1.dp, BORDER_SUBTLE),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accentColor)
            )
            Column(Modifier.weight(1f).padding(16.dp), content = content)
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        L.lang = Prefs.lang(this)
        setContent {
            MaterialTheme(colorScheme = ModernColorScheme) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (L.lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    Surface(Modifier.fillMaxSize(), color = BG_LIGHT) { App() }
                }
            }
        }
    }
}

@Composable
fun AuthScreen(onAuthenticated: (String) -> Unit) {
    val ctx = LocalContext.current
    var mode by remember { mutableStateOf("login") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val fieldShape = RoundedCornerShape(10.dp)

    Box(
        Modifier
            .fillMaxSize()
            .background(BG_LIGHT)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SURFACE_CARD),
            border = BorderStroke(1.dp, GOLD),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "HealthClock 🕒",
                    color = GOLD,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    t("نظام حماية وإدارة الأدوية الذكي", "Smart Medication Protection & Management"),
                    color = TEXT_MUTED,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = L.lang == "ar",
                        onClick = { L.lang = "ar"; feedback = null },
                        label = { Text("العربية") }
                    )
                    FilterChip(
                        selected = L.lang == "en",
                        onClick = { L.lang = "en"; feedback = null },
                        label = { Text("English") }
                    )
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isLogin = mode == "login"
                    Button(
                        onClick = { mode = "login"; feedback = null },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isLogin) GOLD else BG_LIGHT,
                            contentColor = if (isLogin) Color(0xFF050505) else TEXT_MUTED
                        ),
                        border = if (!isLogin) BorderStroke(1.dp, BORDER_SUBTLE) else null
                    ) {
                        Text(t("تسجيل الدخول", "Login"), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    Button(
                        onClick = { mode = "register"; feedback = null },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isLogin) GOLD else BG_LIGHT,
                            contentColor = if (!isLogin) Color(0xFF050505) else TEXT_MUTED
                        ),
                        border = if (isLogin) BorderStroke(1.dp, BORDER_SUBTLE) else null
                    ) {
                        Text(t("حساب جديد", "Register"), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; feedback = null },
                    label = {
                        Text(
                            if (mode == "login") t("اسم المستخدم", "Username")
                            else t("اختر اسم مستخدم فريد", "Choose a unique username")
                        )
                    },
                    singleLine = true,
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; feedback = null },
                    label = {
                        Text(
                            if (mode == "login") t("كلمة المرور", "Password")
                            else t("أنشئ كلمة مرور قوية", "Create a password")
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )

                feedback?.let { (ok, msg) ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = if (ok) GREEN.copy(alpha = 0.14f) else RED.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, if (ok) GREEN else RED)
                    ) {
                        Text(
                            text = msg,
                            color = if (ok) GREEN else RED,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Button(
                    onClick = {
                        if (mode == "login") {
                            val (ok, msg) = AuthStore.login(ctx, username, password)
                            if (ok) {
                                onAuthenticated(username.trim())
                            } else {
                                feedback = false to msg
                            }
                        } else {
                            val (ok, msg) = AuthStore.register(ctx, username, password)
                            feedback = ok to msg
                            if (ok) {
                                mode = "login"
                                password = ""
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GOLD,
                        contentColor = Color(0xFF050505)
                    )
                ) {
                    Text(
                        if (mode == "login") t("دخول النظام", "Enter System")
                        else t("إنشاء الحساب وحفظه", "Create & Save Account"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var currentUser by remember { mutableStateOf(AuthStore.activeUser(ctx)) }
    var onboarded by remember { mutableStateOf(Prefs.onboarded(ctx)) }
    var screen by remember { mutableStateOf("home") }
    var editId by remember { mutableLongStateOf(0L) }

    Box(Modifier.fillMaxSize().background(BG_LIGHT).safeDrawingPadding()) {
        if (currentUser == null) {
            AuthScreen { loggedInUser ->
                currentUser = AuthStore.activeUser(ctx) ?: loggedInUser
                screen = "home"
            }
        } else if (!onboarded) {
            Onboarding { onboarded = true }
        } else {
            when (screen) {
                "home" -> Home(
                    onAdd = { editId = 0; screen = "add" },
                    onEdit = { editId = it; screen = "add" },
                    onNav = { screen = it },
                    onLogout = {
                        AuthStore.setActiveUser(ctx, null)
                        currentUser = null
                        screen = "home"
                    }
                )
                "add" -> AddMedicine(editId) { screen = "home" }
                "schedule" -> WeeklySchedule { screen = "home" }
                "history" -> History { screen = "home" }
                "settings" -> SettingsForm(false) { screen = "home" }
            }
        }
    }
}

@Composable
fun Onboarding(done: () -> Unit) {
    val ctx = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    val pages = listOf(
        t("مرحباً بك في الساعة الصحية", "Welcome to HealthClock") to t("أضف أدويتك وسيذكّرك التطبيق في موعدها بدقة.", "Add your medicines and get reminded exactly on time."),
        t("إنذار بصوت ونطق", "Alarm with voice") to t("ينطق اسم الدواء أولاً ثم يشغّل المنبه ويتوقف كل 30 ثانية ليعاود النطق.", "Speaks the medicine name first, then sounds the alarm and pauses every 30 seconds to speak again."),
        t("تنبيه المرافق", "Caregiver alert") to t("إذا لم تؤكد تناول الدواء خلال 5 دقائق يصل تنبيه واتساب لمرافقك.", "If you don't confirm within 5 minutes, your caregiver gets a WhatsApp alert.")
    )
    if (step < 3) {
        Column(
            Modifier
                .fillMaxSize()
                .background(BG_LIGHT)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("HealthClock 🕒", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GOLD)
                Text(
                    t("نظام حماية وإدارة الأدوية الذكي", "Smart Medication Protection & Management"),
                    fontSize = 13.sp,
                    color = TEXT_MUTED
                )
                Surface(
                    shape = RoundedCornerShape(99.dp),
                    color = GOLD_SOFT,
                    contentColor = GOLD
                ) {
                    Text(
                        text = t("خطوة ${step + 1} من 3", "Step ${step + 1} of 3"),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                AppCard(accentColor = GOLD) {
                    Text(pages[step].first, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GOLD_LIGHT)
                    Spacer(Modifier.height(10.dp))
                    Text(pages[step].second, fontSize = 14.sp, color = TEXT_MUTED, lineHeight = 22.sp)
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { step++ },
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GOLD, contentColor = Color(0xFF050505))
                ) {
                    Text(
                        if (step < 2) t("التالي ←", "Next →") else t("متابعة للإعدادات ←", "Continue to Settings →"),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                OutlinedButton(
                    onClick = {
                        Prefs.save(ctx, L.lang, Prefs.patient(ctx), Prefs.phone(ctx), Prefs.apiKey(ctx), true)
                        done()
                    },
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(t("تخطي", "Skip"), color = TEXT_MUTED, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
    } else {
        SettingsForm(true, done)
    }
}

@Composable
fun SettingsForm(first: Boolean, done: () -> Unit) {
    val ctx = LocalContext.current
    var lang by remember { mutableStateOf(Prefs.lang(ctx)) }
    var patient by remember { mutableStateOf(Prefs.patient(ctx).ifBlank { AuthStore.activeUser(ctx) ?: "" }) }
    var phone by remember { mutableStateOf(Prefs.phone(ctx)) }
    var key by remember { mutableStateOf(Prefs.apiKey(ctx)) }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun open(i: Intent) { try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }
    val fieldShape = RoundedCornerShape(10.dp)

    Column(
        Modifier.fillMaxSize().background(BG_LIGHT).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(t("الإعدادات والأذونات", "Settings & permissions"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = GOLD)
            if (!first) {
                OutlinedButton(onClick = done, shape = RoundedCornerShape(10.dp)) { Text(t("رجوع", "Back"), color = TEXT_PRIMARY) }
            }
        }

        AppCard(accentColor = GOLD, content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("اللغة وبيانات المريض", "Language & profile"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GOLD_LIGHT)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(lang == "ar", { lang = "ar"; L.lang = "ar" }, { Text("العربية") })
                    FilterChip(lang == "en", { lang = "en"; L.lang = "en" }, { Text("English") })
                }
                OutlinedTextField(
                    value = patient,
                    onValueChange = { patient = it },
                    label = { Text(t("اسم المريض", "Patient name")) },
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(t("هاتف المرافق (دولي، مثل 201001234567)", "Caregiver phone (international, e.g. 201001234567)")) },
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text(t("مفتاح CallMeBot للواتساب", "CallMeBot WhatsApp API key")) },
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    t("المرافق يرسل \"I allow callmebot to send me messages\" إلى +34 644 51 95 23 على واتساب ليحصل على المفتاح.", "The caregiver sends \"I allow callmebot to send me messages\" to +34 644 51 95 23 on WhatsApp to get the key."),
                    fontSize = 12.sp,
                    color = TEXT_MUTED
                )
            }
        })

        AppCard(accentColor = GOLD, content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("الأذونات المطلوبة", "Required permissions"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GOLD_LIGHT)
                if (Build.VERSION.SDK_INT >= 33) {
                    OutlinedButton(
                        onClick = { notif.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(t("الإشعارات", "Notifications"), color = TEXT_PRIMARY) }
                }
                if (Build.VERSION.SDK_INT >= 31) {
                    OutlinedButton(
                        onClick = { open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(t("المنبهات الدقيقة", "Exact alarms"), color = TEXT_PRIMARY) }
                }
                if (Build.VERSION.SDK_INT >= 34) {
                    OutlinedButton(
                        onClick = { open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(t("الإنذار على شاشة القفل", "Full-screen alarm"), color = TEXT_PRIMARY) }
                }
                OutlinedButton(
                    onClick = { open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(t("الظهور فوق التطبيقات", "Display over other apps"), color = TEXT_PRIMARY) }
                OutlinedButton(
                    onClick = {
                        val pm = ctx.getSystemService(PowerManager::class.java)
                        if (!pm.isIgnoringBatteryOptimizations(ctx.packageName))
                            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(t("استثناء من توفير البطارية", "Ignore battery optimization"), color = TEXT_PRIMARY) }
            }
        })

        Button(
            onClick = { Prefs.save(ctx, lang, patient, phone, key, true); done() },
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GOLD, contentColor = Color(0xFF050505)),
            contentPadding = PaddingValues(vertical = 14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (first) t("ابدأ", "Start") else t("حفظ", "Save"), fontWeight = FontWeight.Bold)
        }
    }
}

enum class St { UPCOMING, TAKEN, MISSED }
data class Row(val med: Medicine, val at: Long, val st: St)

@Composable
fun Home(onAdd: () -> Unit, onEdit: (Long) -> Unit, onNav: (String) -> Unit, onLogout: () -> Unit = {}) {
    val ctx = LocalContext.current
    val dao = remember { DB.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val meds by dao.medicines().collectAsState(emptyList())
    val logs by dao.logs().collectAsState(emptyList())
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var testPlaying by remember { mutableStateOf(false) }
    var testPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    DisposableEffect(Unit) {
        onDispose {
            try { testPlayer?.stop(); testPlayer?.release() } catch (_: Exception) {}
            testPlayer = null
        }
    }

    fun toggleTestAlarm() {
        if (testPlaying) {
            try { testPlayer?.stop(); testPlayer?.release() } catch (_: Exception) {}
            testPlayer = null
            testPlaying = false
        } else {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (uri != null) {
                try {
                    testPlayer = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        setDataSource(ctx, uri)
                        isLooping = false
                        prepare()
                        start()
                        setOnCompletionListener {
                            testPlaying = false
                        }
                    }
                    testPlaying = true
                } catch (_: Exception) {
                    testPlaying = false
                }
            }
        }
    }

    val today = Calendar.getInstance().apply { timeInMillis = now }
    val rows = meds.flatMap { m ->
        if (!Scheduler.occursOn(m, today)) emptyList() else Scheduler.timesOf(m).map { (h, mi) ->
            val at = (today.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, mi); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val s = logs.find { it.medId == m.id && it.scheduledAt == at }?.status
            Row(m, at, when {
                s == "TAKEN" -> St.TAKEN
                s == "MISSED" -> St.MISSED
                s == "PENDING" -> St.UPCOMING
                at > now -> St.UPCOMING
                else -> St.MISSED
            })
        }
    }.sortedBy { it.at }

    val takenToday = rows.count { it.st == St.TAKEN }
    val missedToday = rows.count { it.st == St.MISSED }
    val next = Scheduler.nextOverall(meds, now)
    val clockText = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(Date(now))
    val displayName = (AuthStore.activeUser(ctx) ?: Prefs.patient(ctx)).trim()

    Scaffold(
        containerColor = BG_LIGHT,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                shape = RoundedCornerShape(12.dp),
                containerColor = GOLD,
                contentColor = Color(0xFF050505)
            ) { Text(t("+ إضافة دواء", "+ Add medicine"), fontWeight = FontWeight.Bold) }
        }
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(Modifier.height(6.dp))
                AppCard(accentColor = GOLD, content = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("HealthClock 🕒", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GOLD)
                                Text(
                                    if (displayName.isNotEmpty()) t("أهلاً بك، $displayName 👋", "Welcome, $displayName 👋")
                                    else t("نظام حماية وإدارة الأدوية الذكي", "Smart Medication Protection"),
                                    fontSize = 12.sp,
                                    color = TEXT_MUTED
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BG_LIGHT,
                                border = BorderStroke(1.dp, GOLD)
                            ) {
                                Text(
                                    clockText,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    color = GOLD,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onNav("schedule") },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text(t("الجدول", "Schedule"), color = TEXT_PRIMARY, fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { onNav("history") },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text(t("السجل", "History"), color = TEXT_PRIMARY, fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { onNav("settings") },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) { Text(t("الإعدادات", "Settings"), color = TEXT_PRIMARY, fontSize = 12.sp) }
                        }

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { toggleTestAlarm() },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (testPlaying) GOLD else RED,
                                    contentColor = if (testPlaying) Color(0xFF050505) else Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    if (testPlaying) t("إيقاف اختبار الإنذار", "Stop alarm test")
                                    else t("🚨 اختبار صوت الإنذار", "🚨 Test alarm sound"),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                            TextButton(onClick = onLogout) {
                                Text(t("خروج 🚪", "Logout"), color = RED, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                })
            }

            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = SURFACE_CARD,
                        border = BorderStroke(1.dp, BORDER_SUBTLE)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(t("المجدولة", "Scheduled"), color = TEXT_MUTED, fontSize = 11.sp)
                            Text("${meds.size}", color = GOLD_LIGHT, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = SURFACE_CARD,
                        border = BorderStroke(1.dp, BORDER_SUBTLE)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(t("تم تناولها", "Taken"), color = TEXT_MUTED, fontSize = 11.sp)
                            Text("$takenToday", color = GREEN, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = SURFACE_CARD,
                        border = BorderStroke(1.dp, BORDER_SUBTLE)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(t("فائتة", "Missed"), color = TEXT_MUTED, fontSize = 11.sp)
                            Text("$missedToday", color = RED, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                AppCard(containerColor = GOLD_SOFT, accentColor = GOLD, border = BorderStroke(1.dp, GOLD), content = {
                    Column {
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = GOLD.copy(alpha = 0.22f),
                            contentColor = GOLD_LIGHT
                        ) {
                            Text(
                                t("الجرعة القادمة", "Next dose"),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        if (next == null) {
                            Text(t("لا توجد جرعات قادمة", "No upcoming doses"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TEXT_PRIMARY)
                        } else {
                            val s = ((next.first - now) / 1000).coerceAtLeast(0)
                            Text("${next.second.name} — ${next.second.dose}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GOLD_LIGHT)
                            Spacer(Modifier.height(4.dp))
                            Text("%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = TEXT_PRIMARY)
                        }
                    }
                })
            }

            item { Text(t("جرعات اليوم", "Today's doses"), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = GOLD_LIGHT) }
            items(rows) { r ->
                val (label, color) = when (r.st) {
                    St.UPCOMING -> t("قادمة", "Upcoming") to GOLD
                    St.TAKEN -> t("تم تناولها", "Taken") to GREEN
                    St.MISSED -> t("فائتة", "Missed") to RED
                }
                AppCard(accentColor = color, content = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${r.med.name} — ${r.med.dose}", fontWeight = FontWeight.Bold, color = TEXT_PRIMARY)
                            Text(fmt(ctx, r.at), color = TEXT_MUTED, fontSize = 13.sp)
                        }
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = color.copy(alpha = 0.16f),
                            contentColor = color
                        ) {
                            Text(
                                label,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                })
            }

            item { Text(t("قائمة الأدوية النشطة", "Active medicines"), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = GOLD_LIGHT) }
            items(meds) { m ->
                AppCard(accentColor = GOLD, content = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, fontWeight = FontWeight.Bold, color = GOLD_LIGHT)
                            Text("${m.dose} • ${m.times}", color = TEXT_MUTED, fontSize = 13.sp)
                        }
                        TextButton(onClick = { onEdit(m.id) }) { Text(t("تعديل", "Edit"), color = GOLD) }
                        TextButton(onClick = { scope.launch(Dispatchers.IO) { Scheduler.cancel(ctx, m); dao.deleteMedicine(m.id) } }) {
                            Text(t("حذف", "Delete"), color = RED)
                        }
                    }
                })
            }
            item { Spacer(Modifier.height(84.dp)) }
        }
    }
}

@Composable
fun WeeklySchedule(back: () -> Unit) {
    val ctx = LocalContext.current
    val meds by remember { DB.get(ctx).dao().medicines() }.collectAsState(emptyList())
    val dayNames = if (L.lang == "ar") {
        listOf("الأحد", "الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
    } else {
        listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    }
    LazyColumn(
        Modifier.fillMaxSize().background(BG_LIGHT).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(t("الجدول الأسبوعي", "Weekly schedule"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = GOLD)
                OutlinedButton(onClick = back, shape = RoundedCornerShape(10.dp)) { Text(t("رجوع", "Back"), color = TEXT_PRIMARY) }
            }
        }
        items(7) { idx ->
            val cal = Calendar.getInstance().apply { set(Calendar.DAY_OF_WEEK, idx + 1) }
            val dayMeds = meds.filter { Scheduler.occursOn(it, cal) }
            AppCard(accentColor = if (dayMeds.isEmpty()) BORDER_SUBTLE.copy(alpha = 0.4f) else GOLD, content = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(dayNames[idx], fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GOLD_LIGHT)
                    if (dayMeds.isEmpty()) {
                        Text(t("لا توجد أدوية مجدولة في هذا اليوم.", "No medicines scheduled on this day."), color = TEXT_MUTED, fontSize = 13.sp)
                    } else {
                        dayMeds.forEach { m ->
                            Text("• ${m.name} (${m.dose}) — ${m.times}", color = TEXT_PRIMARY, fontSize = 14.sp)
                        }
                    }
                }
            })
        }
    }
}

val SUGGESTIONS = listOf("بنادول Panadol", "Paracetamol", "Aspirin", "Ibuprofen", "Augmentin", "Amoxicillin", "Metformin", "Glucophage", "Concor", "Amlodipine", "Atorvastatin", "Omeprazole", "Insulin", "Vitamin D", "Cataflam", "Brufen")

@Composable
fun AddMedicine(editId: Long, back: () -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { DB.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var daysTxt by remember { mutableStateOf("") }
    var mask by remember { mutableIntStateOf(127) }
    val times = remember { mutableStateListOf("08:00") }
    var dialog by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    val fieldShape = RoundedCornerShape(10.dp)

    LaunchedEffect(editId) {
        if (editId != 0L) dao.medicine(editId)?.let {
            name = it.name; dose = it.dose; mask = it.daysMask
            times.clear(); times.addAll(it.times.split(","))
        }
    }
    fun save(tl: List<String>) {
        scope.launch {
            val end = if ((daysTxt.toIntOrNull() ?: 0) > 0) Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, daysTxt.toInt() - 1); set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
            }.timeInMillis else 0L
            val m = Medicine(editId, name.trim(), dose.trim(), tl.joinToString(","), mask, end)
            withContext(Dispatchers.IO) {
                if (editId != 0L) { dao.medicine(editId)?.let { Scheduler.cancel(ctx, it) }; dao.update(m); Scheduler.schedule(ctx, m) }
                else { val id = dao.insert(m); Scheduler.schedule(ctx, m.copy(id = id)) }
            }
            back()
        }
    }
    fun mins(s: String) = s.split(":").let { it[0].toInt() * 60 + it[1].toInt() }
    fun tryAdd() {
        scope.launch {
            val others = withContext(Dispatchers.IO) { dao.allMedicines() }.filter { it.id != editId }
            var msg = ""
            val sugg = times.map { tm ->
                val clash = others.flatMap { o -> o.times.split(",").map { o.name to it } }.firstOrNull { kotlin.math.abs(mins(it.second) - mins(tm)) <= 10 }
                if (clash == null) tm else {
                    msg += t("${clash.first} عند ${clash.second} قريب من $tm. ", "${clash.first} at ${clash.second} is close to $tm. ")
                    val n = (mins(clash.second) + 15) % 1440; "%02d:%02d".format(n / 60, n % 60)
                }
            }
            if (msg.isEmpty()) save(times.toList()) else dialog = msg to sugg
        }
    }
    Column(
        Modifier.fillMaxSize().background(BG_LIGHT).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (editId == 0L) t("إضافة دواء جديد", "Add medicine") else t("تعديل دواء", "Edit medicine"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = GOLD)

        AppCard(accentColor = GOLD, content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(t("اسم الدواء (مثال: كونكور)", "Medicine name (e.g. Concor)")) },
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                val sg = remember(name) {
                    SUGGESTIONS.filter { name.isNotBlank() && it.contains(name, true) && !it.equals(name, true) }
                }
                if (sg.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sg.forEach { s -> AssistChip(onClick = { name = s }, label = { Text(s) }) }
                    }
                }
                OutlinedTextField(
                    value = dose,
                    onValueChange = { dose = it },
                    singleLine = true,
                    label = { Text(t("الجرعة (1 قرص، 5 مل...)", "Dose (1 tablet, 5 ml...)")) },
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        })

        AppCard(accentColor = GOLD, content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t("المواعيد", "Times"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GOLD_LIGHT)
                times.forEachIndexed { i, tm ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val (hh, mm) = tm.split(":").map { it.toInt() }
                        Text(
                            fmt(ctx, Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hh); set(Calendar.MINUTE, mm) }.timeInMillis),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TEXT_PRIMARY,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { TimePickerDialog(ctx, { _, h, m -> times[i] = "%02d:%02d".format(h, m) }, hh, mm, DateFormat.is24HourFormat(ctx)).show() }) {
                            Text(t("تغيير", "Change"), color = GOLD)
                        }
                        if (times.size > 1) TextButton(onClick = { times.removeAt(i) }) {
                            Text(t("إزالة", "Remove"), color = RED)
                        }
                    }
                }
                OutlinedButton(
                    onClick = { TimePickerDialog(ctx, { _, h, m -> times.add("%02d:%02d".format(h, m)) }, 12, 0, DateFormat.is24HourFormat(ctx)).show() },
                    shape = RoundedCornerShape(10.dp)
                ) { Text(t("+ موعد آخر", "+ Another time"), color = GOLD_LIGHT) }
            }
        })

        AppCard(accentColor = GOLD, content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("أيام الأسبوع", "Days of week"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GOLD_LIGHT)
                val names = if (L.lang == "ar") listOf("ح", "ن", "ث", "ر", "خ", "ج", "س") else listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    names.forEachIndexed { i, n -> FilterChip(((mask shr i) and 1) == 1, { mask = mask xor (1 shl i) }, { Text(n) }) }
                }
                OutlinedTextField(
                    value = daysTxt,
                    onValueChange = { daysTxt = it.filter(Char::isDigit) },
                    singleLine = true,
                    label = { Text(t("عدد الأيام (فارغ = مستمر)", "Number of days (empty = ongoing)")) },
                    shape = fieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        })

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { tryAdd() },
                enabled = name.isNotBlank() && dose.isNotBlank() && mask != 0,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GOLD, contentColor = Color(0xFF050505)),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
            ) { Text(t("حفظ وإضافة الموعد", "Save"), fontWeight = FontWeight.Bold) }
            OutlinedButton(
                onClick = back,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
            ) { Text(t("إلغاء", "Cancel"), color = TEXT_PRIMARY) }
        }
    }
    dialog?.let { (msg, sugg) ->
        AlertDialog(
            onDismissRequest = { dialog = null },
            containerColor = SURFACE_CARD,
            shape = RoundedCornerShape(16.dp),
            title = { Text(t("تداخل في المواعيد", "Schedule overlap"), color = GOLD) },
            text = { Text(msg + t("نقترح: ", "Suggested: ") + sugg.joinToString(), color = TEXT_PRIMARY) },
            confirmButton = { TextButton({ dialog = null; save(sugg) }) { Text(t("استخدم الاقتراح", "Use suggestion"), color = GOLD) } },
            dismissButton = { TextButton({ dialog = null; save(times.toList()) }) { Text(t("أبقِ كما هو", "Keep mine"), color = TEXT_MUTED) } }
        )
    }
}

@Composable
fun History(back: () -> Unit) {
    val ctx = LocalContext.current
    val logs by remember { DB.get(ctx).dao().logs() }.collectAsState(emptyList())
    var filter by remember { mutableStateOf("ALL") }
    val now = System.currentTimeMillis()

    fun rate(days: Int): Int? {
        val l = logs.filter { it.scheduledAt >= now - days * 86400000L && it.status != "PENDING" }
        return if (l.isEmpty()) null else l.count { it.status == "TAKEN" } * 100 / l.size
    }
    val df = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
    fun label(s: String) = when (s) {
        "TAKEN" -> t("تم تناولها ✓", "Taken ✓")
        "MISSED" -> t("فائتة ✕", "Missed ✕")
        else -> t("تنبيه / قيد الانتظار ⏰", "Alert / Pending ⏰")
    }
    fun operationDetail(l: DoseLog): String {
        return when (l.status) {
            "TAKEN" -> {
                val delayMin = if (l.confirmedAt > 0) ((l.confirmedAt - l.scheduledAt) / 60000L).coerceAtLeast(0L) else null
                val confirmedTxt = if (l.confirmedAt > 0) df.format(Date(l.confirmedAt)) else "—"
                val delayTxt = delayMin?.let { t(" (تأخير: $it د)", " (delay: ${it}m)") } ?: ""
                t("تأكيد أخذ الجرعة: $confirmedTxt$delayTxt", "Dose confirmed: $confirmedTxt$delayTxt")
            }
            "MISSED" -> t("تنبيه فائت — لم يتم تأكيد الجرعة في موعدها", "Missed alert — dose was not confirmed on time")
            else -> t("تنبيه مجدول بانتظار تأكيد المريض أو المرافق", "Scheduled alert awaiting confirmation")
        }
    }

    val takenTotal = logs.count { it.status == "TAKEN" }
    val missedTotal = logs.count { it.status == "MISSED" }
    val pendingTotal = logs.count { it.status != "TAKEN" && it.status != "MISSED" }

    val filteredLogs = remember(logs, filter) {
        when (filter) {
            "TAKEN" -> logs.filter { it.status == "TAKEN" }
            "MISSED" -> logs.filter { it.status == "MISSED" }
            "PENDING" -> logs.filter { it.status != "TAKEN" && it.status != "MISSED" }
            else -> logs
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(BG_LIGHT).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("سجل العمليات والتنبيهات", "Operations & Alerts Log"), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = GOLD)
                    Text(t("متابعة الجرعات وحالة التنبيهات والالتزام", "Track doses, alert statuses, and adherence"), fontSize = 12.sp, color = TEXT_MUTED)
                }
                OutlinedButton(onClick = back, shape = RoundedCornerShape(10.dp)) { Text(t("رجوع", "Back"), color = TEXT_PRIMARY) }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = SURFACE_CARD,
                    border = BorderStroke(1.dp, BORDER_SUBTLE)
                ) {
                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("تم تناولها", "Taken"), color = TEXT_MUTED, fontSize = 11.sp)
                        Text("$takenTotal", color = GREEN, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = SURFACE_CARD,
                    border = BorderStroke(1.dp, BORDER_SUBTLE)
                ) {
                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("فائتة", "Missed"), color = TEXT_MUTED, fontSize = 11.sp)
                        Text("$missedTotal", color = RED, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = SURFACE_CARD,
                    border = BorderStroke(1.dp, BORDER_SUBTLE)
                ) {
                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("تنبيهات", "Alerts"), color = TEXT_MUTED, fontSize = 11.sp)
                        Text("$pendingTotal", color = GOLD_LIGHT, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            AppCard(accentColor = GOLD, content = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("نسب الالتزام الدوائي", "Adherence rates"), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = GOLD_LIGHT)
                    for ((title, d) in listOf(t("آخر 7 أيام", "Last 7 days") to 7, t("آخر 30 يوم", "Last 30 days") to 30)) {
                        val r = rate(d)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(title, fontWeight = FontWeight.Medium, color = TEXT_PRIMARY)
                            Text(r?.let { "$it%" } ?: "—", fontWeight = FontWeight.Bold, color = GOLD_LIGHT)
                        }
                        LinearProgressIndicator(
                            progress = { (r ?: 0) / 100f },
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = GOLD,
                            trackColor = BORDER_SUBTLE
                        )
                    }
                }
            })
        }

        item {
            Button(
                onClick = {
                    val body = logs.joinToString("\n") { "${df.format(Date(it.scheduledAt))} | ${it.medName} ${it.dose} | ${label(it.status)}" }
                    val rep = "${t("تقرير الالتزام الدوائي", "Medication compliance report")} — ${Prefs.patient(ctx)}\n7d: ${rate(7) ?: "—"}%  30d: ${rate(30) ?: "—"}%\n\n$body"
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, rep), null))
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GOLD, contentColor = Color(0xFF050505)),
                modifier = Modifier.fillMaxWidth()
            ) { Text(t("مشاركة التقرير مع الطبيب", "Share report with doctor"), fontWeight = FontWeight.Bold) }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filter == "ALL",
                        onClick = { filter = "ALL" },
                        label = { Text(t("الكل (${logs.size})", "All (${logs.size})")) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter == "PENDING",
                        onClick = { filter = "PENDING" },
                        label = { Text(t("التنبيهات ($pendingTotal)", "Alerts ($pendingTotal)")) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter == "TAKEN",
                        onClick = { filter = "TAKEN" },
                        label = { Text(t("تم تناولها ($takenTotal)", "Taken ($takenTotal)")) }
                    )
                }
                item {
                    FilterChip(
                        selected = filter == "MISSED",
                        onClick = { filter = "MISSED" },
                        label = { Text(t("فائتة ($missedTotal)", "Missed ($missedTotal)")) }
                    )
                }
            }
        }

        if (filteredLogs.isEmpty()) {
            item {
                AppCard(accentColor = GOLD, content = {
                    Text(
                        t("لا توجد عمليات أو تنبيهات مسجلة في هذا التصنيف حالياً.", "No operations or alerts in this category yet."),
                        color = TEXT_MUTED,
                        fontSize = 14.sp
                    )
                })
            }
        } else {
            items(filteredLogs) { l ->
                val stColor = when (l.status) { "TAKEN" -> GREEN; "MISSED" -> RED; else -> GOLD }
                AppCard(accentColor = stColor, content = {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${l.medName} — ${l.dose}", fontWeight = FontWeight.Bold, color = TEXT_PRIMARY, fontSize = 15.sp)
                                Text("${t("موعد التنبيه", "Alert time")}: ${df.format(Date(l.scheduledAt))}", color = TEXT_MUTED, fontSize = 12.sp)
                            }
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = stColor.copy(alpha = 0.16f),
                                contentColor = stColor
                            ) {
                                Text(
                                    label(l.status),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            operationDetail(l),
                            color = if (l.status == "MISSED") RED.copy(alpha = 0.9f) else GOLD_LIGHT,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                })
            }
        }
    }
}
