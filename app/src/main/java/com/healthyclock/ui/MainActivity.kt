package com.healthyclock.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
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

val BLUE = Color(0xFF1976D2); val GREEN = Color(0xFF2E7D32); val RED = Color(0xFFC62828)

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        L.lang = Prefs.lang(this)
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides if (L.lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Surface(Modifier.fillMaxSize()) { App() }
                }
            }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var onboarded by remember { mutableStateOf(Prefs.onboarded(ctx)) }
    var screen by remember { mutableStateOf("home") }
    var editId by remember { mutableLongStateOf(0L) }
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (!onboarded) Onboarding { onboarded = true }
        else when (screen) {
            "home" -> Home({ editId = 0; screen = "add" }, { editId = it; screen = "add" }, { screen = it })
            "add" -> AddMedicine(editId) { screen = "home" }
            "history" -> History { screen = "home" }
            "settings" -> SettingsForm(false) { screen = "home" }
        }
    }
}

@Composable
fun Onboarding(done: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    val pages = listOf(
        t("مرحباً بك في الساعة الصحية", "Welcome to Healthy Clock") to t("أضف أدويتك وسيذكّرك التطبيق في موعدها بدقة.", "Add your medicines and get reminded exactly on time."),
        t("إنذار بصوت ونطق", "Alarm with voice") to t("يظهر الإنذار على شاشة القفل وينطق اسم الدواء حتى لو كان التطبيق مغلقاً.", "The alarm shows on the lock screen and speaks the medicine name even if the app is closed."),
        t("تنبيه المرافق", "Caregiver alert") to t("إذا لم تؤكد تناول الدواء خلال 5 دقائق يصل تنبيه واتساب لمرافقك.", "If you don't confirm within 5 minutes, your caregiver gets a WhatsApp alert.")
    )
    if (step < 3) Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(pages[step].first, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp)); Text(pages[step].second, fontSize = 18.sp)
        Spacer(Modifier.height(32.dp)); Button({ step++ }) { Text(t("التالي", "Next")) }
    } else SettingsForm(true, done)
}

@Composable
fun SettingsForm(first: Boolean, done: () -> Unit) {
    val ctx = LocalContext.current
    var lang by remember { mutableStateOf(Prefs.lang(ctx)) }
    var patient by remember { mutableStateOf(Prefs.patient(ctx)) }
    var phone by remember { mutableStateOf(Prefs.phone(ctx)) }
    var key by remember { mutableStateOf(Prefs.apiKey(ctx)) }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun open(i: Intent) { try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("الإعدادات والأذونات", "Settings & permissions"), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(patient, { patient = it }, label = { Text(t("اسم المريض", "Patient name")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(phone, { phone = it }, label = { Text(t("هاتف المرافق (دولي، مثل 201001234567)", "Caregiver phone (international, e.g. 201001234567)")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(key, { key = it }, label = { Text(t("مفتاح CallMeBot للواتساب", "CallMeBot WhatsApp API key")) }, modifier = Modifier.fillMaxWidth())
        Text(t("المرافق يرسل \"I allow callmebot to send me messages\" إلى +34 644 51 95 23 على واتساب ليحصل على المفتاح.", "The caregiver sends \"I allow callmebot to send me messages\" to +34 644 51 95 23 on WhatsApp to get the key."), fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(lang == "ar", { lang = "ar"; L.lang = "ar" }, { Text("العربية") })
            FilterChip(lang == "en", { lang = "en"; L.lang = "en" }, { Text("English") })
        }
        Text(t("الأذونات المطلوبة", "Required permissions"), fontWeight = FontWeight.Bold)
        if (Build.VERSION.SDK_INT >= 33) Button({ notif.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth()) { Text(t("الإشعارات", "Notifications")) }
        if (Build.VERSION.SDK_INT >= 31) Button({ open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) }, Modifier.fillMaxWidth()) { Text(t("المنبهات الدقيقة", "Exact alarms")) }
        if (Build.VERSION.SDK_INT >= 34) Button({ open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))) }, Modifier.fillMaxWidth()) { Text(t("الإنذار على شاشة القفل", "Full-screen alarm")) }
        Button({ open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) }, Modifier.fillMaxWidth()) { Text(t("الظهور فوق التطبيقات", "Display over other apps")) }
        Button({
            val pm = ctx.getSystemService(PowerManager::class.java)
            if (!pm.isIgnoringBatteryOptimizations(ctx.packageName))
                open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
        }, Modifier.fillMaxWidth()) { Text(t("استثناء من توفير البطارية", "Ignore battery optimization")) }
        Button({ Prefs.save(ctx, lang, patient, phone, key, true); done() }, Modifier.fillMaxWidth()) {
            Text(if (first) t("ابدأ", "Start") else t("حفظ", "Save"))
        }
    }
}

enum class St { UPCOMING, TAKEN, MISSED }
data class Row(val med: Medicine, val at: Long, val st: St)

@Composable
fun Home(onAdd: () -> Unit, onEdit: (Long) -> Unit, onNav: (String) -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { DB.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val meds by dao.medicines().collectAsState(emptyList())
    val logs by dao.logs().collectAsState(emptyList())
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val today = Calendar.getInstance()
    val rows = meds.flatMap { m ->
        if (!Scheduler.occursOn(m, today)) emptyList() else Scheduler.timesOf(m).map { (h, mi) ->
            val at = (today.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, mi); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
            val s = logs.find { it.medId == m.id && it.scheduledAt == at }?.status
            Row(m, at, when { s == "TAKEN" -> St.TAKEN; s == "MISSED" -> St.MISSED; s == "PENDING" -> St.UPCOMING; at > now -> St.UPCOMING; else -> St.MISSED })
        }
    }.sortedBy { it.at }
    val next = Scheduler.nextOverall(meds, now)

    Scaffold(floatingActionButton = { ExtendedFloatingActionButton(onClick = onAdd) { Text(t("+ إضافة دواء", "+ Add medicine")) } }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ onNav("history") }) { Text(t("السجل", "History")) }
                    OutlinedButton({ onNav("settings") }) { Text(t("الإعدادات", "Settings")) }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = BLUE)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(t("الجرعة القادمة", "Next dose"), color = Color.White)
                        if (next == null) Text(t("لا توجد جرعات قادمة", "No upcoming doses"), color = Color.White, fontSize = 20.sp)
                        else {
                            val s = ((next.first - now) / 1000).coerceAtLeast(0)
                            Text("${next.second.name} — ${next.second.dose}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60), color = Color.White, fontSize = 36.sp)
                        }
                    }
                }
            }
            item { Text(t("جرعات اليوم", "Today's doses"), fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            items(rows) { r ->
                val (label, color) = when (r.st) {
                    St.UPCOMING -> t("قادمة", "Upcoming") to BLUE
                    St.TAKEN -> t("تم تناولها", "Taken") to GREEN
                    St.MISSED -> t("فائتة", "Missed") to RED
                }
                Card { Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("${r.med.name} — ${r.med.dose}", fontWeight = FontWeight.Bold); Text(fmt(ctx, r.at)) }
                    Text(label, color = Color.White, modifier = Modifier.background(color).padding(horizontal = 10.dp, vertical = 4.dp))
                } }
            }
            item { Text(t("أدويتي", "My medicines"), fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            items(meds) { m ->
                Card { Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(m.name, fontWeight = FontWeight.Bold); Text("${m.dose} • ${m.times}") }
                    TextButton({ onEdit(m.id) }) { Text(t("تعديل", "Edit")) }
                    TextButton({ scope.launch(Dispatchers.IO) { Scheduler.cancel(ctx, m); dao.deleteMedicine(m.id) } }) { Text(t("حذف", "Delete"), color = RED) }
                } }
            }
            item { Spacer(Modifier.height(80.dp)) }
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
    // AI schedule assistant: detect another medicine within 10 minutes and suggest +15 min.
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (editId == 0L) t("إضافة دواء", "Add medicine") else t("تعديل دواء", "Edit medicine"), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(name, { name = it }, label = { Text(t("اسم الدواء", "Medicine name")) }, modifier = Modifier.fillMaxWidth())
        val sg = SUGGESTIONS.filter { name.isNotBlank() && it.contains(name, true) && !it.equals(name, true) }
        if (sg.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(sg) { AssistChip({ name = it }, { Text(it) }) } }
        OutlinedTextField(dose, { dose = it }, label = { Text(t("الجرعة (1 قرص، 5 مل...)", "Dose (1 tablet, 5 ml...)")) }, modifier = Modifier.fillMaxWidth())
        Text(t("المواعيد", "Times"), fontWeight = FontWeight.Bold)
        times.forEachIndexed { i, tm ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (hh, mm) = tm.split(":").map { it.toInt() }
                Text(fmt(ctx, Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hh); set(Calendar.MINUTE, mm) }.timeInMillis), fontSize = 20.sp, modifier = Modifier.weight(1f))
                TextButton({ TimePickerDialog(ctx, { _, h, m -> times[i] = "%02d:%02d".format(h, m) }, hh, mm, DateFormat.is24HourFormat(ctx)).show() }) { Text(t("تغيير", "Change")) }
                if (times.size > 1) TextButton({ times.removeAt(i) }) { Text(t("إزالة", "Remove"), color = RED) }
            }
        }
        OutlinedButton({ TimePickerDialog(ctx, { _, h, m -> times.add("%02d:%02d".format(h, m)) }, 12, 0, DateFormat.is24HourFormat(ctx)).show() }) { Text(t("+ موعد آخر", "+ Another time")) }
        Text(t("الأيام", "Days"), fontWeight = FontWeight.Bold)
        val names = if (L.lang == "ar") listOf("ح", "ن", "ث", "ر", "خ", "ج", "س") else listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            names.forEachIndexed { i, n -> FilterChip(((mask shr i) and 1) == 1, { mask = mask xor (1 shl i) }, { Text(n) }) }
        }
        OutlinedTextField(daysTxt, { daysTxt = it.filter(Char::isDigit) }, label = { Text(t("عدد الأيام (فارغ = مستمر)", "Number of days (empty = ongoing)")) }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ tryAdd() }, enabled = name.isNotBlank() && dose.isNotBlank() && mask != 0) { Text(t("حفظ", "Save")) }
            OutlinedButton(back) { Text(t("إلغاء", "Cancel")) }
        }
    }
    dialog?.let { (msg, sugg) ->
        AlertDialog(onDismissRequest = { dialog = null },
            title = { Text(t("تداخل في المواعيد", "Schedule overlap")) },
            text = { Text(msg + t("نقترح: ", "Suggested: ") + sugg.joinToString()) },
            confirmButton = { TextButton({ dialog = null; save(sugg) }) { Text(t("استخدم الاقتراح", "Use suggestion")) } },
            dismissButton = { TextButton({ dialog = null; save(times.toList()) }) { Text(t("أبقِ كما هو", "Keep mine")) } })
    }
}

@Composable
fun History(back: () -> Unit) {
    val ctx = LocalContext.current
    val logs by remember { DB.get(ctx).dao().logs() }.collectAsState(emptyList())
    val now = System.currentTimeMillis()
    fun rate(days: Int): Int? {
        val l = logs.filter { it.scheduledAt >= now - days * 86400000L && it.status != "PENDING" }
        return if (l.isEmpty()) null else l.count { it.status == "TAKEN" } * 100 / l.size
    }
    val df = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
    fun label(s: String) = when (s) { "TAKEN" -> t("تم", "Taken"); "MISSED" -> t("فائتة", "Missed"); else -> t("قيد الانتظار", "Pending") }
    LazyColumn(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(t("السجل والالتزام", "History & compliance"), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        item {
            for ((title, d) in listOf(t("آخر 7 أيام", "Last 7 days") to 7, t("آخر 30 يوم", "Last 30 days") to 30)) {
                val r = rate(d)
                Text("$title: ${r?.let { "$it%" } ?: "—"}")
                LinearProgressIndicator(progress = { (r ?: 0) / 100f }, modifier = Modifier.fillMaxWidth().height(10.dp))
                Spacer(Modifier.height(8.dp))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({
                    val body = logs.joinToString("\n") { "${df.format(Date(it.scheduledAt))} | ${it.medName} ${it.dose} | ${label(it.status)}" }
                    val rep = "${t("تقرير الالتزام الدوائي", "Medication compliance report")} — ${Prefs.patient(ctx)}\n7d: ${rate(7) ?: "—"}%  30d: ${rate(30) ?: "—"}%\n\n$body"
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, rep), null))
                }) { Text(t("مشاركة مع الطبيب", "Share with doctor")) }
                OutlinedButton(back) { Text(t("رجوع", "Back")) }
            }
        }
        items(logs) { l ->
            Card { Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text("${l.medName} — ${l.dose}", fontWeight = FontWeight.Bold)
                Text("${t("الموعد", "Scheduled")}: ${df.format(Date(l.scheduledAt))}")
                if (l.confirmedAt > 0) Text("${t("التأكيد", "Confirmed")}: ${df.format(Date(l.confirmedAt))}")
                Text(label(l.status), color = when (l.status) { "TAKEN" -> GREEN; "MISSED" -> RED; else -> BLUE })
            } }
        }
    }
}
