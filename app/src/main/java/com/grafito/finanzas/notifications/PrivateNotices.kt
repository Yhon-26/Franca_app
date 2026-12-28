package com.grafito.finanzas.notifications

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import com.grafito.finanzas.R
import com.grafito.finanzas.data.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serialize the last privacy check with changes to the lock, including alerts already on screen. */
internal object PrivateNotices {
    private val gate = Mutex()

    suspend fun changeLock(context: Context, enabled: Boolean, write: suspend () -> Unit) = gate.withLock {
        write()
        if (enabled) context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    @SuppressLint("MissingPermission")
    suspend fun post(context: Context, tag: String?, id: Int, notice: Notification,
                     alreadyPrivate: Boolean = false) = gate.withLock {
        val locked = try {
            UserPreferences(context.applicationContext).appLockEnabled.first()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            true
        }
        val safe = if (!locked || alreadyPrivate) notice else {
            NotificationCompat.Builder(context, notice.channelId)
                .setSmallIcon(R.drawable.ic_franca_notification)
                .setContentTitle("Franca")
                .setContentText("Abre Franca para revisar el aviso")
                .setContentIntent(notice.contentIntent)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setShowWhen(false)
                .setTimeoutAfter(notice.timeoutAfter)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build()
        }
        context.getSystemService(NotificationManager::class.java).notify(tag, id, safe)
    }
}
