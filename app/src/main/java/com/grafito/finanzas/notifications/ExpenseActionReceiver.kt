package com.grafito.finanzas.notifications

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.grafito.finanzas.R
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.EntryType
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.data.TransactionEntity
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.data.YapeConfirmation
import com.grafito.finanzas.data.YapeInbox
import com.grafito.finanzas.data.YapeSuggestion
import com.grafito.finanzas.model.Money
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

class ExpenseActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                YapeAlerts.updates.withLock { handle(context.applicationContext, intent) }
            } catch (_: Exception) {
                // Leave the original review available if the database is temporarily unavailable.
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(context: Context, intent: Intent) {
        val id = intent.getStringExtra("notice") ?: return
        val category = intent.getLongExtra("category", 0)
        val name = intent.getStringExtra("name") ?: return
        val account = intent.getLongExtra("account", 0)
        val cents = intent.getLongExtra("cents", 0)
        val time = intent.getLongExtra("time", 0)
        val entryId = intent.getLongExtra("entry", 0)
        val manager = context.getSystemService(NotificationManager::class.java)
        // Reject a second tap, a dismissed alert or an action from an earlier version of it.
        val token = PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        val active = manager.activeNotifications.firstOrNull { it.tag == id && it.id == YapeAlerts.NOTIFICATION_ID }
        if (active?.notification?.actions?.none { it.actionIntent == token } != false) return
        if (context.getSystemService(KeyguardManager::class.java).isDeviceLocked) return
        val prefs = UserPreferences(context)
        val inbox = YapeInbox(FinanceDatabase.get(context))
        if (prefs.appLockEnabled.first()) {
            if (entryId == 0L) inbox.findPending(id)?.let { YapeAlerts.show(context, it) }
            return
        }
        if (entryId != 0L) {
            if (SystemClock.elapsedRealtime() > intent.getLongExtra("until", 0)) return
            // Rebuild the original snapshot, never the current (possibly edited) transaction.
            val notice = YapeSuggestion(id, cents, time, outgoing = true, partyKey = intent.getStringExtra("party"),
                recipientKey = intent.getStringExtra("recipient"),
                merchantName = intent.getStringExtra("merchant"))
            val entry = TransactionEntity(id = entryId, type = EntryType.EXPENSE, amountCents = cents,
                accountId = account, categoryId = category, note = intent.getStringExtra("merchant") ?: notice.label, occurredAt = time,
                receiptFingerprint = id.removePrefix(YapeSuggestion.PLIN_PREFIX),
                recipientKey = intent.getStringExtra("recipient"))
            if (!inbox.undoConfirmation(YapeConfirmation(notice, entry))) {
                YapeAlerts.cancel(context, id)
                return
            }
        } else {
            val since = prefs.yapeCaptureSince()
            if (since <= 0 || time < since) {
                inbox.findPending(id)?.let { YapeAlerts.show(context, it) }
                return
            }
            val saved = inbox.confirmSuggested(id, cents, time, account, category, name)
            if (saved != null) {
                showUndo(context, saved, CategoryEntity(category, name, ""))
                return
            }
        }
        val current = inbox.findPending(id)
        if (current == null || current.id != id) YapeAlerts.cancel(context, id)
        if (current != null) YapeAlerts.showPending(context, inbox, current)
    }

    @SuppressLint("MissingPermission")
    private suspend fun showUndo(context: Context, saved: YapeConfirmation, category: CategoryEntity) {
        val channel = FrancaNotices.yapeSent.ensure(context)
        val entry = saved.transaction
        val notice = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_franca_notification)
            .setColor(ContextCompat.getColor(context, R.color.franca_brand_blue))
            .setContentTitle("Gasto guardado · ${Money.format(entry.amountCents)}")
            .setContentText("Plin · ${category.name}")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_franca_notification).setContentTitle("Movimiento guardado").build())
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(UNDO_MS)
            .addAction(action(context, saved.suggestion, entry.accountId, category, entry.id))
            .build()
        PrivateNotices.post(context, saved.suggestion.id, YapeAlerts.NOTIFICATION_ID, notice)
    }

    companion object {
        private const val UNDO_MS = 15_000L

        internal fun action(context: Context, notice: YapeSuggestion, account: Long, category: CategoryEntity,
                            entry: Long = 0): NotificationCompat.Action {
            val intent = Intent(context, ExpenseActionReceiver::class.java)
                .setData(Uri.fromParts("franca-gasto", UUID.randomUUID().toString(), null))
                .putExtra("notice", notice.id).putExtra("time", notice.receivedAt)
                .putExtra("cents", notice.amountCents).putExtra("account", account)
                .putExtra("category", category.id).putExtra("name", category.name)
            if (entry != 0L) {
                intent.putExtra("entry", entry).putExtra("recipient", notice.recipientKey)
                    .putExtra("party", notice.partyKey)
                    .putExtra("merchant", notice.merchantName)
                    .putExtra("until", SystemClock.elapsedRealtime() + UNDO_MS)
            }
            val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            val label = if (entry == 0L) "✓ ${category.name}" else "Deshacer"
            return NotificationCompat.Action.Builder(0, label, pending)
                .setAuthenticationRequired(true).build()
        }
    }
}
