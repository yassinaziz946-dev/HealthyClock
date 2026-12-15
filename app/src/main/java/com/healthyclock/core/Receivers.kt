package com.healthyclock.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.healthyclock.data.DB
import com.healthyclock.data.DoseLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = DB.get(ctx).dao()
                var logId = i.getLongExtra("log", 0L)
                if (logId == 0L) {
                    val medId = i.getLongExtra("med", 0L)
                    val idx = i.getIntExtra("idx", 0)
                    val at = i.getLongExtra("at", 0L)
                    val m = dao.medicine(medId) ?: return@launch
                    // schedule the next occurrence of this alarm slot
                    Scheduler.timesOf(m).getOrNull(idx)?.let { (h, mi) ->
                        Scheduler.nextTrigger(m, at, h, mi)?.let { Scheduler.setAt(ctx, medId, idx, it) }
                    }
                    logId = dao.logAt(medId, at)?.id
                        ?: dao.insertLog(DoseLog(medId = medId, medName = m.name, dose = m.dose, scheduledAt = at))
                }
                ContextCompat.startForegroundService(ctx, Intent(ctx, AlarmService::class.java).putExtra("log", logId))
            } finally { pending.finish() }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { Scheduler.rescheduleAll(ctx) } finally { pending.finish() }
        }
    }
}
