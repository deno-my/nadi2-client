package com.nadi2.client.data.bots

/** The built-in tools a bot can do without, in the server's order. */
val BuiltinTools: List<String> = listOf(
    "computer_observe", "computer_act", "browser_navigate", "browser_snapshot", "browser_screenshot", "browser_act", "list_files", "read_file",
    "write_file", "attach_file", "shell", "user_computer_list", "user_computer_set_default", "user_computer_shell", "user_computer_observe",
    "user_computer_act", "user_computer_copy_to_bot", "user_computer_copy_from_bot", "open_path", "launch_app", "request_takeover", "ask_user",
    "connect_app", "message_user", "request_secret", "generate_secret", "list_secrets", "secret_request", "forget_secret", "render_plot",
    "show_products", "save_page", "generate_image", "generate_video", "add_mcp_server", "remove_mcp_server", "remember", "delete_shared_memory",
    "suggest_team_learning", "web_search", "web_fetch", "service_call", "cloud_agent_launch", "cloud_agent_list", "cloud_agent_models",
    "cloud_agent_status", "cloud_agent_reply", "cloud_agent_cancel", "request_purchase", "purchase_status", "paid_request",
    "connect_credential_proxy", "search_history", "read_history", "read_meeting_transcript", "broadcast_team_chat_reply",
    "get_team_chat_message_link", "delete_team_chat_message", "list_calendars", "list_calendar_events", "create_calendar_event", "list_reminders",
    "create_reminder", "complete_reminder", "phone_app_usage", "search_notes", "search_contacts", "read_note", "create_note", "read_mac_messages",
    "send_mac_message", "search_mac_mail", "read_mac_mail", "draft_mac_mail", "get_current_location", "read_email", "delete_email",
    "claim_email_address", "send_email", "save_memory", "recall_memory", "forget_memory", "reflect_memory", "task_catalog", "scratchpad_list",
    "scratchpad_add", "scratchpad_update", "scratchpad_remove", "board_tickets", "ticket_get", "ticket_create", "ticket_update", "ticket_comment",
    "collections", "save_collection", "workspace_calendar", "schedule_create", "schedule_list", "schedule_events", "schedule_update",
    "schedule_cancel", "routine_items", "end_call", "call_user", "place_call", "read_phone_call", "skill_read", "skill_create", "skill_update",
    "skill_delete", "run_subagent", "stop_subagent", "create_space", "spawn_bot", "update_bot", "list_fleet", "create_group", "update_group",
    "organize_bot", "set_child_instructions", "set_child_bot_model", "create_child_routine", "archive_bot", "message_bot", "handoff_to_bot",
    "post_to_group", "update_preferences", "suggest_approval_rule", "feedback", "connect_agent", "respond_agent_connection", "message_agent",
)

private val KnownTools = BuiltinTools.toSet()

/** `web_search` as a person reads it: "Web search". */
fun toolTitle(name: String): String = name.replace('_', ' ').replaceFirstChar { it.uppercase() }

/** The tools that are off. The list also names the skills a bot skips, and tools of other versions, which are not shown and stay in it. */
val BotSettings.toolsOff: List<String> get() = disabledBuiltinTools.orEmpty().filter { it in KnownTools }

/** The tools a bot reaches the person's own computers with. They go on and off together. */
val OwnersComputerTools: List<String> = KnownTools.filter { it.startsWith("user_computer_") }
