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
            val schedule = UserPreferences(applicationContext).dailySummary.first()
            if (schedule.enabled) {
                // Queue the next local evening before publishing, even when notifications are muted.
                withContext(Dispatchers.IO) { enqueue(applicationContext, schedule, now).result.get() }
                if (schedule.minute == inputData.getInt(MINUTE, -1)) {
                    if (now.isBefore(target.atTime(schedule.time).atZone(now.zone))) return Result.retry()
                    deliver(applicationContext, target, now)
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
        private val delivery = Mutex()
        val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-PE"))

        fun schedule(context: Context, value: DailySchedule) {
            if (value.enabled) enqueue(context, value, ZonedDateTime.now())
            else {
                WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
                context.getSystemService(NotificationManager::class.java).cancel(ID)
            }
        }

        private fun enqueue(context: Context, value: DailySchedule, now: ZonedDateTime): Operation {
            val next = value.next(now)
            val request = OneTimeWorkRequestBuilder<DailySummaryWorker>()
                .addTag(TAG)
                .setInitialDelay(next.toInstant().toEpochMilli() - now.toInstant().toEpochMilli(), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(DAY to next.toLocalDate().toEpochDay(), MINUTE to value.minute))
                .build()
            return WorkManager.getInstance(context).enqueueUniqueWork("$TAG-${next.toEpochSecond()}",
                ExistingWorkPolicy.KEEP, request)
        }

        suspend fun load(context: Context, day: LocalDate, now: ZonedDateTime): DailySummary {
            val start = day.atStartOfDay(now.zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli() - 1
            val db = FinanceDatabase.get(context)
            return db.withTransaction {
                val dao = db.dao()
                val opening = dao.allAccounts().sumOf { it.openingBalanceCents } + dao.netBefore(start)
                DailySummary.calculate(opening, dao.dailyEntries(start, minOf(end, now.toInstant().toEpochMilli())),
                    dao.allCategories().associate { it.id to it.name })
            }
        }

        @SuppressLint("MissingPermission")
        suspend fun deliver(context: Context, day: LocalDate, now: ZonedDateTime) = delivery.withLock {
            val prefs = UserPreferences(context)
            val setting = prefs.dailySummary.first()
            if (!setting.due(day, now) || (prefs.lastSummaryDay() ?: Long.MIN_VALUE) >= day.toEpochDay()) return@withLock
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return@withLock
            manager.createNotificationChannel(NotificationChannel(TAG, "Resumen diario", NotificationManager.IMPORTANCE_DEFAULT))
            if (manager.getNotificationChannel(TAG)?.importance == NotificationManager.IMPORTANCE_NONE) return@withLock
            val summary = load(context, day, now)
            val locked = prefs.appLockEnabled.first()
            val title = "Resumen · ${day.format(dateFormat)}"
            val privateText = "Abre Franca para ver tu resumen diario"
            val firstLine = if (summary.count == 0) "Sin ingresos ni gastos" else
                "Ingresos ${Money.format(summary.income)} · Gastos ${Money.format(summary.expenses)}"
            val details = if (locked) privateText else buildString {
                appendLine(firstLine)
                appendLine("Balance del día · ${Money.format(summary.net)}")
                append("Saldo total · ${Money.format(summary.total)}")
                summary.leadingCategory?.let { append("\n$it · ${Money.format(summary.leadingAmount)}") }
            }
            val intent = Intent(context, MainActivity::class.java).setAction(OPEN)
                .putExtra(DAY, day.toEpochDay()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val open = PendingIntent.getActivity(context, ID, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notice = NotificationCompat.Builder(context, TAG)
                .setSmallIcon(R.drawable.ic_franca_notification)
                .setColor(ContextCompat.getColor(context, R.color.franca_brand_blue))
                .setContentTitle(title).setContentText(if (locked) privateText else firstLine)
                .setStyle(NotificationCompat.BigTextStyle().bigText(details))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(NotificationCompat.Builder(context, TAG)
                    .setSmallIcon(R.drawable.ic_franca_notification).setContentTitle("Resumen diario")
                    .setContentText(privateText).build())
                .setContentIntent(open).setAutoCancel(true)
                .setTimeoutAfter(TimeUnit.HOURS.toMillis(23)).build()
            if (prefs.dailySummary.first() != setting) return@withLock
            manager.notify(ID, notice)
            prefs.markSummaryDay(day.toEpochDay())
        }
    }
}
