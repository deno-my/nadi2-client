package com.nadi2.client.data.offline

import com.nadi2.client.api.Nadi2Json
import kotlinx.serialization.KSerializer

/** One answer of the server that the device keeps as [name], so that what it shows does not come up late. */
class KeptValue(private val store: OfflineStore, private val name: String) {
    /** The answer as it was last kept; null when there is none, or not one this app can read. */
    suspend fun <T> read(serializer: KSerializer<T>): T? =
        store.value(name)?.let { value -> OfflineStore.guarded { Nadi2Json.decodeFromJsonElement(serializer, value) } }

    fun <T> keep(serializer: KSerializer<T>, value: T) = store.keep(name, Nadi2Json.encodeToJsonElement(serializer, value))
}
