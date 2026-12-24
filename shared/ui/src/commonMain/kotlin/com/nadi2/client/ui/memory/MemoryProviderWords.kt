package com.nadi2.client.ui.memory

import androidx.compose.runtime.Composable
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.memory_field_allow_writing
import com.nadi2.client.ui.resources.memory_field_api_key
import com.nadi2.client.ui.resources.memory_field_base_url
import com.nadi2.client.ui.resources.memory_field_bearer_token
import com.nadi2.client.ui.resources.memory_field_brain_label
import com.nadi2.client.ui.resources.memory_field_cloud
import com.nadi2.client.ui.resources.memory_field_connection
import com.nadi2.client.ui.resources.memory_field_high
import com.nadi2.client.ui.resources.memory_field_instance_api_key
import com.nadi2.client.ui.resources.memory_field_learn_from_conversations
import com.nadi2.client.ui.resources.memory_field_low
import com.nadi2.client.ui.resources.memory_field_mcp_endpoint
import com.nadi2.client.ui.resources.memory_field_medium
import com.nadi2.client.ui.resources.memory_field_organization_api_key
import com.nadi2.client.ui.resources.memory_field_recall_and_write
import com.nadi2.client.ui.resources.memory_field_recall_automatically
import com.nadi2.client.ui.resources.memory_field_recall_depth
import com.nadi2.client.ui.resources.memory_field_recall_from_banks
import com.nadi2.client.ui.resources.memory_field_recall_from_this_peer_save
import com.nadi2.client.ui.resources.memory_field_recall_only
import com.nadi2.client.ui.resources.memory_field_selfhosted
import com.nadi2.client.ui.resources.memory_field_skip_unrelated_memories
import com.nadi2.client.ui.resources.memory_field_summaries
import com.nadi2.client.ui.resources.memory_field_summaries_and_facts
import com.nadi2.client.ui.resources.memory_field_this_id_is_reserved_for
import com.nadi2.client.ui.resources.memory_field_use_up_to_512_letters
import com.nadi2.client.ui.resources.memory_field_user_peer
import com.nadi2.client.ui.resources.memory_field_what_to_recall
import com.nadi2.client.ui.resources.memory_field_workspace
import org.jetbrains.compose.resources.stringResource

/** The words of a memory provider's form in the app's language. They come from the server in English, and those not known here stay so. */
@Composable
internal fun providerWords(english: String): String = when (english) {
    "Allow writing" -> Res.string.memory_field_allow_writing
    "API key" -> Res.string.memory_field_api_key
    "Base URL" -> Res.string.memory_field_base_url
    "Bearer token" -> Res.string.memory_field_bearer_token
    "Brain label" -> Res.string.memory_field_brain_label
    "Cloud" -> Res.string.memory_field_cloud
    "Connection" -> Res.string.memory_field_connection
    "High" -> Res.string.memory_field_high
    "Instance API key" -> Res.string.memory_field_instance_api_key
    "Learn from conversations" -> Res.string.memory_field_learn_from_conversations
    "Low" -> Res.string.memory_field_low
    "MCP endpoint" -> Res.string.memory_field_mcp_endpoint
    "Medium" -> Res.string.memory_field_medium
    "Organization API key" -> Res.string.memory_field_organization_api_key
    "This ID is reserved for Nadi Bot." -> Res.string.memory_field_this_id_is_reserved_for
    "Recall and write" -> Res.string.memory_field_recall_and_write
    "Recall automatically" -> Res.string.memory_field_recall_automatically
    "Recall depth" -> Res.string.memory_field_recall_depth
    "Recall from banks" -> Res.string.memory_field_recall_from_banks
    "Recall from this peer; save to Nadi Bot’s own peers." -> Res.string.memory_field_recall_from_this_peer_save
    "Recall only" -> Res.string.memory_field_recall_only
    "Self-hosted" -> Res.string.memory_field_selfhosted
    "Skip unrelated memories" -> Res.string.memory_field_skip_unrelated_memories
    "Summaries" -> Res.string.memory_field_summaries
    "Summaries and facts" -> Res.string.memory_field_summaries_and_facts
    "Use up to 512 letters, digits, _ or -." -> Res.string.memory_field_use_up_to_512_letters
    "User peer" -> Res.string.memory_field_user_peer
    "What to recall" -> Res.string.memory_field_what_to_recall
    "Workspace" -> Res.string.memory_field_workspace
    else -> null
}?.let { stringResource(it) } ?: english
