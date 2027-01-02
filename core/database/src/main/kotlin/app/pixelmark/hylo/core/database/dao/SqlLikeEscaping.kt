package app.pixelmark.hylo.core.database.dao

/**
 * Escapes SQLite `LIKE` wildcards (`%`, `_`) and the escape character (`\`) for use with
 * `LIKE '%' || :escapedQuery || '%' ESCAPE '\'`.
 */
fun escapeSqlLikeQuery(raw: String): String {
    if (raw.isEmpty()) return raw
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        when (ch) {
            '\\', '%', '_' -> {
                sb.append('\\')
                sb.append(ch)
            }
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}
