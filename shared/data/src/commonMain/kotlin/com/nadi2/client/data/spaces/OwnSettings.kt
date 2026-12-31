package com.nadi2.client.data.spaces

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Whether the space this acts in has a [setting] of its own, such as [SpacesApi.OWN_VOICE], where it does not follow
 * the account. The server answers for the copy it is asked for, also when that is not the one in use, so this is
 * asked first. A failure says that it is not known.
 */
internal suspend fun AppApiTransport.spaceHasOwn(setting: String): Nadi2Result<Boolean> =
    when (val own = get("/space-settings", emptyList(), ListSerializer(String.serializer()))) {
        is Nadi2Result.Success -> Nadi2Result.Success(setting in own.value)
        // A server without the route has only the account's settings.
        is Nadi2Result.Failure -> if ((own.error as? Nadi2Error.Http)?.status == 404) Nadi2Result.Success(false) else own
    }
