package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.data.offline.MemoryOfflineDisk
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart

/** One picture of [offlineShots]. */
internal class OfflineShot(val name: String, val malay: Boolean, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/**
 * Reading without a connection: the section in Settings, its question, switched off, and the app
 * started without a server on a device that kept the list and a chat. The first of each group is
 * drawn dark and in Malay too.
 */
internal fun offlineShots(
    server: FakeNadi2Server,
    phone: Boolean,
    dark: Boolean,
    home: @Composable (HomeStart, Destination, OfflineDisk) -> Unit,
    shot: (OfflineShot) -> Unit,
) {
    fun picture(name: String, first: Boolean = false, start: HomeStart = HomeStart(), destination: Destination = Destination.CHATS, interact: (ImageComposeScene, restart: () -> Unit, say: (String, String) -> String) -> Unit) {
        fun one(ms: Boolean) {
            val runs = mutableIntStateOf(0)
            val disk = MemoryOfflineDisk { System.currentTimeMillis() }
            shot(
                OfflineShot(
                    if (ms) "n7-$name-malay" else "n7-$name", ms,
                    interact = { scene ->
                        scene.settle(millis = 2_500)
                        interact(scene, { runs.intValue++ }) { en, malay -> if (ms) malay else en }
                    },
                ) { key(runs.intValue) { home(start, destination, disk) } },
            )
        }
        if (!dark || first) one(ms = false)
        if (!dark && first) one(ms = true)
    }

    val open = { scene: ImageComposeScene, say: (String, String) -> String ->
        if (phone) scene.press(say("General", "Umum"))
        scene.reveal(say("Offline reading", "Bacaan luar talian"))
    }
    val clear = { say: (String, String) -> String -> say("Clear kept chats and files", "Kosongkan chat dan fail yang disimpan") }
    picture("1-settings", first = true, destination = Destination.SETTINGS) { scene, _, say -> open(scene, say) }
    picture("1b-clear-question", destination = Destination.SETTINGS) { scene, _, say ->
        open(scene, say)
        scene.press(clear(say))
    }
    picture("1c-switched-off", destination = Destination.SETTINGS) { scene, _, say ->
        open(scene, say)
        scene.switchBeside(say("Keep chats on this device", "Simpan chat pada peranti ini"))
        scene.settle(millis = 700)
    }

    val withoutServer = { scene: ImageComposeScene, restart: () -> Unit ->
        server.down = true
        restart()
        scene.settle(millis = 6_000)
    }
    picture("2-chat-without-connection", first = true, start = HomeStart(chatWithBot = FakeBots.TRAVEL)) { scene, restart, _ -> withoutServer(scene, restart) }
    if (phone) picture("2b-list-without-connection") { scene, restart, _ -> withoutServer(scene, restart) }
}
