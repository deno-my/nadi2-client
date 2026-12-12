package com.nadi2.client.data.prefs

import android.content.Context

/** Preferences in a private SharedPreferences file of their own. */
class SharedPreferencesLocalPreferences(context: Context) : LocalPreferences {
    private val prefs = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override fun boolean(key: String): Boolean? =
        if (prefs.contains(key)) prefs.getBoolean(key, false) else null

    override fun setBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun string(key: String): String? = prefs.getString(key, null)

    override fun setString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    private companion object {
        const val FILE_NAME = "nadi2_preferences"
    }
}
