package com.nadi2.client.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.versionOption
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Config

/** The `nadi2` command. Today it only reports what it would talk to. */
class Nadi2Command : CliktCommand(name = "nadi2") {
    private val server: String by option("--server", help = "Nadi Bot server URL")
        .default(Nadi2Config.DEFAULT_BASE_URL)

    init {
        versionOption(AppInfo.VERSION, names = setOf("--version"), message = { "${AppInfo.NAME} CLI $it" })
    }

    override fun help(context: Context): String = "Command-line client for Nadi Bot."

    override fun run() {
        val config = Nadi2Config.fromUserInput(server)
        echo(describe(config))
    }

    companion object {
        fun describe(config: Nadi2Config): String =
            "${AppInfo.NAME} CLI ${AppInfo.VERSION}\nServer: ${config.baseUrl}"
    }
}

fun main(args: Array<String>) = Nadi2Command().main(args)
