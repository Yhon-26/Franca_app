package com.grafito.finanzas.ui.screens

import com.grafito.finanzas.ui.theme.FrancaSize

import com.grafito.finanzas.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.grafito.finanzas.BuildConfig
import com.grafito.finanzas.data.FavoriteEntity
import com.grafito.finanzas.data.UserPreferences
import com.grafito.finanzas.data.YapeConfirmation
import com.grafito.finanzas.model.FinanceState
import com.grafito.finanzas.model.Money
import com.grafito.finanzas.model.YapePaymentsViewModel
import com.grafito.finanzas.ui.components.FrancaPages
import com.grafito.finanzas.ui.components.LocalPageActive
import com.grafito.finanzas.ui.components.FrancaAppLockSetting
import com.grafito.finanzas.ui.components.ScreenTitle
import com.grafito.finanzas.ui.components.FrancaCue
import com.grafito.finanzas.ui.components.LocalFrancaSounds
import com.grafito.finanzas.ui.theme.francaDarkAppearance
import java.io.IOException
import kotlinx.coroutines.launch

internal enum class SettingsPage(@param:StringRes val label: Int) {
    YAPE(R.string.payment_yape),
    BCP(R.string.settings_bcp),
    SOUND(R.string.settings_sound),
    APPEARANCE(R.string.settings_appearance),
    DEFAULT_ACCOUNT(R.string.settings_default_account),
    FAVORITES(R.string.settings_favorites),
    BACKUP(R.string.settings_backup),
    PRIVACY(R.string.settings_privacy)
}

@Composable
internal fun SettingsScreen(
    data: FinanceState,
    openQuickOnLaunch: Boolean,
    modifier: Modifier = Modifier,
    onOpenQuickChanged: (Boolean) -> Unit,
    onRemoveFavorite: (FavoriteEntity) -> Unit,
    onDefaultAccountChanged: (Long) -> Unit,
    onFavoriteAccountChanged: (FavoriteEntity, Long) -> Unit,
    onBeforeRestore: () -> Unit,
    yapePayments: YapePaymentsViewModel,
    requestedPage: SettingsPage? = null,
    requestVersion: Int = 0,
    onYapeSaved: (YapeConfirmation) -> Unit
) {
    var selectedPage by rememberSaveable(requestVersion) { mutableStateOf(requestedPage) }
    val overviewScroll = rememberScrollState()
    BackHandler(enabled = LocalPageActive.current && selectedPage != null) { selectedPage = null }

    FrancaPages(selectedPage, modifier, forward = { _, to -> to != null }, detail = true) { page ->
        Column(Modifier.fillMaxSize().padding(horizontal = FrancaSize.gutter)) {
            if (page == null) {
                Box(Modifier.padding(vertical = 18.dp)) { ScreenTitle(stringResource(R.string.nav_settings)) }
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = { selectedPage = null }) {
                        Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.small),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.settings_volver_a_ajustes),
                                tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                        }
                    }
                    Text(stringResource(page.label), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                }
            }
            key(page) {
                val scroll = if (page == null) overviewScroll else rememberScrollState()
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(if (page == null) 18.dp else 12.dp)) {
                    when (page) {
                        null -> {
                            val defaultAccount = data.accounts.find { it.id == data.defaultAccountId }?.name
                            val favoriteCount = data.favorites.size
                            SettingsRows {
                                SettingsLink(
                                    Icons.Outlined.Palette,
                                    stringResource(SettingsPage.APPEARANCE.label),
                                    stringResource(appearanceLabel(MaterialTheme.francaDarkAppearance))
                                ) { selectedPage = SettingsPage.APPEARANCE }
                            }
                            SettingsGroup("Detección de pagos") {
                                SettingsLink(Icons.Outlined.QrCode2, stringResource(SettingsPage.YAPE.label), "Notificaciones y comprobantes") {
                                    selectedPage = SettingsPage.YAPE
                                }
                                SettingsDivider()
                                SettingsLink(Icons.Outlined.AccountBalance, stringResource(R.string.payment_bcp), "Compartir comprobante") {
                                    selectedPage = SettingsPage.BCP
                                }
                                SettingsDivider()
                                SettingsLink(Icons.Outlined.NotificationsNone, stringResource(SettingsPage.SOUND.label), null) {
                                    selectedPage = SettingsPage.SOUND
                                }
                            }
                            SettingsGroup("Registro rápido") {
                                SettingsRow(Icons.Outlined.Keyboard, "Abrir el registro al iniciar", modifier = Modifier.toggleable(
                                    value = openQuickOnLaunch, role = Role.Switch, onValueChange = onOpenQuickChanged
                                )) {
                                    Switch(checked = openQuickOnLaunch, onCheckedChange = null, modifier = Modifier.scale(0.84f),
                                        colors = SwitchDefaults.colors(uncheckedTrackColor = MaterialTheme.colorScheme.secondaryContainer,
                                            uncheckedBorderColor = MaterialTheme.colorScheme.inverseOnSurface, uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant))
                                }
                                SettingsDivider()
                                SettingsLink(Icons.Outlined.AccountBalanceWallet, stringResource(SettingsPage.DEFAULT_ACCOUNT.label), defaultAccount) {
                                    selectedPage = SettingsPage.DEFAULT_ACCOUNT
                                }
                                SettingsDivider()
                                SettingsLink(Icons.Outlined.StarOutline, stringResource(SettingsPage.FAVORITES.label), when (favoriteCount) {
                                    0 -> "Sin atajos guardados"
                                    1 -> "1 atajo guardado"
                                    else -> "$favoriteCount atajos guardados"
                                }) { selectedPage = SettingsPage.FAVORITES }
                            }
                            SettingsGroup("Datos") {
                                SettingsLink(Icons.Outlined.Folder, stringResource(SettingsPage.BACKUP.label), "Crear o restaurar una copia cifrada") {
                                    selectedPage = SettingsPage.BACKUP
                                }
                                SettingsDivider()
                                SettingsLink(Icons.Outlined.Lock, stringResource(SettingsPage.PRIVACY.label), "Almacenamiento de tus movimientos") {
                                    selectedPage = SettingsPage.PRIVACY
                                }
                            }
                            Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SettingsPage.YAPE -> YapePanel(data.accounts, data.categories, data.defaultAccountId, data.transactions, yapePayments, onYapeSaved)
                        SettingsPage.BCP -> BcpPanel()
                        SettingsPage.SOUND -> FrancaSoundSettings(data)
                        SettingsPage.APPEARANCE -> AppearanceSettings()
                        SettingsPage.DEFAULT_ACCOUNT -> DefaultAccountSettings(data, onDefaultAccountChanged)
                        SettingsPage.FAVORITES -> FavoriteSettings(data, onRemoveFavorite, onFavoriteAccountChanged)
                        SettingsPage.BACKUP -> BackupPanel(onBeforeRestore)
                        SettingsPage.PRIVACY -> {
                            SettingsCard(Modifier.fillMaxWidth()) {
                                FrancaAppLockSetting()
                            }
                            val policyResources = androidx.compose.ui.platform.LocalResources.current
                            val context = LocalContext.current
                            val policy = stringResource(R.string.privacy_read)
                            val help = stringResource(R.string.privacy_help)
                            val unavailable = stringResource(R.string.privacy_unavailable)
                            var sheet by rememberSaveable { mutableStateOf<String?>(null) }
                            TextButton(onClick = { sheet = "policy" }) { Text(policy) }
                            TextButton(onClick = { sheet = "help" }) { Text(help) }
                            if (sheet != null) {
                                val isPolicy = sheet == "policy"
                                val sections = remember(policyResources, isPolicy) {
                                    policyResources.openRawResource(if (isPolicy) R.raw.privacidad else R.raw.ayuda).bufferedReader().use { it.readText() }
                                        .replace("\r\n", "\n").trim().split("\n\n")
                                }
                                val links = remember(policyResources) {
                                    PublicationLinks.fromHeader(policyResources.openRawResource(R.raw.privacidad)
                                        .bufferedReader().use { it.readText() }.replace("\r\n", "\n").substringBefore("\n\n"))
                                }
                                val target = if (isPolicy) links.policy else links.support?.let { "mailto:$it" }
                                AlertDialog(
                                    onDismissRequest = { sheet = null },
                                    title = { Text(if (isPolicy) policy else help) },
                                    text = {
                                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            sections.forEach { section ->
                                                Text(section.substringBefore('\n'), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                                                Text(section.substringAfter('\n'), style = MaterialTheme.typography.bodyMedium)
                                            }
                                            if (target != null) {
                                                TextButton(onClick = {
                                                    val action = if (isPolicy) android.content.Intent.ACTION_VIEW else android.content.Intent.ACTION_SENDTO
                                                    try {
                                                        context.startActivity(android.content.Intent(action, target.toUri()))
                                                    } catch (_: android.content.ActivityNotFoundException) {
                                                        android.widget.Toast.makeText(context, unavailable, android.widget.Toast.LENGTH_LONG).show()
                                                    }
                                                }) { Text(stringResource(if (isPolicy) R.string.privacy_web else R.string.privacy_mail)) }
                                            }
                                        }
                                    },
                                    confirmButton = { TextButton(onClick = { sheet = null }) { Text("Cerrar") } }
                                )
                            }
                            SettingsCard(Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.settings_datos_locales), style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(6.dp))
                                Text(stringResource(R.string.settings_private_data),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        SettingsRows(content = content)
    }
}

@Composable
internal fun SettingsRows(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
        Column(content = content)
    }
}

@Composable
internal fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    SettingsRows(modifier) { Column(Modifier.fillMaxWidth().padding(FrancaSize.inset), content = content) }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun SettingsLink(icon: ImageVector, title: String, summary: String?, onClick: () -> Unit) {
    val playSound = LocalFrancaSounds.current
    SettingsRow(icon, title, Modifier.clickable(role = Role.Button) {
        playSound(FrancaCue.TAP)
        onClick()
    }, summary) {
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun SettingsRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    trailing: @Composable () -> Unit
) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@StringRes
private fun appearanceLabel(dark: Boolean): Int =
    if (dark) R.string.appearance_dark else R.string.appearance_light

@Composable
private fun AppearanceSettings() {
    val context = LocalContext.current.applicationContext
    val preferences = remember(context) { UserPreferences(context) }
    val scope = rememberCoroutineScope()
    val selectedDark = MaterialTheme.francaDarkAppearance
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    SettingsRows(Modifier.selectableGroup()) {
        for (dark in listOf(false, true)) {
            if (dark) SettingsDivider()
            val selected = selectedDark == dark
            SettingsRow(
                icon = if (dark) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                title = stringResource(appearanceLabel(dark)),
                summary = stringResource(if (dark) R.string.appearance_dark_summary else R.string.appearance_light_summary),
                modifier = Modifier.selectable(selected, enabled = !saving, role = Role.RadioButton) {
                    if (!selected && !saving) {
                        saving = true
                        saveFailed = false
                        scope.launch {
                            try {
                                preferences.setDarkAppearance(dark)
                            } catch (_: IOException) {
                                saveFailed = true
                            } finally {
                                saving = false
                            }
                        }
                    }
                }
            ) {
                RadioButton(selected = selected, onClick = null, enabled = !saving)
            }
        }
    }
    if (saveFailed) Text(stringResource(R.string.appearance_save_failed), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun DefaultAccountSettings(data: FinanceState, onSelect: (Long) -> Unit) {
    Text(stringResource(R.string.settings_franca_propone_esta_cuenta_para_los_nuevos_movimientos),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    SettingsRows(Modifier.selectableGroup()) {
        data.accounts.forEachIndexed { index, account ->
            if (index > 0) SettingsDivider()
            val selected = data.defaultAccountId == account.id
            SettingsRow(Icons.Outlined.AccountBalanceWallet, account.name, modifier = Modifier.selectable(
                selected = selected, role = Role.RadioButton, onClick = { onSelect(account.id) }
            )) {
                RadioButton(selected = selected, onClick = null)
            }
        }
    }
}

@Composable
private fun FavoriteSettings(data: FinanceState, onRemove: (FavoriteEntity) -> Unit, onAccountChange: (FavoriteEntity, Long) -> Unit) {
    if (data.favorites.isEmpty()) {
        SettingsRows {
            SettingsRow(Icons.Outlined.StarOutline, "No hay atajos guardados", summary = "Crea uno desde Atajos en Inicio.") {}
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            data.favorites.forEach { favorite ->
                SettingsCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(favorite.title, style = MaterialTheme.typography.titleSmall)
                            Text(Money.format(favorite.amountCents), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onRemove(favorite) }) {
                            Icon(Icons.Outlined.DeleteOutline, "Eliminar ${favorite.title}", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    Text(stringResource(R.string.settings_registrar_en), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.accounts.forEach { account ->
                            FilterChip(selected = (favorite.accountId ?: data.defaultAccountId) == account.id,
                                onClick = { onAccountChange(favorite, account.id) }, label = { Text(account.name) })
                        }
                    }
                }
            }
        }
    }
}
