package datazeus.learnsql.series3._25

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _25
 * "Rewrites That Change the Plan — EXISTS, DISTINCT and Deep Pagination".
 *
 * Runs on NORTHWIND COMPANY L (schema northwind_co_l: 1,000,000 orders, 20,000 customers, primary keys only) on BOTH
 * engines, each re-checksummed against `_dataset_info` before any assertion (NorthwindCoGateSpec, scale "l"). Every row,
 * plan step and count the video's first draft (silent, 2026-12-28) puts in front of a learner is asserted here, and every
 * rewrite is asserted to return the same rows as the query it replaces (the lesson's koan, `equivalent`). NO TIME IS: a
 * time is a measurement, taken on a quiet server and dated in the video, never a reference answer. The lesson's scripts:
 *
 *    page-one, last-page                           §1 the order list: page 1, and the last page (OFFSET 999980)
 *    having-or-where                               §2 filter early: HAVING and WHERE get the same plan, on both engines
 *    select-star                                   §3 INSERT ... SELECT * breaks the day a table gets a column
 *    exists-three-ways, exists-plans               §4 does a row exist: COUNT(*) > 0, EXISTS, JOIN
 *    join-distinct                                 §5 DISTINCT as a plaster over the JOIN's fan-out
 *    or-columns, union-all                         §6 OR across two columns, and UNION ALL
 *    deep-page, keyset, tile-keyset                §7 deep pages with an index, the keyset, 3 · 18's latest-orders tile
 *    keyset-date-only                              §8 a keyset on a sort key that is not unique loses rows
 *
 * ── EVERY INDEX AND EVERY CHANGE IS ROLLED BACK ───────────────────────────────────────────────────
 * Each script that creates an index, a table or a column runs between BEGIN and ROLLBACK (PostgreSQL and DuckDB both undo
 * them), so Company L keeps its primary keys only, as the later lessons expect. PostgreSQL 16 as it installs (work_mem
 * 4MB, max_parallel_workers_per_gather 2, random_page_cost 4): another server's settings print other plans.
 *
 * ── THE MINUTE IS NOT RUN HERE ────────────────────────────────────────────────────────────────────
 * exists-three-ways' first query, COUNT(*) > 0 in a correlated subquery, runs one count of all 1,000,000 orders per
 * customer of Porto on PostgreSQL with primary keys only: about a minute (the video's dated run). §4 asserts its plan
 * with EXPLAIN alone, and its answer with the customer index in place, which changes how the count is found, not what.
 */
class RewritesThatChangeThePlanSpec extends NorthwindCoGateSpec {

    @Override
    protected String scale() { "l" }

    // --- 1. THE ORDER LIST ------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] page-one: the newest 20 orders, 1000000 down to 999981, all of 31 December 2024; the last page (OFFSET 999980) is 20 down to 1, all of 1 January 2020"() {
        given:
        def sql = sqlFor(engine)

        expect:
        norm(rowsOf(sql, script("page-one"))) == norm(PAGE_ONE)
        norm(rowsOf(sql, selectOf(script("last-page")))) == norm(LAST_PAGE)

        where:
        engine << ENGINES
    }

    def "[postgres] page-one and last-page, primary keys only: page 1 is a top-N sort in 3 processes; the last page sorts all 1,000,000 on disk and throws 999,980 away"() {
        given:
        def sql = sqlFor("postgres")
        def first = planOf(sql, "EXPLAIN ANALYZE " + script("page-one"))
        def last = planOf(sql, script("last-page"))

        expect:
        steps(first) == ["Limit", "Gather Merge", "Sort", "Parallel Seq Scan on \"Orders\""]
        first.any { it.contains("Sort Method: top-N heapsort") }
        steps(last) == ["Limit", "Sort", "Seq Scan on \"Orders\""]
        last.any { it.contains("Sort Method: external merge  Disk:") }
        foundOf(last, "Seq Scan") == [1000000, 1]
        foundOf(last, "Sort") == [1000000, 1]
        foundOf(last, "Limit") == [20, 1]
    }

    def "[duckdb] last-page: TOP_N with Offset 999980 over a scan of all 1,000,000"() {
        given:
        def plan = planOf(sqlFor("duckdb"), script("last-page")).join("\n")

        expect:
        plan.contains("TOP_N")
        plan.contains("Offset: 999980")
        plan.contains("1,000,000 rows")
        plan.contains("Total Time:")
    }

    // --- 2. FILTER EARLY --------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] having-or-where: HAVING on a plain column gets the very plan of WHERE, the filter in the scan; so does a filter outside a grouped derived table or a CTE"() {
        given:
        def sql = sqlFor(engine)
        def s = stmts(script("having-or-where"))
        def having = planOf(sql, s[0]), where = planOf(sql, s[1])
        def inner = "SELECT \"ShipCountry\", COUNT(*) AS orders FROM \"Orders\" GROUP BY \"ShipCountry\""
        def derived = planOf(sql, "EXPLAIN SELECT * FROM (" + inner + ") t WHERE \"ShipCountry\" = 'Italy'")
        def cte = planOf(sql, "EXPLAIN WITH t AS (" + inner + ") SELECT * FROM t WHERE \"ShipCountry\" = 'Italy'")
        def italy = sql.firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"ShipCountry\" = 'Italy'").n as int

        expect:
        having == where
        derived == where
        cte == where
        engine == "duckdb" ? where.join("\n").contains("ShipCountry='Italy'")
                : where.any { it.trim() == "Filter: ((\"ShipCountry\")::text = 'Italy'::text)" } && steps(where).last() == "Parallel Seq Scan on \"Orders\""
        italy > 40000

        where:
        engine << ENGINES
    }

    // --- 3. SELECT * ------------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] select-star: the day Orders gets a column, INSERT INTO a copy SELECT * FROM Orders fails: 20 values for 19 columns; after ROLLBACK, Orders has its 19 and no copy is left"() {
        given:
        def sql = sqlFor(engine)
        String err = null
        try {
            runScript(sql, script("select-star"))
        } catch (java.sql.SQLException e) {
            err = e.message
        }

        expect:
        err != null
        engine == "duckdb" ? err.contains("table OrdersCopy has 19 columns but 20 values were supplied")
                : err.contains("INSERT has more expressions than target columns")
        columnsOf(sql, "Orders") == 19
        !tableExists(sql, "OrdersCopy")

        where:
        engine << ENGINES
    }

    // --- 4. DOES A ROW EXIST ----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] exists-three-ways: of Porto's 421 customers, COUNT(*) > 0 and EXISTS both find 402; the JOIN returns 20,541 rows, one per order"() {
        given:
        def sql = sqlFor(engine)
        def s = stmts(script("exists-three-ways"))
        def answers = inTx(sql) {
            // the index changes how PostgreSQL finds the counts (a minute without it), not what it finds
            sql.execute(stmts(script("exists-plans"))[1])
            s.collect { sql.firstRow(it)[0] as int }
        }

        expect:
        answers == [402, 402, 20541]
        sql.firstRow("SELECT COUNT(*) AS n FROM \"Customers\" WHERE \"City\" = 'Porto'").n as int == 421

        where:
        engine << ENGINES
    }

    def "[postgres] exists-three-ways, primary keys only: COUNT(*) > 0 is a SubPlan, one aggregate over a scan of Orders for each customer of Porto"() {
        given:
        def plan = planOf(sqlFor("postgres"), "EXPLAIN " + stmts(script("exists-three-ways"))[0])

        expect:
        steps(plan) == ["Aggregate", "Seq Scan on \"Customers\" c", "Aggregate", "Seq Scan on \"Orders\" o"]
        plan.any { it.trim() == "SubPlan 1" }
    }

    def "[postgres] exists-plans: with the customer index, COUNT(*) > 0 reads every order of each customer (49 a loop, 421 loops: 20,541), EXISTS one at most and stops (Nested Loop Semi Join), the JOIN all 20,541"() {
        given:
        def sql = sqlFor("postgres")
        def s = stmts(script("exists-three-ways"))
        def plans = inTx(sql) {
            def e = stmts(script("exists-plans"))
            sql.execute(e[1])
            [planOf(sql, "EXPLAIN ANALYZE " + s[0]), planOf(sql, e[2]), planOf(sql, "EXPLAIN ANALYZE " + s[2])]
        }
        def count = plans[0], exists = plans[1], join = plans[2]

        expect:
        selectOf(script("exists-plans")) == s[1]
        count.any { it.trim() == "SubPlan 1" }
        foundOf(count, "Index Only Scan using \"Orders_CustomerID\"") == [49, 421]
        steps(exists) == ["Aggregate", "Nested Loop Semi Join", "Seq Scan on \"Customers\" c", "Index Only Scan using \"Orders_CustomerID\" on \"Orders\" o"]
        foundOf(exists, "Nested Loop Semi Join") == [402, 1]
        foundOf(exists, "Index Only Scan") == [1, 421]
        foundOf(join, "Nested Loop") == [20541, 1]
        foundOf(join, "Index Only Scan") == [49, 421]
        indexesOf(sql, "Orders") == ["Orders_pkey"]
    }

    def "[duckdb] exists-three-ways: DuckDB unnests the correlated COUNT(*) into a join of its own (a DELIM_JOIN), one pass over Orders"() {
        given:
        def plan = planOf(sqlFor("duckdb"), "EXPLAIN ANALYZE " + stmts(script("exists-three-ways"))[0]).join("\n")

        expect:
        plan.contains("DELIM_JOIN")
        plan.contains("402 rows")
        plan.contains("Total Time:")
    }

    // --- 5. DISTINCT AS A PLASTER -----------------------------------------------------------------------------------

    def "[postgres] join-distinct: the JOIN finds 20,541 rows and HashAggregate folds them back to 402"() {
        given:
        def plan = runScript(sqlFor("postgres"), script("join-distinct")).find { it.plan }.plan

        expect:
        steps(plan) == ["HashAggregate", "Nested Loop", "Seq Scan on \"Customers\" c", "Index Only Scan using \"Orders_CustomerID\" on \"Orders\" o"]
        foundOf(plan, "HashAggregate") == [402, 1]
        foundOf(plan, "Nested Loop") == [20541, 1]
    }

    @Unroll
    def "[#engine] join-distinct: the same 402 customers as EXISTS, which needs no DISTINCT"() {
        given:
        def sql = sqlFor(engine)
        def distinct = norm(rowsOf(sql, selectOf(script("join-distinct")) + " ORDER BY 1"))
        def exists = norm(rowsOf(sql, "SELECT c.\"CustomerID\", c.\"CompanyName\" FROM \"Customers\" c WHERE c.\"City\" = 'Porto' AND EXISTS (SELECT 1 FROM \"Orders\" o WHERE o.\"CustomerID\" = c.\"CustomerID\") ORDER BY 1"))

        expect:
        distinct.size() == 402
        distinct == exists

        where:
        engine << ENGINES
    }

    // --- 6. OR ACROSS TWO COLUMNS -----------------------------------------------------------------------------------

    def "[postgres] or-columns: with an index on OrderID only, the OR reads every order (107 kept in each of 3 processes, 322); with one on CustomerID too, BitmapOr combines the two"() {
        given:
        def sql = sqlFor("postgres")
        def plans = runScript(sql, script("or-columns"))*.plan
        def before = plans[0], after = plans[1]

        expect:
        steps(before) == ["Gather", "Parallel Seq Scan on \"Orders\""]
        foundOf(before, "Gather") == [322, 1]
        removedAfter(before, "Parallel Seq Scan") in 333225..333226
        steps(after) == ["Bitmap Heap Scan on \"Orders\"", "BitmapOr", "Bitmap Index Scan on \"Orders_CustomerID\"", "Bitmap Index Scan on \"Orders_pkey\""]
        foundOf(after, "Bitmap Heap Scan") == [322, 1]
        foundOf(after, "Bitmap Index Scan on \"Orders_CustomerID\"") == [321, 1]
        foundOf(after, "Bitmap Index Scan on \"Orders_pkey\"") == [1, 1]
    }

    def "[postgres] union-all: an Append of the customer's 321 by its index and the one order by the primary key"() {
        given:
        def plan = runScript(sqlFor("postgres"), script("union-all")).find { it.plan }.plan

        expect:
        steps(plan) == ["Append", "Bitmap Heap Scan on \"Orders\"", "Bitmap Index Scan on \"Orders_CustomerID\"", "Index Scan using \"Orders_pkey\" on \"Orders\" \"Orders_1\""]
        foundOf(plan, "Append") == [322, 1]
        foundOf(plan, "Index Scan using \"Orders_pkey\"") == [1, 1]
    }

    def "[duckdb] or-columns and union-all: the OR is a sequential scan even with the index; UNION ALL's first half is an Index Scan"() {
        given:
        def sql = sqlFor("duckdb")
        def or = runScript(sql, script("or-columns"))*.plan.collect { it.join("\n") }
        def ua = runScript(sql, script("union-all")).find { it.plan }.plan.join("\n")

        expect:
        or.every { it.contains("Type: Sequential Scan") && !it.contains("Type: Index Scan") && it.contains("322 rows") }
        ua.contains("Type: Index Scan")
        ua.contains("321 rows")
    }

    @Unroll
    def "[#engine] union-all: the same 322 orders as the OR; HARB462's 321 and order 999640, which is AMBE537's, so the second half's <> keeps nothing twice"() {
        given:
        def sql = sqlFor(engine)
        def or = norm(rowsOf(sql, stmts(script("or-columns"))[0].substring("EXPLAIN ANALYZE".length()) + " ORDER BY 1"))
        def ua = norm(rowsOf(sql, "SELECT * FROM (" + selectOf(script("union-all")) + ") u ORDER BY 1"))

        expect:
        or.size() == 322
        ua == or
        sql.firstRow("SELECT \"CustomerID\" AS c FROM \"Orders\" WHERE \"OrderID\" = 999640").c == "AMBE537"
        sql.firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"CustomerID\" IS NULL").n as int == 0

        where:
        engine << ENGINES
    }

    // --- 7. DEEP PAGES AND THE KEYSET -------------------------------------------------------------------------------

    def "[postgres] deep-page: with an index on (OrderDate, OrderID), page 1 reads 20 entries, the last page all 1,000,000"() {
        given:
        def sql = sqlFor("postgres")
        def s = stmts(script("deep-page"))
        def plans = inTx(sql) {
            sql.execute(s[1])
            [planOf(sql, "EXPLAIN ANALYZE " + script("page-one")), planOf(sql, s[2])]
        }

        expect:
        steps(plans[0]) == ["Limit", "Index Scan Backward using \"Orders_OrderDate_OrderID\" on \"Orders\""]
        foundOf(plans[0], "Index Scan Backward") == [20, 1]
        steps(plans[1]) == steps(plans[0])
        foundOf(plans[1], "Index Scan Backward") == [1000000, 1]
        foundOf(plans[1], "Limit") == [20, 1]
    }

    def "[postgres] keyset: after the last row seen, order 21 of 1 January 2020, an Index Cond on the row (OrderDate, OrderID): 20 entries read"() {
        given:
        def plan = runScript(sqlFor("postgres"), script("keyset")).find { it.plan }.plan

        expect:
        steps(plan) == ["Limit", "Index Scan Backward using \"Orders_OrderDate_OrderID\" on \"Orders\""]
        plan.any { it.trim() == "Index Cond: (ROW(\"OrderDate\", \"OrderID\") < ROW('2020-01-01 00:00:00'::timestamp without time zone, 21))" }
        foundOf(plan, "Index Scan Backward") == [20, 1]
    }

    @Unroll
    def "[#engine] keyset: the same 20 rows as OFFSET 999980; order 21 is of 1 January 2020 (434 orders that day)"() {
        given:
        def sql = sqlFor(engine)

        expect:
        norm(rowsOf(sql, selectOf(script("keyset")))) == norm(LAST_PAGE)
        plain(sql.firstRow("SELECT \"OrderDate\" AS d FROM \"Orders\" WHERE \"OrderID\" = 21").d) == "2020-01-01"
        sql.firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"OrderDate\" = TIMESTAMP '2020-01-01'").n as int == 434

        where:
        engine << ENGINES
    }

    def "[duckdb] keyset: no index needed for the filter; a FILTER on the row, then TOP_N"() {
        given:
        def plan = runScript(sqlFor("duckdb"), script("keyset")).find { it.plan }.plan.join("\n")

        expect:
        plan.contains("FILTER")
        plan.contains("TOP_N")
        plan.contains("Total Time:")
    }

    @Unroll
    def "[#engine] tile-keyset: 3 · 18's latest-orders tile, page 5,001, by its last row seen (658650 of 21 July 2023) and the year as a range: the very rows OFFSET 100000 gave"() {
        given:
        def sql = sqlFor(engine)
        def keyset = runScript(sql, script("tile-keyset")).find { it.rows != null }.rows
        def offset = rowsOf(sql, new File(DIR18 + "latest-orders.sql").text.replace(";", ""))
        def last = sql.firstRow("SELECT \"OrderID\" AS id, \"OrderDate\" AS d FROM \"Orders\" WHERE \"OrderDate\" >= DATE '2023-01-01' AND \"OrderDate\" < DATE '2024-01-01' AND \"Status\" <> 'Cancelled' ORDER BY \"OrderDate\" DESC, \"OrderID\" DESC LIMIT 1 OFFSET 99999")

        expect:
        norm(keyset) == norm(offset)
        norm(keyset) == norm(TILE)
        [last.id as int, plain(last.d)] == [658650, "2023-07-21"]

        where:
        engine << ENGINES
    }

    // --- 8. WHAT GOES WRONG: A SORT KEY THAT IS NOT UNIQUE ----------------------------------------------------------

    @Unroll
    def "[#engine] keyset-date-only: page 1 is 20 of the 819 orders of 31 December 2024; keyed on the date alone, page 2 starts on 30 December and 799 are never shown; with <= it starts on the 31st again"() {
        given:
        def sql = sqlFor(engine)
        def page2 = norm(rowsOf(sql, script("keyset-date-only")))
        def again = norm(rowsOf(sql, script("keyset-date-only").replace("\"OrderDate\" <", "\"OrderDate\" <=")))

        expect:
        sql.firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"OrderDate\" = TIMESTAMP '2024-12-31'").n as int == 819
        norm(PAGE_ONE).every { it[1] == "2024-12-31" }
        page2.size() == 20
        page2.every { it[1] == "2024-12-30" }
        819 - 20 == 799
        again.size() == 20
        again.every { it[1] == "2024-12-31" }

        where:
        engine << ENGINES
    }

    // --- DATA -------------------------------------------------------------------------------------------------------

    private static final List<List> PAGE_ONE = [
            [1000000, "OLIV464", "Italy"], [999999, "WILL470", "Spain"], [999998, "FJOR68", "Italy"],
            [999997, "VALL608", "United Kingdom"], [999996, "BALT162", "Belgium"], [999995, "LAKE193", "Portugal"],
            [999994, "BALT310", "United Kingdom"], [999993, "VALL315", "Italy"], [999992, "VALL323", "USA"],
            [999991, "IBER393", "France"], [999990, "DUNE248", "Austria"], [999989, "ALPI568", "Ireland"],
            [999988, "GOLD52", "Finland"], [999987, "RIVE358", "Norway"], [999986, "HARB638", "Austria"],
            [999985, "NORD427", "Finland"], [999984, "QUAY424", "Canada"], [999983, "ALPI290", "Argentina"],
            [999982, "VALL153", "Norway"], [999981, "EMER381", "Ireland"]]
            .collect { [it[0], "2024-12-31", it[1], it[2]] }

    private static final List<List> LAST_PAGE = [
            [20, "OLIV117", "Mexico"], [19, "GOLD265", "Brazil"], [18, "WILL340", "Poland"], [17, "JUNI505", "USA"],
            [16, "IBER495", "Norway"], [15, "OLIV458", "Germany"], [14, "TUND407", "Poland"], [13, "WILL457", "Finland"],
            [12, "BALT101", "Finland"], [11, "ZENI115", "Switzerland"], [10, "HARB290", "Netherlands"],
            [9, "VALL469", "France"], [8, "WILL27", "Brazil"], [7, "OLIV337", "Norway"], [6, "PAMP474", "Germany"],
            [5, "NORD177", "Poland"], [4, "FJOR329", "Portugal"], [3, "GOLD33", "Germany"], [2, "ZENI365", "Italy"],
            [1, "TUND150", "Mexico"]]
            .collect { [it[0], "2020-01-01", it[1], it[2]] }

    /** 3 · 18's latest-orders tile, page 5,001 (OFFSET 100000): 2023's orders not cancelled, newest first. */
    private static final List<List> TILE = [
            [658649, "LAKE548", "Argentina"], [658648, "UPLA210", "Finland"], [658647, "AMBE462", "Austria"],
            [658646, "EMER374", "Finland"], [658645, "JUNI312", "Denmark"], [658644, "LAKE351", "United Kingdom"],
            [658643, "IBER436", "Mexico"], [658642, "BRAM166", "Italy"], [658641, "OLIV526", "Belgium"],
            [658640, "CEDA91", "Denmark"], [658639, "GOLD549", "Ireland"], [658638, "BALT374", "Poland"],
            [658637, "ALPI27", "Denmark"], [658636, "NORD267", "Germany"], [658635, "ELMF58", "Argentina"],
            [658634, "HARB246", "Spain"], [658633, "SAFF630", "Switzerland"], [658632, "DELT651", "Brazil"],
            [658631, "VALL365", "Belgium"], [658630, "VALL508", "Mexico"]]
            .collect { [it[0], "2023-07-21", it[1], it[2]] }

    // --- HELPERS ----------------------------------------------------------------------------------------------------

    private static final String DIR = "../courses/learnsql/series3-advanced/25-rewrites-that-change-the-plan/scripts/"
    private static final String DIR18 = "../courses/learnsql/series3-advanced/18-explain-query-plans/scripts/"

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

    private static int columnsOf(Sql sql, String table) {
        sql.firstRow("SELECT COUNT(*) AS n FROM information_schema.columns WHERE table_schema = 'northwind_co_l' AND table_name = ?", [table]).n as int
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

    /** Numbers by value (DuckDB's BIGINT and PostgreSQL's INTEGER compare as numbers), dates as yyyy-MM-dd, anything
     *  else by its text. */
    private static Object plain(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        if (v instanceof java.util.Date || v instanceof java.time.temporal.Temporal) return v.toString().take(10)
        v.toString()
    }
}
