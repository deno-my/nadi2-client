package com.nadi2.client.data.vault

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.spaces.SpacesApi
import com.nadi2.client.data.spaces.spaceHasOwn

/**
 * The saved contacts a payment card typed in a chat can bill to, asked in the chat's space with
 * [transport]. They come from the vault that card is saved in: the space's own, or the account's.
 * There are none when that cannot be told or read, as a card can go without.
 */
suspend fun savedContacts(transport: AppApiTransport): List<VaultItem> {
    val ofSpace = transport.spaceHasOwn(SpacesApi.OWN_VAULT).getOrNull() ?: return emptyList()
    val vault = AppApiVault(transport, spaceBots = if (ofSpace) ({ emptyList() }) else null)
    return vault.items().getOrNull().orEmpty().filter { it.kind == VaultKind.CONTACT }
}
