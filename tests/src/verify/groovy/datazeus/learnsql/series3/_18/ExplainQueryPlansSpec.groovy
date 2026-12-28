package datazeus.learnsql.series3._18

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _18
 * "EXPLAIN / EXPLAIN ANALYZE — Reading the Plan to Find Out Why a Query Is Slow".
 *
 * Runs on NORTHWIND COMPANY L (schema northwind_co_l: 1,000,000 orders over 2,510,619 lines, primary keys only) on BOTH
 * engines, each re-checksummed against `_dataset_info` before any assertion (NorthwindCoGateSpec, scale "l"). The learner
 * installed L in Series 3 · 15. Every row count and plan step the video's first draft (silent, 2026-12-28) puts in front
 * of a learner is asserted here. NO TIME IS: a time is a measurement, taken on a quiet server and dated in the video,
 * never a reference answer. The lesson's scripts, and the sections that run them:
 *
 *    revenue-per-month, orders-per-month,          §1 the dashboard's four tiles, as a first version writes them: the
 *    active-customers, latest-orders                  year 2023 as EXTRACT(YEAR ...) = 2023, page 5,001 with OFFSET
 *    first-plan                                    §1b the plain form: one order by its key, one step
 *    explain-revenue                               §2 EXPLAIN (PostgreSQL): the plan, not run, and its guess
 *    explain-analyze-revenue                       §3 EXPLAIN ANALYZE (PostgreSQL): the guess against what was found
 *    explain-analyze-orders, -active, -latest      §4 the other three tiles' plans (PostgreSQL): where the rows go
 *    explain-revenue, explain-analyze-revenue      §5 what DuckDB shows instead
 *
 * ── THE GUESS ───────────────────────────────────────────────────────────────────────────────────
 * PostgreSQL keeps statistics on "OrderDate", none on EXTRACT(YEAR FROM "OrderDate"), so it guesses that one row in 200
 * matches (selfuncs.h: DEFAULT_EQ_SEL 0.005), times its estimate for "Status" <> 'Cancelled': about 4,926 of the
 * 1,000,000 orders, printed per process (the leader and two workers) as rows=2052. The share of 'Cancelled' comes from
 * ANALYZE's sample of 30,000 rows, so another install prints a number a few rows away: the window below is that, and the
 * video says "about 2,000". The rows FOUND are exact: 214,750 orders of 2023, not cancelled, 71,583 per process.
 *
 * ── THE DEFAULT SETTINGS ────────────────────────────────────────────────────────────────────────
 * PostgreSQL 16 as it installs (max_parallel_workers_per_gather 2, work_mem 4MB): the plans are parallel (loops=3), and
 * the 4MB is why a sort that was planned for 5,153 rows and got 179,588 per process spills to disk. A server set up
 * otherwise prints another plan; the video says the settings are the defaults.
 *
 * ── THE HAND-OVER ─────────────────────────────────────────────────────────────────────────────────
 * Series 3 · 15 ends on Mnemosyne's "Next lesson: EXPLAIN and EXPLAIN ANALYZE." and Leo's "Good: why a query is slow,
 * read from its plan."; that lesson has no article yet (its video is a silent draft), so the hand-over is asserted when
 * its article is written.
 *
 * ── NOTHING HERE CREATES ANYTHING ─────────────────────────────────────────────────────────────────
 * EXPLAIN ANALYZE RUNS the statement it explains; every statement here is a SELECT, so nothing is written.
 */
class ExplainQueryPlansSpec extends NorthwindCoGateSpec {

    @Override
    protected String scale() { "l" }

    // --- 1. THE DASHBOARD'S FOUR TILES ------------------------------------------------------------------------------

    @Unroll
    def "[#engine] revenue-per-month: the year 2023, cancelled orders left out, 12 months, 25,819,755.59 in January, 34,941,341.97 in November"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("revenue-per-month"))) == norm(REVENUE)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] orders-per-month: 214,750 orders of 2023 that are not cancelled, 17,106 in January"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("orders-per-month")))

        expect:
        rows == norm(ORDERS)
        rows.collect { it[1] as int }.sum() == 214750

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] active-customers: COUNT(DISTINCT \"CustomerID\") per month of 2023, 6,500 in January"() {
        expect:
        norm(rowsOf(sqlFor(engine), script("active-customers"))) == norm(ACTIVE)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] latest-orders: page 5,001 of 2023's orders, newest first (OFFSET 100000), is 20 orders of 21 July 2023, 658649 down to 658630"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("latest-orders")))

        expect:
        rows.size() == 20
        rows.first() == norm([[658649, "2023-07-21", "LAKE548", "Argentina"]])[0]
        rows.last() == norm([[658630, "2023-07-21", "VALL508", "Mexico"]])[0]
        rows.collect { it[0] as int } == (658649..658630).toList()

        where:
        engine << ENGINES
    }

    // --- 1b. THE PLAIN FORM: ONE ORDER BY ITS KEY ------------------------------------------------------------------

    def "[postgres] first-plan: one step, an Index Scan on Orders' primary key; guessed 1 row, found 1, in 1 loop"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("first-plan"))

        expect:
        steps(plan) == ["Index Scan using \"Orders_pkey\" on \"Orders\""]
        plan[0].contains("(cost=0.42..8.44 rows=1 width=19)")
        guessOf(plan, "Index Scan using") == 1
        foundOf(plan, "Index Scan using") == [1, 1]
        plan.any { it.trim() == "Index Cond: (\"OrderID\" = 500000)" }
        plan.any { it.startsWith("Planning Time:") } && plan.any { it.startsWith("Execution Time:") }
    }

    def "[duckdb] first-plan: one box, a scan of Orders that found 1 row"() {
        given:
        def plan = planOf(sqlFor("duckdb"), script("first-plan")).join("\n")

        expect:
        plan.contains("Table: Orders")
        plan.contains("OrderID=500000")
        plan.contains("1 row")
        plan.contains("Total Time:")
    }

    // --- 2. EXPLAIN: THE PLAN, NOT RUN (PostgreSQL) -----------------------------------------------------------------

    def "[postgres] explain-revenue: read from the inside out, a parallel scan of Orders, a Nested Loop into Order Details' primary key, a Sort, the groups; the scan's guess is about 2,000 rows per process"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("explain-revenue"))

        expect: "the steps, top to bottom as printed"
        steps(plan) == ["Finalize GroupAggregate", "Gather Merge", "Partial GroupAggregate", "Sort", "Nested Loop",
                        "Parallel Seq Scan on \"Orders\" o", "Index Scan using \"Order Details_pkey\" on \"Order Details\" od"]
        plan.any { it.trim() == "Workers Planned: 2" }

        and: "nothing ran: no actual numbers"
        !plan.any { it.contains("actual") }

        and: "the guesses (see THE GUESS)"
        guessOf(plan, "Parallel Seq Scan on \"Orders\" o") in GUESS_SCAN
        guessOf(plan, "Nested Loop") in GUESS_JOIN
        guessOf(plan, "Index Scan using") == 3
        guessOf(plan, "Sort") == guessOf(plan, "Nested Loop")
        guessOf(plan, "Partial GroupAggregate") in GUESS_GROUPS
        guessOf(plan, "Gather Merge") == 2 * guessOf(plan, "Partial GroupAggregate")
        guessOf(plan, "Finalize GroupAggregate") in GUESS_GROUPS
    }

    // --- 2b. THE GUESS'S FACTS ---------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the guess: \"OrderDate\" has 1,827 different dates, 985,270 orders are not cancelled; 985,270 / 200 is about 4,926"() {
        given:
        def row = rowsOf(sqlFor(engine), """SELECT COUNT(DISTINCT "OrderDate"),
                   SUM(CASE WHEN "Status" <> 'Cancelled' THEN 1 ELSE 0 END) FROM "Orders"""")[0]

        expect:
        (row[0] as long) == 1827
        (row[1] as long) == 985270
        Math.round(985270d / 200d) == 4926
        2 + (1 - 0.3 * 2) == 2.4  // 2 workers + 0.4 for the main process, which also gathers (PostgreSQL's parallel divisor)
        4926 / 2.4 == 2052.5  // PostgreSQL rounds half to even: rows=2052
        Math.round(1827d * (1d - Math.pow(1d - 4926d / 1000000d, 1000000d / 1827d))) == 1705

        and: "the join's guess: about 2.5 lines an order (printed rounded, rows=3), so 2,052.5 orders make 5,153 rows"
        (rowsOf(sqlFor(engine), 'SELECT COUNT(*) FROM "Order Details"')[0][0] as long) == 2510619
        Math.abs(2510619d / 1000000d - 2.5d) < 0.05
        Math.round(2052.5d * 2510619d / 1000000d) == 5153

        where:
        engine << ENGINES
    }

    def "[postgres] the guess: the statistics of \"OrderDate\" count about 1,827 different dates; EXTRACT(YEAR ...) has none"() {
        given:
        def nd = rowsOf(sqlFor("postgres"), """SELECT n_distinct FROM pg_stats WHERE schemaname = current_schema()
                   AND tablename = 'Orders' AND attname = 'OrderDate'""")

        expect: "ANALYZE's sample of 30,000 rows may miss a date or two on another install"
        nd.size() == 1 && (nd[0][0] as double) >= 1800 && (nd[0][0] as double) <= 1827
    }

    // --- 3. EXPLAIN ANALYZE: THE GUESS AGAINST WHAT WAS FOUND (PostgreSQL) -----------------------------------------

    def "[postgres] explain-analyze-revenue: guessed about 2,000 rows per process, found 71,583 (35 times more) in 3 loops = 214,750; so 214,750 lookups and a sort spilled to disk"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("explain-analyze-revenue"))
        def scan = "Parallel Seq Scan on \"Orders\" o"

        expect: "the same steps as EXPLAIN, now with what happened"
        steps(plan) == ["Finalize GroupAggregate", "Gather Merge", "Partial GroupAggregate", "Sort", "Nested Loop",
                        scan, "Index Scan using \"Order Details_pkey\" on \"Order Details\" od"]
        plan.any { it.trim() == "Workers Launched: 2" }

        and: "the scan: rows are per loop, three processes"
        guessOf(plan, scan) in GUESS_SCAN
        foundOf(plan, scan) == [71583, 3]
        (71583 / (guessOf(plan, scan) as double)) >= 34.4 && (71583 / (guessOf(plan, scan) as double)) <= 35.5  // "35 times"
        Math.abs(71583 * 3 - 214750) <= 1
        removedAfter(plan, scan) == 261750
        214750 + 261750 * 3 == 1000000

        and: "the join: one index lookup per order, 538,765 lines (179,588 per process)"
        foundOf(plan, "Index Scan using")[1] == 214750
        foundOf(plan, "Nested Loop") == [179588, 3]
        guessOf(plan, "Nested Loop") in GUESS_JOIN

        and: "the sort was planned for the guess and got the lines: on disk"
        foundOf(plan, "Sort") == [179588, 3]
        plan.any { it.contains("Sort Method: external merge") }

        and: "the groups: 12 months a process, 36 gathered, 12 at the top; guessed 1,705 (see THE GUESS)"
        foundOf(plan, "Partial GroupAggregate") == [12, 3]
        foundOf(plan, "Gather Merge") == [36, 1]
        foundOf(plan, "Index Scan using") == [3, 214750]
        guessOf(plan, "Sort") == guessOf(plan, "Nested Loop")
        guessOf(plan, "Partial GroupAggregate") in GUESS_GROUPS
        guessOf(plan, "Gather Merge") == 2 * guessOf(plan, "Partial GroupAggregate")
        guessOf(plan, "Finalize GroupAggregate") in GUESS_GROUPS
        foundOf(plan, "Finalize GroupAggregate") == [12, 1]
        plan.any { it.startsWith("Execution Time:") }
    }

    // --- 4. THE OTHER THREE TILES: WHERE THE ROWS GO (PostgreSQL) ---------------------------------------------------

    def "[postgres] explain-analyze-orders: every order read, 261,750 per process thrown away by the filter (785,250 of 1,000,000)"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("explain-analyze-orders"))
        def scan = "Parallel Seq Scan on \"Orders\""

        expect:
        steps(plan) == ["Finalize GroupAggregate", "Gather Merge", "Partial GroupAggregate", "Sort", scan]
        foundOf(plan, scan) == [71583, 3]
        removedAfter(plan, scan) == 261750
        261750 * 3 == 785250
        guessOf(plan, scan) in GUESS_SCAN
        guessOf(plan, "Sort") == guessOf(plan, scan)
        foundOf(plan, "Sort") == [71583, 3]
        plan.any { it.contains("Sort Method: quicksort") } && !plan.any { it.contains("external merge") }  // "a sort that fits in memory"
        guessOf(plan, "Partial GroupAggregate") in GUESS_GROUPS
        foundOf(plan, "Partial GroupAggregate") == [12, 3]
        guessOf(plan, "Gather Merge") == 2 * guessOf(plan, "Partial GroupAggregate")
        foundOf(plan, "Gather Merge") == [36, 1]
        guessOf(plan, "Finalize GroupAggregate") in GUESS_GROUPS
        foundOf(plan, "Finalize GroupAggregate") == [12, 1]
    }

    def "[postgres] explain-analyze-active: COUNT(DISTINCT) sorts all 214,750 rows by month and customer, on disk"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("explain-analyze-active"))

        expect:
        steps(plan) == ["GroupAggregate", "Gather Merge", "Sort", "Parallel Seq Scan on \"Orders\""]
        plan.any { it.trim() == "Sort Key: (EXTRACT(month FROM \"OrderDate\")), \"CustomerID\"" }
        plan.any { it.contains("Sort Method: external merge") }
        foundOf(plan, "Gather Merge") == [214750, 1]
        foundOf(plan, "GroupAggregate") == [12, 1]
        guessOf(plan, "GroupAggregate") in GUESS_GROUPS
        guessOf(plan, "Gather Merge") in GUESS_ALL
        guessOf(plan, "Sort") in GUESS_SCAN
        foundOf(plan, "Sort") == [71583, 3]
        guessOf(plan, "Parallel Seq Scan on \"Orders\"") in GUESS_SCAN
        foundOf(plan, "Parallel Seq Scan on \"Orders\"") == [71583, 3]
    }

    def "[postgres] explain-analyze-latest: page 5,001 makes 100,020 rows to keep 20; the Limit was guessed at 1 row"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("explain-analyze-latest"))

        expect:
        steps(plan) == ["Limit", "Gather Merge", "Sort", "Parallel Seq Scan on \"Orders\""]
        guessOf(plan, "Limit") == 1
        foundOf(plan, "Limit") == [20, 1]
        foundOf(plan, "Gather Merge") == [100020, 1]
        plan.any { it.contains("Sort Method: external merge") }
        guessOf(plan, "Parallel Seq Scan on \"Orders\"") in GUESS_SCAN
        foundOf(plan, "Parallel Seq Scan on \"Orders\"") == [71583, 3]
        guessOf(plan, "Gather Merge") == 2 * guessOf(plan, "Parallel Seq Scan on \"Orders\"")
        guessOf(plan, "Sort") == guessOf(plan, "Parallel Seq Scan on \"Orders\"")

        and: "each process's sort hands over its share of the page: about a third of 100,020, a little more, never the same twice"
        foundOf(plan, "Sort")[1] == 3
        foundOf(plan, "Sort")[0] * 3 >= 100020 && foundOf(plan, "Sort")[0] <= 35000
    }

    // --- 5. WHAT DUCKDB SHOWS INSTEAD -------------------------------------------------------------------------------

    def "[duckdb] explain-revenue: a tree of boxes, a HASH_JOIN, the year a FILTER over the scan, guessed at ~40,000 rows"() {
        given:
        def plan = planOf(sqlFor("duckdb"), script("explain-revenue")).join("\n")

        expect:
        plan.contains("HASH_JOIN")
        plan.contains("FILTER")
        plan.contains("(\"year\"(OrderDate) = 2023)")
        plan.contains("Table: Orders") && plan.contains("Table: Order Details")
        plan.contains("~40,000 rows")
        plan.contains("~200,000 rows") && plan.contains("~2,510,619 rows") && plan.contains("~103,080 rows")
        !plan.contains("Nested Loop") && !plan.contains("Total Time")
    }

    def "[duckdb] explain-analyze-revenue: the rows found per operator, 214,750 after the FILTER, 538,765 out of the join, and the time"() {
        given:
        def plan = planOf(sqlFor("duckdb"), script("explain-analyze-revenue")).join("\n")

        expect:
        plan.contains("Total Time:")
        plan.contains("HASH_JOIN")
        plan.contains("214,750 rows")
        plan.contains("538,765 rows")
        plan.contains("985,270 rows")
        plan.contains("546,968 rows")
        !plan.contains("~40,000 rows")
    }

    // --- DATA -------------------------------------------------------------------------------------------------------

    /** PostgreSQL's guesses on another install's sample (see THE GUESS): 2,052 and 5,153 on ours, 2026-12-28. */
    private static final IntRange GUESS_SCAN = 2030..2075
    private static final IntRange GUESS_JOIN = 5100..5210
    /** The whole year's guess before it is split (4,926 on ours: the active tile's Gather Merge), and the months (1,705). */
    private static final IntRange GUESS_ALL = 4870..4980
    private static final IntRange GUESS_GROUPS = 1690..1720

    private static final List<List> REVENUE = [
            [1, "25819755.59"], [2, "25824567.09"], [3, "26461841.44"], [4, "25875856.96"], [5, "25850192.55"],
            [6, "25801413.11"], [7, "25896197.00"], [8, "20328944.73"], [9, "25995994.61"], [10, "26238543.38"],
            [11, "34941341.97"], [12, "34919136.15"]].collect { [it[0], new BigDecimal(it[1] as String)] }

    private static final List<List> ORDERS = [
            [1, 17106], [2, 17210], [3, 17543], [4, 17032], [5, 17226], [6, 17224], [7, 17091], [8, 13467], [9, 17089],
            [10, 17420], [11, 23092], [12, 23250]]

    private static final List<List> ACTIVE = [
            [1, 6500], [2, 6554], [3, 6635], [4, 6535], [5, 6558], [6, 6566], [7, 6578], [8, 5979], [9, 6574],
            [10, 6662], [11, 7310], [12, 7402]]

    // --- HELPERS ----------------------------------------------------------------------------------------------------

    private static final String DIR = "../courses/learnsql/series3-advanced/18-explain-query-plans/scripts/"

    private static String script(String name) { new File(DIR + name + ".sql").text }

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

    /** The planner's guess for a step: its rows= inside (cost=...). */
    private static int guessOf(List<String> plan, String name) { stepLine(plan, name).group(2) as int }

    /** What EXPLAIN ANALYZE found for a step: [rows per loop, loops]. */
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

    /** Numbers by value (DuckDB's BIGINT and DECIMAL and PostgreSQL's NUMERIC compare as numbers), dates as yyyy-MM-dd,
     *  anything else by its text. */
    private static Object plain(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        if (v instanceof java.util.Date || v instanceof java.time.temporal.Temporal) return v.toString().take(10)
        v.toString()
    }
}
