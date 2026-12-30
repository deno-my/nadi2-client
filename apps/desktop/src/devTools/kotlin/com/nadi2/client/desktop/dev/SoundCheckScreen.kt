package com.nadi2.client.desktop.dev

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.nadi2.client.data.calls.AudioEnd
import com.nadi2.client.data.calls.SpeechMoment
import com.nadi2.client.desktop.macCallAudio
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.math.roundToInt

internal fun soundCheckWindow() = application {
    val scope = rememberCoroutineScope()
    val check = remember { SoundCheck(scope, ::macCallAudio) }
    Window(onCloseRequest = ::exitApplication, state = WindowState(size = DpSize(560.dp, 560.dp)), title = "Sound check") {
        Nadi2Theme { SoundCheckScreen(check) }
    }
}

@Composable
internal fun SoundCheckScreen(check: SoundCheck) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Column(Modifier.fillMaxSize().background(colors.background).padding(24.dp), Arrangement.spacedBy(16.dp)) {
        BasicText("Sound check", style = type.title.copy(color = colors.foreground))
        BasicText("Only for development. What the microphone hears stays in memory and is gone when you stop.", style = type.body.copy(color = colors.mutedForeground))
        BasicText(stateOf(check), style = type.body.copy(color = colors.foreground))
        BasicText(turnOf(check), style = type.body.copy(color = colors.foreground))
        // From 60 decibels below the loudest up to it.
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(colors.muted)) {
            Box(Modifier.fillMaxWidth(((check.decibels + 60) / 60).coerceIn(0f, 1f)).fillMaxHeight().background(colors.primary))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Nadi2Button(if (check.isOn) "Stop" else "Start", { if (check.isOn) check.stop() else check.start() })
            Nadi2Button("Play the test voice", check::speak, enabled = check.isOpen, variant = ButtonVariant.OUTLINE)
            Nadi2Button("Stop the voice", check::quiet, enabled = check.speaks, variant = ButtonVariant.OUTLINE)
        }
        Nadi2Button("Hear the microphone", check::playBack, enabled = check.isOpen, variant = ButtonVariant.OUTLINE)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Nadi2Button(if (check.muted) "Unmute" else "Mute", { check.mute(!check.muted) }, variant = ButtonVariant.OUTLINE)
            Nadi2Button(if (check.ringing) "Stop ringing" else "Ring", { check.ring(!check.ringing) }, variant = ButtonVariant.OUTLINE)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (speed in listOf(1f, 1.25f, 1.5f, 2f)) {
                Nadi2Button("${speed.toString().removeSuffix(".0")}x", { check.speed(speed) }, variant = if (check.speed == speed) ButtonVariant.PRIMARY else ButtonVariant.OUTLINE)
            }
        }
    }
}

private fun turnOf(check: SoundCheck): String = when (check.moment) {
    null -> "Turn by turn: waiting for you to speak."
    SpeechMoment.BEGAN -> "Turn by turn: you are speaking."
    SpeechMoment.FINISHED -> "Turn by turn: you finished. A call would send ${(check.turn * 10).roundToInt() / 10f} seconds."
    SpeechMoment.NOTHING -> "Turn by turn: you said nothing for a while."
}

private fun stateOf(check: SoundCheck): String = when {
    check.end == AudioEnd.MICROPHONE_REFUSED -> "The microphone is not allowed. Allow Nadi Bot in System Settings, Privacy & Security, Microphone."
    check.end == AudioEnd.NO_MICROPHONE -> "No microphone works."
    check.end != null -> "The sound stopped. It works only in the packaged app, not from Gradle."
    !check.isOn -> "Off. The microphone is closed."
    !check.isOpen -> "Opening the microphone."
    else -> "${if (check.muted) "Muted" else "Listening"}${if (check.speaks) ", the voice speaks" else ""}. Microphone ${check.decibels.roundToInt()} dB, gaps ${check.gaps}."
}
