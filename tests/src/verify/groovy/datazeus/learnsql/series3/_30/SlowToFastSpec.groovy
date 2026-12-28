package datazeus.learnsql.series3._30

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _30
 * "Query Tuning — Making a Slow Query Fast, and Proving It", the Series 3 project.
 *
 * Runs on NORTHWIND COMPANY L (schema northwind_co_l: 1,000,000 orders, primary keys only) on BOTH engines, each
 * re-checksummed against `_dataset_info` before any assertion (NorthwindCoGateSpec, scale "l"). Every row, plan step and
 * count the video's first draft (silent, 2026-12-28) puts in front of a learner is asserted here. NO TIME IS: every
 * timing in the video is bench.sh's (benchmark/, in this repo), from one dated run, never a reference answer. The
 * lesson's scripts, one week's report (2023-03-06 to 2023-03-12), a row a day:
 *
 *    as-found, filter-early, bare-range           §1 the report three ways: the same 7 rows
 *    plan-as-found, plan-filter-early             §2 the plan as found; the filter moved to WHERE plans the same
 *    index-filter-early, index-bare-range         §3 an index on "OrderDate": the wrapped week cannot use it, the
 *                                                    bare range can (PostgreSQL); DuckDB filters in its scan
 * and the use case the learner writes for bench.sh, benchmark/usecases/weekly-report (§4): its three queries are the
 * scripts with {company} for the schema, and its two index sets differ by the index alone.
 *
 * ── EVERY INDEX IS ROLLED BACK ────────────────────────────────────────────────────────────────────
 * The index scripts run between BEGIN and ROLLBACK (PostgreSQL and DuckDB both undo them), so Company L keeps its
 * primary keys only, as bench.sh and the other lessons expect. PostgreSQL 16 as it installs (max_parallel_workers_per
 * _gather 2): another server's settings print other plans. A parallel step prints its rows per process, the total
 * divided by the 3 processes and rounded, so 1,343 found and 331,991 removed a process are the week's 4,028 and the
 * other 995,972 orders.
 */
class SlowToFastSpec extends NorthwindCoGateSpec {

    @Override
    protected String scale() { "l" }

    // --- 1. THE REPORT, THREE WAYS ----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] as-found, filter-early and bare-range: the same week, 7 days, 4,028 of Company L's 1,000,000 orders"() {
        given:
        def sql = sqlFor(engine)

        expect:
        ["as-found", "filter-early", "bare-range"].each { n ->
            assert norm(rowsOf(sql, selectOf(script(n)))) == norm(WEEK): n
        }
        WEEK.sum { it[1] } == 4028
        WEEK.sum { it[2] } == 279994.82
        (sql.firstRow('SELECT COUNT(*) AS n FROM "Orders"').n as long) == 1000000L

        where:
        engine << ENGINES
    }

    // --- 2. THE PLAN AS FOUND, AND THE FILTER MOVED TO WHERE --------------------------------------------------------

    def "[postgres] plan-as-found and plan-filter-early: the same plan, step for step; 3 processes scan every order"() {
        given:
        def sql = sqlFor("postgres")

        expect:
        [planOf(sql, explainOf(script("plan-as-found"))), planOf(sql, explainOf(script("plan-filter-early")))].each { p ->
            assert steps(p) == PG_WRAPPED
            assert foundOf(p, "Finalize GroupAggregate") == [7, 1]
            assert foundOf(p, "Parallel Seq Scan") == [1343, 3]
            assert removedAfter(p, "Parallel Seq Scan") == 331991
            assert p.any { it.contains('Filter: ((("OrderDate")::date >= \'2023-03-06\'::date) AND (("OrderDate")::date <= \'2023-03-12\'::date))') }
        }
        // a process's rows are the totals divided by 3 and rounded: the week's 4,028, the other 995,972 orders
        Math.round(4028 / 3.0) == 1343
        Math.round(995972 / 3.0) == 331991
        4028 + 995972 == 1000000
    }

    def "[duckdb] plan-as-found and plan-filter-early: the same plan; the scan hands on 1,000,000 rows, the FILTER keeps 4,028"() {
        given:
        def sql = sqlFor("duckdb")

        expect:
        [planOf(sql, explainOf(script("plan-as-found"))), planOf(sql, explainOf(script("plan-filter-early")))].each { p ->
            assert duckOps(p) == DUCK_WRAPPED
            assert duckRows(p, "TABLE_SCAN") == 1000000
            assert duckRows(p, "FILTER") == 4028
            assert duckRows(p, "PERFECT_HASH_GROUP_BY") == 7
        }
    }

    // --- 3. AN INDEX ON "OrderDate", BETWEEN BEGIN AND ROLLBACK -----------------------------------------------------

    def "[postgres] index-filter-early: the same plan as without the index; index-bare-range: an Index Scan, 4,028 rows, 1 process; both rolled back"() {
        given:
        def sql = sqlFor("postgres")
        def wrapped = runScript(sql, script("index-filter-early"))[0].plan as List<String>
        def bare = runScript(sql, script("index-bare-range"))[0].plan as List<String>

        expect:
        steps(wrapped) == PG_WRAPPED
        foundOf(wrapped, "Parallel Seq Scan") == [1343, 3]
        !wrapped.any { it.contains("Index") }

        steps(bare) == ['Sort', 'HashAggregate', 'Index Scan using "Orders_OrderDate" on "Orders"']
        foundOf(bare, "Index Scan") == [4028, 1]
        foundOf(bare, "Sort") == [7, 1]
        bare.any { it.contains('Index Cond: (("OrderDate" >= \'2023-03-06\'::date) AND ("OrderDate" < \'2023-03-13\'::date))') }

        and: "ROLLBACK took the index away again"
        indexesOf(sql, "Orders") == ["Orders_pkey"]
    }

    def "[duckdb] index-filter-early: still the FILTER over 1,000,000 rows; index-bare-range: the filter inside the scan, 4,028 rows out, no index used"() {
        given:
        def sql = sqlFor("duckdb")
        def wrapped = runScript(sql, script("index-filter-early"))[0].plan as List<String>
        def bare = runScript(sql, script("index-bare-range"))[0].plan as List<String>

        expect:
        duckOps(wrapped) == DUCK_WRAPPED
        duckRows(wrapped, "TABLE_SCAN") == 1000000

        duckOps(bare) == DUCK_WRAPPED - ["FILTER"]
        duckRows(bare, "TABLE_SCAN") == 4028
        bare.any { it.contains("Type: Sequential Scan") }
        bare.any { it.contains("Filters:") }

        and: "ROLLBACK took the index away again"
        (sql.firstRow("SELECT COUNT(*) AS n FROM duckdb_indexes() WHERE table_name = 'Orders'").n as int) == 0
    }

    // --- 4. THE USE CASE FOR BENCH.SH -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the use case weekly-report: its three queries are the scripts, return the same week, and the rewrites say SAME_AS the first"() {
        given:
        def sql = sqlFor(engine)

        expect:
        QUERIES.each { id, name ->
            String file = new File(UC + "queries/" + id + "/portable.sql").text
            List<String> lines = file.readLines()
            assert lines[0].startsWith("-- "): id
            String body = lines.drop(1).join("\n")
            assert body.replace('{company}."Orders"', '"Orders"') + ";\n" == script(name): id
            assert norm(rowsOf(sql, body.replace("{company}", "northwind_co_l"))) == norm(WEEK): id
        }
        new File(UC + "queries/q2-filter-early/query.conf").text == "SAME_AS=q1-as-found\n"
        new File(UC + "queries/q3-bare-range/query.conf").text == "SAME_AS=q1-as-found\n"
        !new File(UC + "queries/q1-as-found/query.conf").exists()

        where:
        engine << ENGINES
    }

    def "the use case's index sets differ by the index on OrderDate alone, on a copy of Orders"() {
        given:
        def conf = new File(UC + "usecase.conf").readLines()
        def pk = codeOf(new File(UC + "indexes/pk.sql").text)
        def date = codeOf(new File(UC + "indexes/date.sql").text)

        expect:
        conf.contains("COPY=always")
        conf.contains('WORK_TABLES="company.Orders"')
        conf.contains('SWITCHES="indexes"')
        pk == ['ALTER TABLE {company}."Orders" ADD PRIMARY KEY ("OrderID");']
        date == pk + ['CREATE INDEX "Orders_OrderDate" ON {company}."Orders" ("OrderDate");']
        // the index the lesson's scripts create is the same index
        script("index-bare-range").contains('CREATE INDEX "Orders_OrderDate" ON "Orders" ("OrderDate");')
    }

    // --- the data ---------------------------------------------------------------------------------------------------

    /** The week, a row a day: the day, its orders, its freight (asserted on both engines, all three ways). */
    private static final List<List> WEEK = [
        ["2023-03-06", 546, 40851.21], ["2023-03-07", 562, 36887.31], ["2023-03-08", 591, 43705.48],
        ["2023-03-09", 563, 35479.56], ["2023-03-10", 598, 39400.41], ["2023-03-11", 610, 47241.15],
        ["2023-03-12", 558, 36429.70],
    ]

    /** PostgreSQL's steps for the week inside CAST, with or without the index. */
    private static final List<String> PG_WRAPPED = ['Finalize GroupAggregate', 'Gather Merge', 'Partial GroupAggregate',
                                                    'Sort', 'Parallel Seq Scan on "Orders"']

    /** DuckDB's operators for the week inside CAST, top down, with or without the index. */
    private static final List<String> DUCK_WRAPPED = ["QUERY", "EXPLAIN_ANALYZE", "ORDER_BY", "PERFECT_HASH_GROUP_BY",
                                                      "PROJECTION", "FILTER", "TABLE_SCAN"]

    private static final Map<String, String> QUERIES = ["q1-as-found": "as-found", "q2-filter-early": "filter-early",
                                                        "q3-bare-range": "bare-range"]

    private static final String DIR = "../courses/learnsql/series3-advanced/30-slow-to-fast/scripts/"
    private static final String UC = "../benchmark/usecases/weekly-report/"

    private static String script(String name) { new File(DIR + name + ".sql").text }

    /** A script's statements, as the learner runs them one after the other (no ';' inside a statement). */
    private static List<String> stmts(String text) {
        text.split(";").collect { it.trim() }.findAll { it }
    }

    /** The first SELECT of a script. */
    private static String selectOf(String text) { stmts(text).find { it.startsWith("SELECT") } }

    /** The first EXPLAIN of a script. */
    private static String explainOf(String text) { stmts(text).find { it.startsWith("EXPLAIN") } }

    /** An index-set file's statements, without its comment lines, each with its ';'. */
    private static List<String> codeOf(String text) {
        text.readLines().findAll { it.trim() && !it.startsWith("--") }
    }

    /** Runs a script statement by statement, as written (its own BEGIN and ROLLBACK); a plan per EXPLAIN, rows per
     *  SELECT. If it stops half-way, the transaction it opened is rolled back. */
    private static List<Map> runScript(Sql sql, String text) {
        List<Map> out = []
        boolean open = false
        try {
            stmts(text).each { s ->
                if (s == "BEGIN") { sql.execute(s); open = true }
                else if (s == "ROLLBACK") { sql.execute(s); open = false }
                else if (s.startsWith("EXPLAIN")) out << [plan: planOf(sql, s)]
                else if (s.startsWith("SELECT")) out << [rows: rowsOf(sql, s)]
                else sql.execute(s)
            }
        } finally {
            if (open) sql.execute("ROLLBACK")
        }
        out
    }

    /** A relation's indexes, by name (PostgreSQL). */
    private static List<String> indexesOf(Sql sql, String table) {
        sql.rows("SELECT indexname FROM pg_indexes WHERE schemaname = 'northwind_co_l' AND tablename = ? ORDER BY indexname", [table])*.indexname
    }

    /** The plan's lines as the engine prints them: PostgreSQL one row per line, DuckDB its boxes in the last column. */
    private static List<String> planOf(Sql sql, String q) {
        List<String> out = []
        sql.eachRow(q) { r ->
            int n = r.getMetaData().columnCount
            out.addAll((r.getObject(n) as String).readLines())
        }
        out
    }

    /** A PostgreSQL step's line: "->  Name  (cost=..." or, at the top, "Name  (cost=...". */
    private static final java.util.regex.Pattern STEP = ~/^\s*(?:->\s+)?(.+?)\s+\(cost=[^)]*rows=(\d+) width=\d+\)(?:\s+\(actual time=[^)]*rows=(\d+) loops=(\d+)\))?\s*$/

    /** The step names, top to bottom. */
    private static List<String> steps(List<String> plan) {
        plan.collect { l -> def m = STEP.matcher(l); m.matches() ? m.group(1) : null }.findAll { it != null }
    }

    private static java.util.regex.Matcher stepLine(List<String> plan, String name) {
        def line = plan.find { l -> def m = STEP.matcher(l); m.matches() && m.group(1).startsWith(name) }
        assert line != null: "no step " + name
        def m = STEP.matcher(line)
        assert m.matches()
        m
    }

    /** What EXPLAIN ANALYZE found for a step (the first of that name, top down): [rows per loop, loops]. */
    private static List<Integer> foundOf(List<String> plan, String name) {
        def m = stepLine(plan, name)
        assert m.group(3) != null: "no actual numbers on " + name
        [m.group(3) as int, m.group(4) as int]
    }

    /** "Rows Removed by Filter: N" under a step. */
    private static int removedAfter(List<String> plan, String name) {
        int i = plan.findIndexOf { l -> def m = STEP.matcher(l); m.matches() && m.group(1).startsWith(name) }
        def l = plan.drop(i + 1).find { it.contains("Rows Removed by Filter:") }
        l.trim().split(": ")[1] as int
    }

    /** DuckDB's operators, top down: the line under each box's top edge, when it is an operator's name. */
    private static List<String> duckOps(List<String> plan) {
        List<String> ops = []
        plan.eachWithIndex { String l, int i ->
            if (l ==~ /^┌[─┴]+┐$/ && i + 1 < plan.size()) {
                String name = plan[i + 1].replaceAll(/[│\s]/, "")
                if (name ==~ /[A-Z_]+/) ops << name
            }
        }
        ops
    }

    /** The rows an operator handed on, from its box ("4,028 rows"): the first operator of that name, top down. */
    private static long duckRows(List<String> plan, String op) {
        String current = null
        for (int i = 0; i < plan.size(); i++) {
            String l = plan[i]
            if (l ==~ /^┌[─┴]+┐$/ && i + 1 < plan.size()) current = plan[i + 1].replaceAll(/[│\s]/, "")
            def m = l =~ /^│\s+([\d,]+) rows\s+│$/
            if (m && current == op) return m[0][1].replace(",", "") as long
        }
        assert false: "no rows for " + op
        -1L
    }

    /** Every row's cells, by position. */
    private static List rowsOf(Sql sql, String q) {
        List out = []
        sql.eachRow(q) { r -> out << (1..r.getMetaData().columnCount).collect { i -> r.getObject(i) } }
        out
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** Numbers by value (DuckDB's BIGINT and PostgreSQL's INTEGER compare as numbers), dates as yyyy-MM-dd, anything
     *  else by its text. */
    private static Object plain(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        if (v instanceof java.util.Date || v instanceof java.time.temporal.Temporal) return v.toString().take(10)
        v.toString()
    }
}
