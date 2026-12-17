package com.sft.sf2toolbox

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * The real save format of Steel and Flesh 2 is not documented, so this app does not guess
 * offsets. Instead the user calibrates: they type their current in-game money, the app finds
 * every place in the save holding exactly that number, and narrowing (change money, scan
 * again) leaves the true field. Only that single value is ever patched.
 *
 * Supported layouts: JSON text saves ("key": number) and raw binary int32/int64 (little endian).
 * Encrypted / compressed saves will find nothing and are left untouched.
 */
sealed class Candidate {
    abstract fun read(bytes: ByteArray): Long?
    abstract fun patch(bytes: ByteArray, value: Long): ByteArray?
    abstract fun serialize(): String
    abstract fun describe(): String

    class Json(val key: String, val occurrence: Int) : Candidate() {
        private fun match(text: String): MatchResult? =
            SaveText.NUM.findAll(text).filter { it.groupValues[1] == key }.drop(occurrence).firstOrNull()

        override fun read(bytes: ByteArray): Long? {
            val text = SaveText.decode(bytes) ?: return null
            return match(text)?.groupValues?.get(2)?.toDoubleOrNull()?.toLong()
        }

        override fun patch(bytes: ByteArray, value: Long): ByteArray? {
            val text = SaveText.decode(bytes) ?: return null
            val m = match(text) ?: return null
            val token = m.groupValues[2]
            val replacement = if (token.any { it == '.' || it == 'e' || it == 'E' }) "$value.0" else "$value"
            val range = m.groups[2]!!.range
            return text.replaceRange(range, replacement).toByteArray(Charsets.UTF_8)
        }

        override fun serialize() = "J|$occurrence|$key"
        override fun describe() = "JSON key \"$key\" (#$occurrence)"
    }

    class Bin(val offset: Int, val width: Int) : Candidate() {
        override fun read(bytes: ByteArray): Long? {
            if (offset < 0 || offset + width > bytes.size) return null
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return if (width == 4) bb.getInt(offset).toLong() else bb.getLong(offset)
        }

        override fun patch(bytes: ByteArray, value: Long): ByteArray? {
            if (offset < 0 || offset + width > bytes.size) return null
            if (width == 4 && (value > Int.MAX_VALUE || value < Int.MIN_VALUE)) return null
            val out = bytes.copyOf()
            val bb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
            if (width == 4) bb.putInt(offset, value.toInt()) else bb.putLong(offset, value)
            return out
        }

        override fun serialize() = "B|$offset|$width"
        override fun describe() = "binary int${width * 8} at offset $offset"
    }

    companion object {
        fun parse(s: String?): Candidate? {
            if (s == null) return null
            return try {
                val parts = s.split("|", limit = 3)
                when (parts[0]) {
                    "J" -> Json(parts[2], parts[1].toInt())
                    "B" -> Bin(parts[1].toInt(), parts[2].toInt())
                    else -> null
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}

object SaveText {
    val NUM = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)")

    /** Strict UTF-8 decode; null means "not text", so it is treated as binary. */
    fun decode(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        null
    }

    fun looksLikeJson(text: String): Boolean {
        val t = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return t.startsWith("{") || t.startsWith("[")
    }
}

object MoneyLocator {
    private const val MAX = 500

    /** All places in [bytes] that hold exactly [value]. */
    fun scan(bytes: ByteArray, value: Long): List<Candidate> {
        val text = SaveText.decode(bytes)
        if (text != null && SaveText.looksLikeJson(text)) {
            val seen = HashMap<String, Int>()
            val out = ArrayList<Candidate>()
            for (m in SaveText.NUM.findAll(text)) {
                val key = m.groupValues[1]
                val occ = seen.getOrDefault(key, 0)
                seen[key] = occ + 1
                if (m.groupValues[2].toDoubleOrNull()?.toLong() == value) {
                    out.add(Candidate.Json(key, occ))
                    if (out.size >= MAX) break
                }
            }
            return out
        }
        if (bytes.size > 20 * 1024 * 1024) return emptyList()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = ArrayList<Candidate>()
        if (value >= Int.MIN_VALUE.toLong() && value <= Int.MAX_VALUE.toLong()) {
            var i = 0
            while (i + 4 <= bytes.size && out.size < MAX) {
                if (bb.getInt(i).toLong() == value) out.add(Candidate.Bin(i, 4))
                i++
            }
        }
        var j = 0
        while (j + 8 <= bytes.size && out.size < MAX) {
            if (bb.getLong(j) == value) out.add(Candidate.Bin(j, 8))
            j++
        }
        return out
    }

    /** Keeps only candidates that now read [value] in [bytes]. */
    fun narrow(previous: List<Candidate>, bytes: ByteArray, value: Long): List<Candidate> =
        previous.filter { it.read(bytes) == value }
}

/** Holds calibration progress while the Calibrate dialog is in use. */
object CalibrationSession {
    var candidates: List<Candidate> = emptyList()
    fun reset() {
        candidates = emptyList()
    }
}
