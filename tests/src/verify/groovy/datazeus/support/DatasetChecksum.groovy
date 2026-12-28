package datazeus.support

import groovy.sql.Sql
import groovy.transform.CompileStatic

import java.security.MessageDigest
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * The academy's canonical table checksum — the SAME form the Seed Data scripts write into
 * `_dataset_info` (academy-northwind-co-install.groovy) and re-check (academy-verify.groovy):
 * every column, names sorted case-insensitively; NULL as <NULL>; numbers with trailing zeros
 * stripped; timestamps yyyy-MM-dd HH:mm:ss; dates yyyy-MM-dd. Scale S: rows tab-joined and sorted, SHA-256.
 * Scales M and L: the sum of every row's SHA-256 modulo 2^256 (RowSum below), so their millions of rows
 * are read once as they come, never sorted or held.
 *
 * A gate that asserts figures on a dataset first proves the dataset is the one those figures
 * were measured on. If this differs, the fix is a reinstall, never a new expected value.
 */
class DatasetChecksum {

    /** Every table named in `schema`._dataset_info whose row count or checksum differs, as readable lines. */
    static List<String> problems(Sql sql, String schema) {
        List<String> out = []
        sql.rows("SELECT \"Scale\", \"TableName\", \"RowCount\", \"Checksum\" FROM ${schema}.\"_dataset_info\"".toString()).each { row ->
            String table = row.TableName
            List<String> cols = sql.rows('SELECT column_name FROM information_schema.columns WHERE table_schema = ? AND table_name = ?',
                    [schema, table]).collect { it.column_name as String }.sort { a, b -> a.compareToIgnoreCase(b) }
            String select = "SELECT ${cols.collect { q(it) }.join(', ')} FROM ${schema}.${q(table)}".toString()
            int count
            String hex
            if (row.Scale == 'S') {
                List<String> lines = []
                sql.eachRow(select) { r -> lines << (1..cols.size()).collect { RowSum.canon(r.getObject(it)) }.join('\t') }
                lines.sort()
                count = lines.size()
                hex = MessageDigest.getInstance('SHA-256').digest(lines.join('\n').getBytes('UTF-8'))
                        .collect { String.format('%02x', it) }.join()
            } else {
                RowSum rs = new RowSum()
                int n = cols.size()
                eachRowStreamed(sql, select) { r -> rs.add(r, n) }
                count = rs.count
                hex = rs.hex()
            }
            if (count != (row.RowCount as int)) out << "${table}: ${count} rows, expected ${row.RowCount}".toString()
            else if (hex != row.Checksum) out << "${table}: same row count, different content".toString()
        }
        out
    }

    // Reads a big table in pieces: PostgreSQL otherwise fetches every row into memory before the first one is seen.
    private static void eachRowStreamed(Sql sql, String select, Closure c) {
        def conn = sql.connection
        if (conn.metaData.databaseProductName != 'PostgreSQL') { sql.eachRow(select, c); return }
        boolean autoCommit = conn.autoCommit
        conn.autoCommit = false
        try { sql.withStatement { it.fetchSize = 10_000 }; sql.eachRow(select, c) }
        finally { sql.withStatement { it.fetchSize = 0 }; conn.commit(); conn.autoCommit = autoCommit }
    }

    private static String q(String id) { '"' + id.replace('"', '""') + '"' }
}

// The M and L checksum, and the canonical form of a value for every scale. The same class sits in academy-verify.groovy
// and academy-northwind-co-install.groovy; the three must stay identical. Compiled: L hashes about 9 million rows.
@CompileStatic
class RowSum {
    static final BigInteger MOD = BigInteger.ONE.shiftLeft(256)
    final MessageDigest sha = MessageDigest.getInstance('SHA-256')
    final StringBuilder line = new StringBuilder(256)
    BigInteger sum = BigInteger.ZERO
    int count = 0
    void add(java.sql.ResultSet r, int columns) {
        line.setLength(0)
        for (int i = 1; i <= columns; i++) { if (i > 1) line.append('\t'); line.append(canon(r.getObject(i))) }
        sum = sum.add(new BigInteger(1, sha.digest(line.toString().getBytes('UTF-8'))))
        count++
    }
    String hex() { String.format('%064x', sum.mod(MOD)) }
    static String canon(Object v) {
        if (v == null) return '<NULL>'
        if (v instanceof Boolean) return ((Boolean) v) ? 'true' : 'false'
        if (v instanceof Number) { String s = new BigDecimal(v.toString()).stripTrailingZeros().toPlainString(); return s == '-0' ? '0' : s }
        if (v instanceof Timestamp) return time(((Timestamp) v).toLocalDateTime().toString())
        if (v instanceof LocalDateTime) return time(v.toString())
        if (v instanceof java.sql.Date) return ((java.sql.Date) v).toLocalDate().toString()
        if (v instanceof LocalDate) return v.toString()
        return v.toString()
    }
    static String time(String iso) { iso.replace('T', ' ').padRight(19, ':00').substring(0, 19) }
}
