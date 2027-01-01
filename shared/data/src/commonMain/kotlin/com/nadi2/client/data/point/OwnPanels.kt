package com.nadi2.client.data.point

/**
 * This app's own windows over other apps. One can have the keyboard while another app looks in front, and lie over the
 * place a bot is about to use. Only these ever make way: what another app has there still stops the bot. One that asks
 * the person something never does.
 */
interface OwnPanels {
    /**
     * Runs [work], which has them make way as it needs. What made way stays away until [work] ends, however it ends, and
     * is then back as it was, with what is written in it and the keyboard if it had that.
     */
    suspend fun <T> aside(work: suspend (Room) -> T): T

    /** Each of these throws [PanelInUse] or [PanelAsks], and has then moved nothing more. */
    interface Room {
        /** Returns once no panel has the keyboard or lies over [at], which is null for keys. */
        suspend fun clear(at: ScreenPlace?)

        /** Before the window of [process] is raised over those of our windows that are at [above] now. */
        suspend fun goBehind(process: Long, above: List<ScreenBox>)

        /** All of them are back early, as the person is waited for. */
        suspend fun back()
    }

    /** There are none that could make way. */
    object None : OwnPanels {
        private object Nothing : Room {
            override suspend fun clear(at: ScreenPlace?) = Unit
            override suspend fun goBehind(process: Long, above: List<ScreenBox>) = throw PanelAsks()
            override suspend fun back() = Unit
        }

        override suspend fun <T> aside(work: suspend (Room) -> T): T = work(Nothing)
    }
}

/** The person is typing in a panel of this app, or pointing at something with it. */
class PanelInUse : Exception("The person is using a panel of this app")

/** A window of this app that is in the way has a question only the person may answer. */
class PanelAsks : Exception("A window of this app asks the person something")
