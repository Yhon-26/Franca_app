package com.grafito.finanzas.receipts

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.work.*
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal object BcpGmailPush {
    private const val PROJECT = "franca-514503"
    private fun webClient(context: Context): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (id == 0) null else context.getString(id)
    }

    fun configured(context: Context) = FirebaseApp.initializeApp(context)?.options?.projectId == PROJECT &&
        !webClient(context).isNullOrBlank()

    suspend fun enable(activity: Activity, session: GmailConnection) {
        val clientId = requireNotNull(webClient(activity))
        val auth = FirebaseAuth.getInstance()
        if (!session.email.equals(auth.currentUser?.email, ignoreCase = true)) {
            val option = GetSignInWithGoogleOption.Builder(clientId).build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
            auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        }
        require(session.email.equals(auth.currentUser?.email, ignoreCase = true)) {
            "Elige la misma cuenta que conectaste a Franca."
        }
        val context = activity.applicationContext
        val settings = BcpGmailSettings(context)
        settings.setPush(session.since, true)
        val access = requireNotNull(getGmailAccessToken(context, requireNotNull(session.email)))
        BcpGmailSync.checkMutex.withLock {
            renew(context, session, BcpGmailClient(access))
        }
        BcpGmailSync.checkNow(context)
    }

    suspend fun renew(context: Context, session: GmailConnection, gmail: BcpGmailClient) {
        val settings = BcpGmailSettings(context)
        val current = settings.connection.first()
        if (!current.push || current.since != session.since) return
        check(configured(context) && session.email.equals(FirebaseAuth.getInstance().currentUser?.email, true))
        val token = FirebaseMessaging.getInstance().token.await()
        val device = mapOf("token" to token, "session" to session.since.toString())
        FirebaseFunctions.getInstance().getHttpsCallable("francaGmailDevice").call(device).await()
        settings.renewed(session.since, gmail.watch(PROJECT))
    }

    suspend fun remove(context: Context, session: GmailConnection) {
        if (!session.push || !configured(context)) return
        try {
            withTimeoutOrNull(5000) {
                val device = mapOf("token" to FirebaseMessaging.getInstance().token.await(),
                    "session" to session.since.toString(), "remove" to true)
                FirebaseFunctions.getInstance().getHttpsCallable("francaGmailDevice").call(device).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The local session rejects late messages. Remote leases expire automatically.
        }
    }
}

class BcpPushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        if (data["kind"] != "bcp_gmail") return
        val session = data["session"]?.toLongOrNull()?.takeIf { it > 0 } ?: return
        val history = data["history"]?.takeIf { it.length in 1..32 && it.all(Char::isDigit) } ?: return
        val work = OneTimeWorkRequestBuilder<BcpGmailWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("gmail_push_session" to session))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag("bcp_gmail_push").build()
        WorkManager.getInstance(this).enqueueUniqueWork("gmail-$session-$history", ExistingWorkPolicy.KEEP, work)
    }

    override fun onNewToken(token: String) {
        val work = OneTimeWorkRequestBuilder<BcpGmailWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("gmail_refresh_device" to true)).addTag("bcp_gmail_push").build()
        WorkManager.getInstance(this).enqueueUniqueWork("gmail-device", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
    }
}
