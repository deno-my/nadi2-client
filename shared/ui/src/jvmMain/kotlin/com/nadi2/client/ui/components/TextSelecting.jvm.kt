package com.nadi2.client.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.runtime.Composable
import com.nadi2.client.ui.SystemBack

@OptIn(ExperimentalFoundationApi::class)
internal actual fun TextContextMenuBuilderScope.selectionItem(key: Any, label: String, onClick: TextContextMenuSession.() -> Unit) = item(key, label, onClick = onClick)

@Composable
internal actual fun SelectionBack(onBack: () -> Unit) = SystemBack(enabled = true, onBack)
