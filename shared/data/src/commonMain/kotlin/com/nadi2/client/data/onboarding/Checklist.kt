package com.nadi2.client.data.onboarding

import com.nadi2.client.api.AppApiTransport
import kotlinx.serialization.Serializable

/** A first thing to do in a new account. */
enum class FirstStep(val wire: String) {
    MESSAGE("first_message"),
    APP("connect_app"),
    ROUTINE("create_routine"),
    SECOND_BOT("second_bot"),
}

/** The first things to do and which are done, for as long as the account is [eligible]. */
@Serializable
data class Checklist(val eligible: Boolean = false, val steps: List<Item> = emptyList()) {
    @Serializable
    data class Item(val id: String, val completed: Boolean = false)

    /** The steps this app knows, each with whether it is done. */
    val known: List<Pair<FirstStep, Boolean>> get() = steps.mapNotNull { item -> FirstStep.entries.firstOrNull { it.wire == item.id }?.let { it to item.completed } }
}

suspend fun AppApiTransport.checklist() = get("/onboarding/checklist", emptyList(), Checklist.serializer())
