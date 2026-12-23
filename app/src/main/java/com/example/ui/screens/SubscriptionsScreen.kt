package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.SubscriptionEntity
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SmallTagChip
import com.example.ui.components.readFromClipboard
import com.example.ui.theme.LocalSignalColors
import com.example.ui.theme.MonoTextStyle
import com.example.ui.viewmodel.SyncProgress
import com.example.util.Formatters

@Composable
fun SubscriptionsScreen(
    subscriptions: List<SubscriptionEntity>,
    syncProgress: SyncProgress,
    refreshingSubIds: Set<Long>,
    onUpdateAll: () -> Unit,
    onRefreshSingle: (SubscriptionEntity) -> Unit,
    onToggleEnabled: (SubscriptionEntity, Boolean) -> Unit,
    onAddSubscription: (name: String, url: String, onDone: (Boolean) -> Unit) -> Unit,
    onEditSubscription: (entity: SubscriptionEntity, name: String, url: String, onDone: (Boolean) -> Unit) -> Unit,
    onDeleteSubscription: (SubscriptionEntity) -> Unit,
    onRestoreBuiltIn: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var editingSub by remember { mutableStateOf<SubscriptionEntity?>(null) }
    var deletingSub by remember { mutableStateOf<SubscriptionEntity?>(null) }
    val sig = LocalSignalColors.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.subs_add_new)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_subscription_fab")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.subs_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val activeCount = subscriptions.count { it.isEnabled }
                        Text(
                            text = "${subscriptions.size} منبع ثبت‌شده • $activeCount فعال",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onUpdateAll,
                        enabled = !syncProgress.isRunning,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("subs_update_all_button")
                    ) {
                        if (syncProgress.isRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.subs_update_all))
                    }
                }
            }

            if (subscriptions.isEmpty()) {
                item(key = "empty") {
                    EmptyStatePanel(
                        title = stringResource(R.string.subs_empty_title),
                        description = stringResource(R.string.subs_empty_desc),
                        actionLabel = "بازیابی منابع عمومی پیشنهادی",
                        onAction = onRestoreBuiltIn
                    )
                }
            } else {
                items(
                    items = subscriptions,
                    key = { it.id }
                ) { sub ->
                    SubscriptionCard(
                        subscription = sub,
                        isRefreshing = sub.id in refreshingSubIds,
                        onToggleEnabled = { onToggleEnabled(sub, it) },
                        onRefresh = { onRefreshSingle(sub) },
                        onEdit = { editingSub = sub },
                        onDelete = { deletingSub = sub }
                    )
                }

                // Restore built-in feeds action
                item(key = "restore_footer") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, sig.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.subs_preset_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "اگر منبع پیش‌فرضی را حذف کرده‌اید دوباره اضافه کنید",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = onRestoreBuiltIn,
                                modifier = Modifier.testTag("restore_builtin_feeds_btn")
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("بازیابی")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        SubscriptionEditorDialog(
            title = stringResource(R.string.subs_add_new),
            initialName = "",
            initialUrl = "",
            onDismiss = { showAddDialog = false },
            onSave = { name, url ->
                onAddSubscription(name, url) { ok -> if (ok) showAddDialog = false }
            },
            onNotify = onNotify
        )
    }

    editingSub?.let { sub ->
        SubscriptionEditorDialog(
            title = stringResource(R.string.subs_edit_title),
            initialName = sub.name,
            initialUrl = sub.url,
            onDismiss = { editingSub = null },
            onSave = { name, url ->
                onEditSubscription(sub, name, url) { ok -> if (ok) editingSub = null }
            },
            onNotify = onNotify
        )
    }

    deletingSub?.let { sub ->
        AlertDialog(
            onDismissRequest = { deletingSub = null },
            title = { Text(stringResource(R.string.subs_delete_confirm_title)) },
            text = { Text("«${sub.name}»\n${stringResource(R.string.subs_delete_confirm_body)}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSubscription(sub)
                        deletingSub = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = sig.bad)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingSub = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SubscriptionCard(
    subscription: SubscriptionEntity,
    isRefreshing: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val sig = LocalSignalColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (subscription.isError) sig.bad.copy(alpha = 0.5f) else sig.borderSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sub_card_${subscription.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (subscription.isBuiltInFeed) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.secondaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (subscription.isBuiltInFeed) Icons.Filled.Public else Icons.Filled.Link,
                        contentDescription = null,
                        tint = if (subscription.isBuiltInFeed) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subscription.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SmallTagChip(
                            text = if (subscription.isBuiltInFeed) stringResource(R.string.subs_type_builtin)
                            else stringResource(R.string.subs_type_personal),
                            textColor = if (subscription.isBuiltInFeed) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary,
                            bgColor = if (subscription.isBuiltInFeed) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.secondaryContainer
                        )
                        Text(
                            text = Formatters.formatRelativeTimeFa(subscription.lastUpdatedAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = subscription.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("sub_switch_${subscription.id}")
                )
            }

            Spacer(Modifier.height(10.dp))

            // URL preview (LTR)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = subscription.url,
                    style = MonoTextStyle.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Data usage quota bar if Subscription-Userinfo header was provided by the server
            if (subscription.hasQuota) {
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = "${Formatters.formatBytes(subscription.usedBytes)} / ${Formatters.formatBytes(subscription.totalBytes)}",
                                style = MonoTextStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Formatters.formatExpireDaysFa(subscription.expireTimestampSec)?.let { exp ->
                            Text(
                                text = exp,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { subscription.usageFraction },
                        color = when {
                            subscription.usageFraction > 0.9f -> sig.bad
                            subscription.usageFraction > 0.7f -> sig.medium
                            else -> sig.good
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
            }

            // Status note
            if (subscription.lastStatus.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = subscription.lastStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (subscription.isError) sig.bad else sig.good,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = sig.borderSubtle.copy(alpha = 0.6f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${subscription.lastConfigCount} کانفیگ",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing,
                        modifier = Modifier.testTag("sub_refresh_${subscription.id}")
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.action_update),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.action_edit),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = sig.bad.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionEditorDialog(
    title: String,
    initialName: String,
    initialUrl: String,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initialName) }
    var url by remember { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.subs_name_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sub_name_input")
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.subs_url_label)) },
                        placeholder = { Text("https://example.com/sub") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sub_url_input")
                    )
                }
                TextButton(
                    onClick = {
                        val pasted = readFromClipboard(context)
                        if (pasted != null) {
                            url = pasted.trim()
                        } else {
                            onNotify(context.getString(R.string.msg_clipboard_empty))
                        }
                    }
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.subs_paste_clipboard))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, url) },
                modifier = Modifier.testTag("sub_save_button")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
