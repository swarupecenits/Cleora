package com.swarupchanda.cleora.data.local

/**
 * SQL form of [com.swarupchanda.cleora.domain.util.ExclusionRules] for the `media` table, so queries that use
 * LIMIT or COUNT only see items the user did not exclude. Same rules: folders match whole leading segments,
 * extensions match with or without a leading dot, and a leading dot alone (".nomedia") is not an extension.
 * Case-insensitive for ASCII, like SQLite's LIKE.
 */
internal class ExclusionSql private constructor(
    /** Empty, or " AND NOT (...)" to append to a WHERE clause. */
    val sql: String,
    /** Bind arguments for the placeholders in [sql], in order. */
    val args: List<Any>,
) {
    companion object {
        fun of(folders: Set<String>, extensions: Set<String>): ExclusionSql {
            val parts = ArrayList<String>()
            val args = ArrayList<Any>()
            folders.asSequence()
                .map { it.trim().replace('\\', '/').trim('/') }
                .filter { it.isNotEmpty() }
                .distinct()
                .forEach { folder ->
                    parts += "(trim(relative_path, '/') || '/') LIKE ? ESCAPE '\\'"
                    args += escape(folder) + "/%"
                }
            extensions.asSequence()
                .map { it.trim().trimStart('.') }
                .filter { it.isNotEmpty() }
                .distinct()
                .forEach { extension ->
                    parts += "(display_name LIKE ? ESCAPE '\\' AND length(display_name) > ?)"
                    args += "%." + escape(extension)
                    args += extension.length + 1
                }
            val sql = if (parts.isEmpty()) "" else parts.joinToString(" OR ", prefix = " AND NOT (", postfix = ")")
            return ExclusionSql(sql, args)
        }

        private fun escape(value: String): String =
            value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    }
}
