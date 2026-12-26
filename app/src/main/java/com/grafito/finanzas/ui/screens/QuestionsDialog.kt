package com.grafito.finanzas.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grafito.finanzas.model.*
import com.grafito.finanzas.ui.components.MovementRow
import com.grafito.finanzas.ui.theme.francaBrand
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val examples = listOf(
    "¿Cuánto gasté en comida este mes?" to Icons.Outlined.Restaurant,
    "¿Cuánto puedo gastar hasta fin de mes?" to Icons.Outlined.AccountBalanceWallet,
    "¿A quién le he yapeado más dinero?" to Icons.Outlined.PeopleOutline,
    "¿En qué estoy gastando demasiado?" to Icons.AutoMirrored.Outlined.TrendingUp,
    "Muéstrame todos mis pagos de transporte" to Icons.Outlined.DirectionsBus,
    "¿Cuánto recibí esta semana?" to Icons.Outlined.SouthWest
)

@Composable
internal fun QuestionsDialog(data: FinanceState, budget: SmartBudget?, onInsights: () -> Unit, close: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var question by rememberSaveable { mutableStateOf("") }
    val accounts = remember(data.accounts) { data.accounts.associateBy { it.id } }
    val categories = remember(data.categories) { data.categories.associateBy { it.id } }
    val date = remember { DateTimeFormatter.ofPattern("dd/MM/yy").withZone(ZoneId.systemDefault()) }
    val answer by key(question, data, budget) {
        produceState<FinanceAnswer?>(null) {
            if (question.isNotEmpty()) value = withContext(Dispatchers.Default) {
                FrancaQuestions.answer(question, data, budget)
            }
        }
    }
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PlanBars()
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        val ink = MaterialTheme.francaBrand.onBalance
        val focus = LocalFocusManager.current
        val list = rememberLazyListState()
        LaunchedEffect(question) { list.scrollToItem(0) }
        fun submit(raw: String) {
            if (raw.isBlank()) return
            focus.clearFocus()
            question = raw.trim().take(220)
            input = ""
        }
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(vertical = 8.dp)) {
                RegisterHeader("Franca Inteligente", "Cerrar preguntas", close)
                LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (question.isEmpty()) {
                        item {
                            Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).balanceBackground().padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.AutoAwesome, null, tint = ink)
                                Text("¿Qué quieres saber?", style = type.titleLarge, color = ink, fontWeight = FontWeight.Bold)
                                Text("Consulta tus movimientos y tu presupuesto sin cambiar tus registros.", color = ink, style = type.bodyMedium)
                            }
                        }
                        item {
                            RegisterRow("Centro de inteligencia financiera", Icons.Outlined.Insights, true,
                                description = "Tendencias, pagos y ahorro", onClick = onInsights)
                        }
                        item { Text("Prueba una pregunta", style = type.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
                        items(examples) { (prompt, icon) -> RegisterRow(prompt, icon, true) { submit(prompt) } }
                        item { Text("Franca calcula las respuestas en tu dispositivo. El dictado usa el reconocimiento de voz de Android.",
                            color = colors.onSurfaceVariant, style = type.bodySmall, modifier = Modifier.padding(vertical = 6.dp)) }
                    } else {
                        item {
                            Surface(onClick = { input = question }, shape = MaterialTheme.shapes.medium, color = colors.secondaryContainer) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(question, Modifier.weight(1f), style = type.titleSmall)
                                    Icon(Icons.Outlined.Edit, "Editar pregunta", tint = colors.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        val result = answer
                        if (result == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        else {
                            item {
                                val transition = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
                                AnimatedVisibility(transition) {
                                    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).balanceBackground()
                                        .semantics { liveRegion = LiveRegionMode.Polite }.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(result.title, color = ink, style = type.titleSmall)
                                        Text(result.value, color = ink, style = type.headlineMedium, fontWeight = FontWeight.Bold)
                                        Text(result.detail, color = ink, style = type.bodyMedium)
                                    }
                                }
                            }
                            item {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    if (result.entries.isNotEmpty()) Text("Movimientos", style = type.titleMedium)
                                    Spacer(Modifier.weight(1f))
                                    TextButton({ question = ""; input = "" }) { Text("Ver preguntas") }
                                }
                            }
                            items(result.entries, key = { it.id }) { entry ->
                                var expanded by remember { mutableStateOf(false) }
                                val instant = Instant.ofEpochMilli(entry.occurredAt)
                                MovementRow(entry, categories[entry.categoryId], accounts, date.format(instant), showCategory = true) {
                                    expanded = !expanded
                                }
                                AnimatedVisibility(expanded) {
                                    Text(listOfNotNull(entry.note.ifBlank { null }, categories[entry.categoryId]?.name,
                                        accounts[entry.accountId]?.name, instant.atZone(ZoneId.systemDefault()).format(
                                            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))).joinToString(" · "),
                                        Modifier.padding(12.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(input, { input = it.take(220) }, Modifier.weight(1f), maxLines = 3,
                        placeholder = { Text("Escribe tu pregunta") }, shape = MaterialTheme.shapes.large,
                        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = colors.surface,
                            focusedContainerColor = colors.surface, unfocusedBorderColor = colors.outlineVariant),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit(input) }),
                        trailingIcon = {
                            ManualVoiceButton(true, false, { focus.clearFocus() }, hint = "¿Cuánto gasté hoy?",
                                description = "Dictar pregunta", invalid = "Vuelve a decir tu pregunta.") {
                                submit(it)
                                it.isNotBlank()
                            }
                        })
                    FilledIconButton({ submit(input) }, enabled = input.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Filled.Send, "Enviar pregunta")
                    }
                }
            }
        }
    }
}
