package datazeus.learnsql.series3._27

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _27
 * "COUNT(DISTINCT) — the Aggregate That Will Not Decompose".
 *
 * Runs on NORTHWIND COMPANY L (schema northwind_co_l: 1,000,000 orders, 20,000 customers, primary keys only) on BOTH
 * engines, each re-checksummed against `_dataset_info` before any assertion (NorthwindCoGateSpec, scale "l"). Every row,
 * plan step and count the video's first draft (silent, 2026-12-28) puts in front of a learner is asserted here. NO TIME
 * IS: a time is a measurement, taken on a quiet server and dated in the video, never a reference answer. The lesson's
 * scripts, all on 2023's orders that are not cancelled (the year as a range, 3 · 20's):
 *
 *    active-per-month                              §1 the active-customers tile: orders and distinct customers a month
 *    quarter-by-adding, quarter-counted            §2 a quarter made by adding up the months, against one counted
 *    months-per-customer                           §3 why: Q1's customers by the months they were active in
 *    days-added-up                                 §4 what goes wrong: a month added up from daily distinct counts
 *    tile-plan                                     §5 how each engine counts distinct: a sort, or a hash set
 *    index-customer, covering-index                §6 an index was never going to fix it
 *    grain, grain-quarters                         §7 one row per customer per month, then count
 *    group-then-count                              §8 GROUP BY first, then COUNT: a plan to measure, not a rule
 *    approximate                                   §9 DuckDB's approx_count_distinct, and its error on these months
 *    filter-quarters, nulls, two-columns(-portable) §10 the questions people ask: a condition, NULL, two columns;
 *                                                     and COUNT(DISTINCT) as a window function
 *
 * ── EVERY INDEX AND EVERY TABLE IS ROLLED BACK ────────────────────────────────────────────────────
 * Each script that creates an index or a table runs between BEGIN and ROLLBACK (PostgreSQL and DuckDB both undo them),
 * so Company L keeps its primary keys only, as the later lessons expect. PostgreSQL 16 as it installs (work_mem 4MB,
 * max_parallel_workers_per_gather 2): another server's settings print other plans. How many rows each parallel worker
 * keeps after its own Unique (§8) depends on how the scan's rows fall between the processes, so only the totals are
 * asserted.
 */
class CountingDistinctSpec extends NorthwindCoGateSpec {

    @Override
    protected String scale() { "l" }

    // --- 1. THE TILE ------------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] active-per-month: 2023's 12 months, orders and distinct customers; 214,750 orders and 13,766 customers in the year"() {
        given:
        def sql = sqlFor(engine)
        def year = sql.firstRow(YEAR_TOTALS)

        expect:
        norm(rowsOf(sql, script("active-per-month"))) == norm(MONTHS.collect { [it[0], it[1], it[2]] })
        (year.orders as int) == 214750
        (year.customers as int) == 13766
        MONTHS.sum { it[1] } == 214750

        where:
        engine << ENGINES
    }

    // --- 2. A QUARTER BY ADDING UP THE MONTHS -----------------------------------------------------------------------

    @Unroll
    def "[#engine] quarter-by-adding against quarter-counted: the orders add up (Q1 51,859 both ways), the customers do not (Q1 19,689 added, 9,425 counted)"() {
        given:
        def sql = sqlFor(engine)
        def added = norm(rowsOf(sql, script("quarter-by-adding")))
        def counted = norm(rowsOf(sql, script("quarter-counted")))

        expect:
        added == norm(QUARTERS.collect { [it[0], it[1], it[2]] })
        counted == norm(QUARTERS.collect { [it[0], it[1], it[3]] })
        QUARTERS*.get(1).sum() == 214750
        // the four quarters counted do not add up to the year either
        QUARTERS*.get(3).sum() == 38227

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] filter-quarters: one pass, five distinct counts: 9,425, 9,448, 9,303, 10,051 and the year's 13,766"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("filter-quarters"))) == norm([[9425, 9448, 9303, 10051, 13766]])

        where:
        engine << ENGINES
    }

    // --- 3. WHY -----------------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] months-per-customer: of Q1's 9,425 customers, 3,164 bought in one month, 2,258 in two, 4,003 in all three: added up, 19,689"() {
        given:
        def rows = rowsOf(sqlFor(engine), script("months-per-customer"))

        expect:
        norm(rows) == norm([[1, 3164], [2, 2258], [3, 4003]])
        rows.sum { it[1] as int } == 9425
        rows.sum { (it[0] as int) * (it[1] as int) } == 19689

        where:
        engine << ENGINES
    }

    // --- 4. WHAT GOES WRONG -----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] days-added-up: each month added up from its daily distinct counts, 2.1 to 3 times the month's own (January 16,270 against 6,500), and still up in November and December, down in August"() {
        given:
        def rows = rowsOf(sqlFor(engine), script("days-added-up"))
        def ratios = (0..11).collect { (rows[it][1] as BigDecimal) / MONTHS[it][2] }

        expect:
        norm(rows) == norm(MONTHS.collect { [it[0], it[3]] })
        ratios.every { it > 2.1 && it < 3.0 }
        (rows[10][1] as int) > (rows[9][1] as int) && (rows[7][1] as int) < (rows[6][1] as int)

        where:
        engine << ENGINES
    }

    // --- 5. HOW IT IS COUNTED ---------------------------------------------------------------------------------------

    def "[postgres] tile-plan: GroupAggregate over a Gather Merge of all 214,750 rows in one loop, sorted by month and customer on disk in 3 processes; no Partial step"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("tile-plan"))

        expect:
        steps(plan) == ["GroupAggregate", "Gather Merge", "Sort", "Parallel Seq Scan on \"Orders\""]
        foundOf(plan, "GroupAggregate") == [12, 1]
        foundOf(plan, "Gather Merge") == [214750, 1]
        foundOf(plan, "Sort") == [71583, 3]
        plan.any { it.trim() == "Sort Key: (EXTRACT(month FROM \"OrderDate\")), \"CustomerID\"" }
        plan.any { it.contains("Sort Method: external merge  Disk:") }
        !plan.any { it.contains("Partial") }
    }

    def "[duckdb] tile-plan: one HASH_GROUP_BY holds count(DISTINCT) over all 214,750 rows, 12 out"() {
        given:
        def plan = planOf(sqlFor("duckdb"), script("tile-plan")).join("\n")

        expect:
        plan.contains("HASH_GROUP_BY")
        plan.contains("count(DISTINCT")
        plan.contains("214,750 rows")
        plan.contains("12 rows")
    }

    // --- 6. AN INDEX WAS NEVER GOING TO FIX IT ----------------------------------------------------------------------

    def "[postgres] index-customer: with an index on CustomerID the plan is the same, step for step: the scan, the sort on disk, the gather"() {
        given:
        def sql = sqlFor("postgres")
        def plan = runScript(sql, script("index-customer")).find { it.plan }.plan

        expect:
        steps(plan) == ["GroupAggregate", "Gather Merge", "Sort", "Parallel Seq Scan on \"Orders\""]
        foundOf(plan, "Gather Merge") == [214750, 1]
        plan.any { it.contains("Sort Method: external merge  Disk:") }
        indexesOf(sql, "Orders") == ["Orders_pkey"]
    }

    def "[postgres] covering-index: an Index Only Scan reads 2023's 214,750 entries (3,264 cancelled removed, no heap fetch), in one process, and the sort by month and customer is still there, on disk"() {
        given:
        def sql = sqlFor("postgres")
        def plan = runScript(sql, script("covering-index")).find { it.plan }.plan

        expect:
        steps(plan) == ["GroupAggregate", "Sort", "Index Only Scan using \"Orders_OrderDate_CustomerID_Status\" on \"Orders\""]
        foundOf(plan, "Index Only Scan") == [214750, 1]
        removedAfter(plan, "Index Only Scan") == 3264
        plan.any { it.trim() == "Heap Fetches: 0" }
        foundOf(plan, "Sort") == [214750, 1]
        plan.any { it.contains("Sort Method: external merge  Disk:") }
        !plan.any { it.contains("Gather") }
        indexesOf(sql, "Orders") == ["Orders_pkey"]
    }

    @Unroll
    def "[#engine] index-customer and covering-index: the same 12 months with either index; both rolled back"() {
        given:
        def sql = sqlFor(engine)
        def a = inTx(sql) {
            sql.execute(stmts(script("index-customer"))[1])
            rowsOf(sql, selectOf(script("index-customer")))
        }
        def b = inTx(sql) {
            sql.execute(stmts(script("covering-index"))[1])
            rowsOf(sql, selectOf(script("covering-index")))
        }

        expect:
        norm(a) == norm(MONTHS.collect { [it[0], it[2]] })
        norm(b) == norm(a)

        where:
        engine << ENGINES
    }

    // --- 7. THE GRAIN -----------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] grain: one row per customer per month, 380,668 for five years (79,853 in 2023) against 985,270 orders not cancelled; COUNT(*) a month is each month's distinct count; rolled back"() {
        given:
        def sql = sqlFor(engine)
        def out = runScript(sql, script("grain"))
        def sizes = sql.firstRow(GRAIN_SIZES)

        expect:
        norm(out.find { it.rows != null }.rows) == norm(MONTHS.collect { [String.format("2023-%02d-01", it[0]), it[2]] })
        (sizes.all_rows as int) == 380668
        (sizes.y2023 as int) == 79853
        (sql.firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"Status\" <> 'Cancelled'").n as int) == 985270
        !tableExists(sql, "CustomerMonths")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] grain-quarters: each quarter counted over the grain's rows (Q1 19,689, not 51,859 orders): 9,425, 9,448, 9,303, 10,051, the counted quarters; rolled back"() {
        given:
        def sql = sqlFor(engine)
        def out = runScript(sql, script("grain-quarters"))

        expect:
        norm(out.find { it.rows != null }.rows) == norm(QUARTERS.collect { [it[0], it[2], it[3]] })
        !tableExists(sql, "CustomerMonths")

        where:
        engine << ENGINES
    }

    // --- 8. GROUP BY, THEN COUNT ------------------------------------------------------------------------------------

    def "[postgres] group-then-count: each process sorts and drops its own repeats (a Unique under the Gather Merge), one Unique keeps 79,853 pairs, GroupAggregate counts 12 months"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("group-then-count"))

        expect:
        steps(plan) == ["GroupAggregate", "Unique", "Gather Merge", "Unique", "Sort", "Parallel Seq Scan on \"Orders\""]
        foundOf(plan, "GroupAggregate") == [12, 1]
        foundOf(plan, "Unique") == [79853, 1]
        plan.findAll { l -> def m = STEP.matcher(l); m.matches() && m.group(1) == "Unique" && m.group(4) == "3" }.size() == 1
        plan.any { it.contains("Sort Method: external merge  Disk:") }
    }

    @Unroll
    def "[#engine] group-then-count: the same 12 months as COUNT(DISTINCT)"() {
        expect:
        norm(rowsOf(sqlFor(engine), selectOf(script("group-then-count")))) == norm(MONTHS.collect { [it[0], it[2]] })

        where:
        engine << ENGINES
    }

    def "[duckdb] group-then-count: a HASH_GROUP_BY of (month, customer) keeps 79,853 pairs, then a count a month"() {
        given:
        def plan = planOf(sqlFor("duckdb"), script("group-then-count")).join("\n")

        expect:
        plan.contains("HASH_GROUP_BY")
        plan.contains("79,853 rows")
        plan.contains("count_star()")
        !plan.contains("count(DISTINCT")
    }

    // --- 9. APPROXIMATE IT ------------------------------------------------------------------------------------------

    def "[duckdb] approximate: approx_count_distinct against the exact count, month by month: off by up to a quarter (November 5,409 for 7,310, a dip in the best month); on the year 13,239 for 13,766, under 4% off"() {
        given:
        def rows = rowsOf(sqlFor("duckdb"), script("approximate"))
        def year = sqlFor("duckdb").firstRow(YEAR_APPROX)
        def errors = rows.collect { ((it[2] as BigDecimal) - (it[1] as BigDecimal)) / (it[1] as BigDecimal) }

        expect:
        norm(rows) == norm(MONTHS.collect { [it[0], it[2], it[4]] })
        errors.min() < -0.25 && errors.min() > -0.27
        errors.max() > 0.10 && errors.max() < 0.11
        (rows[10][2] as int) < (rows[9][2] as int)
        (rows[10][1] as int) > (rows[9][1] as int)
        (year.approx as int) == 13239
        (year.exact as int) == 13766
        (13766 - 13239) / 13766 < 0.04
    }

    def "[postgres] approximate: PostgreSQL has no approx_count_distinct"() {
        given:
        String err = null
        try {
            rowsOf(sqlFor("postgres"), script("approximate"))
        } catch (java.sql.SQLException e) {
            err = e.message
        }

        expect:
        err != null
        err.contains("function approx_count_distinct(character varying) does not exist")
    }

    // --- 10. THE QUESTIONS PEOPLE ASK -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] nulls: COUNT(DISTINCT ShipRegion) is 7, SELECT DISTINCT ShipRegion gives 8 rows: NULL is a row, never counted"() {
        given:
        def sql = sqlFor(engine)
        def regions = rowsOf(sql, "SELECT DISTINCT \"ShipRegion\" FROM \"Orders\"").collect { it[0] }

        expect:
        norm(rowsOf(sql, script("nulls"))) == norm([[7, 8]])
        regions.size() == 8
        regions.count { it == null } == 1

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] two-columns: COUNT(DISTINCT (CustomerID, EmployeeID)) and COUNT(*) over a SELECT DISTINCT of both give the same 43,823 pairs"() {
        given:
        def sql = sqlFor(engine)

        expect:
        norm(rowsOf(sql, script("two-columns"))) == norm([[43823]])
        norm(rowsOf(sql, script("two-columns-portable"))) == norm([[43823]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] COUNT(DISTINCT) as a window function: PostgreSQL refuses it, DuckDB runs it (18,880 customers over all orders)"() {
        given:
        def sql = sqlFor(engine)
        def q = "SELECT COUNT(DISTINCT \"CustomerID\") OVER () AS w FROM \"Orders\" LIMIT 1"
        String err = null
        List rows = null
        try {
            rows = rowsOf(sql, q)
        } catch (java.sql.SQLException e) {
            err = e.message
        }

        expect:
        engine == "postgres" ? err != null && err.contains("DISTINCT is not implemented for window functions")
                : err == null && norm(rows) == norm([[18880]])

        where:
        engine << ENGINES
    }

    // --- THE FIGURES ------------------------------------------------------------------------------------------------

    /** 2023, not cancelled: [month, orders, distinct customers, added up from daily distinct counts, DuckDB's
     *  approx_count_distinct]. */
    private static final List<List> MONTHS = [
            [1, 17106, 6500, 16270, 5628], [2, 17210, 6554, 16269, 6444], [3, 17543, 6635, 16749, 5777],
            [4, 17032, 6535, 16190, 5384], [5, 17226, 6558, 16441, 6447], [6, 17224, 6566, 16392, 6542],
            [7, 17091, 6578, 16277, 6206], [8, 13467, 5979, 12989, 6120], [9, 17089, 6574, 16245, 6298],
            [10, 17420, 6662, 16589, 5803], [11, 23092, 7310, 21601, 5409], [12, 23250, 7402, 21784, 8196]]

    /** [quarter, orders, customers added up from the months, customers counted]. */
    private static final List<List> QUARTERS = [
            [1, 51859, 19689, 9425], [2, 51482, 19659, 9448], [3, 47647, 19131, 9303], [4, 63762, 21374, 10051]]

    private static final String YEAR_TOTALS = """SELECT COUNT(*) AS orders, COUNT(DISTINCT "CustomerID") AS customers
FROM "Orders" WHERE "OrderDate" >= DATE '2023-01-01' AND "OrderDate" < DATE '2024-01-01' AND "Status" <> 'Cancelled'"""

    private static final String YEAR_APPROX = """SELECT approx_count_distinct("CustomerID") AS approx, COUNT(DISTINCT "CustomerID") AS exact
FROM "Orders" WHERE "OrderDate" >= DATE '2023-01-01' AND "OrderDate" < DATE '2024-01-01' AND "Status" <> 'Cancelled'"""

    private static final String GRAIN_SIZES = """SELECT COUNT(*) AS all_rows,
  COUNT(*) FILTER (WHERE "Month" >= DATE '2023-01-01' AND "Month" < DATE '2024-01-01') AS y2023
FROM (SELECT DISTINCT CAST(DATE_TRUNC('month', "OrderDate") AS DATE) AS "Month", "CustomerID"
      FROM "Orders" WHERE "Status" <> 'Cancelled') AS g"""

    // --- HELPERS (3 · 25's) -----------------------------------------------------------------------------------------

    private static final String DIR = "../courses/learnsql/series3-advanced/27-counting-distinct/scripts/"

    private static String script(String name) { new File(DIR + name + ".sql").text }

    /** A script's statements, as the learner runs them one after the other (no ';' inside a statement). */
    private static List<String> stmts(String text) {
        text.split(";").collect { it.trim() }.findAll { it }
    }

    /** The SELECT of a script: its first EXPLAIN ANALYZE without those words, or its first SELECT. */
    private static String selectOf(String text) {
        def s = stmts(text).find { it.startsWith("EXPLAIN ANALYZE") || it.startsWith("SELECT") }
        s.startsWith("EXPLAIN ANALYZE") ? s.substring("EXPLAIN ANALYZE".length()).trim() : s
    }

    /** Runs `body` inside BEGIN … ROLLBACK, rolled back even when it throws. */
    private static <T> T inTx(Sql sql, Closure<T> body) {
        sql.execute("BEGIN")
        try {
            return body.call()
        } finally {
            sql.execute("ROLLBACK")
        }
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

    private static boolean tableExists(Sql sql, String table) {
        (sql.firstRow("SELECT COUNT(*) AS n FROM information_schema.tables WHERE table_schema = 'northwind_co_l' AND table_name = ?", [table]).n as int) > 0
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
