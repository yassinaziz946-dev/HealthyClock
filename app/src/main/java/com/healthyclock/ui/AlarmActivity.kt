package com.healthyclock.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthyclock.core.AlarmService
import com.healthyclock.core.Prefs
import com.healthyclock.data.DB
import com.healthyclock.data.DoseLog

class AlarmActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        L.lang = Prefs.lang(this)
        val logId = intent.getLongExtra("log", 0L)
        setContent {
            MaterialTheme {
                var log by remember { mutableStateOf<DoseLog?>(null) }
                LaunchedEffect(logId) { log = DB.get(this@AlarmActivity).dao().log(logId) }
                fun act(a: String) {
                    startService(Intent(this, AlarmService::class.java).setAction(a).putExtra("log", logId))
                    finish()
                }
                Surface(Modifier.fillMaxSize(), color = Color(0xFF0D47A1)) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(t("حان موعد الدواء", "Time for your medicine"), color = Color.White, fontSize = 26.sp)
                        Spacer(Modifier.height(16.dp))
                        Text(log?.medName ?: "", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(log?.dose ?: "", color = Color.White, fontSize = 30.sp)
                        Spacer(Modifier.height(48.dp))
                        Button({ act("TAKEN") }, Modifier.fillMaxWidth().height(90.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))) {
                            Text(t("تم أخذ الدواء / إيقاف الإنذار", "Taken / Stop alarm"), fontSize = 22.sp)
                        }
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton({ act("SNOOZE") }, Modifier.fillMaxWidth().height(64.dp)) {
                            Text(t("غفوة 5 دقائق", "Snooze 5 min"), fontSize = 18.sp, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
