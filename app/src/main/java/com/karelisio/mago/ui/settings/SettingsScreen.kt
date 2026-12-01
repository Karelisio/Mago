@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.karelisio.mago.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karelisio.mago.data.model.Category
import com.karelisio.mago.data.model.CategoryKind
import com.karelisio.mago.data.model.ListEntity
import com.karelisio.mago.data.model.SyncErrorEntity
import com.karelisio.mago.ui.components.CollectMessages
import com.karelisio.mago.ui.components.ConfirmDialog
import com.karelisio.mago.ui.components.MagoSnackbarHost
import com.karelisio.mago.ui.components.SwitchRow
import com.karelisio.mago.ui.components.rememberPermissionStatus
import com.karelisio.mago.ui.formatLogDate
import com.karelisio.mago.ui.magoViewModel
import com.karelisio.mago.ui.modifications
import com.karelisio.mago.ui.plural
import com.karelisio.mago.ui.theme.ThemeMode

/**
 * Réglages : thème, widget, import, synchronisation, types et catégories,
 * foyer, autorisations système, mise à jour, quitter le foyer.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val viewModel = magoViewModel { SettingsViewModel(it) }
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val listTypes by viewModel.listTypes.collectAsStateWithLifecycle()
    val itemCategories by viewModel.itemCategories.collectAsStateWithLifecycle()
    val categoryErrors by viewModel.categoryErrors.collectAsStateWithLifecycle()
    val household by viewModel.household.collectAsStateWithLifecycle()
    val code by viewModel.code.collectAsStateWithLifecycle()
    val codeBusy by viewModel.codeBusy.collectAsStateWithLifecycle()
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val syncErrors by viewModel.syncErrors.collectAsStateWithLifecycle()
    val leave by viewModel.leave.collectAsStateWithLifecycle()
    val importAutoConfirm by viewModel.importAutoConfirm.collectAsStateWithLifecycle()
    val widgetLists by viewModel.widgetLists.collectAsStateWithLifecycle()
    val widgetListId by viewModel.widgetListId.collectAsStateWithLifecycle()
    val updateCheck by viewModel.updateCheck.collectAsStateWithLifecycle()
    val permissions = rememberPermissionStatus()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectMessages(viewModel.messages, snackbarHostState)

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var categoryToDelete by remember { mutableStateOf<Pair<CategoryKind, Category>?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Réglages") },
                navigationIcon = {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        snackbarHost = { MagoSnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettingsSection("Thème") {
                ThemePicker(theme, viewModel::setTheme)
            }

            SettingsSection("Widget") {
                WidgetListPicker(
                    lists = widgetLists,
                    selectedId = widgetListId,
                    onSelect = viewModel::setWidgetListId
                )
            }

            SettingsSection("Import") {
                Text(
                    "Les articles envoyés par une autre appli (ex. Mijote) arrivent sur un écran de confirmation : liste cible, articles à garder, fusion.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SwitchRow(
                    icon = Icons.Rounded.Download,
                    title = "Importer sans confirmer",
                    subtitle = "Ajoute directement à la liste proposée, sans écran de confirmation. « Annuler » reste possible quelques secondes.",
                    checked = importAutoConfirm,
                    onCheckedChange = viewModel::setImportAutoConfirm
                )
            }

            SettingsSection("Synchronisation") {
                SyncSettings(
                    pending = pending,
                    errors = syncErrors,
                    onReset = { confirmReset = true },
                    onClearErrors = viewModel::clearErrors
                )
            }

            SettingsSection("Types de liste") {
                CategoryManager(
                    categories = listTypes,
                    placeholder = "Nouveau type (ex. Courses)",
                    emptyText = "Aucun type : les listes sont créées sans type.",
                    error = categoryErrors[CategoryKind.LIST],
                    onAdd = { name, onAdded -> viewModel.addCategory(CategoryKind.LIST, name, onAdded) },
                    onInput = { viewModel.clearCategoryError(CategoryKind.LIST) },
                    onDelete = { categoryToDelete = CategoryKind.LIST to it }
                )
            }

            SettingsSection("Catégories d’articles") {
                CategoryManager(
                    categories = itemCategories,
                    placeholder = "Nouvelle catégorie (ex. Fruits)",
                    emptyText = "Aucune catégorie : les articles sont ajoutés sans catégorie.",
                    error = categoryErrors[CategoryKind.ITEM],
                    onAdd = { name, onAdded -> viewModel.addCategory(CategoryKind.ITEM, name, onAdded) },
                    onInput = { viewModel.clearCategoryError(CategoryKind.ITEM) },
                    onDelete = { categoryToDelete = CategoryKind.ITEM to it }
                )
            }

            SettingsSection("Foyer") {
                Text(
                    text = when (val info = household) {
                        HouseholdInfo.Loading -> "Chargement…"
                        HouseholdInfo.Unavailable -> "Infos du foyer indisponibles (hors ligne ?)"
                        is HouseholdInfo.Loaded -> plural(info.me.members, "membre") + " · " + plural(info.me.devices, "appareil")
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Toutes les listes sont partagées dans le foyer, sauf les listes privées. Pour ajouter un téléphone, affiche un code (valable 10 minutes, une seule fois) et saisis-le sur l’autre téléphone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { viewModel.requestCode(forMe = false) },
                    enabled = !codeBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Code pour l’autre personne") }
                OutlinedButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { viewModel.requestCode(forMe = true) },
                    enabled = !codeBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Code pour un autre de mes téléphones") }
                AnimatedVisibility(codeBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LoadingIndicator(Modifier.size(32.dp))
                        Text("Génération du code…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            SettingsSection("Autorisations") {
                PermissionSettings(permissions)
            }

            SettingsSection("Mise à jour") {
                UpdateSettings(
                    version = viewModel.currentVersion,
                    autoCheck = viewModel.autoUpdateCheck,
                    state = updateCheck,
                    onCheck = viewModel::checkForUpdate,
                    onShow = viewModel::showUpdate
                )
            }

            SettingsSection("Ce téléphone") {
                Text(
                    "Ce téléphone est appairé au foyer. Le quitter efface ses données locales ; les listes restent sur l’autre téléphone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val busy = leave == LeaveStep.Flushing || leave == LeaveStep.Leaving
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = viewModel::startLeave,
                    enabled = !busy,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    if (busy) {
                        LoadingIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.size(8.dp))
                        Text(if (leave == LeaveStep.Flushing) "Envoi des modifications…" else "Départ…")
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Quitter le foyer sur ce téléphone")
                    }
                }
            }
        }
    }

    code?.let { PairingCodeDialog(it, onDismiss = viewModel::dismissCode, onRenew = { viewModel.requestCode(it.forMe) }) }

    categoryToDelete?.let { (kind, category) ->
        ConfirmDialog(
            title = "Supprimer « ${category.name} » ?",
            message = if (kind == CategoryKind.LIST) {
                "Ce type ne sera plus proposé. Les listes déjà rangées dans ce type ne changent pas."
            } else {
                "Cette catégorie ne sera plus proposée. Les articles déjà rangés dans cette catégorie la gardent."
            },
            confirmLabel = "Supprimer",
            onConfirm = {
                viewModel.deleteCategory(kind, category.id)
                categoryToDelete = null
            },
            onDismiss = { categoryToDelete = null }
        )
    }
    if (confirmReset) {
        ConfirmDialog(
            title = "Vider la file de synchronisation ?",
            message = "${modifications(pending)} pas encore envoyée${if (pending > 1) "s" else ""} au serveur " +
                "${if (pending > 1) "seront perdues" else "sera perdue"} définitivement.",
            confirmLabel = "Vider",
            onConfirm = {
                viewModel.resetQueue()
                confirmReset = false
            },
            onDismiss = { confirmReset = false }
        )
    }
    (leave as? LeaveStep.Confirm)?.let { step ->
        ConfirmDialog(
            title = "Quitter le foyer ?",
            message = leaveMessage(step.remaining),
            confirmLabel = "Quitter",
            onConfirm = viewModel::confirmLeave,
            onDismiss = viewModel::cancelLeave
        )
    }
}

/** Message de confirmation de départ : modifications perdues et listes privées. */
fun leaveMessage(remaining: Int): String {
    val lost = if (remaining > 0) {
        "${modifications(remaining)} non synchronisée${if (remaining > 1) "s" else ""} " +
            "${if (remaining > 1) "seront perdues" else "sera perdue"} (pas de connexion ?). "
    } else {
        ""
    }
    return lost + "Tes listes privées ne seront plus accessibles depuis ce téléphone : pour les garder, " +
        "ajoute d’abord un autre de tes téléphones avec un code."
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 8.dp, top = 16.dp, bottom = 4.dp)
            .semantics { heading() }
    )
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/**
 * Liste affichée par le widget de l'écran d'accueil : automatique (la plus
 * ancienne) ou une liste précise. Une liste choisie puis supprimée retombe
 * sur « Automatique ».
 */
@Composable
private fun WidgetListPicker(lists: List<ListEntity>, selectedId: String?, onSelect: (String?) -> Unit) {
    val effective = selectedId?.takeIf { id -> lists.any { it.id == id } }
    Text(
        "Liste affichée par le widget Mago de l’écran d’accueil (préférence propre à ce téléphone).",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Column(Modifier.selectableGroup()) {
        WidgetListOption("Automatique (la plus ancienne)", selected = effective == null) { onSelect(null) }
        for (list in lists) {
            WidgetListOption(
                label = if (list.isPrivate) "${list.name} (privée)" else list.name,
                selected = effective == list.id
            ) { onSelect(list.id) }
        }
    }
}

@Composable
private fun WidgetListOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private data class ThemeOption(val mode: ThemeMode, val label: String, val icon: ImageVector)

private val ThemeOptions = listOf(
    ThemeOption(ThemeMode.SYSTEM, "Système", Icons.Rounded.BrightnessAuto),
    ThemeOption(ThemeMode.LIGHT, "Clair", Icons.Rounded.LightMode),
    ThemeOption(ThemeMode.DARK, "Sombre", Icons.Rounded.DarkMode)
)

@Composable
private fun ThemePicker(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        ThemeOptions.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option.mode == selected,
                onClick = { onSelect(option.mode) },
                shape = SegmentedButtonDefaults.itemShape(index, ThemeOptions.size),
                icon = { SegmentedButtonDefaults.Icon(active = option.mode == selected) { Icon(option.icon, null, Modifier.size(18.dp)) } },
                label = { Text(option.label) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryManager(
    categories: List<Category>,
    placeholder: String,
    emptyText: String,
    error: String?,
    onAdd: (name: String, onAdded: () -> Unit) -> Unit,
    onInput: () -> Unit,
    onDelete: (Category) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    if (categories.isEmpty()) {
        Text(emptyText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { category ->
                InputChip(
                    selected = false,
                    onClick = { onDelete(category) },
                    label = { Text(category.name) },
                    trailingIcon = {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Supprimer ${category.name}",
                            modifier = Modifier.size(InputChipDefaults.IconSize)
                        )
                    }
                )
            }
        }
    }
    val submit = {
        if (name.isNotBlank()) onAdd(name) { name = "" }
    }
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                onInput()
            },
            placeholder = { Text(placeholder) },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f)
        )
        FilledTonalButton(
            shapes = ButtonDefaults.shapes(),
            onClick = submit,
            enabled = name.isNotBlank(),
            modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp)
        ) { Text("Ajouter") }
    }
}

@Composable
private fun SyncSettings(
    pending: Int,
    errors: List<SyncErrorEntity>,
    onReset: () -> Unit,
    onClearErrors: () -> Unit
) {
    Text(
        if (pending == 0) "Toutes les modifications sont synchronisées." else "${modifications(pending)} en attente d’envoi.",
        style = MaterialTheme.typography.titleMedium
    )
    Text(
        "Une modification refusée par le serveur (liste supprimée, liste privée d’un autre membre…) est abandonnée et notée dans le journal.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (pending > 0) {
        TextButton(shapes = ButtonDefaults.shapes(), onClick = onReset) {
            Text("Vider la file", color = MaterialTheme.colorScheme.error)
        }
    }
    HorizontalDivider()
    Text("Journal des erreurs (${errors.size})", style = MaterialTheme.typography.titleSmall)
    if (errors.isEmpty()) {
        Text("Aucune erreur récente.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        errors.forEach { error ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "${formatLogDate(error.at)} · ${error.tableName} ${error.rowId.take(8)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(error.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
        TextButton(shapes = ButtonDefaults.shapes(), onClick = onClearErrors) { Text("Effacer le journal") }
    }
}
