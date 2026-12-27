// bench.sh's files route, "generate once, load anywhere", run inside the runner image (its JVM, Groovy, DuckDB and
// JDBC drivers). The generator scripts speak PostgreSQL, DuckDB and ClickHouse; any other engine loads these files.
//   files.groovy export <with> <exports dir>    one scale's schemas from the DuckDB engine's file to Parquet, a folder
//                                               per schema: every table sorted by its key (by all its columns where it
//                                               has none), _dataset_info included, and manifest.json (columns, types,
//                                               keys, the longest value of each text column, row counts, checksums,
//                                               every file's md5, the source file's md5)
//   files.groovy load <with> <fresh> <out dir>  creates those tables on an engine as engines/<engine>/files.conf says,
//                                               bulk-loads them the engine's own way (DuckDB turns each file into CSV
//                                               on the way), adds the keys, then recomputes every table's checksum on
//                                               the target and compares it with the loaded _dataset_info, and runs
//                                               academy-verify where it speaks the engine. Writes <out dir>/load.json
//                                               and appends ../loads.jsonl, as a generator load does.
// The engine comes through the BENCH_* environment variables; a load reads the exports mounted at /files.
import groovy.json.JsonGenerator
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import groovy.sql.Sql
import groovy.transform.CompileStatic
import java.lang.management.ManagementFactory
import java.security.MessageDigest
import java.sql.DriverManager
import java.sql.Timestamp
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

// The M and L checksum. The same class sits in academy-verify.groovy; the two must stay identical.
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

Map<String, String> env = System.getenv()
String engine = env.BENCH_ENGINE, vendor = env.BENCH_VENDOR, scale = env.BENCH_SCALE, sfx = scale.toLowerCase()
int cpus = (env.BENCH_CPUS ?: '1') as int
def log = org.slf4j.LoggerFactory.getLogger('bench')
def seedLog = org.slf4j.LoggerFactory.getLogger('seed')
def json = new JsonGenerator.Options().disableUnicodeEscaping().build()
def now = { -> java.time.Instant.now().toString() }
def pretty = { Object o -> JsonOutput.prettyPrint(json.toJson(o)) + '\n' }
def secs = { long t0 -> Math.round((System.nanoTime() - t0) / 1e7d) / 100d }
def fail = { String msg -> log.error(msg); System.exit(1) }
// The same schemas, in the same order, as tool.groovy's load.
Map<String, String> SCHEMAS = [company: "northwind_co_${sfx}", dw: "northwind_co_dw_${sfx}", changes: "northwind_co_changes_${sfx}",
                               bench: "northwind_co_bench_${sfx}"].collectEntries { k, v -> [k, v.toString()] }
List<String> want = ['company'] + (args.length > 1 && args[1] ? (args[1].split(',') as List<String>) : [])
// A file name for a table ("Order Details" -> Order_Details.parquet); the manifest keeps the real name.
def fileBase = { String t -> t.replaceAll(/[^A-Za-z0-9_]/, '_') }
def md5 = { File f ->
    MessageDigest md = MessageDigest.getInstance('MD5')
    f.withInputStream { is -> byte[] b = new byte[1 << 20]; int n; while ((n = is.read(b)) > 0) md.update(b, 0, n) }
    md.digest().collect { String.format('%02x', it) }.join()
}
def clearDir = { File d -> if (d.isDirectory()) { d.listFiles().each { it.delete() }; d.delete() } }   // flat folders only
// Runs work, returns its time and the highest heap use seen (sampled every 250 ms), as tool.groovy's runScript does.
def measured = { Closure work ->
    def mem = ManagementFactory.memoryMXBean
    AtomicLong peak = new AtomicLong()
    AtomicBoolean going = new AtomicBoolean(true)
    Thread sampler = Thread.startDaemon {
        while (going.get()) { long u = mem.heapMemoryUsage.used; if (u > peak.get()) peak.set(u); Thread.sleep(250) }
    }
    long t0 = System.nanoTime()
    try { work() } finally { going.set(false); sampler.join(1000) }
    [seconds: secs(t0), peak_heap_mb: peak.get().intdiv(1 << 20)]
}

if (args[0] == 'export') {
    File root = new File(args[2])
    if (vendor != 'DUCKDB') fail('export reads the DuckDB engine\'s file')
    File src = new File(env.BENCH_JDBC_URL - 'jdbc:duckdb:')
    if (!src.exists()) fail("no ${src.name} in the DuckDB volume: bench.sh load --engine duckdb --scale ${scale} first")
    String srcMd5 = md5(src)
    Properties ro = new Properties()
    ro.setProperty('duckdb.read_only', 'true')
    Sql db = new Sql(DriverManager.getConnection(env.BENCH_JDBC_URL, ro))
    db.execute("SET threads = ${cpus}".toString())
    if (env.BENCH_MEM_MB) db.execute("SET memory_limit = '${env.BENCH_MEM_MB as int}MB'".toString())
    String version = db.firstRow('SELECT version() AS v').v
    def q = { String n -> '"' + n.replace('"', '""') + '"' }
    for (String part : want) {
        String s = SCHEMAS[part]
        if ((db.firstRow("SELECT count(*) AS n FROM duckdb_tables() WHERE schema_name = ? AND table_name = '_dataset_info'", [s]).n as int) == 0)
            fail("${s} is not in ${src.name}: bench.sh load --engine duckdb --scale ${scale} --with ${part} first")
        Map<String, Map> info = db.rows("SELECT * FROM ${s}._dataset_info".toString()).collectEntries { [it.TableName as String, it] }
        // Written beside, then swapped in: a half-written export never looks like a whole one.
        File dir = new File(root, s), tmp = new File(root, ".${s}.part"), old = new File(root, ".${s}.old")
        clearDir(tmp); clearDir(old); tmp.mkdirs()
        long t0 = System.nanoTime()
        List<Map> tables = []
        for (String t : db.rows("SELECT table_name FROM duckdb_tables() WHERE schema_name = ? ORDER BY table_name", [s]).collect { it.table_name as String }) {
            List<Map> cols = db.rows("""SELECT column_name, data_type, is_nullable, numeric_precision, numeric_scale FROM duckdb_columns()
                                        WHERE schema_name = ? AND table_name = ? ORDER BY column_index""", [s, t]).collect { r ->
                Map c = [name: r.column_name as String, type: r.data_type as String, nullable: r.is_nullable as boolean]
                if (c.type.startsWith('DECIMAL')) { c.precision = r.numeric_precision as int; c.scale = r.numeric_scale as int }
                c
            }
            List<String> key = db.rows("""SELECT unnest(constraint_column_names) AS c FROM duckdb_constraints()
                                          WHERE schema_name = ? AND table_name = ? AND constraint_type = 'PRIMARY KEY'""", [s, t]).collect { it.c as String }
            // DuckDB's catalog keeps no VARCHAR length; an engine that needs one (MariaDB, to index text) takes this.
            List<Map> text = cols.findAll { it.type == 'VARCHAR' }
            if (text) {
                def r = db.firstRow("SELECT ${text.collect { "max(length(${q(it.name)}))" }.join(', ')} FROM ${s}.${q(t)}".toString())
                text.eachWithIndex { Map c, int i -> c.max_length = (r[i] ?: 0) as int }
            }
            File f = new File(tmp, fileBase(t) + '.parquet')
            long rows = db.firstRow("SELECT count(*) AS n FROM ${s}.${q(t)}".toString()).n as long
            db.execute("COPY (SELECT * FROM ${s}.${q(t)} ORDER BY ${key ? key.collect { q(it) }.join(', ') : 'ALL'}) TO '${f.path}' (FORMAT PARQUET)".toString())
            Map listed = info[t]
            if (listed != null && (listed.RowCount as long) != rows) fail("${s}.${t}: ${rows} rows, its _dataset_info says ${listed.RowCount}")
            if (listed == null && t != '_dataset_info') fail("${s}.${t} is not in its _dataset_info: it could not be checked after a load")
            tables << [table: t, file: f.name, rows: rows, checksum: listed?.Checksum, key: key, order_by: key ? key.join(', ') : 'all columns',
                       columns: cols, file_bytes: f.length(), file_md5: md5(f)]
        }
        Map manifest = [format: 1, schema: s, part: part, scale: scale, dataset: info.values().first().Dataset, exported_at: now(),
                        source: [engine: engine, file: src.name, md5: srcMd5, bytes: src.length(), duckdb: version],
                        notes: ['checksum: the table\'s _dataset_info checksum, as academy-verify computes it (_dataset_info itself has none)',
                                'max_length: the longest value in characters; DuckDB\'s catalog keeps no VARCHAR length'],
                        tables: tables]
        new File(tmp, 'manifest.json').setText(pretty(manifest), 'UTF-8')
        if (dir.exists() && !dir.renameTo(old)) fail("could not move the old ${dir} aside")
        if (!tmp.renameTo(dir)) fail("could not move ${tmp} to ${dir}")
        clearDir(old)
        log.info('{}: {} tables, {} rows, {} KB of Parquet in {} s -> {}', s, tables.size(), tables.sum { it.rows }, tables.sum { it.file_bytes }.intdiv(1024), secs(t0), dir)
    }
    db.close()
    log.info('EXPORT OK {}: {} from {} (md5 {})', scale, want.collect { SCHEMAS[it] }.join(', '), src.name, srcMd5)
    System.exit(0)
}

if (args[0] == 'load') {
    boolean fresh = args[2] == 'true'
    File out = new File(args[3])
    File confFile = new File("/bench/engines/${engine}/files.conf")
    if (!confFile.exists()) fail("engines/${engine}/files.conf is missing: ${engine} cannot load from files (README, Adding an engine)")
    Properties fc = new Properties()
    confFile.withReader('UTF-8') { fc.load(it) }
    String Q = fc.getProperty('quote', '"')
    def q = { String n -> Q + n + Q }
    def fill = { String tpl, Map m -> String r = tpl; m.each { k, v -> r = r.replace("{${k}}".toString(), String.valueOf(v)) }; r }
    def type = { Map c ->
        String base = (c.type as String).replaceAll(/\(.*/, '')
        String tpl = fc.getProperty("type.${base}".toString())
        if (!tpl) throw new IllegalStateException("engines/${engine}/files.conf has no type.${base} (column ${c.name})")
        fill(tpl, [len: Math.max(1, (c.max_length ?: 0) as int), p: c.precision, s: c.scale])
    }
    // Every export first: a missing one stops the load before anything is dropped.
    Map<String, Map> manifests = want.collectEntries { String part ->
        File m = new File("/files/${SCHEMAS[part]}/manifest.json")
        if (!m.exists()) fail("no export of ${SCHEMAS[part]}: bench.sh export --scale ${scale}${part == 'company' ? '' : ' --with ' + part} first")
        [part, new JsonSlurper().parse(m)]
    }
    String target = (fc.getProperty('jdbc_url') ?: env.BENCH_JDBC_URL).replace('{scale}', sfx)
    Map rec = [kind: 'load', route: 'files', load_id: out.name, engine: engine, vendor: vendor, scale: scale, with: want - 'company', fresh: fresh,
               config: env.BENCH_CONFIG, heap: env.BENCH_HEAP, target: target, bulk: fc.getProperty('bulk'), started_at: now(), steps: [], schemas: [:], ok: true]
    // connect.groovy opens BENCH_URL when it is set. The database for the files is made once, on the usual connection.
    BENCH_URL = target
    Sql db
    try { db = evaluate(new File('/bench/lib/connect.groovy')) as Sql }
    catch (java.sql.SQLException x) {
        if (!fc.getProperty('create_database')) throw x
        BENCH_URL = env.BENCH_JDBC_URL
        Sql usual = evaluate(new File('/bench/lib/connect.groovy')) as Sql
        usual.execute(fc.getProperty('create_database')); usual.close()
        log.info('made the database for the files: {}', fc.getProperty('create_database'))
        BENCH_URL = target
        db = evaluate(new File('/bench/lib/connect.groovy')) as Sql
    }
    def installed = { String schema ->
        (db.firstRow("SELECT count(*) FROM information_schema.tables WHERE table_schema = ? AND table_name = '_dataset_info'", [schema])[0] as int) > 0
    }
    // The engine's own bulk path, by files.conf's bulk key. Each takes the qualified table, its quoted columns and a
    // CSV file (no header; NULL is an empty field and an empty string is "", unless files.conf's csv_options say
    // otherwise), and returns the rows it loaded.
    Map<String, Closure> BULK = [
        copy: { String table, List<String> cols, File csv ->   // PostgreSQL: COPY FROM STDIN, the file streamed through the driver
            def cm = new org.postgresql.copy.CopyManager(db.connection.unwrap(org.postgresql.core.BaseConnection))
            csv.withInputStream { cm.copyIn("COPY ${table} (${cols.join(', ')}) FROM STDIN (FORMAT csv)".toString(), it) }
        },
        // MariaDB, MySQL: LOAD DATA LOCAL INFILE, the file sent by the driver. A LOCAL load turns bad values into
        // warnings instead of errors, so any warning fails the table.
        'load-data': { String table, List<String> cols, File csv ->
            long n = db.executeUpdate(("LOAD DATA LOCAL INFILE '${csv.path}' INTO TABLE ${table} CHARACTER SET utf8mb4 FIELDS TERMINATED BY ',' " +
                                       "OPTIONALLY ENCLOSED BY '\"' ESCAPED BY '' LINES TERMINATED BY '\\n' (${cols.join(', ')})").toString())
            List warnings = db.rows('SHOW WARNINGS LIMIT 3')
            if (warnings) throw new IllegalStateException("${table}: LOAD DATA warned: ${warnings.collect { it[2] }.join(' | ')}".toString())
            n
        },
    ]
    Closure bulk = BULK[fc.getProperty('bulk')]
    if (bulk == null) fail("engines/${engine}/files.conf: bulk takes ${BULK.keySet().join(', ')} (got ${fc.getProperty('bulk')})")
    Sql duck = new Sql(DriverManager.getConnection('jdbc:duckdb:'))   // in memory: only turns Parquet into CSV
    duck.execute("SET threads = ${cpus}".toString())
    File tmp = new File("/tmp/bench-files-${UUID.randomUUID()}")
    tmp.mkdirs()
    if (fresh) SCHEMAS.values().each { db.execute(fill(fc.getProperty('drop_schema'), [schema: it])) }
    List<Map> done = []
    for (String part : want) {
        Map m = manifests[part]
        String s = m.schema
        if (installed(s)) { log.info('{} is already loaded: kept (--fresh reloads the scale)', s); rec.steps << [schema: s, action: 'kept']; continue }
        log.info('=== {}: {} tables from {} (exported {}) into {} ===', s, m.tables.size(), "/files/${s}", m.exported_at, engine)
        Map step = [schema: s, action: 'loaded', export: [exported_at: m.exported_at, source_md5: m.source.md5], started_at: now(), tables: []]
        rec.steps << step
        try {
            step.putAll(measured {
                db.execute(fill(fc.getProperty('drop_schema'), [schema: s]))   // what a failed load left
                db.execute(fill(fc.getProperty('create_schema'), [schema: s]))
                for (Map t : m.tables) {
                    String qt = "${s}.${q(t.table)}"
                    File own = new File("/bench/engines/${engine}/tables/${part}.${fileBase(t.table)}.sql")
                    long t0 = System.nanoTime()
                    db.execute(own.exists() ? fill(own.getText('UTF-8'), [schema: s])
                        : "CREATE TABLE ${qt} (${t.columns.collect { Map c -> "${q(c.name)} ${type(c)}${c.nullable ? '' : ' NOT NULL'}" }.join(', ')})".toString())
                    File csv = new File(tmp, fileBase(t.table) + '.csv')
                    String select = t.columns.collect { Map c ->   // files.conf csv.<type>: an expression for that type's values, like 1/0 for booleans
                        String dq = '"' + c.name + '"', expr = fc.getProperty("csv.${(c.type as String).replaceAll(/\(.*/, '')}".toString())
                        expr ? "${fill(expr, [col: dq])} AS ${dq}" : dq
                    }.join(', ')
                    String opts = fc.getProperty('csv_options') ? ', ' + fc.getProperty('csv_options') : ''
                    duck.execute("COPY (SELECT ${select} FROM read_parquet('/files/${s}/${t.file}')) TO '${csv.path}' (FORMAT CSV, HEADER false${opts})".toString())
                    double csvS = secs(t0)
                    t0 = System.nanoTime()
                    long n = bulk(qt, t.columns.collect { q(it.name as String) }, csv) as long
                    csv.delete()
                    double bulkS = secs(t0)
                    if (n != (t.rows as long)) throw new IllegalStateException("${t.table}: ${n} rows loaded, the export has ${t.rows}")
                    t0 = System.nanoTime()
                    if (t.key) db.execute(fill(fc.getProperty('primary_key', 'ALTER TABLE {table} ADD PRIMARY KEY ({columns})'),
                                              [table: qt, columns: t.key.collect { q(it as String) }.join(', ')]))
                    step.tables << [table: t.table, rows: n, create_and_csv_seconds: csvS, bulk_seconds: bulkS, key_seconds: secs(t0)]
                }
            })
            done << step
        } catch (Exception x) { step.action = 'failed'; step.error = x.message; rec.ok = false; log.error('{} failed: {}', s, x.message); break }
    }
    tmp.listFiles().each { it.delete() }; tmp.delete(); duck.close()

    // The check: every table's checksum recomputed on the target, the way academy-verify does it, against the loaded
    // _dataset_info, and the loaded _dataset_info against the manifest.
    def streamed = { String sql, Closure c ->
        def conn = db.connection
        boolean autoCommit = conn.autoCommit
        conn.autoCommit = false
        try { db.withStatement { it.fetchSize = 10_000 }; db.eachRow(sql, c) }
        finally { db.withStatement { it.fetchSize = 0 }; conn.commit(); conn.autoCommit = autoCommit }
    }
    for (Map step : done) {
        String s = step.schema
        Map m = manifests.values().find { it.schema == s }
        Map<String, Map> exported = m.tables.collectEntries { [it.table, it] }
        List<String> problems = []
        long t0 = System.nanoTime()
        List info = db.rows("SELECT ${q('TableName')}, ${q('RowCount')}, ${q('Checksum')} FROM ${s}.${q('_dataset_info')}".toString())
        if (info.size() != m.tables.size() - 1) problems << "_dataset_info lists ${info.size()} tables, the export has ${m.tables.size() - 1} besides it".toString()
        info.each { r ->
            String t = r[0], sum = r[2]
            long expected = r[1] as long
            if (exported[t]?.rows != expected || exported[t]?.checksum != sum) problems << "${t}: the loaded _dataset_info differs from the manifest".toString()
            List<String> cols = db.rows('SELECT column_name FROM information_schema.columns WHERE table_schema = ? AND table_name = ?', [s, t])
                                  .collect { it[0] as String }.findAll { it != '_loaded_at' }.sort { a, b -> a.compareToIgnoreCase(b) }
            if (cols.isEmpty()) { problems << "${t}: table is missing".toString(); return }
            String select = "SELECT ${cols.collect { q(it) }.join(', ')} FROM ${s}.${q(t)}"
            int n = cols.size()
            String hex
            long count
            if (scale == 'S') {
                List<String> rows = []
                streamed(select) { row -> rows << (1..n).collect { RowSum.canon(row.getObject(it)) }.join('\t') }
                rows.sort()
                count = rows.size()
                hex = MessageDigest.getInstance('SHA-256').digest(rows.join('\n').getBytes('UTF-8')).collect { String.format('%02x', it) }.join()
            } else {
                RowSum rs = new RowSum()
                streamed(select) { row -> rs.add(row, n) }
                count = rs.count
                hex = rs.hex()
            }
            if (count != expected) problems << "${t}: ${count} rows, expected ${expected}".toString()
            else if (hex != sum) problems << "${t}: same row count, different content".toString()
        }
        step.check = problems ? 'FAILED' : "OK: ${info.size()} tables match _dataset_info".toString()
        if (problems) { step.check_problems = problems; rec.ok = false; problems.each { log.error('DIFFERS {}.{}', s, it) } }
        step.check_seconds = secs(t0)
        log.info('  {}: checksum check {} ({} s)', s, step.check, step.check_seconds)
        if (vendor in ['POSTGRES', 'DUCKDB', 'CLICKHOUSE']) {
            t0 = System.nanoTime()
            try {
                new GroovyShell(new Binding([dbSql: db, vendor: vendor, log: seedLog, params: [SCHEMA: s]])).evaluate(new File('/scripts/academy-verify.groovy'))
                step.verify = 'OK'
            } catch (Exception x) { step.verify = 'FAILED: ' + x.message; rec.ok = false }
            step.verify_seconds = secs(t0)
        } else step.verify = "not run: academy-verify speaks PostgreSQL, DuckDB and ClickHouse".toString()
    }
    for (String part : want) {
        String s = SCHEMAS[part]
        if (!installed(s)) continue
        def r = db.firstRow("SELECT count(*), sum(${q('RowCount')}) FROM ${s}.${q('_dataset_info')}".toString())
        Map info = [tables: r[0] as int, rows: r[1] as long]
        if (fc.getProperty('size_sql')) info.bytes = db.firstRow(fill(fc.getProperty('size_sql'), [schema: s]))[0] as long
        rec.schemas[s] = info
    }
    db.close()
    rec.ended_at = now()
    out.mkdirs()
    new File(out, 'load.json').setText(pretty(rec), 'UTF-8')
    new File(out.parentFile, 'loads.jsonl').append(json.toJson(rec) + '\n', 'UTF-8')
    rec.steps.each { Map st -> log.info('  {}: {}{}{}{}', st.schema, st.action, st.seconds != null ? ", ${st.seconds} s, peak heap ${st.peak_heap_mb} MB" : '',
                                       st.check ? ", checksums ${st.check}" : '', st.verify ? ", academy-verify ${st.verify}" : '') }
    log.info('LOAD {} {} {} from files into {}: {}', rec.ok ? 'OK' : 'FAILED', engine, scale, target, rec.schemas.collect { k, v -> "${k} ${v.rows} rows" }.join(', '))
    System.exit(rec.ok ? 0 : 1)
}

throw new IllegalArgumentException("files.groovy export|load, got ${args.toList()}")
