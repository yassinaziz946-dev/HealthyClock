package com.healthyclock.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.healthyclock.data.DB
import com.healthyclock.data.Medicine
import kotlinx.coroutines.flow.first
import java.util.Calendar

object Scheduler {
    fun timesOf(m: Medicine): List<Pair<Int, Int>> =
        m.times.split(",").filter { it.contains(":") }.map { val p = it.trim().split(":"); p[0].toInt() to p[1].toInt() }

    fun occursOn(m: Medicine, c: Calendar): Boolean {
        val bit = c.get(Calendar.DAY_OF_WEEK) - 1
        if (((m.daysMask shr bit) and 1) == 0) return false
        if (m.endDate > 0 && c.timeInMillis > m.endDate) return false
        return true
    }

    fun nextTrigger(m: Medicine, after: Long, h: Int, mi: Int): Long? {
        for (d in 0..8) {
            val c = Calendar.getInstance().apply {
                timeInMillis = after; add(Calendar.DAY_OF_YEAR, d)
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, mi); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (c.timeInMillis > after && occursOn(m, c)) return c.timeInMillis
        }
        return null
    }

    fun nextOverall(meds: List<Medicine>, now: Long): Pair<Long, Medicine>? =
        meds.flatMap { m -> timesOf(m).mapNotNull { (h, mi) -> nextTrigger(m, now, h, mi)?.let { it to m } } }
            .minByOrNull { it.first }

    private fun pi(ctx: Context, code: Int, med: Long, idx: Int, at: Long): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java).putExtra("med", med).putExtra("idx", idx).putExtra("at", at)
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun setAt(ctx: Context, med: Long, idx: Int, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val p = pi(ctx, (med * 100 + idx).toInt(), med, idx, at)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms())
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
    }

    fun schedule(ctx: Context, m: Medicine) {
        timesOf(m).forEachIndexed { idx, (h, mi) ->
            nextTrigger(m, System.currentTimeMillis(), h, mi)?.let { setAt(ctx, m.id, idx, it) }
        }
    }

    fun cancel(ctx: Context, m: Medicine) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        for (idx in 0 until 24) am.cancel(pi(ctx, (m.id * 100 + idx).toInt(), m.id, idx, 0))
    }

    suspend fun rescheduleAll(ctx: Context) {
        DB.get(ctx).dao().medicines().first().forEach { schedule(ctx, it) }
    }
}
