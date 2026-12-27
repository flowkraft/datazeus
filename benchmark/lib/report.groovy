// bench.sh report: one study's runs as tables, read from <study>/runs.jsonl (one summary line per run).
//   report.groovy <study dir> <ascii|csv|md>
// Queries: a table per use case and scale, a group of rows per query (one row per engine and setting) with the warm
// median, the spread, CV and n. With --rounds 2 or more, these come from the rounds' medians (n like "3r"; spread =
// their min..max): the spread that counts, as each round restarts the engine. With one round, from the warm repeats
// inside the run (n like "12w"; spread = the fastest 80% of them, min..p80, and CV of the fastest 80%: the slowest
// fifth is noise from outside the engine, as for the runner's CV stop).
// Mixes: goodput (successful operations per second) per engine and setting, with p50/p99, errors and retries.
// The bar (#) is a row's value against the largest of its group. The mark compares each row with its group's best:
// ">spread" when their spreads do not overlap (a difference bigger than the noise), "~spread" when they do,
// "1 value" when either row has no spread (one round of a mix: run --rounds 3).
// Pairs (query.conf SAME_AS and APPROX_OF: lessons 18, 22 and 27) are shown side by side, cell by cell.
// Invalid runs are never charted: they are listed apart with their reasons, and so are skipped cells.
import groovy.json.JsonSlurper

File dir = new File(args[0])
String format = args.length > 1 ? args[1] : 'ascii'
List<Map> runs = []
def slurp = new JsonSlurper()
new File(dir, 'runs.jsonl').eachLine('UTF-8') { String line -> if (line.trim()) runs << (slurp.parseText(line) as Map) }

// ---- formatting -----------------------------------------------------------------------------------------------
String fmt(Object v) {
    if (v == null) return '-'
    double d = (v as Number).doubleValue()
    Math.abs(d) >= 100 ? String.format('%.0f', d) : Math.abs(d) >= 10 ? String.format('%.1f', d) : String.format('%.2f', d)
}
String bar(Double v, Double max) { (v == null || !max) ? '' : '#' * Math.max(1, (int) Math.round(24 * v / max)) }
Map stat(List<Double> xs) {
    List<Double> s = xs.findAll { it != null }.sort()
    if (!s) return [n: 0]
    double mean = s.sum() / s.size()
    double sd = Math.sqrt(s.collect { (it - mean) * (it - mean) }.sum() / s.size())
    [n: s.size(), median: s.size() % 2 ? s[s.size().intdiv(2)] : (s[s.size().intdiv(2) - 1] + s[s.size().intdiv(2)]) / 2,
     min: s[0], max: s[-1], cv: mean > 0 ? sd / mean * 100 : 0d]
}
// a row against the best of its group: lower is better for times, higher for throughput
String mark(Map row, Map best, boolean lowerBetter) {
    if (row.is(best)) return 'best'
    if (row.spread == false || best.spread == false) return '1 value'
    boolean apart = lowerBetter ? row.min > best.max : row.max < best.min
    apart ? '>spread' : '~spread'
}
List<List<String>> table = []   // the rows of the current table, first row the header
List<String> out = []
def flush = { String title ->
    if (!table) return
    if (format == 'csv') { table = []; return }
    out << '' << (format == 'md' ? "#### ${title}".toString() : title)
    List<String> head = table[0]
    if (format == 'md') {
        out << '| ' + head.join(' | ') + ' |' << '|' + head.collect { '---' }.join('|') + '|'
        table.drop(1).each { r -> out << '| ' + r.collect { it.startsWith('#') ? "`${it}`".toString() : it }.join(' | ') + ' |' }
    } else {
        List<Integer> w = head.indices.collect { i -> table.collect { (it[i] ?: '').length() }.max() }
        table.each { r -> out << r.indexed().collect { i, c -> (c ==~ /^-?[0-9.]+(%|x)?$/ && i > 0) ? c.padLeft(w[i]) : c.padRight(w[i]) }.join('  ').replaceAll(/\s+$/, '') }
    }
    table = []
}
List<List<String>> csv = [['study', 'usecase', 'scale', 'kind', 'item', 'engine', 'setting', 'metric', 'median', 'min', 'max',
                           'cv_pct', 'n', 'n_of', 'cold_ms', 'p50_ms', 'p99_ms', 'errors', 'retries', 'answer', 'mark', 'note']]
def csvRow = { Map m -> csv << csv[0].collect { k -> m[k] == null ? '' : m[k].toString() } }

// ---- the study ------------------------------------------------------------------------------------------------
String study = runs ? runs[0].run.study : dir.name
List<Map> ok = runs.findAll { it.validity?.state == 'ok' }
List<Map> bad = runs.findAll { it.validity?.state == 'invalid' }
List<Map> skipped = runs.findAll { it.validity?.state == 'skipped' }
if (format != 'csv') {
    out << "${format == 'md' ? '## ' : ''}STUDY ${study}: ${runs.size()} run(s), ${ok.size()} valid, ${bad.size()} invalid, ${skipped.size()} skipped".toString()
    if (format == 'md') out << ''
    out << "  from ${runs*.run*.started_at.min() ?: '-'} to ${runs*.run*.ended_at.max() ?: '-'} (UTC)".toString()
    out << '  harness: ' + runs.collect { "${(it.run.harness_git_sha ?: 'unknown').take(7)}${it.run.harness_dirty ? ' (uncommitted changes)' : ''}" }.unique().join(', ')
    runs.collect { it.engine }.unique { it.name }.each { Map e ->
        Map lim = runs.find { it.engine.name == e.name }.limits ?: [:]
        String where = lim.client_shares_limits ? 'in the runner: the client shares its limits' : "cpuset ${lim.cpuset_cpus ?: '-'}, client on ${lim.client_cpuset_cpus ?: '-'}"
        out << "  ${e.name}: ${(e.version ?: '?').tokenize(' ').take(2).join(' ')}, ${e.image_digest ?: e.client_image_digest ?: e.image ?: '-'}; ${lim.cpus} CPUs, ${lim.mem}, NUMA ${lim.numa_node ?: '-'}, ${where}".toString()
    }
    int busy = runs.count { it.host?.busy }
    if (busy) out << "  BUSY HOST in ${busy} run(s): their numbers are flagged in run.json (host.before/after)".toString()
}

// ---- one table per use case and scale -------------------------------------------------------------------------
Map<String, List<Map>> byUse = new LinkedHashMap()
runs.each { byUse.computeIfAbsent("${it.run.usecase}|${it.dataset?.scale}".toString()) { [] } << it }
byUse.each { String key, List<Map> all ->
    String usecase = key.tokenize('|')[0], scale = key.tokenize('|')[1]
    // the settings that vary inside this use case name the rows; the others are said once
    Set<String> keys = new TreeSet(all.collectMany { (it.workload ?: [:]).keySet() as List })
    List<String> varying = keys.findAll { k -> all.collect { it.workload?.get(k)?.toString() }.unique().size() > 1 }.toList()
    String fixed = (keys - varying).collect { "${it}=${all[0].workload[it]}" }.join(' ')
    def setting = { Map r -> varying.findAll { r.workload?.get(it) != null }.collect { "${it}=${r.workload.get(it)}" }.join(' ') ?: '-' }
    // cells: engine + every setting; their valid runs are the rounds
    Map<String, List<Map>> cells = new LinkedHashMap()
    all.findAll { it.validity?.state == 'ok' }.each { r ->
        cells.computeIfAbsent("${r.engine.name}|${new TreeMap(r.workload ?: [:])}".toString()) { [] } << r
    }
    List<String> engineOrder = runs*.engine*.name.unique()
    List<String> cellOrder = cells.keySet() as List
    cells = cells.sort { a, b -> engineOrder.indexOf(a.key.tokenize('|')[0]) <=> engineOrder.indexOf(b.key.tokenize('|')[0]) ?: cellOrder.indexOf(a.key) <=> cellOrder.indexOf(b.key) }
    String kind = all.find { it.metrics?.kind }?.metrics?.kind ?: 'queries'
    if (format != 'csv') out << '' << "${format == 'md' ? '###' : '=='} ${usecase} at ${scale} (${kind}); the same for every row: ${fixed ?: '-'}".toString()
    if (!cells) { if (format != 'csv') out << '  no valid run'; return }

    if (kind == 'queries') {
        List<String> ids = cells.values().flatten().collectMany { (it.metrics.queries ?: [:]).keySet() as List }.unique().sort()
        table << ['QUERY', 'ENGINE', 'SETTING', 'MEDIAN ms', 'SPREAD', 'CV%', 'N', 'COLD ms', 'ANSWER', 'BAR (time)', 'VS BEST']
        Map<String, Map> rowsByCellQuery = [:]
        ids.each { String id ->
            List<Map> rows = []
            cells.each { String ck, List<Map> rr ->
                List<Map> q = rr.collect { it.metrics.queries?.get(id) }.findAll { it != null }
                if (!q) return
                Map row = [id: id, cell: ck, engine: rr[0].engine.name, setting: setting(rr[0])]
                if (q.every { it.skipped }) { row.skipped = q[0].skipped; rows << row; return }
                q = q.findAll { it.warm }
                if (!q) return
                if (q.size() >= 2) {
                    Map s = stat(q.collect { it.warm.median_ms as Double })
                    row += [median: s.median, min: s.min, max: s.max, cv: s.cv, n: "${s.n}r".toString(), spread: true]
                } else {
                    Map w = q[0].warm
                    // the fastest 80% of the warm repeats, from raw/<id>.times (its first line is the cold run)
                    File times = new File(dir, "${rr[0].run.run_id}/raw/${id}.times")
                    List<Double> warm = times.exists() ? times.readLines().drop(1).findAll { it.trim() }.collect { it as Double }.sort() : []
                    Double p80 = warm ? warm[Math.max(0, (int) Math.ceil(0.8 * warm.size()) - 1)] : (w.max_ms as Double)
                    row += [median: w.median_ms as Double, min: w.min_ms as Double, max: p80, cv: (w.cv80_pct ?: w.cv_pct) as Double,
                            n: "${w.n}w".toString(), spread: (w.n as int) >= 2]
                }
                row.cold = stat(q.collect { it.cold_ms as Double }).median
                Map a = q[0].answer ?: [:]
                row.answer = a.state == 'approx' ? (a.relative_error ? String.format('~%.1f%%', (a.relative_error.findAll { it != null }.max() ?: 0) * 100) : '~') :
                             a.state == 'reference' ? 'ref' : (a.state ?: '-')
                row.same_as = q[0].same_as?.query ?: (a.state == 'approx' ? a.of : null)
                rows << row
                rowsByCellQuery["${ck}|${id}".toString()] = row
            }
            List<Map> timed = rows.findAll { it.median != null }
            Map best = timed.min { it.median }
            Double max = timed*.median.max()
            rows.each { Map row ->
                if (row.skipped) {
                    table << [id, row.engine, row.setting, '-', '-', '-', '-', '-', 'skipped', '', row.skipped as String]
                    csvRow([study: study, usecase: usecase, scale: scale, kind: kind, item: id, engine: row.engine, setting: row.setting, metric: 'warm_ms', note: 'skipped: ' + row.skipped])
                    return
                }
                String mk = timed.size() > 1 ? mark(row, best, true) : ''
                table << [id, row.engine, row.setting, fmt(row.median), "${fmt(row.min)}..${fmt(row.max)}".toString(), String.format('%.1f', row.cv),
                          row.n, fmt(row.cold), row.answer, bar(row.median, max), mk]
                csvRow([study: study, usecase: usecase, scale: scale, kind: kind, item: id, engine: row.engine, setting: row.setting, metric: 'warm_ms',
                        median: row.median, min: row.min, max: row.max, cv_pct: String.format('%.2f', row.cv), n: row.n[0..-2], n_of: row.n.endsWith('r') ? 'rounds' : 'warm_repeats',
                        cold_ms: row.cold, answer: row.answer, mark: mk])
            }
        }
        flush("${usecase} ${scale}: warm median per query, lower is better (spread: rounds' min..max, or one round's fastest 80% of warm repeats)".toString())
        // pairs: the same question two ways, in the same cell
        List<Map> pairs = rowsByCellQuery.values().findAll { it.same_as }
        if (pairs) {
            table << ['PAIR (A -> B)', 'ENGINE', 'SETTING', 'A ms', 'B ms', 'B/A', 'B VS A']
            List<String> cellKeys = cells.keySet() as List
            pairs.sort { a, b -> a.id <=> b.id ?: cellKeys.indexOf(a.cell) <=> cellKeys.indexOf(b.cell) }.each { Map b ->
                Map a = rowsByCellQuery["${b.cell}|${b.same_as}".toString()]
                if (a == null) return
                String mk = (a.spread == false || b.spread == false) ? '1 value' : (b.min > a.max ? 'slower >spread' : b.max < a.min ? 'faster >spread' : '~spread')
                table << ["${a.id} -> ${b.id}".toString(), b.engine, b.setting, fmt(a.median), fmt(b.median),
                          String.format('%.2fx', b.median / a.median), mk]
            }
            flush("${usecase} ${scale}: pairs (SAME_AS: the same rows; APPROX_OF: the error is in ANSWER above)".toString())
        }
    } else {
        table << ['ENGINE', 'SETTING', 'OPS/S', 'SPREAD', 'CV%', 'N', 'P50 ms', 'P99 ms', 'ERRORS', 'RETRIES', 'CHECKS', 'BAR (ops/s)', 'VS BEST']
        List<Map> rows = cells.collect { String ck, List<Map> rr ->
            Map s = stat(rr.collect { it.metrics.total?.ops_per_s as Double })
            [engine: rr[0].engine.name, setting: setting(rr[0]), median: s.median, min: s.min, max: s.max, cv: s.cv, n: "${s.n}r".toString(), spread: s.n >= 2,
             p50: stat(rr.collect { it.metrics.total?.p50_ms as Double }).median, p99: stat(rr.collect { it.metrics.total?.p99_ms as Double }).median,
             errors: rr.sum { (it.metrics.total?.errors ?: 0) as long }, retries: rr.sum { (it.metrics.total?.retries ?: 0) as long },
             checks: rr.every { r -> (r.metrics.checks ?: [:]).values().every { (it as long) == 0 } } ? "${(rr[0].metrics.checks ?: [:]).size()} ok".toString() : 'FAILED']
        }
        Map best = rows.max { it.median }
        Double max = rows*.median.max()
        rows.each { Map row ->
            String mk = rows.size() > 1 ? mark(row, best, false) : ''
            table << [row.engine, row.setting, fmt(row.median), row.spread ? "${fmt(row.min)}..${fmt(row.max)}".toString() : '-', row.spread ? String.format('%.1f', row.cv) : '-',
                      row.n, fmt(row.p50), fmt(row.p99), "${row.errors}".toString(), "${row.retries}".toString(), row.checks, bar(row.median, max), mk]
            csvRow([study: study, usecase: usecase, scale: scale, kind: kind, item: 'total', engine: row.engine, setting: row.setting, metric: 'ops_per_s',
                    median: row.median, min: row.min, max: row.max, cv_pct: String.format('%.2f', row.cv), n: row.n[0..-2], n_of: 'rounds',
                    p50_ms: row.p50, p99_ms: row.p99, errors: row.errors, retries: row.retries, answer: row.checks, mark: mk])
        }
        flush("${usecase} ${scale}: goodput, higher is better (errors and retries summed over the rounds)".toString())
    }
}

// ---- what is never charted ------------------------------------------------------------------------------------
if (format != 'csv') {
    if (bad) {
        out << '' << (format == 'md' ? '### INVALID (never charted)' : 'INVALID (never charted):')
        bad.each { out << "  ${it.run.label} (${it.run.run_id}): ${(it.validity.reasons ?: []).take(3).join('; ')}".toString() }
    }
    if (skipped) {
        out << '' << (format == 'md' ? '### SKIPPED (the engine cannot do the setting; never faked)' : 'SKIPPED (the engine cannot do the setting; never faked):')
        skipped.each { out << "  ${it.run.label} (${it.run.run_id}): ${(it.validity.reasons ?: []).join('; ')}".toString() }
    }
} else {
    (bad + skipped).each { r -> csvRow([study: study, usecase: r.run.usecase, scale: r.dataset?.scale, kind: r.validity.state, item: r.run.run_id, engine: r.engine?.name,
                                        note: (r.validity.reasons ?: []).join('; ')]) }
}

if (format == 'csv') csv.each { r -> println r.collect { c -> c ==~ /.*[",\n].*/ ? '"' + c.replace('"', '""') + '"' : c }.join(',') }
else out.each { println(format == 'md' && it.startsWith('  ') ? '- ' + it.trim() : it) }
