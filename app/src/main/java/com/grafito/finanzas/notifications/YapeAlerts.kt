package com.grafito.finanzas.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import com.grafito.finanzas.data.YapeInbox
import com.grafito.finanzas.data.CategoryEntity
import com.grafito.finanzas.data.UserPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.grafito.finanzas.R
import com.grafito.finanzas.data.YapeSuggestion
import com.grafito.finanzas.model.Money

internal object YapeAlerts {
    internal const val NOTIFICATION_ID = 1

    internal val updates = Mutex()

    suspend fun refresh(context: Context, inbox: YapeInbox, added: String?) = updates.withLock {
        val active = context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.id == NOTIFICATION_ID && it.tag != null }.associateBy { it.tag }
        val pending = inbox.grouped()
        val previouslyPaired = active.values.mapNotNull { it.notification.extras.getString("franca.partner") }.toSet()
        for (notice in pending) {
            val partner = notice.counterpart
            val current = active[notice.id]
            val title = current?.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            val changed = current != null && title != "Franca" && title != titleFor(notice)
            val replacing = partner != null && active.containsKey(partner.id)
            val newAlert = current == null && added != null && (added == notice.id || partner?.id == added)
            if (newAlert || notice.id in previouslyPaired || replacing || changed) {
                showPending(context, inbox, notice)
                if (partner != null) cancel(context, partner.id)
            }
        }
    }

    private fun titleFor(suggestion: YapeSuggestion) =
        "${suggestion.displayLabel} · ${Money.format(suggestion.amountCents)}"

    suspend fun showPending(context: Context, inbox: YapeInbox, notice: YapeSuggestion) {
        val category = inbox.suggestedCategory(notice)
        val account = if (category != null && !UserPreferences(context.applicationContext).appLockEnabled.first())
            inbox.quickAccount(notice) else null
        show(context, notice, category, account)
    }

    suspend fun show(context: Context, suggestion: YapeSuggestion, suggestedCategory: CategoryEntity? = null,
             account: Long? = null) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) return

        val channel = (if (suggestion.outgoing) FrancaNotices.yapeSent else FrancaNotices.yapeIncome).ensure(context)
        val review = PendingIntent.getActivity(context, 0, Intent(context, YapeReviewActivity::class.java)
            .setData(Uri.fromParts("franca-yape", suggestion.id, null)), PendingIntent.FLAG_IMMUTABLE)
        val voice = PendingIntent.getActivity(context, 0, Intent(context, FrancaVoiceActivity::class.java)
            .setData(Uri.fromParts("franca-voz", suggestion.id, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK), PendingIntent.FLAG_IMMUTABLE)
        val publicVersion = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_franca_notification)
            .setContentTitle("Tienes un movimiento por revisar")
            .build()
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_franca_notification)
            .setColor(ContextCompat.getColor(context, R.color.franca_brand_blue))
            .setContentTitle(titleFor(suggestion))
            .setContentText(when {
                suggestion.suggestedTransfer -> "¿Transferencia entre tus cuentas?"
                suggestedCategory != null -> "Categoría sugerida · ${suggestedCategory.name}"
                else -> "Elige cómo registrar este movimiento"
            })
            .apply {
                suggestion.counterpart?.let { partner ->
                    addExtras(android.os.Bundle().apply { putString("franca.partner", partner.id) })
                }
            }
            .setWhen(suggestion.receivedAt)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setContentIntent(review)
            .apply {
                if (suggestion.suggestedTransfer) {
                    addAction(0, "Revisar transferencia", review)
                } else {
                    val quick = suggestedCategory != null && account != null
                    if (suggestedCategory != null && account != null) {
                        addAction(ExpenseActionReceiver.action(context, suggestion, account, suggestedCategory))
                    }
                    addAction(android.R.drawable.ic_btn_speak_now, "🎙️ Dictar", voice)
                    addAction(0, if (quick) "Editar" else "Registrar", review)
                    if (suggestion.provider == "Plin" && !suggestion.outgoing) {
                        val fromYape = PendingIntent.getActivity(context, 1, Intent(context, YapeReviewActivity::class.java)
                            .setData(Uri.fromParts("franca-yape", suggestion.id, null))
                            .putExtra("fromYape", true), PendingIntent.FLAG_IMMUTABLE)
                        addAction(0, "Desde mi Yape", fromYape)
                    }
                }
            }
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(24 * 60 * 60 * 1000L)
            .build()
        try {
            PrivateNotices.post(context, suggestion.id, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // The user can revoke notifications between the permission check and delivery.
        }
    }

    fun cancel(context: Context, id: String) = NotificationManagerCompat.from(context).cancel(id, NOTIFICATION_ID)
}
