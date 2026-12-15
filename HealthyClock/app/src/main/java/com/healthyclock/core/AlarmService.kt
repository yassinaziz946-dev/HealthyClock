package com.healthyclock.core

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.*
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.work.*
import com.healthyclock.data.DB
import com.healthyclock.ui.AlarmActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private val h = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.IO)
    private var logId = 0L
    private var speakText = ""
    private val timeout = Runnable { markMissed() }
    private val repeat = object : Runnable { override fun run() { speak(); h.postDelayed(this, 15000) } }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        when (i?.action) {
            "TAKEN" -> { logId = i.getLongExtra("log", logId); finishWith("TAKEN"); return START_NOT_STICKY }
            "SNOOZE" -> { logId = i.getLongExtra("log", logId); snooze(); return START_NOT_STICKY }
        }
        logId = i?.getLongExtra("log", 0L) ?: 0L
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, 1, notification("Healthy Clock"), type)
        scope.launch {
            val l = DB.get(this@AlarmService).dao().log(logId) ?: run { h.post { stopSelf() }; return@launch }
            val ar = Prefs.lang(this@AlarmService) == "ar"
            speakText = if (ar) "حان الآن موعد دواء ${l.medName}، ${l.dose}" else "It is time to take ${l.medName}, ${l.dose}"
            h.post { startAlarm(l.medName) }
        }
        return START_NOT_STICKY
    }

    private fun notification(title: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("alarm", "Medicine alarm", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        val pi = PendingIntent.getActivity(this, 1,
            Intent(this, AlarmActivity::class.java).putExtra("log", logId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "alarm").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(pi, true).setContentIntent(pi).setOngoing(true).build()
    }

    private fun startAlarm(name: String) {
        getSystemService(NotificationManager::class.java).notify(1, notification(name))
        try {
            startActivity(Intent(this, AlarmActivity::class.java).putExtra("log", logId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
        stopAlarm()
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(this@AlarmService, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                isLooping = true; prepare(); start()
            }
        } catch (_: Exception) { }
        getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale(Prefs.lang(this))
                h.postDelayed(repeat, 1500)
            }
        }
        h.postDelayed(timeout, 5 * 60 * 1000L)
    }

    private fun speak() { tts?.speak(speakText, TextToSpeech.QUEUE_FLUSH, null, "hc") }

    private fun stopAlarm() {
        h.removeCallbacks(timeout); h.removeCallbacks(repeat)
        try { player?.stop(); player?.release() } catch (_: Exception) { }
        player = null
        tts?.stop(); tts?.shutdown(); tts = null
        getSystemService(Vibrator::class.java).cancel()
    }

    private fun finishWith(status: String) {
        stopAlarm()
        scope.launch { DB.get(this@AlarmService).dao().setStatus(logId, status, System.currentTimeMillis()) }
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    private fun snooze() {
        stopAlarm()
        val p = PendingIntent.getBroadcast(this, (900000000L + logId % 1000000).toInt(),
            Intent(this, AlarmReceiver::class.java).putExtra("log", logId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        getSystemService(AlarmManager::class.java)
            .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 5 * 60 * 1000L, p)
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    private fun markMissed() {
        stopAlarm()
        val ctx = applicationContext
        scope.launch {
            val dao = DB.get(ctx).dao()
            dao.setStatus(logId, "MISSED", 0)
            dao.log(logId)?.let { l ->
                val time = android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(l.scheduledAt))
                WorkManager.getInstance(ctx).enqueue(
                    OneTimeWorkRequestBuilder<MissedWorker>()
                        .setInputData(workDataOf("name" to l.medName, "dose" to l.dose, "time" to time))
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS).build()
                )
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    override fun onDestroy() { stopAlarm(); super.onDestroy() }
}
