// The timing core: one run of one use case on one engine, in one JVM. bench.sh calls it once per matrix cell:
//   runner.groovy <run dir>   reads <run dir>/run.properties (the cell's settings), writes metrics.json, raw/, plans/
// The engine comes from BENCH_* environment variables (see connect.groovy). The use case is /bench/usecases/<name>/:
//   KIND=queries  queries/<id>/portable.sql (+ <engine>.sql, used with --set sql=vendor; a query without portable.sql
//                 runs from <engine>.sql, and is skipped on an engine without one), optional query.conf with
//                 SAME_AS=<id> (a rewrite: must return the same rows) or APPROX_OF=<id> (approximate: its error
//                 against that exact query is recorded instead of an answer check)
//   KIND=mix      mix/<operation>.sql, one transaction each, weighted by WEIGHTS; parameters in "-- param" lines
//   both          indexes/<set>.sql (+ <set>.<engine>.sql), checks/*.sql (each returns a count of violations)
// SQL names schemas as {company}, {dw}, {changes}, {bench}. With an index set other than pk, with index_when=before,
// or with COPY=always (a use case that writes), they name a work schema holding copies of WORK_TABLES (comma-separated:
// a table name may hold a space), made before the run and dropped after, so the loaded data always matches its checksums.
import groovy.json.JsonGenerator
import groovy.json.JsonOutput
import groovy.sql.Sql
import java.security.MessageDigest
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport

Map<String, String> env = System.getenv()
def log = org.slf4j.LoggerFactory.getLogger('bench')
File runDir = new File(args[0])
Properties p = new Properties()
new File(runDir, 'run.properties').withReader('UTF-8') { p.load(it) }
def set = { String k, String dflt -> p.getProperty('setting.' + k) ?: dflt }
String engine = env.BENCH_ENGINE, vendor = env.BENCH_VENDOR, scale = env.BENCH_SCALE, sfx = scale.toLowerCase()
String usecase = p.getProperty('usecase')
File uc = new File("/bench/usecases/${usecase}")
Map<String, String> conf = readConf(new File(uc, 'usecase.conf'))
String kind = conf.KIND ?: 'queries'
long seed = (p.getProperty('seed') ?: '1') as long
def now = { -> java.time.Instant.now().toString() }
Map phases = [:]
def phase = { String name, Closure body -> Map ph = [start: now()]; phases[name] = ph; try { return body() } finally { ph.end = now() } }
List<String> invalid = []

// ---- schemas, work copy, indexes, statistics ------------------------------------------------------------------
Map<String, String> SOURCE = [company: "northwind_co_${sfx}", dw: "northwind_co_dw_${sfx}", changes: "northwind_co_changes_${sfx}",
                              bench: "northwind_co_bench_${sfx}"].collectEntries { k, v -> [k, v.toString()] }
String WORK = "bench_work_${sfx}"
// engine.conf DROP_SCHEMA_SQL: how the work schema goes (MariaDB's schemas are databases, whose DROP has no CASCADE)
String dropWork = (env.BENCH_DROP_SCHEMA_SQL ?: 'DROP SCHEMA {schema} CASCADE').replace('{schema}', WORK)
String indexes = set('indexes', 'pk'), indexWhen = set('index_when', 'after')
boolean copy = indexes != 'pk' || indexWhen == 'before' || conf.COPY == 'always'
Map<String, String> SCHEMA = copy ? SOURCE.collectEntries { k, v -> [k, WORK] } : SOURCE
def fill = { String sql -> String s = sql; SCHEMA.each { k, v -> s = s.replace("{${k}}".toString(), v) }; s }
Sql db = evaluate(new File('/bench/lib/connect.groovy')) as Sql
def connectMore = { -> vendor == 'DUCKDB' ? db.connection.duplicate() : (evaluate(new File('/bench/lib/connect.groovy')) as Sql).connection }
def q = { String name -> '"' + name + '"' }
def schemaExists = { String s -> (db.firstRow('SELECT count(*) AS n FROM information_schema.schemata WHERE schema_name = ?', [s]).n as int) > 0 }
def statements = { File f -> f.exists() ? f.getText('UTF-8').replaceAll(/(?m)^\s*--.*$/, '').split(/;\s*(\r?\n|$)/).collect { it.trim() }.findAll() : [] }
def pickFile = { File dir, String base -> [new File(dir, "${base}.${engine}.sql"), new File(dir, "${base}.sql")].find { it.exists() } }

Map setup = [copied: copy, work_schema: copy ? WORK : null, index_set: indexes, index_when: indexWhen, tables: [], indexes: []]
List<String> workTables = (conf.WORK_TABLES ?: '').split(',').collect { it.trim() }.findAll()
phase('setup') {
    if (copy) {
        if (!workTables) throw new IllegalStateException("${usecase}: a work copy is needed but usecase.conf has no WORK_TABLES")
        if (schemaExists(WORK)) db.execute(dropWork)
        db.execute("CREATE SCHEMA ${WORK}".toString())
        File idx = pickFile(new File(uc, 'indexes'), indexes)
        if (indexes != 'none' && idx == null) throw new IllegalStateException("${usecase} has no index set '${indexes}' (indexes/${indexes}.sql)")
        List<String> idxSql = idx ? statements(idx).collect { fill(it) } : []
        def timedIndexes = { -> idxSql.each { String s -> long t = System.nanoTime(); db.execute(s); setup.indexes << [sql: s, ms: ms(System.nanoTime() - t)] } }
        if (indexWhen == 'before') {   // empty copies, the indexes, then the rows: what keeping each index costs on a load
            workTables.each { String wt -> List<String> st = wt.tokenize('.'); db.execute("CREATE TABLE ${WORK}.${q(st[1])} AS SELECT * FROM ${SOURCE[st[0]]}.${q(st[1])} WHERE 1 = 0".toString()) }
            timedIndexes()
        }
        workTables.each { String wt ->
            List<String> st = wt.tokenize('.')
            long t = System.nanoTime()
            if (indexWhen == 'before') db.execute("INSERT INTO ${WORK}.${q(st[1])} SELECT * FROM ${SOURCE[st[0]]}.${q(st[1])}".toString())
            else db.execute("CREATE TABLE ${WORK}.${q(st[1])} AS SELECT * FROM ${SOURCE[st[0]]}.${q(st[1])}".toString())
            setup.tables << [table: wt, ms: ms(System.nanoTime() - t)]
        }
        if (indexWhen != 'before') timedIndexes()
    }
    // fresh statistics for every table the run reads (engines that keep them as data is written have no STATS_SQL)
    if (env.BENCH_STATS_SQL) {
        long t = System.nanoTime()
        List<String> schemas = copy ? [WORK] : (conf.SCHEMAS ?: 'company').tokenize(' ,').collect { SOURCE[it] }
        schemas.each { String s ->
            db.rows("SELECT table_name FROM information_schema.tables WHERE table_schema = ? AND table_type = 'BASE TABLE'", [s]).each {
                db.execute(env.BENCH_STATS_SQL.replace('{table}', "${s}.${q(it.table_name as String)}".toString()))
            }
        }
        setup.statistics_ms = ms(System.nanoTime() - t)
    }
}

Map metrics = [kind: kind]
if (kind == 'queries') metrics.queries = phase('measure') { runQueries(db, uc, engine, set, fill, runDir, p, invalid, log) }
else if (kind == 'mix') metrics.putAll(phase('measure') { runMix(db, connectMore, uc, conf, set, fill, seed, runDir, invalid, log, env) })
else throw new IllegalStateException("usecase.conf KIND must be queries or mix, got ${kind}")

// ---- invariant checks, cleanup --------------------------------------------------------------------------------
metrics.checks = phase('checks') {
    Map res = new TreeMap()
    List<String> bases = (new File(uc, 'checks').listFiles() ?: []).collect { it.name }.findAll { it.endsWith('.sql') }
                                .collect { it - '.sql' }.findAll { !it.contains('.') }.sort()   // <name>.<engine>.sql overrides <name>.sql
    bases.each { String base ->
        File use = pickFile(new File(uc, 'checks'), base)
        long violations = statements(use).collect { db.firstRow(fill(it))[0] as long }.sum() as long
        res[base] = violations
        if (violations != 0) invalid << "check ${base}: ${violations} violation(s)".toString()
    }
    res
}
phase('cleanup') { if (copy) db.execute(dropWork) }
db.close()
metrics.setup = setup
Map out = [valid: invalid.isEmpty(), invalid_reasons: invalid, phases: phases, metrics: metrics]
def json = new JsonGenerator.Options().disableUnicodeEscaping().build()
new File(runDir, 'metrics.json').setText(JsonOutput.prettyPrint(json.toJson(out)) + '\n', 'UTF-8')
log.info('RUNNER {} {} {}: {}', usecase, engine, scale, invalid ? 'INVALID: ' + invalid.join('; ') : 'valid')
System.exit(0)

// ---- helpers --------------------------------------------------------------------------------------------------
static double ms(long nanos) { Math.round(nanos / 1e3d) / 1e3d }

// The nearest-rank percentile of sorted nanoseconds, in milliseconds (null when there is nothing).
static Double pctMs(long[] sorted, double q) { sorted.length == 0 ? null : ms(sorted[Math.max(0, (int) Math.ceil(q * sorted.length) - 1)]) }

static String error_hint(List<Map> perThread, String op) {
    (perThread.collect { it.samples }.flatten().find { (it as String).startsWith(op + ':') } ?: 'no message') as String
}

static long[] concat(List<long[]> parts) {
    long[] out = new long[(parts.sum { it.length } ?: 0) as int]
    int i = 0
    parts.each { System.arraycopy(it, 0, out, i, it.length); i += it.length }
    out
}

static Map<String, String> readConf(File f) {
    Map<String, String> m = [:]
    if (!f.exists()) return m
    f.eachLine('UTF-8') { String line ->
        def mt = line =~ /^\s*([A-Z_]+)=(.*)$/
        if (mt) m[mt[0][1] as String] = (mt[0][2] as String).trim().replaceAll(/^"(.*)"$/, '$1')
    }
    m
}

// The canonical form of a value for answer checks: the datasets' form (academy-verify), with inexact numbers (a double,
// or a decimal with more than 10 places, which is what AVG and division give) rounded to 12 significant digits, so
// that the same answer computed as NUMERIC on one engine and as DOUBLE on another compares equal.
static String canon(Object v) {
    if (v == null) return '<NULL>'
    if (v instanceof Boolean) return ((Boolean) v) ? 'true' : 'false'
    if (v instanceof Double || v instanceof Float || (v instanceof BigDecimal && ((BigDecimal) v).scale() > 10)) {
        double d = (v as Number).doubleValue()
        if (Double.isNaN(d) || Double.isInfinite(d)) return v.toString()
        v = new BigDecimal(v.toString()).round(new java.math.MathContext(12))
    }
    if (v instanceof Number) { String s = new BigDecimal(v.toString()).stripTrailingZeros().toPlainString(); return s == '-0' ? '0' : s }
    if (v instanceof java.sql.Timestamp) return time(((java.sql.Timestamp) v).toLocalDateTime().toString())
    if (v instanceof java.time.LocalDateTime) return time(v.toString())
    if (v instanceof java.sql.Date) return ((java.sql.Date) v).toLocalDate().toString()
    if (v instanceof java.time.LocalDate) return v.toString()
    return v.toString()
}
static String time(String iso) { iso.replace('T', ' ').padRight(19, ':00').substring(0, 19) }

// Rows as canonical lines, sorted, and their SHA-256: the answer of a query, whatever order the rows came in.
static Map answer(Connection c, String sql) {
    List<String> lines = []
    List firstRow = null
    c.createStatement().withCloseable { st ->
        ResultSet rs = st.executeQuery(sql)
        int n = rs.metaData.columnCount
        while (rs.next()) {
            List row = (1..n).collect { rs.getObject(it) }
            if (firstRow == null) firstRow = row
            lines << row.collect { canon(it) }.join('\t')
        }
    }
    lines.sort()
    String sha = MessageDigest.getInstance('SHA-256').digest(lines.join('\n').getBytes('UTF-8')).collect { String.format('%02x', it) }.join()
    [rows: lines.size(), checksum: sha, first_row: firstRow]
}

static double timeQuery(Connection c, String sql) {
    long t = System.nanoTime()
    c.createStatement().withCloseable { st ->
        try { st.setQueryTimeout(900) } catch (SQLException ignored) { }   // not every driver has it
        ResultSet rs = st.executeQuery(sql)
        int n = rs.metaData.columnCount
        while (rs.next()) { for (int i = 1; i <= n; i++) rs.getObject(i) }
    }
    ms(System.nanoTime() - t)
}

static Map stats(List<Double> xs) {
    if (!xs) return [n: 0]
    List<Double> s = xs.sort(false)
    double mean = s.sum() / s.size()
    double sd = Math.sqrt(s.collect { (it - mean) * (it - mean) }.sum() / s.size())
    [n: s.size(), median_ms: s.size() % 2 ? s[s.size().intdiv(2)] : Math.round((s[s.size().intdiv(2) - 1] + s[s.size().intdiv(2)]) * 500) / 1000d,
     min_ms: s[0], max_ms: s[-1], mean_ms: Math.round(mean * 1000) / 1000d, cv_pct: mean > 0 ? Math.round(sd / mean * 10000) / 100d : 0d]
}

// The coefficient of variation of the fastest 80% (the slowest fifth is noise from outside: another process, a flush).
static double cv80(List<Double> xs) {
    List<Double> s = xs.sort(false).take(Math.max(2, (int) Math.floor(xs.size() * 0.8)))
    double mean = s.sum() / s.size()
    double sd = Math.sqrt(s.collect { (it - mean) * (it - mean) }.sum() / s.size())
    mean > 0 ? sd / mean * 100 : 0d
}

static Map runQueries(Sql db, File uc, String engine, Closure set, Closure fill, File runDir, Properties p, List<String> invalid, def log) {
    int minRepeat = set('repeat', '5') as int, maxRepeat = set('max_repeat', '100') as int
    double cvTarget = set('cv', '2') as double, budgetS = set('max_seconds', '300') as double
    String sqlMode = set('sql', 'portable')
    File answers = new File(runDir.parentFile, "answers/${p.getProperty('usecase')}-${p.getProperty('scale') ?: System.getenv('BENCH_SCALE')}")
    boolean reference = engine == p.getProperty('reference_engine')
    Connection c = db.connection
    // the client's own warm-up: the driver's code compiled before anything is timed (no table is read, so the
    // engine stays as cold as the cache setting left it)
    200.times { c.createStatement().withCloseable { st -> ResultSet rs = st.executeQuery('SELECT 1'); while (rs.next()) { }; rs.close() } }
    Map res = [:]
    List<File> dirs = (new File(uc, 'queries').listFiles()?.findAll { it.directory } ?: []).sort { it.name }
    if (!dirs) invalid << 'the use case has no queries'
    for (File d : dirs) {
        String id = d.name
        Map qc = readConf(new File(d, 'query.conf'))
        File own = new File(d, "${engine}.sql"), portable = new File(d, 'portable.sql')
        File f = (sqlMode == 'vendor' || !portable.exists()) && own.exists() ? own : portable
        Map r = [file: f.name]
        res[id] = r
        if (!portable.exists() && !own.exists()) { r.skipped = "no portable form and no ${engine}.sql".toString(); log.info('  {}: skipped ({})', id, r.skipped); continue }
        String sql = fill(f.getText('UTF-8').replaceAll(/(?m)^\s*--.*$/, '').trim().replaceAll(/;\s*$/, ''))
        try {
            r.cold_ms = timeQuery(c, sql)
            2.times { timeQuery(c, sql) }   // warm-up, not counted
            r.warmup_runs = 2
            List<Double> warm = []
            long started = System.nanoTime()
            String stop = 'max_repeat'
            while (warm.size() < maxRepeat) {
                warm << timeQuery(c, sql)
                if (warm.size() >= minRepeat && cv80(warm) <= cvTarget) { stop = 'cv'; break }
                if (warm.size() >= minRepeat && (System.nanoTime() - started) / 1e9d > budgetS) { stop = 'time_budget'; break }
            }
            r.warm = stats(warm) + [cv80_pct: Math.round(cv80(warm) * 100) / 100d, stop: stop]
            new File(runDir, "raw/${id}.times").text = ([r.cold_ms] + warm).join('\n') + '\n'
            Map a = answer(c, sql)
            r.rows = a.rows; r.checksum = a.checksum
            r._first_row = a.first_row
            // the answer check
            if (qc.APPROX_OF) {
                Map exact = res[qc.APPROX_OF]
                List er = exact?._first_row, ar = a.first_row
                if (er == null || ar == null) r.answer = [state: 'approx', note: "no exact answer from ${qc.APPROX_OF} in this run"]
                else r.answer = [state: 'approx', of: qc.APPROX_OF, relative_error: (0..<Math.min(er.size(), ar.size())).findAll { er[it] instanceof Number && ar[it] instanceof Number }
                        .collect { int i -> double e = (er[i] as Number).doubleValue(); e == 0 ? null : Math.abs((ar[i] as Number).doubleValue() - e) / Math.abs(e) }]
            } else {
                File af = new File(answers, "${id}.txt")
                if (af.exists()) {
                    List<String> ref = af.text.trim().tokenize('\t')
                    boolean same = ref[0] == a.rows.toString() && ref[1] == a.checksum
                    r.answer = [state: same ? 'ok' : 'mismatch', reference_engine: ref[2], reference_run: ref[3]]
                    if (!same) invalid << "${id}: the answer differs from ${ref[2]}'s (${a.rows} rows vs ${ref[0]})".toString()
                } else if (reference) {
                    answers.mkdirs(); af.text = "${a.rows}\t${a.checksum}\t${engine}\t${p.getProperty('run_id')}\n"
                    r.answer = [state: 'reference']
                } else {
                    r.answer = [state: 'unchecked']
                    invalid << "${id}: no answer from the reference engine ${p.getProperty('reference_engine')} yet".toString()
                }
                if (qc.SAME_AS) {
                    Map other = res[qc.SAME_AS]
                    boolean same = other?.checksum == a.checksum && other?.rows == a.rows
                    r.same_as = [query: qc.SAME_AS, same: same]
                    if (!same) invalid << "${id}: does not return the same rows as ${qc.SAME_AS}".toString()
                }
            }
            // the plan, in the engine's own form (it runs the query once more, untimed)
            if (System.getenv('BENCH_PLAN_PREFIX')) {
                List<String> plan = []
                int cols = 0
                db.eachRow("${System.getenv('BENCH_PLAN_PREFIX')} ${sql}".toString(), { meta -> cols = meta.columnCount }) { row ->
                    plan << (0..<cols).collect { row[it]?.toString() ?: '' }.join('\t')
                }
                String text = plan.join('\n')
                String name = "${id}.${text.startsWith('[') || text.startsWith('{') ? 'json' : 'txt'}"
                new File(runDir, "plans/${name}").setText(text + '\n', 'UTF-8')
                r.plan = "plans/${name}".toString()
            }
            log.info('  {}: cold {} ms, warm median {} ms (n {}, cv80 {}%, {}), {} rows, answer {}', id, r.cold_ms, r.warm.median_ms, r.warm.n,
                     r.warm.cv80_pct, stop, r.rows, r.answer?.state)
        } catch (SQLException x) {
            r.error = x.message
            invalid << "${id}: ${x.message}".toString()
            log.warn('  {}: {}', id, x.message)
        }
    }
    res.values().each { it.remove('_first_row') }
    res
}

// ---- the mix kind ---------------------------------------------------------------------------------------------
// Keys: uniform, zipfian (Gray et al.'s method, theta 0.99, then hashed so the popular keys are spread over the
// table), latest (zipfian over recency: the newest keys are the popular ones).
class Keys {
    final Object[] values
    final String dist
    final int n
    final double theta = 0.99
    final double zetan, eta, alpha, half
    Keys(List v, String dist) {
        values = v.toArray(); this.dist = dist; n = values.length
        double z = 0; for (int i = 1; i <= n; i++) z += 1 / Math.pow(i, theta)
        zetan = z; alpha = 1 / (1 - theta); half = Math.pow(0.5, theta)
        eta = (1 - Math.pow(2.0 / n, 1 - theta)) / (1 - (1 + half) / zetan)
    }
    long rank(SplittableRandom r) {
        double u = r.nextDouble(), uz = u * zetan
        if (uz < 1) return 0
        if (uz < 1 + half) return 1
        Math.min(n - 1, (long) (n * Math.pow(eta * u - eta + 1, alpha)))
    }
    Object next(SplittableRandom r) {
        if (n == 0) throw new IllegalStateException('no keys')
        switch (dist) {
            case 'uniform': return values[r.nextInt(n)]
            case 'zipfian': long h = 0xcbf29ce484222325L; long x = rank(r)
                for (int i = 0; i < 8; i++) { h ^= (x & 0xff); h *= 0x100000001b3L; x >>>= 8 }   // FNV-1a
                return values[(int) Math.floorMod(h, (long) n)]
            case 'latest': return values[(int) (n - 1 - rank(r))]
            default: throw new IllegalArgumentException("--keys takes uniform, zipfian or latest, got ${dist}")
        }
    }
}

// One operation: its statements (one transaction), each with its parameters in order, and how to draw them.
class Op {
    String name; int weight; List<String> sql = []; List<List<String>> order = []; Map<String, Closure> draw = [:]
}

static Map runMix(Sql db, Closure connectMore, File uc, Map<String, String> conf, Closure set, Closure fill, long seed, File runDir,
                  List<String> invalid, def log, Map<String, String> env) {
    int users = set('users', '1') as int
    double rate = set('rate', '0') as double, warmupS = set('warmup', '10') as double, durationS = set('duration', '60') as double
    String dist = set('keys', 'uniform')
    boolean relaxed = set('durability', 'strict') == 'relaxed'
    Map<String, Integer> weights = (conf.WEIGHTS ?: '').tokenize(' ').collectEntries { String w -> List<String> kv = w.tokenize('='); [kv[0], kv[1] as int] }
    Map<String, Keys> keyCache = [:]
    Map<String, AtomicLong> seqs = [:]
    List<Op> ops = []
    (new File(uc, 'mix').listFiles()?.findAll { it.name.endsWith('.sql') } ?: []).sort { it.name }.each { File f ->
        Op op = new Op(name: f.name - '.sql', weight: weights[f.name - '.sql'] ?: 0)
        if (op.weight <= 0) return
        String text = f.getText('UTF-8')
        (text =~ /(?m)^\s*--\s*param\s+([a-z_][a-z0-9_]*)\s*=\s*(\S+)\s*$/).each { m ->
            String pname = m[1], spec = m[2]
            def mk = spec =~ /^key\((\w+)\.(\w+)\.(\w+)\)$/, mi = spec =~ /^int\((-?\d+),(-?\d+)\)$/, ms = spec =~ /^seq\((\w+)\.(\w+)\.(\w+)\)$/
            if (mk) {
                String src = fill("{${mk[0][1]}}".toString()) + ".\"${mk[0][2]}\"", col = "\"${mk[0][3]}\""
                Keys k = keyCache.computeIfAbsent("${src}.${col}".toString()) { new Keys(db.rows("SELECT DISTINCT ${col} AS k FROM ${src}".toString()).collect { it.k }.sort(), dist) }
                op.draw[pname] = { SplittableRandom r -> k.next(r) }
            } else if (mi) {
                int lo = mi[0][1] as int, hi = mi[0][2] as int
                op.draw[pname] = { SplittableRandom r -> (long) (lo + r.nextInt(hi - lo + 1)) }
            } else if (ms) {
                String src = fill("{${ms[0][1]}}".toString()) + ".\"${ms[0][2]}\"", col = "\"${ms[0][3]}\""
                AtomicLong s = seqs.computeIfAbsent("${src}.${col}".toString()) { new AtomicLong((db.firstRow("SELECT coalesce(max(${col}), 0) AS m FROM ${src}".toString()).m as long)) }
                op.draw[pname] = { SplittableRandom r -> s.incrementAndGet() }
            } else throw new IllegalArgumentException("${f.name}: param ${pname} = ${spec}: takes key(schema.Table.Column), int(lo,hi) or seq(schema.Table.Column)")
        }
        text.replaceAll(/(?m)^\s*--.*$/, '').split(/;\s*(\r?\n|$)/).collect { it.trim() }.findAll().each { String st ->
            List<String> names = []
            String jdbc = fill(st).replaceAll(/(?<![:\w]):([a-z_][a-z0-9_]*)/) { all, nm -> names << (nm as String); '?' }
            names.each { if (!op.draw.containsKey(it)) throw new IllegalArgumentException("${f.name}: :${it} has no -- param line") }
            op.sql << jdbc; op.order << names
        }
        ops << op
    }
    if (!ops) { invalid << 'the mix has no operation with a weight (WEIGHTS in usecase.conf)'; return [:] }
    int totalWeight = ops.sum { it.weight } as int
    Set<String> retryStates = (env.BENCH_RETRY_SQLSTATES ?: '').tokenize(' ') as Set
    String retryMessage = env.BENCH_RETRY_MESSAGE ?: null

    long t0 = System.nanoTime() + 2_000_000_000L          // every thread starts at the same moment
    long measureFrom = t0 + (long) (warmupS * 1e9), measureTo = measureFrom + (long) (durationS * 1e9)
    long interval = rate > 0 ? (long) (1e9 * users / rate) : 0L
    // per thread: start offsets (ns from measureFrom) and latencies (ns) of counted operations, by operation index
    List<Map> perThread = Collections.synchronizedList([])
    List<Connection> conns = (0..<users).collect { Connection c = connectMore(); if (relaxed && env.BENCH_RELAXED_SQL) c.createStatement().withCloseable { it.execute(env.BENCH_RELAXED_SQL) }; c }
    long giveUpAt = measureTo + 30_000_000_000L          // an open loop this far behind its rate stops: the engine cannot keep it
    List<Thread> threads = (0..<users).collect { int ti ->
        Thread.start("bench-user-${ti}".toString()) {
            Connection c = conns[ti]
            try {
                c.autoCommit = false
                SplittableRandom r = new SplittableRandom(seed * 1_000_003L + ti)
                Map<Op, List<PreparedStatement>> prepared = ops.collectEntries { Op op -> [op, op.sql.collect { c.prepareStatement(it) }] }
                int nOps = ops.size()
                long[][] at = new long[nOps][1024], lat = new long[nOps][1024]
                int[] cnt = new int[nOps]
                long[] errors = new long[nOps], retries = new long[nOps]
                List<String> errorSamples = []
                boolean behind = false
                long k = 0
                long due = t0 + (interval > 0 ? (long) (interval * ti / users) : 0L)
                while (true) {
                    long start
                    if (interval > 0) { while (System.nanoTime() < due) LockSupport.parkNanos(due - System.nanoTime()); start = due; due += interval }
                    else { if (k == 0) while (System.nanoTime() < t0) LockSupport.parkNanos(t0 - System.nanoTime()); start = System.nanoTime() }
                    if (start >= measureTo) break
                    if (interval > 0 && System.nanoTime() > giveUpAt) { behind = true; break }
                    k++
                    int pick = r.nextInt(totalWeight), oi = 0
                    while (pick >= ops[oi].weight) { pick -= ops[oi].weight; oi++ }
                    Op op = ops[oi]
                    Map<String, Object> vals = op.draw.collectEntries { nm, d -> [nm, d(r)] }
                    boolean ok = false
                    for (int attempt = 1; attempt <= 3 && !ok; attempt++) {
                        try {
                            List<PreparedStatement> pss = prepared[op]
                            for (int si = 0; si < pss.size(); si++) {
                                PreparedStatement ps = pss[si]
                                List<String> names = op.order[si]
                                for (int pi = 0; pi < names.size(); pi++) ps.setObject(pi + 1, vals[names[pi]])
                                if (ps.execute()) { ResultSet rs = ps.resultSet; while (rs.next()) { } }   // not closed: DuckDB's driver would close the statement with it
                            }
                            c.commit()
                            ok = true
                        } catch (SQLException x) {
                            try { c.rollback() } catch (SQLException ignored) { }
                            if (prepared[op].any { it.isClosed() }) prepared[op] = op.sql.collect { c.prepareStatement(it) }   // a driver may close them on a failure
                            boolean retry = (x.SQLState && retryStates.contains(x.SQLState)) || (retryMessage && (x.message ?: '').toLowerCase().contains(retryMessage.toLowerCase()))
                            if (retry && attempt < 3) { if (start >= measureFrom) retries[oi]++ }
                            else { if (start >= measureFrom) { errors[oi]++; if (errorSamples.size() < 5) errorSamples << "${op.name}: ${x.message}".toString() }; break }
                        }
                    }
                    long end = System.nanoTime()
                    if (ok && start >= measureFrom) {
                        if (cnt[oi] == at[oi].length) { at[oi] = Arrays.copyOf(at[oi], cnt[oi] * 2); lat[oi] = Arrays.copyOf(lat[oi], cnt[oi] * 2) }
                        at[oi][cnt[oi]] = start - measureFrom; lat[oi][cnt[oi]] = end - start; cnt[oi]++
                    }
                }
                perThread << [at: at, lat: lat, cnt: cnt, errors: errors, retries: retries, samples: errorSamples, behind: behind]
            } finally { c.close() }
        }
    }
    threads*.join()
    if (perThread.size() != users) invalid << "${users - perThread.size()} user thread(s) died (see the log)".toString()
    if (perThread.any { it.behind }) invalid << "the engine fell more than 30 s behind the target rate ${rate}/s".toString()

    // merge: exact percentiles from every counted latency; a time series per second
    def pct = { long[] s, double qq -> pctMs(s, qq) }
    def summary = { long[] l, long errs, long rets ->
        long[] s = l.clone(); Arrays.sort(s)
        [ops: s.length, ops_per_s: Math.round(s.length / durationS * 100) / 100d, errors: errs, retries: rets,
         p50_ms: pct(s, 0.5), p95_ms: pct(s, 0.95), p99_ms: pct(s, 0.99), p999_ms: pct(s, 0.999), max_ms: s.length ? ms(s[s.length - 1]) : null,
         mean_ms: s.length ? Math.round((s.sum() as long) / (double) s.length / 1e3d) / 1e3d : null]
    }
    Map operations = [:]
    List<long[]> allLat = [], allAt = []
    long allErr = 0, allRet = 0
    ops.eachWithIndex { Op op, int oi ->
        long[] l = concat(perThread.collect { Arrays.copyOf((it.lat as long[][])[oi], (it.cnt as int[])[oi]) })
        long[] a = concat(perThread.collect { Arrays.copyOf((it.at as long[][])[oi], (it.cnt as int[])[oi]) })
        long e = perThread.sum { (it.errors as long[])[oi] } as long, rt = perThread.sum { (it.retries as long[])[oi] } as long
        operations[op.name] = summary(l, e, rt) + [weight: op.weight]
        allLat << l; allAt << a; allErr += e; allRet += rt
    }
    long[] everyLat = concat(allLat)
    Map total = summary(everyLat, allErr, allRet)
    // Errors are a result (an engine that fails transactions under contention), counted apart from retries; a run is
    // invalid only when something is broken: an operation that never succeeds, or more failures than successes.
    operations.each { String name, Map m -> if (m.ops == 0 && m.errors > 0) invalid << "${name} never succeeded (${error_hint(perThread, name)})".toString() }
    if (allErr > total.ops) invalid << "more failed operations (${allErr}) than successful ones (${total.ops})".toString()
    if (total.ops == 0) invalid << 'no operation completed'
    // raw/timeseries.csv: per second and operation, the count and the 99th percentile
    new File(runDir, 'raw/timeseries.csv').withWriter('UTF-8') { w ->
        w << 'second,operation,ops,p99_ms\n'
        ops.eachWithIndex { Op op, int oi ->
            Map<Long, List<Long>> bySec = new TreeMap()
            long[] a = allAt[oi], l = allLat[oi]
            for (int i = 0; i < a.length; i++) bySec.computeIfAbsent(Math.floorDiv(a[i], 1_000_000_000L)) { [] } << l[i]
            bySec.each { sec, ls -> long[] s = ls as long[]; Arrays.sort(s); w << "${sec},${op.name},${s.length},${pct(s, 0.99)}\n" }
        }
    }
    List<String> samples = perThread.collect { it.samples }.flatten().take(5)
    log.info('  mix: {} users, {} ops in {} s ({} ops/s), p50 {} ms, p99 {} ms, errors {}, retries {}', users, total.ops, durationS,
             total.ops_per_s, total.p50_ms, total.p99_ms, allErr, allRet)
    [users: users, loop: rate > 0 ? 'open' : 'closed', rate_target: rate > 0 ? rate : null, keys: dist, durability: relaxed ? 'relaxed' : 'strict',
     warmup_s: warmupS, duration_s: durationS, total: total, operations: operations, error_samples: samples, timeseries: 'raw/timeseries.csv']
}
