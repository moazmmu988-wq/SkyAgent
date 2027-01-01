package com.skyagent

/**
 * What an element is called. A button carries its words on itself; a list row often
 * carries them in a child TextView, so a row read only from its own node comes back
 * blank - and a blank row cannot be chosen by anything, model or person.
 */
object ElementWords {
    /** Its own words first, then the words inside it, then the resource id as a last resort. */
    fun label(own: List<String>, inside: List<String>, res: String): String {
        val mine = distinct(own)
        if (mine.isNotEmpty()) return mine.joinToString(" ")
        val inner = distinct(inside)
        if (inner.isNotEmpty()) return inner.joinToString(" ")
        return res
    }

    /** A row often says the same thing twice, once in an icon and once in its text. */
    private fun distinct(words: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (w in words) {
            val flat = w.trim()
            if (flat.isNotEmpty()) out.add(flat)
        }
        return out.toList()
    }
}
