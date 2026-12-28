package com.grafito.finanzas.notifications

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import androidx.work.*
import com.grafito.finanzas.MainActivity
import com.grafito.finanzas.R
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.model.DailySchedule
import com.grafito.finanzas.model.DailySummary
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.weekStart
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class DailySummaryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            val now = ZonedDateTime.now()
            val target = LocalDate.ofEpochDay(inputData.getLong(DAY, now.toLocalDate().toEpochDay()))
            val weekly = inputData.getBoolean(WEEKLY, false)
            val schedule = UserPreferences(applicationContext).summarySchedule(weekly).first()
            if (schedule.enabled) {
                // Queue the next local evening before publishing, even when notifications are muted.
                withContext(Dispatchers.IO) { enqueue(applicationContext, schedule, now).result.get() }
                if (schedule.minute == inputData.getInt(MINUTE, -1)) {
                    if (now.isBefore(target.atTime(schedule.time).atZone(now.zone))) return Result.retry()
                    deliver(applicationContext, target, now, weekly)
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    internal companion object {
        const val TAG = "franca_daily_summary"
        const val OPEN = "com.grafito.finanzas.OPEN_DAILY_SUMMARY"
        const val DAY = "summaryDay"
        const val MINUTE = "summaryMinute"
        const val ID = 4208
        const val WEEK_ID = 4209
        const val WEEKLY = "weekly"
        const val WEEK_TAG = "franca_weekly_summary"
        fun tag(weekly: Boolean) = if (weekly) WEEK_TAG else TAG
        fun id(weekly: Boolean) = if (weekly) WEEK_ID else ID
        fun heading(weekly: Boolean) = if (weekly) "Resumen semanal" else "Resumen diario"
        fun rangeLabel(start: LocalDate, end: LocalDate): String {
            val format = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es-PE"))
            return "${start.format(format)} – ${end.format(format)}"
        }
        private val delivery = Mutex()
        val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-PE"))

        fun schedule(context: Context, value: DailySchedule) {
            if (value.enabled) enqueue(context, value, ZonedDateTime.now())
            else {
                WorkManager.getInstance(context).cancelAllWorkByTag(tag(value.weekly))
                context.getSystemService(NotificationManager::class.java).cancel(id(value.weekly))
            }
        }

        private fun enqueue(context: Context, value: DailySchedule, now: ZonedDateTime): Operation {
            val next = value.next(now)
            val tag = tag(value.weekly)
            val request = OneTimeWorkRequestBuilder<DailySummaryWorker>()
                .addTag(tag)
                .setInitialDelay(next.toInstant().toEpochMilli() - now.toInstant().toEpochMilli(), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(DAY to next.toLocalDate().toEpochDay(), MINUTE to value.minute, WEEKLY to value.weekly))
                .build()
            return WorkManager.getInstance(context).enqueueUniqueWork("$tag-${next.toEpochSecond()}",
                ExistingWorkPolicy.KEEP, request)
        }

        suspend fun load(context: Context, day: LocalDate, now: ZonedDateTime, endDay: LocalDate = day): DailySummary {
            val start = day.atStartOfDay(now.zone).toInstant().toEpochMilli()
            val end = endDay.plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli() - 1
            val db = FinanceDatabase.get(context)
            return db.withTransaction {
                val dao = db.dao()
                val opening = dao.allAccounts().sumOf { it.openingBalanceCents } + dao.netBefore(start)
                DailySummary.calculate(opening, dao.dailyEntries(start, minOf(end, now.toInstant().toEpochMilli())),
                    dao.allCategories().associate { it.id to it.name })
            }
        }

        @SuppressLint("MissingPermission")
        suspend fun deliver(context: Context, day: LocalDate, now: ZonedDateTime, weekly: Boolean = false) = delivery.withLock {
            val prefs = UserPreferences(context)
            val setting = prefs.summarySchedule(weekly).first()
            if (!setting.due(day, now) || (prefs.lastSummaryDay(weekly) ?: Long.MIN_VALUE) >= day.toEpochDay()) return@withLock
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return@withLock
            val tag = tag(weekly)
            val id = id(weekly)
            manager.createNotificationChannel(NotificationChannel(tag, heading(weekly), NotificationManager.IMPORTANCE_DEFAULT))
            if (manager.getNotificationChannel(tag)?.importance == NotificationManager.IMPORTANCE_NONE) return@withLock
            val start = if (weekly) day.weekStart() else day
            val summary = load(context, start, setting.cutoff(day, now), day)
            val locked = prefs.appLockEnabled.first()
            val title = if (weekly) "Resumen semanal · ${rangeLabel(start, day)}" else "Resumen · ${day.format(dateFormat)}"
            val privateText = "Abre Franca para ver tu ${heading(weekly).lowercase()}"
            val firstLine = if (summary.count == 0) "Sin ingresos ni gastos" else
                "Ingresos ${Money.format(summary.income)} · Gastos ${Money.format(summary.expenses)}"
            val goals = if (locked) emptyList() else FinanceDatabase.get(context).dao().allGoals()
            val details = if (locked) privateText else buildString {
                appendLine(firstLine)
                appendLine("${if (weekly) "Balance semanal" else "Balance del día"} · ${Money.format(summary.net)}")
                append("Saldo total · ${Money.format(summary.total)}")
                if (goals.isNotEmpty()) append("\nReservado hoy · ${Money.format(goals.sumOf { it.reserved })}")
                if (!weekly) goals.firstOrNull { it.reminder && !it.paused && !it.archived && it.saved < it.target }?.let {
                    append("\nRecuerda tu aporte para ${it.name}")
                }
                summary.leadingCategory?.let { append("\n$it · ${Money.format(summary.leadingAmount)}") }
            }
            val intent = Intent(context, MainActivity::class.java).setAction(OPEN)
                .putExtra(MINUTE, setting.minute).putExtra(WEEKLY, weekly).putExtra(DAY, day.toEpochDay()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val open = PendingIntent.getActivity(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notice = NotificationCompat.Builder(context, tag)
                .setSmallIcon(R.drawable.ic_franca_notification)
                .setColor(ContextCompat.getColor(context, R.color.franca_brand_blue))
                .setContentTitle(title).setContentText(if (locked) privateText else firstLine)
                .setStyle(NotificationCompat.BigTextStyle().bigText(details))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(NotificationCompat.Builder(context, tag)
                    .setSmallIcon(R.drawable.ic_franca_notification).setContentTitle(heading(weekly))
                    .setContentText(privateText).build())
                .setContentIntent(open).setAutoCancel(true)
                .setTimeoutAfter(TimeUnit.HOURS.toMillis(23)).build()
            if (prefs.summarySchedule(weekly).first() != setting) return@withLock
            PrivateNotices.post(context, null, id, notice, alreadyPrivate = locked)
            prefs.markSummaryDay(day.toEpochDay(), weekly)
        }
    }
}
