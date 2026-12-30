package com.nadi2.client.ui.pages

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import org.junit.Assume.assumeTrue
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.JUnitCore
import org.junit.runner.Request
import org.junit.runners.model.Statement

/**
 * Runs each test of a class in a process of its own, for tests that need a real window of the Mac's.
 *
 * Without a desktop session, as over SSH, Java's AWT starts headless and marks its process as a
 * daemon. From then on no window of that process gets a number: a pressed key finds no window, and
 * macOS ends the whole process ("window lacks ID") once a page shows in one. The mark does nothing
 * when AppKit was there first, so in a shared process the outcome hung on which test came first.
 */
internal class OwnProcess : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            if (System.getProperty(INSIDE) != null || !MacWebView.available) base.evaluate() else runApart(description)
        }
    }

    private fun runApart(test: Description) {
        val output = File.createTempFile("own-process", ".log")
        try {
            val java = File(System.getProperty("java.home"), "bin/java").path
            // The names of the tests have the target in brackets, which the method has not.
            val process = ProcessBuilder(java, "-ea", "-Xmx256m", "-D$INSIDE=true", OwnProcess::class.java.name, test.className, test.methodName.substringBefore('['))
                .apply { environment()["CLASSPATH"] = System.getProperty("java.class.path") }
                .redirectErrorStream(true)
                .redirectOutput(output)
                .start()
            try {
                val ended = process.waitFor(LIMIT_SECONDS, TimeUnit.SECONDS)
                assumeTrue("skipped in its own process:\n${output.readText()}", !ended || process.exitValue() != SKIPPED)
                if (!ended || process.exitValue() != 0) {
                    throw AssertionError("${if (ended) "ended with ${process.exitValue()}" else "did not end"} in its own process:\n${output.readText()}")
                }
            } finally {
                process.destroyForcibly()
            }
        } finally {
            output.delete()
        }
    }

    companion object {
        private const val INSIDE = "nadi2.test.ownProcess"
        private const val LIMIT_SECONDS = 120L

        /** How the process says that its test was skipped, which must not count as passed. */
        private const val SKIPPED = 3

        @JvmStatic
        fun main(arguments: Array<String>) {
            val (type, method) = arguments
            val result = JUnitCore().run(Request.method(Class.forName(type), method))
            result.failures.forEach { println(it.trace) }
            if (result.assumptionFailureCount > 0) exitProcess(SKIPPED)
            exitProcess(if (result.wasSuccessful() && result.runCount == 1) 0 else 1)
        }
    }
}
