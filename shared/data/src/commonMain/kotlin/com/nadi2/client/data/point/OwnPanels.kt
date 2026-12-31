package com.nadi2.client.data.point

/**
 * This app's own panels over other apps. One can have the keyboard while another app looks in front, and lie over the
 * place a bot is about to use. Only these ever make way: what another app has there still stops the bot.
 */
interface OwnPanels {
    /**
     * Runs [act] while none of them has the keyboard or lies over [at], which is null for keys, and puts them back
     * afterwards. Nothing that is written in them is lost. Throws [PanelInUse], without running [act], when the person
     * goes on using one.
     */
    suspend fun <T> aside(at: ScreenPlace?, act: suspend () -> T): T

    /** There are none. */
    object None : OwnPanels {
        override suspend fun <T> aside(at: ScreenPlace?, act: suspend () -> T): T = act()
    }
}

/** The person is typing in a panel of this app, or pointing at something with it. */
class PanelInUse : Exception("The person is using a panel of this app")
