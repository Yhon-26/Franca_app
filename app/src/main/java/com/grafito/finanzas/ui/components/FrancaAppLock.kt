package com.grafito.finanzas.ui.components

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.grafito.finanzas.R
import com.grafito.finanzas.data.UserPreferences
import java.io.IOException
import kotlinx.coroutines.launch

@Composable
internal fun FrancaProtectedContent(activity: ComponentActivity, content: @Composable () -> Unit) {
    val preferences = remember(activity) { UserPreferences(activity.applicationContext) }
    val keyguard = remember(activity) { activity.getSystemService(KeyguardManager::class.java) }
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var readFailed by remember { mutableStateOf(false) }
    var unlocked by remember { mutableStateOf(false) }
    var requesting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    val signal = remember { mutableStateOf<CancellationSignal?>(null) }
    val saved = rememberSaveableStateHolder()

    LaunchedEffect(preferences, retry) {
        readFailed = false
        try {
            preferences.appLockEnabled.collect { lock ->
                if (enabled != lock) unlocked = false
                enabled = lock
            }
        } catch (_: IOException) {
            enabled = null
            unlocked = false
            readFailed = true
        }
    }
    SideEffect {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val secure = activity.window.attributes.flags and flag != 0
        val shouldSecure = enabled != false
        if (secure != shouldSecure) {
            if (shouldSecure) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { unlocked = false }
    DisposableEffect(activity) {
        onDispose { signal.value?.cancel() }
    }

    fun complete(success: Boolean) {
        requesting = false
        unlocked = success && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        message = if (success) null else R.string.app_lock_try_again
    }
    val legacyPrompt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        complete(it.resultCode == Activity.RESULT_OK)
    }
    val canShow = enabled == false || (enabled == true && unlocked)
    if (canShow) {
        saved.SaveableStateProvider("franca_content", content)
        return
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center) {
            val height = maxHeight
            if (enabled == null && !readFailed) {
                FrancaSkeleton(SkeletonLayout.COMPACT, Modifier.widthIn(max = 280.dp))
            }
            else Column(
                Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).heightIn(min = height)
                    .padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.app_lock_title), style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center)
                Text(stringResource(if (readFailed) R.string.app_lock_preferences_error else R.string.app_lock_description),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                Button(
                    enabled = !requesting,
                    modifier = Modifier.heightIn(min = 48.dp),
                    onClick = {
                        if (readFailed) {
                            retry++
                        } else if (keyguard?.isDeviceSecure != true) {
                            message = R.string.app_lock_missing_credential
                        } else if (!requesting) {
                            requesting = true
                            message = null
                            try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    val request = CancellationSignal()
                                    signal.value = request
                                    BiometricPrompt.Builder(activity)
                                        .setTitle(activity.getString(R.string.app_lock_unlock))
                                        .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
                                        .build()
                                        .authenticate(request, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                                complete(true)
                                            }
                                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                                complete(false)
                                            }
                                        })
                                } else {
                                    @Suppress("DEPRECATION")
                                    val intent = keyguard.createConfirmDeviceCredentialIntent(activity.getString(R.string.app_lock_unlock), null)
                                    if (intent != null) legacyPrompt.launch(intent) else complete(false)
                                }
                            } catch (_: RuntimeException) {
                                complete(false)
                            }
                        }
                    }
                ) {
                    Text(stringResource(if (readFailed) R.string.app_lock_retry else R.string.app_lock_unlock))
                }
            }
        }
    }
}

@Composable
internal fun FrancaAppLockSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { UserPreferences(context.applicationContext) }
    val enabled by preferences.appLockEnabled.collectAsStateWithLifecycle(initialValue = false)
    val keyguard = remember(context) { context.getSystemService(KeyguardManager::class.java) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                value = enabled, enabled = !saving, role = Role.Switch, onValueChange = { checked ->
                    message = null
                    if (checked && keyguard?.isDeviceSecure != true) message = R.string.app_lock_missing_credential
                    else if (!saving) {
                        saving = true
                        scope.launch {
                            try {
                                preferences.setAppLock(checked)
                            } catch (_: IOException) {
                                message = R.string.app_lock_preferences_error
                            } finally {
                                saving = false
                            }
                        }
                    }
                }
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.app_lock_setting), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = enabled, onCheckedChange = null, enabled = !saving)
        }
        Text(stringResource(R.string.app_lock_setting_description),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    }
}
