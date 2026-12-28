package com.grafito.finanzas.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.grafito.finanzas.R
import com.grafito.finanzas.data.FinanceDatabase
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.data.OwnTransfers
import com.grafito.finanzas.data.RecipientHistory
import com.grafito.finanzas.data.YapeInbox
import com.grafito.finanzas.data.YapeSuggestion
import com.grafito.finanzas.model.PlinReceiptParser
import com.grafito.finanzas.model.YapeReceiptParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.security.MessageDigest

class YapeNotificationListener : NotificationListenerService() {
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val preferences by lazy { UserPreferences(applicationContext) }

    override fun onCreate() {
        super.onCreate()
        worker.launch(start = CoroutineStart.UNDISPATCHED) {
            refresh.collect {
                try {
                    if (connection.value && preferences.yapeCaptureSince() > 0) {
                        activeNotifications.orEmpty().forEach(::onNotificationPosted)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Android may revoke access during a scan. Keep the next refresh available.
                }
            }
        }
    }

    override fun onListenerConnected() {
        connection.value = true
        refresh.tryEmit(Unit)
    }

    override fun onListenerDisconnected() {
        connection.value = false
        requestConnection(this)
    }

    override fun onDestroy() {
        connection.value = false
        worker.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(event: StatusBarNotification?) {
        if (event == null) return
        val notification = event.notification
        val plin = event.packageName == getString(R.string.plin_notification_source)
        val yape = event.packageName == getString(R.string.yape_notification_source)
        if (!plin && !yape) return
        if (event.packageName == packageName &&
            (FrancaNotices.yapeIncome.matches(notification.channelId) ||
                FrancaNotices.yapeSent.matches(notification.channelId))) return
        if (notification.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return

        worker.launch {
            val enabledSince = try {
                preferences.yapeCaptureSince()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                return@launch
            }
            if (enabledSince <= 0 || event.postTime < enabledSince) return@launch

            var outgoing = false
            val outcome = try {
                val extras = notification.extras
                val bodies = listOf(Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
                    .mapNotNull { extras.getCharSequence(it)?.take(600)?.toString() }.distinct()
                val payment = if (plin) PlinReceiptParser.read(bodies) else null
                val cents = when {
                    payment != null -> {
                        outgoing = payment.outgoing
                        payment.cents
                    }
                    yape -> {
                        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.take(600)?.toString()
                        YapeReceiptParser.amountCents((listOfNotNull(title) + bodies).distinct())
                    }
                    else -> return@launch
                }
                if (cents == null) {
                    "unrecognized"
                } else {
                    // Android's identifier plus its event timestamp. The text and security code are discarded.
                    val eventTime = notification.`when`.takeIf { it in enabledSince..event.postTime } ?: event.postTime
                    // Preserve existing income IDs across updates and separate opposite directions.
                    val identity = if (outgoing) "sent:${event.key}:$eventTime" else "${event.key}:$eventTime"
                    val hash = MessageDigest.getInstance("SHA-256")
                        .digest(identity.toByteArray())
                        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
                    if (preferences.yapeCaptureSince() != enabledSince) return@launch
                    val inbox = YapeInbox(FinanceDatabase.get(applicationContext))
                    val id = if (payment != null) YapeSuggestion.PLIN_PREFIX + hash else hash
                    val party = OwnTransfers.partyKey(bodies, payment != null, outgoing)
                    val recipient = if (outgoing) RecipientHistory.plinRecipient(bodies) else null
                    val suggestion = YapeSuggestion(id, cents, event.postTime, outgoing = outgoing,
                        partyKey = party, recipientKey = recipient?.key, merchantName = recipient?.merchantName)
                    val inserted = preferences.recordIfEnabled(enabledSince, inbox, suggestion) ?: return@launch
                    // Both banks can report the same transfer a second apart. Persist immediately,
                    // then give the other side time to arrive before posting a single alert.
                    if (inserted && (outgoing || payment == null) && inbox.findPending(id)?.counterpart == null) {
                        delay(1_500)
                    }
                    if (preferences.yapeCaptureSince() == enabledSince) {
                        YapeAlerts.refresh(applicationContext, inbox, if (inserted) id else null)
                    }
                    if (inserted) "detected" else "duplicate"
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                "error"
            }
            try {
                preferences.reportYapeStatus(enabledSince, outcome, event.postTime, outgoing)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // A diagnostic write must not crash the notification listener.
            }
        }
    }

    companion object {
        private val refresh = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        private val connection = MutableStateFlow(false)
        internal val connected = connection.asStateFlow()

        internal fun requestConnection(context: Context) {
            if (connection.value) {
                refresh.tryEmit(Unit)
                return
            }
            val component = ComponentName(context, YapeNotificationListener::class.java)
            try {
                val granted = if (android.os.Build.VERSION.SDK_INT >= 27) {
                    context.getSystemService(android.app.NotificationManager::class.java).isNotificationListenerAccessGranted(component)
                } else context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
                if (granted) requestRebind(component)
            } catch (_: SecurityException) {
                // Access may change in Android settings between the check and the request.
            }
        }
    }
}
