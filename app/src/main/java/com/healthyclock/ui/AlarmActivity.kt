package com.healthyclock.ui

import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthyclock.core.AlarmService
import com.healthyclock.core.Prefs
import com.healthyclock.data.DB
import com.healthyclock.data.DoseLog
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.UUID

class AlarmActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var pendingSpeakMedName: String? = null
    private var onSpeakDoneCallback: (() -> Unit)? = null
    private var isFinishingAlarm = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        L.lang = Prefs.lang(this)
        val logId = intent.getLongExtra("log", 0L)
        tts = TextToSpeech(this, this)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = GOLD, onPrimary = Color(0xFF050505))) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (L.lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    var log by remember { mutableStateOf<DoseLog?>(null) }
                    LaunchedEffect(logId) {
                        log = DB.get(this@AlarmActivity).dao().log(logId)
                    }

                    fun stopAlarmSoundOnly() {
                        try {
                            mediaPlayer?.let {
                                if (it.isPlaying) it.stop()
                                it.reset()
                                it.release()
                            }
                        } catch (_: Exception) {
                        } finally {
                            mediaPlayer = null
                        }
                    }

                    fun startAlarmSound() {
                        if (isFinishingAlarm) return
                        stopAlarmSoundOnly()
                        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                        if (uri != null) {
                            try {
                                mediaPlayer = MediaPlayer().apply {
                                    setAudioAttributes(
                                        AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_ALARM)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                            .build()
                                    )
                                    setDataSource(this@AlarmActivity, uri)
                                    isLooping = true
                                    prepare()
                                    start()
                                }
                            } catch (_: Exception) {
                            }
                        }
                    }

                    fun speakMedicineName(medName: String, onFinished: () -> Unit) {
                        if (isFinishingAlarm) return
                        val spoken = if (medName.isNotBlank()) {
                            t("حان موعد دواء $medName", "Time for $medName")
                        } else {
                            t("حان موعد الدواء", "Time for your medicine")
                        }
                        onSpeakDoneCallback = onFinished
                        if (ttsReady && tts != null) {
                            val targetLocale = if (L.lang == "ar") Locale("ar") else Locale.ENGLISH
                            val res = tts?.setLanguage(targetLocale)
                            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                                tts?.language = Locale.getDefault()
                            }
                            val params = Bundle().apply {
                                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                            }
                            val utteranceId = UUID.randomUUID().toString()
                            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(id: String?) {}
                                override fun onDone(id: String?) {
                                    if (id == utteranceId && !isFinishingAlarm) {
                                        runOnUiThread { onSpeakDoneCallback?.invoke() }
                                    }
                                }
                                @Deprecated("Deprecated in Java")
                                override fun onError(id: String?) {
                                    if (id == utteranceId && !isFinishingAlarm) {
                                        runOnUiThread { onSpeakDoneCallback?.invoke() }
                                    }
                                }
                            })
                            tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                        } else {
                            pendingSpeakMedName = medName
                        }
                    }

                    val medNameKey = log?.medName.orEmpty()
                    LaunchedEffect(medNameKey) {
                        if (isFinishingAlarm) return@LaunchedEffect
                        // 1) نطق اسم الدواء أولاً قبل تشغيل المنبه
                        stopAlarmSoundOnly()
                        speakMedicineName(medNameKey) {
                            startAlarmSound()
                        }

                        // احتياطي: لو تأخر TTS عن البدء خلال 3 ثوانٍ يبدأ المنبه ثم يستمر كل 30 ثانية
                        delay(3000L)
                        if (!isFinishingAlarm && mediaPlayer == null && pendingSpeakMedName == null) {
                            startAlarmSound()
                        }

                        // 2) كل 30 ثانية: إيقاف المنبه مؤقتاً، نطق اسم الدواء، ثم إعادة تشغيل المنبه
                        while (!isFinishingAlarm) {
                            delay(30_000L)
                            if (isFinishingAlarm) break
                            stopAlarmSoundOnly()
                            speakMedicineName(medNameKey) {
                                startAlarmSound()
                            }
                        }
                    }

                    DisposableEffect(Unit) {
                        onDispose {
                            isFinishingAlarm = true
                            onSpeakDoneCallback = null
                            pendingSpeakMedName = null
                            stopAlarmSoundOnly()
                            tts?.stop()
                            tts?.shutdown()
                            tts = null
                        }
                    }

                    fun act(a: String) {
                        isFinishingAlarm = true
                        onSpeakDoneCallback = null
                        pendingSpeakMedName = null
                        stopAlarmSoundOnly()
                        tts?.stop()
                        startService(Intent(this, AlarmService::class.java).setAction(a).putExtra("log", logId))
                        finish()
                    }

                    Surface(Modifier.fillMaxSize(), color = BG_LIGHT) {
                        Column(
                            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                "HealthClock 🕒",
                                color = GOLD,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(Modifier.height(10.dp))

                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = GOLD_SOFT,
                                contentColor = GOLD_LIGHT,
                                border = BorderStroke(1.dp, GOLD.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    t("🚨 حان موعد الدواء", "🚨 Time for your medicine"),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(Modifier.height(18.dp))

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = SURFACE_CARD),
                                border = BorderStroke(1.dp, GOLD.copy(alpha = 0.55f)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                            ) {
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                                    Box(
                                        Modifier
                                            .width(4.dp)
                                            .fillMaxHeight()
                                            .background(GOLD)
                                    )
                                    Column(
                                        Modifier.weight(1f).padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            log?.medName ?: "",
                                            color = GOLD_LIGHT,
                                            fontSize = 36.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center
                                        )
                                        if (!log?.dose.isNullOrBlank()) {
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                log?.dose ?: "",
                                                color = TEXT_MUTED,
                                                fontSize = 22.sp,
                                                fontWeight = FontWeight.Medium,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(34.dp))

                            Button(
                                onClick = { act("TAKEN") },
                                modifier = Modifier.fillMaxWidth().height(74.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GREEN,
                                    contentColor = Color(0xFF050505)
                                )
                            ) {
                                Text(
                                    t("تم أخذ الدواء / إيقاف الإنذار ✓", "Taken / Stop alarm ✓"),
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(Modifier.height(14.dp))

                            OutlinedButton(
                                onClick = { act("SNOOZE") },
                                modifier = Modifier.fillMaxWidth().height(58.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.5.dp, GOLD)
                            ) {
                                Text(
                                    t("غفوة 5 دقائق", "Snooze 5 min"),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GOLD_LIGHT
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS && !isFinishingAlarm) {
            ttsReady = true
            pendingSpeakMedName?.let { med ->
                pendingSpeakMedName = null
                val spoken = if (med.isNotBlank()) {
                    t("حان موعد دواء $med", "Time for $med")
                } else {
                    t("حان موعد الدواء", "Time for your medicine")
                }
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                }
                val utteranceId = UUID.randomUUID().toString()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == utteranceId && !isFinishingAlarm) {
                            runOnUiThread { onSpeakDoneCallback?.invoke() }
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId && !isFinishingAlarm) {
                            runOnUiThread { onSpeakDoneCallback?.invoke() }
                        }
                    }
                })
                tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            }
        }
    }

    override fun onDestroy() {
        isFinishingAlarm = true
        onSpeakDoneCallback = null
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}
