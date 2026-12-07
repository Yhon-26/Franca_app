package com.grafito.finanzas

import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.notifications.YapeReviewActivity
import com.grafito.finanzas.receipts.BcpReceiptActivity
import com.grafito.finanzas.receipts.BcpMailReviewActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AppLockUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun financesAndPaymentReviewsRequireUnlockWhenEnabled() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        check(context.packageName.endsWith(".validation"))
        val preferences = UserPreferences(context)
        val original = runBlocking { preferences.appLockEnabled.first() }
        val entries = listOf(MainActivity::class.java, YapeReviewActivity::class.java,
            BcpMailReviewActivity::class.java, BcpReceiptActivity::class.java)
        try {
            runBlocking { preferences.setAppLock(true) }
            for (entry in entries) {
                val intent = Intent(context, entry).setData(Uri.parse("franca:prueba-bloqueo"))
                if (entry == BcpReceiptActivity::class.java) {
                    intent.action = Intent.ACTION_SEND
                    intent.type = "text/plain"
                    intent.putExtra(Intent.EXTRA_TEXT, "Constancia BCP\nMonto pagado S/ 12.50")
                }
                ActivityScenario.launch<androidx.activity.ComponentActivity>(intent).use { scenario ->
                    val lock = compose.onNodeWithText("Franca está bloqueada")
                    compose.waitUntil(10_000) { lock.isDisplayed() }
                    compose.onNodeWithText("Desbloquear Franca").assertIsDisplayed()
                    compose.onNodeWithContentDescription("Registrar movimiento").assertDoesNotExist()
                    compose.onNodeWithText("Registrar pago").assertDoesNotExist()
                    scenario.onActivity {
                        assertTrue((it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)
                    }
                }
            }
        } finally {
            runBlocking { preferences.setAppLock(original) }
        }
    }
}
