package com.nadi2.client.data.thread

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ComposerMenuTest {
    private val report = Skill("1", "weekly-report", "Writes the Friday summary")
    private val pdf = Skill("2", "pdf", "Read and create PDF files")
    private val notion = MentionApp("a", "Notion", connected = true)
    private val drive = MentionApp("b", "Google Drive", connected = true)
    private val outlook = MentionApp("c", "Outlook", connected = true, connectionId = "c")

    @Test
    fun aSlashOpensAtTheStartAndAfterASpace() {
        assertEquals(MenuQuery(0, 1, ""), slashQuery("/"))
        assertEquals(MenuQuery(0, 4, "re"), slashQuery(" /re"))
        assertEquals(MenuQuery(0, 9, "chat set"), slashQuery("/chat set"))
        assertEquals(MenuQuery(4, 8, "pdf"), slashQuery("Use /pdf"))
        assertEquals(MenuQuery(6, 7, ""), slashQuery("Hello\n/"))
    }

    @Test
    fun pathsAddressesAndProseDoNotOpenIt() {
        for (text in listOf("https://nadi.bot", "yes / no", "is it 1 /", "run /tools/build", "a/b", "/ then")) assertNull(slashQuery(text), text)
        assertNull(slashQuery("/pdf", caret = 2), "the word goes on after the caret")
    }

    @Test
    fun skillsMatchByNameAndAtTheStartByDescriptionToo() {
        assertEquals(listOf(report), slashSkills(MenuQuery(0, 7, "friday"), listOf(report, pdf)))
        assertEquals(emptyList(), slashSkills(MenuQuery(4, 11, "friday"), listOf(report, pdf)))
        assertEquals(listOf(pdf), slashSkills(MenuQuery(0, 1, ""), listOf(report, pdf), picked = listOf(report)))
        assertEquals(SLASH_SKILLS_SHOWN, slashSkills(MenuQuery(0, 1, ""), List(20) { Skill("$it", "s$it") }).size)
    }

    @Test
    fun actionsAreOnlyOfferedAtTheStart() {
        val names = { action: SlashAction -> listOf(action.name) }
        assertEquals(listOf(SlashAction.USAGE), slashActions(MenuQuery(0, 4, "usa"), SlashAction.entries, names))
        assertEquals(emptyList(), slashActions(MenuQuery(3, 7, "usa"), SlashAction.entries, names))
    }

    @Test
    fun anAtSignOpensAfterASpaceAndNotInAnAddress() {
        assertEquals(MenuQuery(4, 7, "no"), mentionQuery("Ask @no"))
        assertEquals(MenuQuery(0, 7, "Not"), mentionQuery("@Notion", caret = 4))
        assertNull(mentionQuery("me@example"))
        assertNull(mentionQuery("Ask @Notion", picked = listOf("Notion")))
        assertNull(mentionQuery("Ask @Google Drive", caret = 11, picked = listOf("Google Drive")))
    }

    @Test
    fun aNameThatStartsWithTheWordComesFirst() {
        assertEquals(listOf(outlook, notion, drive), mentionOptions(listOf(notion, drive, outlook), "o") { it.name })
        assertEquals(emptyList(), mentionOptions(listOf(notion), "x") { it.name })
    }

    @Test
    fun skillsLeadTheMessageAndAppsLeaveItsText() {
        assertEquals(OutgoingText("/pdf\n/weekly-report\nMake it"), outgoingText(" Make it ", listOf(pdf, report)))
        assertEquals(OutgoingText("/pdf"), outgoingText("", listOf(pdf)))
        assertEquals(
            OutgoingText("Look in for the plan\n\nUse these connectors if relevant: Google Drive, Notion."),
            outgoingText("Look in @Google Drive @Notion for the plan", apps = listOf(drive, notion)),
        )
        assertEquals(OutgoingText("Any mail today?", listOf("c")), outgoingText("Any mail today? @Outlook", apps = listOf(outlook)))
        assertEquals(OutgoingText("@Outlook", listOf("c")), outgoingText("@Outlook ", apps = listOf(outlook)))
        // Picked and then deleted from the text.
        assertEquals(OutgoingText("Hello"), outgoingText("Hello", apps = listOf(notion)))
        // An app whose sign-in lapsed is named in words, as the server refuses it as a connection.
        assertEquals("Use these connectors if relevant: Outlook.", outgoingText("@Outlook", apps = listOf(outlook.copy(connected = false))).text)
    }
}
