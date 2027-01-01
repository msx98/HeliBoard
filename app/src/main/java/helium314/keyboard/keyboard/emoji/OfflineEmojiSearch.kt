// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji

import android.content.Context
import java.text.Normalizer
import java.util.Locale

/** A small, immutable, APK-bundled index. No network or installed dictionary required. */
object OfflineEmojiSearch {
    internal data class Entry(val emoji: String, val name: String, val searchable: String) {
        val normalizedName = normalize(name)
        val tokens = searchable.split(' ')
    }
    private class Index(val entries: List<Entry>) {
        val descriptions = entries.asReversed().associate { it.emoji to it.name }
    }

    @Volatile private var cachedIndex: Index? = null

    private val aliases = mapOf(
        "😂" to "lol laugh laughing tears funny", "🤣" to "rofl lol laugh funny",
        "😭" to "sad sob crying tears", "🥺" to "please puppy eyes sad", "😱" to "scared shock scream",
        "😊" to "happy smile blush", "😀" to "happy smile", "😃" to "happy smile",
        "❤️" to "love red heart", "💕" to "love hearts", "💔" to "heartbreak sad",
        "👍" to "like yes approve thumbs up", "👎" to "dislike no thumbs down",
        "🙏" to "pray prayer thanks please high five", "💀" to "dead death skull",
        "🦖" to "dinosaur t rex trex", "🦕" to "dinosaur brontosaurus",
        "🧃" to "juice box apple drink", "🍴" to "cutlery fork knife",
        "🍊" to "orange tangerine mandarin", "🇺🇸" to "usa america united states",
        "🇬🇧" to "uk britain england united kingdom", "🇮🇱" to "israel israeli"
    )

    private val combiningMarks = Regex("\\p{M}+")
    private val wordSeparators = Regex("[^\\p{L}\\p{N}]+")

    private fun normalize(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
        .replace(combiningMarks, "").replace(wordSeparators, " ").trim()

    private fun index(context: Context): Index {
        cachedIndex?.let { return it }
        return synchronized(this) {
            cachedIndex ?: context.assets.open("emoji/search.tsv").bufferedReader().useLines { lines ->
                Index(parse(lines))
            }.also { cachedIndex = it }
        }
    }

    @JvmStatic fun description(context: Context, emoji: String): String? =
        index(context).descriptions[emoji]

    internal fun parse(lines: Sequence<String>): List<Entry> =
        lines.filterNot { it.startsWith("#") }.mapNotNull { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size != 2) null else Entry(parts[0], parts[1], normalize(parts[1] + " " + aliases[parts[0]].orEmpty()))
        }.toList()

    fun search(context: Context, query: String): List<String> = search(index(context).entries, query)

    internal fun search(entries: List<Entry>, query: String): List<String> {
        val q = normalize(query)
        if (q.isEmpty()) return entries.filter { it.emoji == query.trim() }.map { it.emoji }
        val words = q.split(' ')
        return entries.asSequence().mapNotNull { entry ->
            val tokens = entry.tokens
            val score = when {
                entry.normalizedName == q -> 0
                entry.searchable.startsWith(q) -> 1
                words.all { word -> tokens.any { it.startsWith(word) } } -> 2
                words.all { it in entry.searchable } -> 3
                else -> return@mapNotNull null
            }
            entry to score
        }.sortedBy { it.second }.map { it.first.emoji }.toList()
    }
}
