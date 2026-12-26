// bench.sh's plumbing, run inside the runner image (its JVM, Groovy and JDBC drivers):
//   tool.groovy load <with> <fresh> <out dir>   installs one scale with the DataZeus generator scripts (Company, then
//                                               dw, changes, bench as asked), checks what it installed with
//                                               academy-verify, writes <out dir>/load.json, appends ../loads.jsonl
//   tool.groovy record <run dir>                writes run.json for one run, appends its summary line to ../runs.jsonl
// The timing core is runner.groovy. bench.sh passes the engine through BENCH_* environment variables.
import groovy.json.JsonGenerator
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import groovy.sql.Sql
import java.lang.management.ManagementFactory
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

Map<String, String> env = System.getenv()
String engine = env.BENCH_ENGINE, vendor = env.BENCH_VENDOR, scale = env.BENCH_SCALE, sfx = scale.toLowerCase()
def log = org.slf4j.LoggerFactory.getLogger('bench')
def seedLog = org.slf4j.LoggerFactory.getLogger('seed')
def json = new JsonGenerator.Options().disableUnicodeEscaping().build()
def now = { -> java.time.Instant.now().toString() }
def pretty = { Object o -> JsonOutput.prettyPrint(json.toJson(o)) + '\n' }
// One scale's schemas, in install order. The bench schema is built from the Company of the same scale.
Map<String, String> SCHEMAS = [company: "northwind_co_${sfx}", dw: "northwind_co_dw_${sfx}", changes: "northwind_co_changes_${sfx}",
                               bench: "northwind_co_bench_${sfx}"].collectEntries { k, v -> [k, v.toString()] }
Map<String, String> SCRIPTS = [company: 'academy-northwind-co-install.groovy', dw: 'academy-northwind-co-dw-install.groovy',
                               changes: 'academy-northwind-co-changes.groovy', bench: 'academy-northwind-co-bench-install.groovy']
Sql db = null
def connect = { -> db = evaluate(new File('/bench/lib/connect.groovy')) as Sql }
def installed = { String schema ->
    (db.firstRow("SELECT count(*) AS n FROM information_schema.tables WHERE table_schema = ? AND table_name = '_dataset_info'", [schema]).n as int) > 0
}
// Runs one DataZeus script the way DataPallas's Seed Data tab does (bindings dbSql, vendor, log, params).
// Returns its time and the highest heap use seen (sampled every 250 ms, garbage not yet collected included).
def runScript = { String file, Map params ->
    def mem = ManagementFactory.memoryMXBean
    AtomicLong peak = new AtomicLong()
    AtomicBoolean going = new AtomicBoolean(true)
    Thread sampler = Thread.startDaemon {
        while (going.get()) { long u = mem.heapMemoryUsage.used; if (u > peak.get()) peak.set(u); Thread.sleep(250) }
    }
    long t0 = System.nanoTime()
    try {
        new GroovyShell(new Binding([dbSql: db, vendor: vendor, log: seedLog, params: params])).evaluate(new File("/scripts/${file}"))
    } finally { going.set(false); sampler.join(1000) }
    [seconds: Math.round((System.nanoTime() - t0) / 1e7d) / 100d, peak_heap_mb: peak.get().intdiv(1 << 20)]
}

if (args[0] == 'load') {
    List<String> want = ['company'] + (args[1] ? (args[1].split(',') as List<String>) : [])
    boolean fresh = args[2] == 'true'
    File out = new File(args[3])
    Map rec = [kind: 'load', load_id: out.name, engine: engine, vendor: vendor, scale: scale, with: want - 'company', fresh: fresh,
               config: env.BENCH_CONFIG, heap: env.BENCH_HEAP, started_at: now(), steps: [], schemas: [:], ok: true]
    String duckFile = vendor == 'DUCKDB' ? env.BENCH_JDBC_URL - 'jdbc:duckdb:' : null
    if (fresh && duckFile) [duckFile, duckFile + '.wal'].each { if (new File(it).delete()) log.info('--fresh: removed {}', it) }
    connect()
    // --fresh rebuilds the whole scale: on a server engine every academy schema of that scale is dropped first.
    if (fresh && !duckFile) SCHEMAS.values().each { runScript('academy-uninstall.groovy', [SCHEMA: it]) }
    List<Map> done = []
    for (String k : want) {
        String s = SCHEMAS[k]
        if (installed(s)) { log.info('{} is already installed: kept (--fresh rebuilds the scale)', s); rec.steps << [schema: s, action: 'kept']; continue }
        log.info('=== {}: {} at {} on {} ===', s, SCRIPTS[k], scale, engine)
        Map step = [schema: s, action: 'installed', script: SCRIPTS[k], started_at: now()]
        rec.steps << step
        try { step.putAll(runScript(SCRIPTS[k], [SCALE: scale])); done << step }
        catch (Exception x) { step.action = 'failed'; step.error = x.message; rec.ok = false; log.error('{} failed: {}', SCRIPTS[k], x.message); break }
    }
    for (Map step : done) {
        try { step.verify = 'OK'; step.verify_seconds = runScript('academy-verify.groovy', [SCHEMA: step.schema]).seconds }
        catch (Exception x) { step.verify = 'FAILED: ' + x.message; rec.ok = false }
    }
    for (String k : want) {
        String s = SCHEMAS[k]
        if (!installed(s)) continue
        def r = db.firstRow("SELECT count(*) AS t, sum(\"RowCount\") AS n FROM ${s}._dataset_info".toString())
        Map info = [tables: r.t as int, rows: r.n as long]
        if (!duckFile) info.bytes = db.firstRow("""SELECT coalesce(sum(pg_total_relation_size(c.oid)), 0) AS b FROM pg_class c
            JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = ? AND c.relkind IN ('r', 'm')""", [s]).b as long
        rec.schemas[s] = info
    }
    if (duckFile) { db.execute('CHECKPOINT'); rec.file_bytes = new File(duckFile).length() }
    db.close()
    rec.ended_at = now()
    out.mkdirs()
    new File(out, 'load.json').setText(pretty(rec), 'UTF-8')
    new File(out.parentFile, 'loads.jsonl').append(json.toJson(rec) + '\n', 'UTF-8')
    rec.steps.each { Map st -> log.info('  {}: {}{}{}', st.schema, st.action, st.seconds != null ? ", ${st.seconds} s, peak heap ${st.peak_heap_mb} MB" : '',
                                       st.verify ? ", academy-verify ${st.verify}" : '') }
    log.info('LOAD {} {} {}: {}', rec.ok ? 'OK' : 'FAILED', engine, scale, rec.schemas.collect { k, v -> "${k} ${v.rows} rows" }.join(', '))
    System.exit(rec.ok ? 0 : 1)
}

if (args[0] == 'record') {
    File dir = new File(args[1])
    Properties p = new Properties()
    new File(dir, 'run.properties').withReader('UTF-8') { p.load(it) }
    def g = { String k -> p.getProperty(k) ?: null }
    Map settings = new TreeMap(p.stringPropertyNames().findAll { it.startsWith('setting.') }.collectEntries { [it.substring(8), p.getProperty(it)] })
    File mf = new File(dir, 'metrics.json')
    def metrics = mf.exists() ? new JsonSlurper().parse(mf) : null
    List<String> reasons = []
    Map eng = [name: engine, vendor: vendor, config: settings.config, version: null, jdbc_driver: null,
               image: g('image'), image_id: g('image_id'), image_digest: g('image_digest'),
               client_image: g('client_image'), client_image_id: g('client_image_id'), client_image_digest: g('client_image_digest')]
    Map dump = new TreeMap()
    Map schemas = [:]
    try {
        connect()
        eng.version = db.firstRow(env.BENCH_VERSION_SQL)[0] as String
        def md = db.connection.metaData
        eng.jdbc_driver = "${md.driverName} ${md.driverVersion}".toString()
        new File(dir, 'config').mkdirs()
        new File(dir, 'config/settings.tsv').withWriter('UTF-8') { w ->
            w << 'name\tvalue\tunit\tsource\n'
            db.eachRow(env.BENCH_SETTINGS_SQL) { r ->
                String name = r[0] as String, value = r[1] == null ? null : r[1].toString()
                if (value && name =~ /(?i)password|secret|token|access_key|key_id|credential/) value = '***'   // a dump never carries a secret
                dump[name] = value
                w << [name, value, r[2], r[3]].collect { it == null ? '' : it.toString().replaceAll(/[\t\r\n]/, ' ') }.join('\t') << '\n'
            }
        }
        for (String k : (g('schemas') ?: 'company').split(',')) {
            String s = SCHEMAS[k]
            if (!installed(s)) { reasons << "${s} is not loaded (bench.sh load)".toString(); continue }
            List tables = db.rows("SELECT \"TableName\", \"RowCount\", \"Checksum\" FROM ${s}._dataset_info".toString())
                            .collect { [table: it.TableName as String, rows: it.RowCount as long, checksum: it.Checksum as String] }.sort { it.table }
            schemas[s] = [rows_total: tables.sum { it.rows } ?: 0, tables: tables]
        }
        db.close()
    } catch (Exception x) { reasons << "the record could not read the engine: ${x.message}".toString() }
    // One fingerprint for the data the run saw: the same on every engine when the loaded data is the same.
    String fingerprint = schemas ? MessageDigest.getInstance('SHA-256').digest(schemas.collect { s, v -> v.tables.collect { t -> "${s}\t${t.table}\t${t.rows}\t${t.checksum}" } }
            .flatten().join('\n').getBytes('UTF-8')).collect { String.format('%02x', it) }.join() : null

    String state = g('state') ?: 'run'
    if (state == 'skipped') reasons << g('skip_reason')
    else {
        if (g('runner_rc') != '0') reasons << "runner exit code ${g('runner_rc')}${g('runner_note') ? ': ' + g('runner_note') : ''}".toString()
        if (metrics == null) reasons << 'no metrics.json from the runner'
        else if (metrics instanceof Map && metrics.valid == false) reasons.addAll((metrics.invalid_reasons ?: ['the runner marked the run invalid']).collect { it.toString() })
    }
    double threads = (g('host_threads') ?: '1') as double
    double busyAt = g('busy_load') ? (g('busy_load') as double) : threads / 2
    def load1 = { String s -> s ? (s.tokenize(' ')[0] as double) : 0d }
    boolean busy = load1(g('host_before_loadavg')) > busyAt || load1(g('host_after_loadavg')) > busyAt
    def num = { String s -> s == null ? null : (s.isInteger() ? s as int : s) }

    Map run = [
        schema_version: 1,
        run: [run_id: g('run_id'), study: g('study'), label: g('label'), repeat: num(g('repeat')), rounds: num(g('rounds')), seed: num(g('seed')),
              usecase: g('usecase'), started_at: g('started_at'), ended_at: g('ended_at'), harness_git_sha: g('harness_git_sha'),
              harness_dirty: g('harness_dirty') == 'true', command_line: g('command_line')],
        phases: [cache: [start: g('phase_cache_start'), end: g('phase_cache_end'), action: g('cache_action')],
                 runner: [start: g('phase_runner_start'), end: g('phase_runner_end'), exit_code: num(g('runner_rc'))],
                 inside_runner: metrics instanceof Map ? metrics.phases : null],
        engine: eng,
        settings_dump: [count: dump.size(), file: 'config/settings.tsv', values: dump],
        limits: [cpus: num(g('limits_cpus')), mem: g('limits_mem'), numa_node: num(g('limits_numa')), cpuset_cpus: g('limits_cpuset_cpus'),
                 client_cpuset_cpus: g('client_cpuset_cpus'), client_shares_limits: g('client_shares_limits') == 'true', client_heap: g('client_heap')],
        host: [threads: threads as int, busy_above_load: busyAt, busy: busy,
               before: [loadavg: g('host_before_loadavg'), top_containers: g('host_before_top')],
               after: [loadavg: g('host_after_loadavg'), top_containers: g('host_after_top')]],
        dataset: [scale: scale, fingerprint: fingerprint, schemas: schemas],
        index_set: settings.indexes,
        workload: settings,
        metrics: metrics instanceof Map && metrics.containsKey('metrics') ? metrics.metrics : metrics,
        validity: [valid: reasons.isEmpty(), state: state == 'skipped' ? 'skipped' : (reasons ? 'invalid' : 'ok'), reasons: reasons, busy_host: busy]
    ]
    new File(dir, 'run.json').setText(pretty(run), 'UTF-8')
    // runs.jsonl: one line per run, without the settings dump and the per-table checksums (they stay in run.json).
    Map line = new LinkedHashMap(run)
    line.settings_dump = [count: dump.size()]
    line.dataset = [scale: scale, fingerprint: fingerprint, rows: schemas.collectEntries { s, v -> [s, v.rows_total] }]
    line.path = dir.name
    new File(dir.parentFile, 'runs.jsonl').append(json.toJson(line) + '\n', 'UTF-8')
    log.info('RECORD {} {} valid={}{}', g('run_id'), g('label'), reasons.isEmpty(), reasons ? ' (' + reasons.join('; ') + ')' : '')
    System.exit(0)
}

throw new IllegalArgumentException("tool.groovy load|record, got ${args.toList()}")
