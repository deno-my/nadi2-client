package com.nadi2.client.ui.quotes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.MarkdownContent
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.markdownServerTexts
import com.nadi2.client.ui.theme.BubbleColors
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What a selection over each kind of text the app draws is quoted as. The server drops a passage it
 * does not find in its own rendering of the message, so each of these was checked against the
 * server's own rule. To check again, run this with NADI2_QUOTE_CASES set to a file: it then holds
 * the passage of every selection from one word to another, for the rule to be run on.
 */
@OptIn(ExperimentalTestApi::class)
class QuotedMarkdownUiTest {
    /** Markdown, and the passage of all of it. */
    private val drawn = listOf(
        "1. Tap *Messaged X*\n2. Open Billing" to "Tap Messaged X\nOpen Billing",
        "**Please try:**\n1. Tap \"Messaged X\".\n2. Open Billing and check.\n\n**Not tested:** build 11." to "Please try:\nTap \"Messaged X\".\nOpen Billing and check.\nNot tested: build 11.",
        "3. third\n4. fourth" to "third\nfourth",
        "- milk\n- eggs and **bread**\n  from the shop" to "milk\neggs and bread\nfrom the shop",
        "1. Pack\n   - shoes\n   - hat\n     1. sun hat\n2. Go" to "Pack\nshoes\nhat\nsun hat\nGo",
        "- one\n\n  - two\n\n- three" to "one\ntwo\nthree",
        "- [x] booked\n- [ ] paid" to "booked\npaid",
        "Run `npm test` now, then ``a `b` c``" to "Run npm test now, then a `b` c",
        "Before\n\n```kotlin\nfun main() {\n    println(\"hi\")\n}\n```\n\nAfter" to "Before\nfun main() {\n    println(\"hi\")\n}\nAfter",
        "| Hotel | Price |\n|---|--:|\n| **First** | RM 280 |\n| `b` | |\n\nBook soon" to "Hotel\nPrice\nFirst\nRM 280\nb\n\nBook soon",
        "See [the **meals** page](https://example.com/m), please" to "See the meals page, please",
        "Go to https://example.com/a?b=1&c=2 or <https://example.com/x> today." to "Go to https://example.com/a?b=1&c=2 or https://example.com/x today.",
        "**Bold *and italic* words**, _more_ and ~~gone~~ and snake_case_name, 2 * 3 * 4" to "Bold and italic words, more and gone and snake_case_name, 2 * 3 * 4",
        "***All of it*** and ** not bold ** at all" to "All of it and ** not bold ** at all",
        "# Title\n\nFirst paragraph.\n\nSecond one\non two lines.\n\n## Next *part*" to "Title\nFirst paragraph.\nSecond one\non two lines.\nNext part",
        "Take \$x^2 + y_1\$ for \\\$5 and \\(a+b\\) too" to "Take \$x^2 + y_1\$ for \$5 and (a+b) too",
        "The sum:\n\n\$\$\n\\sum_{i=1}^{n} i\n\$\$\n\nis known." to "The sum:\n\$\$\n\\sum_{i=1}^{n} i\n\$\$\nis known.",
        "Sama-sama 👩‍👩‍👧‍👦 selamat 🇲🇾 café" to "Sama-sama 👩‍👩‍👧‍👦 selamat 🇲🇾 café",
        "> A quoted *line*\n> - with an item\n\nMy answer" to "A quoted line\nwith an item\nMy answer",
        "Fish &amp; chips &lt; RM 20, \\*not italic\\* <b>loud</b>" to "Fish & chips < RM 20, *not italic* loud",
        "Title line\n=====\n\nHard\\\nbreak, C:\\Users, <me@example.com>" to "Title line\nHard\nbreak, C:\\Users, me@example.com",
        "A [ref][1] and [![img](https://e.co/a.png)](https://e.co) end\n\n[1]: https://example.com" to "A ref and  end",
        "<div>\nhidden\n</div>\n\n[not a link](https://e.co/a b)" to "[not a link](https://e.co/a b)",
        "Above\n\n---\n\nBelow" to "Above\nBelow",
    )

    private val own = listOf("1. *Not* Markdown\n2. `as written` https://example.com/a_b_c 👍\n\nLast line")

    private fun ComposeUiTest.selectAll(sources: List<String>, content: @Composable (String) -> Unit): List<List<AnnotatedString>> {
        var source by mutableStateOf(sources.first())
        lateinit var selection: SelectionState
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                key(source) {
                    selection = rememberSelectionState()
                    Box(Modifier.width(600.dp)) { SelectionContainer(selection) { content(source) } }
                }
            }
        }
        return sources.map {
            source = it
            waitForIdle()
            runOnIdle { selection.selectAll() }
            runOnIdle { selection.selectedTexts }
        }
    }

    private fun quote(source: String, texts: List<AnnotatedString>) = passagesOf(texts) { markdownServerTexts(source) }

    @Test
    fun allOfAMessageIsQuotedAsTheServerShowsIt() = runComposeUiTest {
        val selected = selectAll(drawn.map { it.first }) { BotBubble { MarkdownContent(it) } }
        drawn.forEachIndexed { i, (source, passage) ->
            assertEquals(listOf(passage).words(), quote(source, selected[i]).words(), source)
            assertEquals(1, quote(source, selected[i]).size)
        }
        dump("bot", drawn.map { it.first }, selected)
    }

    @Test
    fun yourOwnMessageIsQuotedAsYouWroteIt() = runComposeUiTest {
        val selected = selectAll(own) { UserBubble(it, BubbleColors(Color.Black, Color.White)) }
        assertEquals(own, selected.map { passagesOf(it) { emptyList() }.single() })
        dump("user", own, selected)
    }

    /** The server takes any space for any other. */
    private fun List<String>.words() = map { it.split(Regex("\\s+")).joinToString(" ") }

    private fun dump(role: String, sources: List<String>, selected: List<List<AnnotatedString>>) {
        val file = System.getenv("NADI2_QUOTE_CASES") ?: return
        val cases = buildJsonArray {
            sources.forEachIndexed { i, source ->
                add(buildJsonObject {
                    put("role", role)
                    put("text", source)
                    putJsonArray("passages") { selections(selected[i]).flatMap { quote(source, it) }.distinct().forEach { add(it) } }
                })
            }
        }
        File("$file.$role.json").writeText(cases.toString())
    }

    /** Every selection from the start or middle of a word to the end or middle of another, as Compose gives it. */
    private fun selections(texts: List<AnnotatedString>): Sequence<List<AnnotatedString>> = sequence {
        val cuts = texts.map { text -> (Regex("\\S+").findAll(text.text).flatMap { listOf(it.range.first, it.range.first + (it.value.length + 1) / 2, it.range.last + 1) } + 0 + text.length).filter { it <= text.length && !(it in 1..<text.length && text.text[it].isLowSurrogate()) }.distinct().sorted().toList() }
        for (from in texts.indices) for (a in cuts[from]) for (to in from..texts.lastIndex) for (b in cuts[to]) {
            if (from == to && b <= a) continue
            yield((from..to).map { i -> texts[i].subSequence(if (i == from) a else 0, if (i == to) b else texts[i].length) })
        }
    }
}
