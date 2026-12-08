package id.mrobis.siobi.miror.update

/**
 * Parser JSON minimal sesuai RFC 8259 tanpa dependensi eksternal,
 * digunakan untuk mem-parse respons JSON GitHub Releases API secara akurat
 * termasuk objek bersarang dan urutan escape string.
 */
sealed class JsonValue {
    data class JsonObject(val fields: Map<String, JsonValue>) : JsonValue() {
        fun stringOrNull(key: String): String? = (fields[key] as? JsonString)?.value
        fun booleanOrNull(key: String): Boolean? = (fields[key] as? JsonBoolean)?.value
        fun longOrNull(key: String): Long? = (fields[key] as? JsonNumber)?.raw?.toLongOrNull()
        fun arrayOrNull(key: String): List<JsonValue>? = (fields[key] as? JsonArray)?.items
    }

    data class JsonArray(val items: List<JsonValue>) : JsonValue()
    data class JsonString(val value: String) : JsonValue()
    data class JsonNumber(val raw: String) : JsonValue()
    data class JsonBoolean(val value: Boolean) : JsonValue()
    data object JsonNull : JsonValue()
}

object MinimalJsonParser {

    fun parse(input: String): JsonValue {
        val reader = Reader(input)
        reader.skipWhitespace()
        val value = reader.readValue()
        reader.skipWhitespace()
        if (!reader.isAtEnd()) {
            throw IllegalArgumentException("Karakter berlebih di akhir JSON pada posisi ${reader.pos}")
        }
        return value
    }

    private class Reader(private val src: String) {
        var pos: Int = 0
            private set

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        fun readValue(): JsonValue {
            skipWhitespace()
            if (isAtEnd()) throw IllegalArgumentException("JSON tidak lengkap")
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> JsonValue.JsonString(readString())
                't' -> readLiteral("true", JsonValue.JsonBoolean(true))
                'f' -> readLiteral("false", JsonValue.JsonBoolean(false))
                'n' -> readLiteral("null", JsonValue.JsonNull)
                '-', in '0'..'9' -> readNumber()
                else -> throw IllegalArgumentException("Token JSON tidak valid '${src[pos]}' pada posisi $pos")
            }
        }

        private fun readObject(): JsonValue.JsonObject {
            expect('{')
            val map = LinkedHashMap<String, JsonValue>()
            skipWhitespace()
            if (!isAtEnd() && src[pos] == '}') {
                pos++
                return JsonValue.JsonObject(map)
            }
            while (true) {
                skipWhitespace()
                if (isAtEnd() || src[pos] != '"') {
                    throw IllegalArgumentException("Kunci objek JSON harus berupa string pada posisi $pos")
                }
                val key = readString()
                skipWhitespace()
                expect(':')
                val value = readValue()
                map[key] = value
                skipWhitespace()
                if (isAtEnd()) throw IllegalArgumentException("Objek JSON tidak ditutup")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return JsonValue.JsonObject(map)
                    }
                    else -> throw IllegalArgumentException("Diharapkan ',' atau '}' pada posisi $pos")
                }
            }
        }

        private fun readArray(): JsonValue.JsonArray {
            expect('[')
            val list = ArrayList<JsonValue>()
            skipWhitespace()
            if (!isAtEnd() && src[pos] == ']') {
                pos++
                return JsonValue.JsonArray(list)
            }
            while (true) {
                list.add(readValue())
                skipWhitespace()
                if (isAtEnd()) throw IllegalArgumentException("Array JSON tidak ditutup")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return JsonValue.JsonArray(list)
                    }
                    else -> throw IllegalArgumentException("Diharapkan ',' atau ']' pada posisi $pos")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Urutan escape JSON tidak lengkap")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) {
                                    throw IllegalArgumentException("Escape unicode \\u tidak lengkap pada posisi $pos")
                                }
                                val hex = src.substring(pos, pos + 4)
                                val codeUnit = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Escape unicode tidak valid '\\u$hex'")
                                sb.append(codeUnit.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Escape JSON tidak valid '\\$esc'")
                        }
                    }
                    ch.code < 0x20 -> throw IllegalArgumentException("Karakter kontrol tak ter-escape dalam string JSON")
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("String JSON tidak ditutup")
        }

        private fun readNumber(): JsonValue.JsonNumber {
            val start = pos
            if (src[pos] == '-') pos++
            if (isAtEnd() || src[pos] !in '0'..'9') {
                throw IllegalArgumentException("Angka JSON tidak valid pada posisi $start")
            }
            if (src[pos] == '0') {
                pos++
            } else {
                while (!isAtEnd() && src[pos] in '0'..'9') pos++
            }
            if (!isAtEnd() && src[pos] == '.') {
                pos++
                if (isAtEnd() || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Desimal JSON tidak valid pada posisi $start")
                }
                while (!isAtEnd() && src[pos] in '0'..'9') pos++
            }
            if (!isAtEnd() && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (!isAtEnd() && (src[pos] == '+' || src[pos] == '-')) pos++
                if (isAtEnd() || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Eksponen JSON tidak valid pada posisi $start")
                }
                while (!isAtEnd() && src[pos] in '0'..'9') pos++
            }
            return JsonValue.JsonNumber(src.substring(start, pos))
        }

        private fun readLiteral(expected: String, result: JsonValue): JsonValue {
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("Literal JSON tidak valid pada posisi $pos")
            }
            pos += expected.length
            return result
        }

        private fun expect(ch: Char) {
            if (isAtEnd() || src[pos] != ch) {
                throw IllegalArgumentException("Diharapkan '$ch' pada posisi $pos")
            }
            pos++
        }
    }
}
