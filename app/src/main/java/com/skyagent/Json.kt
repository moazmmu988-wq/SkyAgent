package com.skyagent

/** Just enough JSON to write the prompt: quoting a label the way json.dumps does. */
object Json {
    fun quote(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (c in value) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
            }
        }
        out.append('"')
        return out.toString()
    }

    /**
     * The smallest reader that can take the Decisions API's answer apart: objects, arrays,
     * strings, numbers, true/false/null. Not a general parser; it exists so the reply can be
     * checked against the options we sent instead of being trusted.
     */
    fun parse(text: String): Any? {
        var i = 0
        fun ws() { while (i < text.length && text[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            if (i >= text.length) throw IllegalArgumentException("unexpected end of JSON")
            return when (text[i]) {
                '{' -> {
                    i++
                    val out = LinkedHashMap<String, Any?>()
                    ws()
                    if (i < text.length && text[i] == '}') { i++; return out }
                    while (true) {
                        ws()
                        val k = value() as String
                        ws()
                        require(i < text.length && text[i] == ':') { "expected : at $i" }
                        i++
                        out[k] = value()
                        ws()
                        if (i < text.length && text[i] == ',') { i++; continue }
                        require(i < text.length && text[i] == '}') { "expected } at $i" }
                        i++
                        return out
                    }
                    out
                }
                '[' -> {
                    i++
                    val out = ArrayList<Any?>()
                    ws()
                    if (i < text.length && text[i] == ']') { i++; return out }
                    while (true) {
                        out.add(value())
                        ws()
                        if (i < text.length && text[i] == ',') { i++; continue }
                        require(i < text.length && text[i] == ']') { "expected ] at $i" }
                        i++
                        return out
                    }
                    out
                }
                '"' -> {
                    i++
                    val sb = StringBuilder()
                    while (i < text.length && text[i] != '"') {
                        val c = text[i]
                        if (c == '\\') {
                            i++
                            when (val e = text[i]) {
                                'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                                'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                                'u' -> { sb.append(text.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                                else -> sb.append(e)
                            }
                        } else sb.append(c)
                        i++
                    }
                    i++
                    sb.toString()
                }
                't' -> { i += 4; true }
                'f' -> { i += 5; false }
                'n' -> { i += 4; null }
                else -> {
                    val start = i
                    while (i < text.length && (text[i].isDigit() || text[i] in "-+.eE")) i++
                    text.substring(start, i).toDouble()
                }
            }
        }
        return value()
    }
}
