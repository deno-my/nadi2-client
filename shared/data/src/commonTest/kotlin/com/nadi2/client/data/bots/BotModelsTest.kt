package com.nadi2.client.data.bots

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BotModelsTest {
    private val opus = BotModel("openrouter", "claude-opus-5.5", credentialId = "c1", thinking = "high")
    private val gemini = BotModel("openrouter", "gemini-3-pro", credentialId = "c1", thinking = "low")
    private val haiku = BotModel("anthropic", "claude-haiku-5-5", credentialId = "c2", thinking = "off")
    private val models = BotModels(opus, listOf(gemini, haiku))

    @Test
    fun aNewMainKeepsTheBackupsInOrder() {
        val next = models.withMain(BotModel("deepseek", "deepseek-v4"))
        assertEquals(BotModel("deepseek", "deepseek-v4"), next.main)
        assertEquals(listOf(gemini, haiku), next.backups)
        assertEquals(listOf(BotModel("deepseek", "deepseek-v4"), gemini, haiku), next.toSave)
    }

    @Test
    fun aBackupThatBecomesTheMainLeavesTheBackupsAndKeepsItsConnection() {
        val next = models.withMain(BotModel("anthropic", "claude-haiku-5-5"))
        assertEquals(BotModel("anthropic", "claude-haiku-5-5", credentialId = "c2"), next.main)
        assertEquals(listOf(gemini), next.backups)
    }

    @Test
    fun onlyOneOfTwoBackupsOnTheSameModelLeaves() {
        val otherKey = haiku.copy(credentialId = "c3")
        val next = BotModels(opus, listOf(haiku, otherKey)).withMain(BotModel("anthropic", "claude-haiku-5-5"))
        assertEquals("c2", next.main?.credentialId)
        assertEquals(listOf(otherKey), next.backups)
    }

    @Test
    fun pickingTheMainAgainChangesNothing() {
        assertSame(models, models.withMain(BotModel("openrouter", "claude-opus-5.5")))
        val azure = BotModels(BotModel("azure-openai-responses", "gpt-6", thinking = "low"))
        assertSame(azure, azure.withMain(BotModel("azure", "gpt-6")))
    }

    @Test
    fun theDefaultDropsTheModelItsThinkingAndTheBackups() {
        val next = models.withDefault()
        assertTrue(next.followsDefault)
        assertTrue(next.backups.isEmpty())
        assertNull(next.thinking)
        assertTrue(next.toSave.isEmpty())
        val onDefault = BotModels(null, defaultThinking = "low")
        assertSame(onDefault, onDefault.withDefault())
    }

    @Test
    fun aThinkingChangeKeepsTheModelAndTheBackups() {
        assertEquals(listOf(opus.copy(thinking = "low"), gemini, haiku), models.withThinking("low").toSave)
        assertEquals("low", BotModels(null).withThinking("low").thinking)
    }

    @Test
    fun backupsAreAddedLastUpToFiveAndNeverTwice() {
        val added = models.addBackup(BotModel("deepseek", "deepseek-v4"))
        assertEquals("deepseek-v4", added.backups.last().modelId)
        assertSame(models, models.addBackup(BotModel("openrouter", "gemini-3-pro")), "already a backup")
        assertSame(models, models.addBackup(BotModel("openrouter", "claude-opus-5.5")), "the main model")
        val full = (1..8).fold(BotModels(opus)) { list, n -> list.addBackup(BotModel("x", "m$n")) }
        assertEquals(listOf("m1", "m2", "m3", "m4", "m5"), full.backups.map { it.modelId })
        assertFalse(full.canAddBackup)
        val onDefault = BotModels(null)
        assertSame(onDefault, onDefault.addBackup(gemini), "a bot on the default has no backups of its own")
    }

    @Test
    fun backupsMoveAndGo() {
        assertEquals(listOf(haiku, gemini), models.moveBackup(1, 0).backups)
        assertEquals(opus, models.moveBackup(1, 0).main)
        assertSame(models, models.moveBackup(0, -1))
        assertSame(models, models.moveBackup(1, 2))
        assertEquals(listOf(haiku), models.removeBackup(0).backups)
        assertSame(models, models.removeBackup(2))
    }

    @Test
    fun aBackupChangesInPlace() {
        assertEquals(listOf(gemini.copy(thinking = "high"), haiku), models.replaceBackup(0, gemini.copy(thinking = "high")).backups)
        assertEquals("deepseek-v4", models.replaceBackup(1, BotModel("deepseek", "deepseek-v4")).backups[1].modelId)
        assertSame(models, models.replaceBackup(0, BotModel("anthropic", "claude-haiku-5-5")), "already the other backup")
    }

    private fun model(vararg levels: String) = ModelChoice("x", "m", "M", recommended = false, thinkingLevels = levels.toList())

    @Test
    fun aModelOffersTheLevelsItHas() {
        val all = model("off", "minimal", "low", "medium", "high", "xhigh")
        assertEquals(listOf("off", "low", "medium", "high"), all.thinkingOptions(null))
        assertEquals(listOf("off", "low", "medium", "high", "xhigh"), all.thinkingOptions("xhigh"))
        assertEquals(listOf("low", "high"), model("low", "high").thinkingOptions(null))
        assertEquals(emptyList(), model().thinkingOptions(null))
        assertEquals(emptyList(), model("off").thinkingOptions(null))
    }

    @Test
    fun theDefaultLevelIsMediumOrTheNearestAndIsNotSaved() {
        assertEquals("medium", model("off", "low", "medium", "high").defaultThinking())
        assertEquals("high", model("low", "high").defaultThinking())
        assertEquals("low", model("off", "low").defaultThinking())
        assertEquals("off", model("off").defaultThinking())
        assertNull(model().defaultThinking())
        assertNull(model("low", "medium").savedThinking("medium"))
        assertEquals("low", model("low", "medium").savedThinking("low"))
    }

    @Test
    fun aRoleTakesTenBackupsAndStillDoesAfterItsModelChanges() {
        val role = BotModels(BotModel("p", "main"), maxBackups = MAX_ROLE_BACKUPS).withMain(BotModel("p", "other"))
        val full = (1..12).fold(role) { models, n -> models.addBackup(BotModel("p", "b$n")) }
        assertEquals(10, full.backups.size)
        assertFalse(full.canAddBackup)
        assertTrue(full.removeBackup(0).canAddBackup)
    }
}
