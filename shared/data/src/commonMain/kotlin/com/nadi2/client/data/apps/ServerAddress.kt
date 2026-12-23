package com.nadi2.client.data.apps

import io.ktor.http.URLParserException
import io.ktor.http.Url

/** Why a pasted server address cannot be used, by the web app's own rules. */
enum class AddressProblem { INVALID, NOT_HTTPS, CREDENTIALS, FRAGMENT, LOCAL_HOST, PATH }

/** What is wrong with [input] as the address of an app's own server, or null when it can be sent. */
fun addressProblem(input: String): AddressProblem? {
    val text = input.trim()
    val url = try {
        Url(text)
    } catch (_: URLParserException) {
        return AddressProblem.INVALID
    } catch (_: IllegalArgumentException) {
        return AddressProblem.INVALID
    }
    // Ktor reads words without a scheme as a path on localhost.
    if (text.substringAfter("://", "").isEmpty() || url.host.isEmpty() || text.any { it.isWhitespace() }) return AddressProblem.INVALID
    val host = url.host.lowercase()
    return when {
        url.protocol.name != "https" -> AddressProblem.NOT_HTTPS
        url.user != null || url.password != null -> AddressProblem.CREDENTIALS
        '#' in text -> AddressProblem.FRAGMENT
        host.startsWith("[") || ':' in host || IPV4.matches(host) || '.' !in host || LOCAL_SUFFIXES.any { host.endsWith(it) } -> AddressProblem.LOCAL_HOST
        !url.encodedPath.trimEnd('/').endsWith("/mcp") -> AddressProblem.PATH
        else -> null
    }
}

private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
private val LOCAL_SUFFIXES = listOf(".localhost", ".local", ".internal", ".home.arpa")
