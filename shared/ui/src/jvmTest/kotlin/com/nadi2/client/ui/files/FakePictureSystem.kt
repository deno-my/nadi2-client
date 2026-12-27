package com.nadi2.client.ui.files

import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A clipboard of a test, which leaves the computer's own alone. It [takes] what it is given, or refuses it. */
internal class FakePictureClipboard(private val scope: CoroutineScope, private val takes: Boolean = true) : PictureClipboard {
    @Volatile
    var copied: CopiedPicture? = null

    override fun copy(read: suspend () -> CopiedPicture?, done: (Boolean) -> Unit) {
        scope.launch {
            val picture = read()
            if (takes) copied = picture
            done(takes && picture != null)
        }
    }
}

/** What a system does with files, for a test: each save ends as the next of [outcomes], the last one again and again. */
internal class FakeFileActions(private vararg val outcomes: SaveOutcome, private val folder: SaveAllResult? = null) : FileActions {
    val saved = mutableListOf<String>()
    val together = mutableListOf<List<String>>()

    override val canShare = true

    override fun open(path: String, name: String, onFailed: () -> Unit) = Unit

    override fun save(path: String, name: String, picture: Boolean, done: (SaveResult) -> Unit) {
        val outcome = outcomes[saved.size.coerceAtMost(outcomes.lastIndex)]
        saved += name
        done(SaveResult(outcome))
    }

    override fun saveAll(pictures: List<NamedFile>, done: (SaveAllResult) -> Unit) {
        together += pictures.map { it.name }
        folder?.let(done) ?: super.saveAll(pictures, done)
    }

    override fun share(path: String, name: String, anchor: Rect?) = Unit
}
