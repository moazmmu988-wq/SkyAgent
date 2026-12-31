package com.skyagent

/**
 * What an element is called. A button carries its words on itself; a list row often
 * carries them in a child TextView, so a row read only from its own node comes back
 * blank - and a blank row cannot be chosen by anything, model or person.
 */
object ElementWords {
    /** Its own words first, then the words inside it, then the resource id as a last resort. */
    fun label(own: List<String>, inside: List<String>, res: String): String {
        val mine = own.map { it.trim() }.filter { it.isNotEmpty() }
        if (mine.isNotEmpty()) return mine.joinToString(" ")
        val inner = inside.map { it.trim() }.filter { it.isNotEmpty() }
        if (inner.isNotEmpty()) return inner.joinToString(" ")
        return res
    }
}
