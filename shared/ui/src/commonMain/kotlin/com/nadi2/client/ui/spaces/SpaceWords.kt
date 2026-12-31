package com.nadi2.client.ui.spaces

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The name of the Space that shows, for the words of its pages; null for a person with one Space, who is told of none. */
val LocalSpaceName = compositionLocalOf<String?> { null }

/** [named] with the name of the Space that shows in it, or [plain] while there is only one. */
@Composable
internal fun spaceWords(plain: StringResource, named: StringResource): String = LocalSpaceName.current?.let { stringResource(named, it) } ?: stringResource(plain)
