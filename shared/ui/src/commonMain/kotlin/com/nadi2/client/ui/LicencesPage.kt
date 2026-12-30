package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.licences_bots
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The licence of the drawing library the bots are ported from. Its words stay as they are, in every language. */
@Composable
internal fun LicencesPage() {
    val colors = Nadi2Theme.colors
    SelectionContainer {
        Column(Modifier.fillMaxWidth().padding(horizontal = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            Text("Botijo", Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
            Text(stringResource(Res.string.licences_bots), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            for (part in listOf(BOTIJO_COPYRIGHT, "MIT License") + MIT_LICENSE) Text(part, color = colors.foreground, style = Nadi2Theme.type.secondary)
        }
    }
}

internal const val BOTIJO_COPYRIGHT = "Copyright (c) 2026 Sergio Zamarro"

/** The MIT License after its name and the copyright line, by paragraph. */
internal val MIT_LICENSE = listOf(
    "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the \"Software\"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:",
    "The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.",
    "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.",
)
