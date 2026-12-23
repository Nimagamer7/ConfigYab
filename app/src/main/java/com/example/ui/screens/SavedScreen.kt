package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ProxyConfigEntity
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ProxyConfigCard
import com.example.ui.components.readFromClipboard
import com.example.ui.theme.LocalSignalColors

@Composable
fun SavedScreen(
    favorites: List<ProxyConfigEntity>,
    pingingConfigIds: Set<Long>,
    onExtractFromText: (String, () -> Unit) -> Unit,
    onCopyAllFavorites: () -> Unit,
    onExportFavorites: () -> Unit,
    onConfigClick: (ProxyConfigEntity) -> Unit,
    onPingSingle: (ProxyConfigEntity) -> Unit,
    onToggleFavorite: (ProxyConfigEntity) -> Unit,
    onCopyConfig: (ProxyConfigEntity) -> Unit,
    onShowQr: (ProxyConfigEntity) -> Unit,
    onShareConfig: (ProxyConfigEntity) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sig = LocalSignalColors.current
    var rawText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "title") {
            Text(
                text = stringResource(R.string.saved_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Smart config extractor card
        item(key = "extractor_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.saved_extract_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.saved_extract_card_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = rawText,
                            onValueChange = { rawText = it },
                            placeholder = { Text(stringResource(R.string.saved_extract_hint)) },
                            minLines = 3,
                            maxLines = 5,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("extract_text_input")
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                val pasted = readFromClipboard(context)
                                if (pasted != null) {
                                    rawText = pasted
                                } else {
                                    onNotify(context.getString(R.string.msg_clipboard_empty))
                                }
                            },
                            modifier = Modifier.testTag("extract_paste_button")
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("جایگذاری")
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = {
                                if (rawText.isNotBlank()) {
                                    onExtractFromText(rawText) { rawText = "" }
                                } else {
                                    onNotify("لطفاً ابتدا متن یا لینک را وارد کنید")
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("extract_submit_button")
                        ) {
                            Text(stringResource(R.string.saved_extract_button))
                        }
                    }
                }
            }
        }

        // Favorites section header
        item(key = "fav_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stringResource(R.string.saved_favorites_header)} (${favorites.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (favorites.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onCopyAllFavorites,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, sig.borderSubtle),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.saved_copy_all), style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onExportFavorites,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, sig.borderSubtle),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("خروجی", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        if (favorites.isEmpty()) {
            item(key = "fav_empty") {
                EmptyStatePanel(
                    title = stringResource(R.string.saved_empty_title),
                    description = stringResource(R.string.saved_empty_desc),
                    showIllustration = false
                )
            }
        } else {
            items(
                items = favorites,
                key = { it.id }
            ) { config ->
                ProxyConfigCard(
                    config = config,
                    isPinging = config.id in pingingConfigIds,
                    onCardClick = { onConfigClick(config) },
                    onPingClick = { onPingSingle(config) },
                    onFavoriteClick = { onToggleFavorite(config) },
                    onCopyClick = { onCopyConfig(config) },
                    onQrClick = { onShowQr(config) },
                    onShareClick = { onShareConfig(config) }
                )
            }
        }
    }
}
