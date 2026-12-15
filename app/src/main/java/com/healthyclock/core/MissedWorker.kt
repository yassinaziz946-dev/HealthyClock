package com.healthyclock.core

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Sends the caregiver alert through CallMeBot's WhatsApp API (caregiver must activate it once to get an API key). */
class MissedWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val phone = Prefs.phone(ctx).filter { it.isDigit() }
        val key = Prefs.apiKey(ctx)
        if (phone.isBlank() || key.isBlank()) return@withContext Result.failure()
        val name = inputData.getString("name") ?: ""
        val dose = inputData.getString("dose") ?: ""
        val time = inputData.getString("time") ?: ""
        val who = Prefs.patient(ctx)
        val text = if (Prefs.lang(ctx) == "ar")
            "تنبيه: $who لم يتناول دواء $name ($dose) في موعده الساعة $time."
        else "Alert: $who did not take $name ($dose) scheduled at $time."
        try {
            val url = "https://api.callmebot.com/whatsapp.php?phone=" + URLEncoder.encode("+$phone", "UTF-8") +
                "&text=" + URLEncoder.encode(text, "UTF-8") + "&apikey=" + URLEncoder.encode(key, "UTF-8")
            val con = URL(url).openConnection() as HttpURLConnection
            con.connectTimeout = 15000; con.readTimeout = 15000
            val ok = con.responseCode in 200..299
            con.disconnect()
            if (ok) Result.success() else if (runAttemptCount < 5) Result.retry() else Result.failure()
        } catch (e: Exception) { if (runAttemptCount < 5) Result.retry() else Result.failure() }
    }
}
