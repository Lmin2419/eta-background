package io.github.mangi.eta.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONException

@Fts4(notIndexed = ["message_id"])
@Entity(tableName = "message_search_fts")
internal data class MessageSearchEntry(val lookup: String, @ColumnInfo(name = "message_id") val messageId: String, val terms: String)

/** FTS narrows candidates. The existing text reader still verifies the exact substring. */
internal object MessageSearchIndex {
    private const val FALLBACK = "overflow"
    private const val MAX_CHARS = 4096
    private const val HEX = "0123456789abcdef"

    fun lookup(id: String): String = buildString {
        append('m')
        for (byte in id.toByteArray(Charsets.UTF_8)) {
            val n = byte.toInt() and 255
            append(HEX[n / 16]).append(HEX[n % 16])
        }
    }

    private fun canonical(char: Char) = char.uppercaseChar().lowercaseChar().code
    private fun single(char: Char) = "u" + canonical(char).toString(16)
    private fun pair(a: Char, b: Char) = "b" + ((canonical(a).toLong() shl 16) or canonical(b).toLong()).toString(16)

    fun query(text: String): String {
        if (text.length == 1) return single(text[0])
        val terms = linkedSetOf<String>()
        for (i in 1 until text.length) {
            terms += pair(text[i - 1], text[i])
            if (terms.size == 12) break
        }
        return terms.joinToString(" ")
    }

    fun terms(type: String, content: String, tool: String?, arguments: String?, result: String?, toolsJson: String): String {
        val fields = when (type) {
            "user", "assistant", "thinking" -> listOf(content)
            "tool" -> listOfNotNull(content, tool, arguments, result)
            "system_notice" -> listOfNotNull(result)
            "tool_summary" -> {
                if (toolsJson.length > MAX_CHARS) return FALLBACK
                val names = try { JSONArray(toolsJson) } catch (_: JSONException) { return "" }
                List(names.length()) { names.optString(it) }
            }
            else -> return ""
        }
        // Bound the index per message. Large and chunked fields stay on the streaming search path.
        if (fields.sumOf { it.length.toLong() } > MAX_CHARS || content.startsWith(ChunkedTextDao.REFERENCE_PREFIX)) return FALLBACK
        val tokens = linkedSetOf<String>()
        for (field in fields) {
            for (i in field.indices) {
                if (field[i].isHighSurrogate()) {
                    val cp = field.codePointAt(i)
                    if (Character.isUpperCase(cp) || Character.isLowerCase(cp) || Character.isTitleCase(cp)) return FALLBACK
                }
                tokens += single(field[i])
                if (i > 0) tokens += pair(field[i - 1], field[i])
            }
        }
        return tokens.joinToString(" ")
    }

    fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS message_search_fts USING FTS4(lookup TEXT NOT NULL, " +
            "message_id TEXT NOT NULL, terms TEXT NOT NULL, notindexed=`message_id`)")
        // Keep pre-existing oversized fields outside CursorWindow during upgrades.
        val fields = listOf("content", "tool_name", "arguments_summary", "result_summary", "tools_json")
        val tooLarge = fields.joinToString(" OR ") { "length(CAST($it AS BLOB)) > 16384" }
        val bounded = fields.joinToString(", ") { "CASE WHEN length(CAST($it AS BLOB)) > 16384 THEN '' ELSE $it END" }
        val sql = "SELECT id, type, $bounded, CASE WHEN $tooLarge THEN 1 ELSE 0 END FROM conversation_messages"
        db.compileStatement("INSERT INTO message_search_fts(lookup, message_id, terms) VALUES(?, ?, ?)").use { insert ->
            db.query(sql).use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getString(0)
                    insert.bindString(1, lookup(id))
                    insert.bindString(2, id)
                    insert.bindString(3, if (rows.getInt(7) != 0) FALLBACK else terms(rows.getString(1), rows.getString(2), rows.getString(3),
                        rows.getString(4), rows.getString(5), rows.getString(6)))
                    insert.executeInsert()
                }
            }
        }
        installTriggers(db)
    }

    fun installTriggers(db: SupportSQLiteDatabase) {
        // Direct SQL writes, partial edits and cascaded deletes must invalidate ordinary DAO entries.
        val removeOld = "DELETE FROM message_search_fts WHERE rowid IN (SELECT rowid FROM message_search_fts " +
            "WHERE lookup MATCH ('m' || hex(OLD.id)));"
        val removeExisting = removeOld.replace("OLD.id", "NEW.id")
        val addNew = "INSERT INTO message_search_fts(lookup, message_id, terms) VALUES('m' || hex(NEW.id), NEW.id, '$FALLBACK');"
        db.execSQL("CREATE TRIGGER IF NOT EXISTS search_after_insert AFTER INSERT ON conversation_messages BEGIN $removeExisting $addNew END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS search_after_update AFTER UPDATE OF id,type,content,tool_name,arguments_summary,result_summary,tools_json " +
            "ON conversation_messages BEGIN $removeOld $addNew END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS search_after_delete AFTER DELETE ON conversation_messages BEGIN $removeOld END")
    }
}
