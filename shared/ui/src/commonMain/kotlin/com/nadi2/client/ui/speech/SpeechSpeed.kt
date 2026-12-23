package com.nadi2.client.ui.speech

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.speech_speed_button
import com.nadi2.client.ui.video.SPEEDS
import org.jetbrains.compose.resources.stringResource

/** How fast this device plays spoken replies, kept between launches. */
@Stable
class SpeechSpeed(private val preferences: LocalPreferences = InMemoryLocalPreferences()) {
    var value: Float by mutableStateOf(preferences.string(KEY)?.toFloatOrNull()?.takeIf { saved -> SPEEDS.any { it.first == saved } } ?: 1f)
        private set

    val label: String get() = SPEEDS.first { it.first == value }.second

    fun set(speed: Float) {
        value = speed
        preferences.setString(KEY, speed.toString())
    }

    fun next() = set(SPEEDS[(SPEEDS.indexOfFirst { it.first == value } + 1) % SPEEDS.size].first)

    private companion object {
        const val KEY = "speech-speed"
    }
}

val LocalSpeechSpeed = staticCompositionLocalOf { SpeechSpeed() }

/** Goes through the speeds; what is playing follows at once. */
@Composable
internal fun SpeechSpeedButton(modifier: Modifier = Modifier) {
    val speed = LocalSpeechSpeed.current
    val name = stringResource(Res.string.speech_speed_button, speed.label)
    Nadi2Button(speed.label, speed::next, modifier.semantics { contentDescription = name }, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
}
