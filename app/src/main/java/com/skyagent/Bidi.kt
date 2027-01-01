package com.skyagent

/**
 * Arabic runs right to left and Latin and digits run left to right, so a sentence that mixes
 * them can have its pieces reordered by the renderer: "1.27 GB" comes out as "GB 1.27", and
 * ".gguf" jumps to the front of the line. Wrapping the Latin or numeric run in a first-strong
 * isolate (U+2066 … U+2069) keeps it in its own run, so the sentence reads in the order it was
 * written. Every string that mixes the two goes through here.
 */
fun iso(value: String): String = "\u2066$value\u2069"
