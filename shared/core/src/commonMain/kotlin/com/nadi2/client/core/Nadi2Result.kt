package com.nadi2.client.core

/** Outcome of an operation that can fail in an expected way. */
sealed interface Nadi2Result<out T> {
    data class Success<out T>(val value: T) : Nadi2Result<T>
    data class Failure(val error: Nadi2Error) : Nadi2Result<Nothing>
}

/** Errors the apps know how to show to a person. */
sealed interface Nadi2Error {
    val message: String

    /** The server could not be reached. */
    data class Network(override val message: String) : Nadi2Error

    /** The server answered 401 or 403. Usually a missing or revoked API key. */
    data class Unauthorized(override val message: String = "Not signed in or the API key is not valid.") : Nadi2Error

    /**
     * The server answered with another non-success status code, and the error [code] it named, if any.
     * [reason] is the `data.reason` some refusals carry, such as `template_changed`.
     */
    data class Http(val status: Int, override val message: String, val code: String? = null, val reason: String? = null) : Nadi2Error

    /** Anything else. */
    data class Unexpected(override val message: String) : Nadi2Error
}

inline fun <T, R> Nadi2Result<T>.map(transform: (T) -> R): Nadi2Result<R> = when (this) {
    is Nadi2Result.Success -> Nadi2Result.Success(transform(value))
    is Nadi2Result.Failure -> this
}

fun <T> Nadi2Result<T>.getOrNull(): T? = (this as? Nadi2Result.Success)?.value
