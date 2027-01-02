package com.nadi2.client.ui.artifacts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HtmlPreviewTest {
    @Test
    fun thePolicyComesFirstAfterTheDoctype() {
        val page = htmlPreviewDocument("<!doctype html>\n<html><head><script src=\"https://evil.example/x.js\"></script></head><body>Hi</body></html>")
        assertTrue(page.startsWith("<!doctype html><meta http-equiv=\"Content-Security-Policy\" content=\"$HTML_PREVIEW_CSP\">"))
        assertTrue("<meta name=\"referrer\" content=\"no-referrer\">" in page)
        assertTrue(page.indexOf("Content-Security-Policy") < page.indexOf("evil.example"))
    }

    @Test
    fun aPageWithNoDoctypeGetsOneAndThePolicy() {
        val page = htmlPreviewDocument("<p>Hi</p>")
        assertTrue(page.startsWith("<!DOCTYPE html><meta http-equiv=\"Content-Security-Policy\""))
        assertTrue(page.endsWith("<p>Hi</p>"))
    }

    @Test
    fun thePolicyLoadsNothingFromTheNetwork() {
        val rules = HTML_PREVIEW_CSP.split(';').map { it.trim() }
        assertTrue("default-src 'none'" in rules)
        assertTrue("form-action 'none'" in rules)
        assertTrue("base-uri 'none'" in rules)
        assertEquals(emptyList(), rules.filter { "http" in it || "*" in it || "'self'" in it })
    }

    @Test
    fun onlyThePageItselfLoads() {
        assertTrue(htmlPreviewAllows("about:blank", mainFrame = true))
        assertTrue(htmlPreviewAllows("about:blank#section-2", mainFrame = true))
        assertFalse(htmlPreviewAllows("https://evil.example/", mainFrame = true))
        assertFalse(htmlPreviewAllows("http://localhost:8080/", mainFrame = true))
        assertFalse(htmlPreviewAllows("file:///etc/hosts", mainFrame = true))
        assertFalse(htmlPreviewAllows("javascript:alert(1)", mainFrame = true))
        assertFalse(htmlPreviewAllows("mailto:a@b.example", mainFrame = true))
        assertFalse(htmlPreviewAllows("about:blank", mainFrame = false))
        assertFalse(htmlPreviewAllows(null, mainFrame = true))
    }

    @Test
    fun kindsAndBadgesFollowTheTypeAndName() {
        assertEquals(ArtifactKind.MARKDOWN, artifactKind("text/markdown", "plan.md"))
        assertEquals(ArtifactKind.HTML, artifactKind("text/html", "page.html"))
        assertEquals(ArtifactKind.PDF, artifactKind("application/pdf", "report.pdf"))
        assertEquals(ArtifactKind.OTHER, artifactKind("application/zip", "data.zip"))
        assertEquals(ArtifactKind.TABLE, artifactKind("text/plain", "sales.CSV"))
        assertEquals(ArtifactKind.TABLE, artifactKind("text/tab-separated-values", "sales"))
        assertEquals(ArtifactKind.TEXT, artifactKind("application/json", "sales.json"))
        assertEquals(ArtifactKind.TEXT, artifactKind("application/yaml; charset=utf-8", "settings"))
        assertEquals(ArtifactKind.TEXT, artifactKind("application/pdf", "notes.TXT"))
        assertEquals(ArtifactKind.IMAGE, artifactKind("image/png", "notes.txt"))
        assertEquals("PDF", typeBadge("application/pdf", "report.pdf"))
        assertEquals("MD", typeBadge("text/markdown", "plan.md"))
        assertEquals("HTML", typeBadge("text/html", "page.html"))
    }

    @Test
    fun aChatOpensMarkdownAndTextByTypeOrName() {
        for ((name, type) in listOf(
            "plan.md" to "text/markdown", "plan.MD" to "application/octet-stream", "plan.markdown" to "", "plan.md" to "application/zip",
            "notes.txt" to "text/plain; charset=utf-8", "notes.txt" to "application/octet-stream", "notes.txt" to "application/pdf", "server.log" to "",
            "README" to "text/plain", "main.py" to "text/x-python", "data.json" to "application/json", "run" to "application/x-sh",
        )) assertTrue(opensAsWords(name, type), "$name as $type")
        for ((name, type) in listOf(
            "report.pdf" to "application/pdf", "page.html" to "text/html", "photos.zip" to "application/zip", "photos.zip" to "text/plain", "letter.docx" to "text/plain",
            "fares.csv" to "text/csv", "fares.csv" to "text/plain", "song.mp3" to "audio/mpeg", "README" to "application/octet-stream", "clip.mp4" to "video/mp4",
        )) assertFalse(opensAsWords(name, type), "$name as $type")
    }
}
