package com.nadi2.client.core

/**
 * The sentences the shared code gives as a reason itself, where the server gave none. They are in
 * English, for the CLI and logs; the apps show each one in the chosen language.
 */
object AppMessages {
    const val NOT_REACHED: String = "Could not reach the server. Check your connection."
    const val NOT_SIGNED_IN: String = "Not signed in or the API key is not valid."
    const val UNREADABLE_ANSWER: String = "The server sent an answer this app cannot read."
    const val FILE_CANNOT_OPEN: String = "This file cannot be opened."
    const val FILE_TOO_LARGE: String = "The file is too large to open here."
    const val FILE_UNREADABLE: String = "The file could not be read."
    const val FILE_NOT_SAVED: String = "The file could not be saved."
    const val APP_NOT_LISTED: String = "This app is not in the catalog."
    const val PLUGIN_GONE: String = "This plugin is not there any more."
    const val NO_SIGN_IN_PAGE: String = "This app cannot open a sign-in page here."
    const val MICROSOFT_UNFINISHED: String = "The Microsoft sign-in did not finish."
    const val BROWSER_NOT_OPENED: String = "The browser could not open."
    const val COULD_NOT_CONNECT: String = "Could not connect"
    const val SIGN_IN_NOT_STARTED: String = "The server did not start the sign-in."
    const val SIGN_OUT_FIRST: String = "Sign out before you change the server."
    const val SERVER_ADDRESS: String = "Enter an https:// address, or http:// for a server on this computer."
    const val SIGN_IN_NOT_SAVED: String = "Could not save your sign-in on this device. Try again."
    const val VOICE_CANNOT_PLAY: String = "Could not play the voice. Try again."
    const val SIGN_IN_EXPIRED: String = "That sign-in has expired. Try again."
}

/** Why, as one sentence to show: a failed connection's own words are for a log. */
val Nadi2Error.said: String get() = if (this is Nadi2Error.Network) AppMessages.NOT_REACHED else message
