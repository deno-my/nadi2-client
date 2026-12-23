package com.nadi2.client.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The web's own cases, so the apps ask about the same addresses. */
class EmailTypoTest {
    @Test
    fun aMistypedDomainIsCorrected() {
        for ((typed, meant) in listOf(
            "sam@gmail.con" to "sam@gmail.com",
            "sam@gamil.com" to "sam@gmail.com",
            "sam@gmailc.om" to "sam@gmail.com",
            "sam@gmai.com" to "sam@gmail.com",
            "sam@outloook.com" to "sam@outlook.com",
            "sam@qq.con" to "sam@qq.com",
            "Sam@GMAIL.CON " to "Sam@gmail.com",
            "sam@example.con" to "sam@example.com",
            "sam@gmailcom" to "sam@gmail.com",
        )) assertEquals(meant, suggestEmailCorrection(typed), typed)
    }

    @Test
    fun aRealDomainIsLeftAlone() {
        for (email in listOf("sam@gmail.com", "sam@gmx.de", "sam@hotmail.co.uk", "sam@company.co", "sam@yahoo.ca", "sam@gm.com", "sam@cloud.com", "sam@${"x".repeat(100_000)}.com", "sam", "@gmail.con", "sam@"))
            assertNull(suggestEmailCorrection(email), email.take(40))
    }
}
