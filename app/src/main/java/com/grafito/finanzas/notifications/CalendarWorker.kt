package com.grafito.finanzas.notifications

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.room.withTransaction
import androidx.work.*
import com.grafito.finanzas.MainActivity
import com.grafito.finanzas.R
import com.grafito.finanzas.data.*
import com.grafito.finanzas.model.Money
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CalendarWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        deliver(applicationContext, LocalDateTime.now())
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.retry()
    }

    companion object {
        const val CHANNEL = "franca_calendar"
        const val OPEN = "com.grafito.finanzas.CALENDAR"
        private val lock = Mutex()

        fun schedule(context: Context, enabled: Boolean) {
            val manager = WorkManager.getInstance(context)
            if (!enabled) {
                manager.cancelUniqueWork(CHANNEL)
                if (context.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE).all.isEmpty()) return
            } else manager.enqueueUniquePeriodicWork(CHANNEL, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CalendarWorker>(15, TimeUnit.MINUTES).build())
            manager.enqueueUniqueWork("calendar_refresh", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<CalendarWorker>().build())
        }

        @SuppressLint("MissingPermission")
        suspend fun deliver(context: Context, now: LocalDateTime) = lock.withLock {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return@withLock
            val db = FinanceDatabase.get(context)
            val day = now.toLocalDate().toEpochDay()
            val due = db.withTransaction {
                val rules = db.dao().allEvents()
                if (rules.none { it.lead >= 0 }) emptyList() else
                    occurrences(rules, db.dao().calendarEntries(rules).associateBy { it.id }, day - 1, day + rules.maxOf { it.lead }, db.dao().allGoals())
            }
            val seen = context.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE)
            val active = mutableSetOf<String>()
            val locked = UserPreferences(context).appLockEnabled.first()
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Calendario financiero", NotificationManager.IMPORTANCE_DEFAULT))
            for (item in due) {
                val event = item.event
                if (item.left == 0L || event.lead < 0) continue
                val trigger = event.day - event.lead
                if (trigger > day || (trigger == day && event.minute > now.hour * 60 + now.minute)) continue
                val key = "${event.id}/${event.day}/${event.lead}/${event.minute}"
                active.add(key)
                if (seen.contains(key)) continue
                fun open(mode: String): PendingIntent {
                    val intent = Intent(context, MainActivity::class.java).setAction(OPEN)
                        .setData("franca://calendar/${event.id}/$mode".toUri())
                        .putExtra("target", event.id).putExtra("date", event.day).putExtra("mode", mode)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                }
                val whenDue = when (val days = event.day - day) {
                    -1L -> "Vencido ayer"
                    0L -> "Hoy"
                    1L -> "Mañana"
                    else -> "En $days días"
                }
                val notification = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_franca_notification)
                    .setContentTitle(if (locked) "Calendario financiero" else "$whenDue · ${event.title}")
                    .setContentText(if (locked) "Abre Franca para revisar tu aviso" else "Pendiente · ${Money.format(item.left)}")
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setContentIntent(open("detail")).setAutoCancel(true)
                    .addAction(0, if (event.income) "Cobrar" else "Pagar", open("payment"))
                    .addAction(0, "Posponer", open("postpone"))
                    .addAction(0, "Editar", open("detail")).build()
                PrivateNotices.post(context, key, 6120, notification)
                seen.edit { putBoolean(key, true) }
            }
            for (key in seen.all.keys - active) {
                manager.cancel(key, 6120)
                seen.edit { remove(key) }
            }
        }
    }
}
