package com.nadi2.client.desktop.fake

/**
 * The computers the computer screens ask for: the travel bot's own, the person's devices, and the
 * hosted ones of the Space. The plain answers of [FakeNadi2Server] stay until [shown] is on. Every
 * name in it is made up, and the live screen's address leads nowhere.
 */
class FakeComputers {
    @Volatile
    var shown = false

    /** `running`, `booting`, `stopped`, `suspended` or `error`. */
    @Volatile
    var state = "running"

    /** The bot asked the person to do something on it. */
    @Volatile
    var asks = false

    @Volatile
    var diskFull: Int? = null

    /** How an erase ends: `erased`, `busy`, `failed` or, for one that never does, `slow`. */
    @Volatile
    var erase = "erased"

    /** Until when it stays awake, as an instant. */
    @Volatile
    var awakeUntil: String? = null

    /** What its screen shows, as an image in a data URL. */
    @Volatile
    var picture: String? = null

    /** A third computer, so that the default is beside one that is online and one that is not. */
    @Volatile
    var threeDevices = false

    /** Computers cost half of the usual price for some weeks. */
    @Volatile
    var promo = true

    @Volatile
    private var held = false

    private val access = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun reset() {
        shown = false
        state = "running"
        asks = false
        diskFull = null
        erase = "erased"
        awakeUntil = null
        held = false
        threeDevices = false
        promo = true
        access.clear()
        access += mapOf(FakeBots.RESEARCHER to "ask", FakeBots.WRITER to "never")
    }

    /** The JSON answer below `/api/app/`, or null for a path that is not one of these. */
    fun answer(path: String, post: Boolean, body: String): String? {
        if (!shown) return null
        val computer = path.substringAfter("bots/", "").substringAfter("/computer", "-")
        return when {
            path.startsWith("bots/") && computer != "-" -> onComputer(computer.removePrefix("/"), body)
            path == "devices" -> if (threeDevices) DEVICES.replaceFirst("}],", "},$THIRD_DEVICE],") else DEVICES
            path.startsWith("devices/") && path.endsWith("/bots") -> if (post) {
                val (bot, mode) = listOf("botId", "mode").map { Regex("\"$it\":\"([^\"]+)\"").find(body)!!.groupValues[1] }
                access[bot] = mode
                """{"mode":"$mode"}"""
            } else {
                BOTS.joinToString(",", """{"bots":[""", "]}") { (id, name, color) -> """{"botId":"$id","name":"$name","color":"$color","spaceId":"personal","spaceName":"Personal","mode":"${if ("d2" in path) "ask" else access[id] ?: "allow"}"}""" }
            }
            path.startsWith("spaces/") && path.endsWith("/computers") -> if (promo) CLOUD else CLOUD.replace("\"promoActive\":true", "\"promoActive\":false")
            else -> null
        }
    }

    /** The answer to an erase that does not simply work, with its status code; it waits for as long as a slow one takes. */
    suspend fun refusal(path: String): Pair<Int, String>? {
        if (!shown || !path.endsWith("/computer/erase")) return null
        return when (erase) {
            "slow" -> kotlinx.coroutines.awaitCancellation()
            "busy" -> 409 to """{"defined":false,"code":"COMPUTER_BUSY","status":409,"message":"Computer is busy"}"""
            "failed" -> {
                state = "error"
                500 to """{"defined":false,"code":"INTERNAL_SERVER_ERROR","status":500,"message":"Internal server error"}"""
            }
            else -> null
        }
    }

    private fun onComputer(action: String, body: String): String? = when (action) {
        "", "start", "stop", "keep-awake", "restart", "reset", "erase" -> {
            when (action) {
                "start" -> if (state != "running") state = "booting"
                "restart" -> state = "booting"
                "stop" -> state = "stopped"
                "erase" -> state = "running"
            }
            status()
        }
        "screen" -> """{"url":"https://example.test/novnc/session/${if (""""viewOnly":false""" in body) "control" else "view"}/made-up/vnc.html"}"""
        "takeover" -> {
            held = true
            """{"leaseId":"lease","expiresAt":"2099-01-01T00:00:00.000Z"}"""
        }
        "release" -> {
            held = false
            asks = false
            OK
        }
        "heartbeat", "disk-warning/dismiss" -> OK
        "preview" -> picture?.let { """{"image":"$it"}""" }
        else -> null
    }

    private fun status() = """{"botId":"${FakeBots.TRAVEL}","computerId":"c1","mode":"dedicated","kind":"cloud","state":"$state","controlHolder":"${if (held) "user" else "bot"}","controlBotId":null,"takeoverRequested":$asks,
        "screenAvailable":${state == "running"},"screenWidth":1280,"screenHeight":800,"homeRevision":null,"busyBotName":null,"canUpdate":false,"terminalAvailable":true,"canErase":true,"awakeUntil":${awakeUntil?.let { "\"$it\"" }}${diskFull?.let { ""","diskFullPercent":$it""" }.orEmpty()}}"""

    companion object {
        private const val OK = """{"ok":true}"""

        private val BOTS = listOf(
            Triple(FakeBots.NADI, "nadi", FakeBots.NADI_COLOR), Triple(FakeBots.RESEARCHER, "Researcher", FakeBots.RESEARCHER_COLOR),
            Triple(FakeBots.TRAVEL, "Travel planner", FakeBots.TRAVEL_COLOR), Triple(FakeBots.WRITER, "Writer", FakeBots.WRITER_COLOR),
        )

        private const val DEVICES = """{"devices":[{"deviceId":"d1","name":"Aina’s MacBook Pro","platform":"darwin","connected":true,"bound":true,"preferred":true,"needsUpdate":false},
            {"deviceId":"d2","name":"Studio Mac mini","platform":"darwin","connected":false,"bound":true,"preferred":false,"needsUpdate":false}],
            "phones":[{"deviceId":"p1","name":"Aina’s iPhone"}],"browsers":[{"deviceId":"w1","name":"Chrome on MacBook Pro"}]}"""

        private const val THIRD_DEVICE = """{"deviceId":"d3","name":"Office iMac","platform":"darwin","connected":true,"bound":true,"preferred":false,"needsUpdate":false}"""

        private const val PRICING = """"pricing":{"serverNow":"2026-12-27T00:00:00.000Z","promoEndsAt":"2027-02-01T16:00:00.000Z","promoActive":true,"lastPromoDay":"2027-02-01",
            "sizes":{"s":{"listMicros":200000,"effectiveMicros":100000},"m":{"listMicros":400000,"effectiveMicros":200000},"l":{"listMicros":800000,"effectiveMicros":400000}}},"enabledSizes":["s","m","l"]"""

        private val CLOUD = """[{"computerId":"team","scope":"team","unused":false,"kind":"cloud","name":null,"state":"running","configuredSize":"s","startedSize":"s","hasMachine":true,"savedBytes":19327352832,"savedAt":"2026-12-24T09:00:00.000Z","lastActiveAt":"2026-12-25T01:00:00.000Z",
            "bots":[{"id":"${FakeBots.NADI}","name":"nadi"},{"id":"${FakeBots.RESEARCHER}","name":"Researcher"},{"id":"${FakeBots.WRITER}","name":"Writer"}],"busyBotName":null,"canManage":true,$PRICING},
            {"computerId":"c1","scope":"dedicated","unused":false,"kind":"cloud","name":"Travel planner","state":"paused","configuredSize":"s","startedSize":null,"hasMachine":false,"savedBytes":2254857830,"savedAt":"2026-12-24T09:00:00.000Z","lastActiveAt":"2026-12-24T09:00:00.000Z",
            "bots":[{"id":"${FakeBots.TRAVEL}","name":"Travel planner"}],"busyBotName":null,"canManage":true,$PRICING}]"""
    }
}
