package datazeus.learnsql.series3._20

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _20
 * "Indexes — Making a Query Faster, and What an Index Costs".
 *
 * Runs on NORTHWIND COMPANY L (schema northwind_co_l: 1,000,000 orders, 20,000 customers, primary keys only) on BOTH
 * engines, each re-checksummed against `_dataset_info` before any assertion (NorthwindCoGateSpec, scale "l"). The learner
 * installed L in Series 3 · 15. Every row, plan step, page count and size the video's first draft (silent, 2026-12-28)
 * puts in front of a learner is asserted here. NO TIME IS: a time is a measurement, taken on a quiet server and dated in
 * the video, never a reference answer. The lesson's scripts, and the sections that run them:
 *
 *    customer-history, explain-history             §1 customer service's page: one customer's newest 20 orders
 *    index-customer, list-indexes                  §2 CREATE INDEX on "CustomerID"; the indexes a table already has
 *    column-order, customer-first                  §3 a composite index, and why its column order matters
 *    covering-index                                §4 the covering index (PostgreSQL's INCLUDE), and SELECT *
 *    year-wrapped, year-range                      §5 don't wrap the column: 3 · 18's orders tile, then the range
 *    email-lookup                                  §6 the expression index
 *    status-index                                  §7 the planner skips an index that would read most of the table
 *    insert-keys-only, insert-with-indexes         §8 what an index costs on a write, and in space
 *
 * ── EVERY INDEX IS ROLLED BACK ───────────────────────────────────────────────────────────────────
 * Each script that creates an index runs between BEGIN and ROLLBACK (PostgreSQL and DuckDB both undo a CREATE INDEX),
 * so Company L keeps its primary keys only, as the later lessons expect, and the INSERTs leave 1,000,000 orders. The
 * runner below rolls back even when an assertion fails in the middle. PostgreSQL 16 as it installs (work_mem 4MB,
 * max_parallel_workers_per_gather 2, random_page_cost 4): another server's settings print other plans.
 *
 * ── A ROLLED-BACK WRITE LEAVES DEAD SPACE ─────────────────────────────────────────────────────────
 * ROLLBACK takes §8's 100,000 rows back, but the pages they were written to keep them as dead rows, and the pages that
 * got one lose their all-visible mark, until VACUUM (autovacuum runs it by itself, later). An index-only scan then has
 * to visit the table for those pages ("Heap Fetches" above 0). §8 runs last and VACUUMs "Orders" after itself; the
 * video says so in its write-cost scene. Measured 2026-12-28: before that VACUUM, Heap Fetches 9 of the page's 20 and
 * 139 of the customer's 321, and the table 202 MB instead of 183.
 *
 * ── PAGES, NOT TIMES ──────────────────────────────────────────────────────────────────────────────
 * "It read the whole index" is asserted with EXPLAIN (ANALYZE, BUFFERS), the pages a step touched: the learner's script
 * says EXPLAIN ANALYZE, and the spec adds BUFFERS to the same statement.
 */
class IndexesSpec extends NorthwindCoGateSpec {

    @Override
    protected String scale() { "l" }

    // --- 1. CUSTOMER SERVICE'S PAGE --------------------------------------------------------------------------------

    @Unroll
    def "[#engine] customer-history: Harbor Pantry Company (HARB462) has 321 orders; the newest 20, 999616 of 31 December 2024 down to 917946 of 13 September 2024, two on one day ordered by OrderID"() {
        given:
        def sql = sqlFor(engine)
        def rows = norm(rowsOf(sql, script("customer-history")))

        expect:
        rows == norm(HISTORY)
        sql.firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"CustomerID\" = 'HARB462'").n as int == 321
        sql.firstRow("SELECT \"CompanyName\" AS c FROM \"Customers\" WHERE \"CustomerID\" = 'HARB462'").c == "Harbor Pantry Company"

        where:
        engine << ENGINES
    }

    def "[postgres] explain-history: no index on CustomerID, so a parallel scan of every order: 107 kept in each of 3 processes (321), 333,226 removed in each; a top-N sort keeps 20"() {
        given:
        def plan = planOf(sqlFor("postgres"), script("explain-history"))

        expect:
        steps(plan) == ["Limit", "Gather Merge", "Sort", "Parallel Seq Scan on \"Orders\""]
        foundOf(plan, "Parallel Seq Scan") == [107, 3]
        removedAfter(plan, "Parallel Seq Scan") in 333226..333227
        plan.any { it.contains("Sort Method: top-N heapsort") }
        foundOf(plan, "Limit") == [20, 1]
    }

    def "[duckdb] explain-history: a sequential scan of Orders filtered on CustomerID finds the 321, TOP_N keeps 20"() {
        given:
        def plan = planOf(sqlFor("duckdb"), script("explain-history")).join("\n")

        expect:
        plan.contains("Type: Sequential Scan")
        plan.contains("CustomerID='HARB462'")
        plan.contains("321 rows")
        plan.contains("TOP_N")
        plan.contains("Total Time:")
    }

    // --- 2. CREATE INDEX --------------------------------------------------------------------------------------------

    def "[postgres] index-customer: a Bitmap Index Scan on the new index finds the 321 entries, the Bitmap Heap Scan reads 319 blocks of the table, a top-N sort keeps 20; after ROLLBACK the index is gone"() {
        given:
        def sql = sqlFor("postgres")
        def plan = runScript(sql, script("index-customer")).find { it.plan }.plan

        expect:
        steps(plan) == ["Limit", "Sort", "Bitmap Heap Scan on \"Orders\"", "Bitmap Index Scan on \"Orders_CustomerID\""]
        foundOf(plan, "Bitmap Index Scan") == [321, 1]
        foundOf(plan, "Bitmap Heap Scan") == [321, 1]
        plan.any { it.trim() == "Heap Blocks: exact=319" }
        plan.any { it.contains("Sort Method: top-N heapsort") }
        foundOf(plan, "Sort") == [20, 1]
        foundOf(plan, "Limit") == [20, 1]
        indexesOf(sql, "Orders") == ["Orders_pkey"]
    }

    @Unroll
    def "[#engine] index-customer: with the index, the same 20 rows"() {
        given:
        def sql = sqlFor(engine)
        def rows = inTx(sql) {
            sql.execute(stmts(script("index-customer"))[1])
            norm(rowsOf(sql, script("customer-history")))
        }

        expect:
        rows == norm(HISTORY)

        where:
        engine << ENGINES
    }

    def "[duckdb] index-customer: an index for one value; for the page DuckDB keeps its scan of the column"() {
        given:
        def plan = runScript(sqlFor("duckdb"), script("index-customer")).find { it.plan }.plan.join("\n")

        expect:
        plan.contains("CustomerID='HARB462'")
        plan.contains("321 rows")
        plan.contains("Total Time:")
    }

    def "[postgres] list-indexes: Orders has one index, its primary key's, which PostgreSQL made by itself"() {
        expect:
        norm(rowsOf(sqlFor("postgres"), script("list-indexes"))) ==
                [["Orders_pkey", "CREATE UNIQUE INDEX \"Orders_pkey\" ON northwind_co_l.\"Orders\" USING btree (\"OrderID\")"]]
    }

    def "[postgres] a UNIQUE constraint gets an index by itself, a foreign key does not (Company L has none)"() {
        given:
        def sql = sqlFor("postgres")
        def after = inTx(sql) {
            sql.execute("ALTER TABLE \"Orders\" ADD FOREIGN KEY (\"CustomerID\") REFERENCES \"Customers\" (\"CustomerID\")")
            sql.execute("ALTER TABLE \"Customers\" ADD UNIQUE (\"Email\")")
            [indexesOf(sql, "Orders"), indexesOf(sql, "Customers")]
        }

        expect:
        sql.firstRow("SELECT COUNT(*) AS n FROM information_schema.table_constraints WHERE table_schema = 'northwind_co_l' AND constraint_type = 'FOREIGN KEY'").n as int == 0
        after[0] == ["Orders_pkey"]
        after[1] == ["Customers_Email_key", "Customers_pkey"]
    }

    // --- 3. A COMPOSITE INDEX AND ITS COLUMN ORDER ------------------------------------------------------------------

    def "[postgres] column-order: an index on (OrderDate, CustomerID) serves CustomerID alone only by reading all of it: an Index Only Scan touching every page of the index, 321 found"() {
        given:
        def sql = sqlFor("postgres")
        def r = inTx(sql) {
            def s = stmts(script("column-order"))
            sql.execute(s[1])
            [planOf(sql, s[2]), planOf(sql, s[2].replace("EXPLAIN ANALYZE", "EXPLAIN (ANALYZE, BUFFERS)")), pagesOf(sql, "Orders_OrderDate_CustomerID")]
        }
        def plan = r[0], buffers = pagesTouched(r[1], "Index Only Scan"), pages = r[2] as int

        expect:
        steps(plan) == ["Aggregate", "Index Only Scan using \"Orders_OrderDate_CustomerID\" on \"Orders\""]
        plan.any { it.trim() == "Index Cond: (\"CustomerID\" = 'HARB462'::text)" }
        foundOf(plan, "Index Only Scan") == [321, 1]
        pages in 3700..3850
        buffers >= pages * 0.98
    }

    def "[postgres] customer-first: on (CustomerID, OrderDate) the 321 entries are side by side: a handful of pages"() {
        given:
        def sql = sqlFor("postgres")
        def r = inTx(sql) {
            def s = stmts(script("customer-first"))
            sql.execute(s[1])
            [planOf(sql, s[2]), planOf(sql, s[2].replace("EXPLAIN ANALYZE", "EXPLAIN (ANALYZE, BUFFERS)"))]
        }

        expect:
        steps(r[0]) == ["Aggregate", "Index Only Scan using \"Orders_CustomerID_OrderDate\" on \"Orders\""]
        foundOf(r[0], "Index Only Scan") == [321, 1]
        pagesTouched(r[1], "Index Only Scan") <= 10
    }

    @Unroll
    def "[duckdb] #name: a scan of the column, 321 rows"() {
        given:
        def plan = runScript(sqlFor("duckdb"), script(name)).find { it.plan }.plan.join("\n")

        expect:
        plan.contains("Type: Sequential Scan")
        plan.contains("321 rows")

        where:
        name << ["column-order", "customer-first"]
    }

    // --- 4. THE COVERING INDEX --------------------------------------------------------------------------------------

    def "[postgres] covering-index: (CustomerID, OrderDate, OrderID) INCLUDE (Status, Freight): an Index Only Scan Backward reads the newest 20 entries, Heap Fetches 0, no Sort; SELECT * reads the table again"() {
        given:
        def sql = sqlFor("postgres")
        def r = inTx(sql) {
            def s = stmts(script("covering-index"))
            sql.execute(s[1])
            [planOf(sql, s[2]), planOf(sql, "EXPLAIN ANALYZE SELECT * FROM \"Orders\" WHERE \"CustomerID\" = 'HARB462' ORDER BY \"OrderDate\" DESC, \"OrderID\" DESC LIMIT 20"),
             rowsOf(sql, script("customer-history")), sizeOf(sql, "Orders_history")]
        }
        def plan = r[0], star = r[1]

        expect:
        steps(plan) == ["Limit", "Index Only Scan Backward using \"Orders_history\" on \"Orders\""]
        foundOf(plan, "Index Only Scan Backward") == [20, 1]
        plan.any { it.trim() == "Heap Fetches: 0" }
        !plan.any { it.contains("Sort") }
        steps(star) == ["Limit", "Index Scan Backward using \"Orders_history\" on \"Orders\""]
        norm(r[2]) == norm(HISTORY)

        and: "56 MB, against 7 MB for the index on CustomerID alone"
        mb(r[3]) == 56
    }

    def "[duckdb] covering-index: DuckDB has no INCLUDE"() {
        when:
        sqlFor("duckdb").execute(stmts(script("covering-index"))[1])

        then:
        def e = thrown(java.sql.SQLException)
        e.message.contains("INCLUDE")
    }

    def "[postgres] what the indexes take: Orders_CustomerID, Orders_OrderDate and Orders_Status about 7 MB each"() {
        given:
        def sql = sqlFor("postgres")
        def sizes = inTx(sql) {
            stmts(script("insert-with-indexes")).findAll { it.startsWith("CREATE INDEX") }.each { sql.execute(it) }
            ["Orders_CustomerID", "Orders_OrderDate", "Orders_Status"].collect { mb(sizeOf(sql, it)) }
        }

        expect: "a new index holds the live rows only, whatever earlier rolled-back writes left in the table"
        sizes == [7, 7, 7]
    }

    // --- 5. DON'T WRAP THE COLUMN -----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the wrapped year and the range keep the same 12 months, 3 · 18's orders tile: 214,750 orders"() {
        given:
        def sql = sqlFor(engine)
        def wrapped = norm(rowsOf(sql, selectOf(script("year-wrapped"))))
        def range = norm(rowsOf(sql, selectOf(script("year-range"))))

        expect:
        wrapped == norm(ORDERS)
        range == wrapped
        range.collect { it[1] as int }.sum() == 214750

        where:
        engine << ENGINES
    }

    def "[postgres] year-wrapped: with an index on OrderDate, still a Parallel Seq Scan over every order; the guess 2,052, as in 3 · 18"() {
        given:
        def plan = runScript(sqlFor("postgres"), script("year-wrapped")).find { it.plan }.plan

        expect: "3 · 18's orders tile, step for step, guess for guess"
        steps(plan) == ["Finalize GroupAggregate", "Gather Merge", "Partial GroupAggregate", "Sort", "Parallel Seq Scan on \"Orders\""]
        !plan.any { it.contains("Orders_OrderDate") }
        guessOf(plan, "Parallel Seq Scan") in GUESS_WRAPPED
        guessOf(plan, "Sort") == guessOf(plan, "Parallel Seq Scan")
        guessOf(plan, "Finalize GroupAggregate") in GUESS_GROUPS
        guessOf(plan, "Partial GroupAggregate") == guessOf(plan, "Finalize GroupAggregate")
        guessOf(plan, "Gather Merge") == 2 * guessOf(plan, "Finalize GroupAggregate")
        foundOf(plan, "Finalize GroupAggregate") == [12, 1]
        foundOf(plan, "Gather Merge") == [36, 1]
        foundOf(plan, "Partial GroupAggregate") == [12, 3]
        foundOf(plan, "Sort") == [71583, 3]
        foundOf(plan, "Parallel Seq Scan") == [71583, 3]
        removedAfter(plan, "Parallel Seq Scan") == 261750
    }

    def "[postgres] year-range: a Parallel Index Scan using Orders_OrderDate; the guess about 90,500 a process, near the 71,583 found; 1,088 cancelled orders of 2023 removed a process"() {
        given:
        def plan = runScript(sqlFor("postgres"), script("year-range")).find { it.plan }.plan

        expect:
        steps(plan).contains("Parallel Index Scan using \"Orders_OrderDate\" on \"Orders\"")
        !steps(plan).any { it.startsWith("Parallel Seq Scan") }
        guessOf(plan, "Parallel Index Scan") in GUESS_RANGE
        foundOf(plan, "Parallel Index Scan") == [71583, 3]
        removedAfter(plan, "Parallel Index Scan") == 1088
        plan.any { it.contains("Index Cond: ((\"OrderDate\" >= '2023-01-01'::date) AND (\"OrderDate\" < '2024-01-01'::date))") }
    }

    def "[duckdb] year-wrapped against year-range: the wrapped year is a FILTER over the 985,270 orders not cancelled; the range goes into the scan, 214,750 rows"() {
        given:
        def sql = sqlFor("duckdb")
        def wrapped = runScript(sql, script("year-wrapped")).find { it.plan }.plan.join("\n")
        def range = runScript(sql, script("year-range")).find { it.plan }.plan.join("\n")

        expect:
        wrapped.contains("FILTER")
        wrapped.contains("\"year\"(OrderDate) = 2023")
        wrapped.contains("985,270 rows")
        !range.contains("FILTER")
        range.contains("OrderDate>='2023-01-01")
        range.contains("214,750 rows")
        !range.contains("985,270 rows")
    }

    @Unroll
    def "[#engine] the pairs keep the same rows: #wrapped and #bare, #n orders"() {
        given:
        def sql = sqlFor(engine)
        def count = { String w -> sql.firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE " + w).n as int }

        expect:
        count(wrapped) == n
        count(bare) == n

        where:
        [engine, wrapped, bare, n] << ENGINES.collectMany { e -> PAIRS.collect { [e] + it } }
    }

    def "[postgres] a text column against a number: PostgreSQL refuses; quoted, 715 orders"() {
        when:
        sqlFor("postgres").firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"ShipPostalCode\" = 6871")

        then:
        def e = thrown(java.sql.SQLException)
        e.message.contains("operator does not exist: character varying = integer")
        sqlFor("postgres").firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"ShipPostalCode\" = '6871'").n as int == 715
    }

    def "[duckdb] a text column against a number: DuckDB converts the column itself, and stops at a postal code that is no number; quoted, 715 orders"() {
        when:
        sqlFor("duckdb").firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"ShipPostalCode\" = 6871")

        then:
        def e = thrown(java.sql.SQLException)
        e.message.contains("when casting from source column ShipPostalCode")
        sqlFor("duckdb").firstRow("SELECT COUNT(*) AS n FROM \"Orders\" WHERE \"ShipPostalCode\" = '6871'").n as int == 715
    }

    def "[postgres] LIKE: a leading wildcard reads the whole index; a trailing one, on an index made for patterns (varchar_pattern_ops), becomes a range"() {
        given:
        def sql = sqlFor("postgres")
        def r = inTx(sql) {
            sql.execute("CREATE INDEX \"Orders_ShipName\" ON \"Orders\" (\"ShipName\" varchar_pattern_ops)")
            [planOf(sql, "EXPLAIN ANALYZE SELECT COUNT(*) FROM \"Orders\" WHERE \"ShipName\" LIKE 'Harbor Pantry%'"),
             planOf(sql, "EXPLAIN ANALYZE SELECT COUNT(*) FROM \"Orders\" WHERE \"ShipName\" LIKE '%Pantry%'")]
        }

        expect:
        r[0].any { it.contains("Index Cond: ((\"ShipName\")::text ~>=~ 'Harbor Pantry'::text)") || it.contains("Index Cond: ((\"ShipName\" ~>=~ 'Harbor Pantry'::text)") }
        !r[1].any { it.contains("Index Cond") }
    }

    // --- 6. THE EXPRESSION INDEX ------------------------------------------------------------------------------------

    def "[postgres] email-lookup: an index on LOWER(\"Email\") finds the one customer; without it a Seq Scan removes 19,999, and a plain index on Email is not used"() {
        given:
        def sql = sqlFor("postgres")
        def s = stmts(script("email-lookup"))
        def without = planOf(sql, s[2])
        def plain = inTx(sql) {
            sql.execute("CREATE INDEX \"Customers_Email\" ON \"Customers\" (\"Email\")")
            planOf(sql, s[2])
        }
        def with = runScript(sql, script("email-lookup")).find { it.plan }.plan

        expect:
        steps(without) == ["Seq Scan on \"Customers\""]
        removedAfter(without, "Seq Scan") == 19999
        steps(plain) == ["Seq Scan on \"Customers\""]
        steps(with) == ["Bitmap Heap Scan on \"Customers\"", "Bitmap Index Scan on \"Customers_lower_Email\""]
        foundOf(with, "Bitmap Heap Scan") == [1, 1]
        norm(rowsOf(sql, selectOf(script("email-lookup")))) == [["WILL76", "Willow Kitchen Mercado Sul"]]
        sql.firstRow("SELECT COUNT(*) AS n FROM \"Customers\" WHERE \"Email\" <> LOWER(\"Email\")").n as int == 0
    }

    def "[duckdb] email-lookup: DuckDB uses the expression index too: an Index Scan, 1 row"() {
        given:
        def sql = sqlFor("duckdb")
        def plan = runScript(sql, script("email-lookup")).find { it.plan }.plan.join("\n")

        expect:
        plan.contains("Type: Index Scan")
        plan.contains("1 row")
        norm(rowsOf(sql, selectOf(script("email-lookup")))) == [["WILL76", "Willow Kitchen Mercado Sul"]]
    }

    // --- 7. THE PLANNER'S OWN CHOICE --------------------------------------------------------------------------------

    def "[postgres] status-index: Cancelled, 14,730 orders (1.5%), by Index Scan; Shipped, 975,235 (97.5%), by Parallel Seq Scan: the index skipped"() {
        given:
        def plans = runScript(sqlFor("postgres"), script("status-index")).findAll { it.plan }*.plan

        expect:
        steps(plans[0]) == ["Aggregate", "Index Scan using \"Orders_Status\" on \"Orders\""]
        foundOf(plans[0], "Index Scan") == [14730, 1]
        steps(plans[1]).contains("Parallel Seq Scan on \"Orders\"")
        !plans[1].any { it.contains("Orders_Status") }
        foundOf(plans[1], "Parallel Seq Scan")[0] in 325078..325079
        STATUS == [Cancelled: 14730, Open: 10035, Shipped: 975235]
        sqlFor("postgres").rows("SELECT \"Status\" AS s, COUNT(*) AS n FROM \"Orders\" GROUP BY \"Status\"").collectEntries { [it.s, it.n as int] } == STATUS
    }

    // --- 8. WHAT AN INDEX COSTS ON A WRITE --------------------------------------------------------------------------

    @Unroll
    def "[#engine] #name: 100,000 orders written, then rolled back: 1,000,000 after"() {
        given:
        def sql = sqlFor(engine)
        def plan = runScript(sql, script(name)).find { it.plan }.plan

        expect:
        engine == "duckdb" ? plan.join("\n").contains("100,000 rows") : foundOf(plan, "Index Scan using \"Orders_pkey\"") == [100000, 1]
        engine == "duckdb" || steps(plan)[0] == "Insert on \"Orders\""
        sql.firstRow("SELECT COUNT(*) AS n FROM \"Orders\"").n as int == 1000000
        sql.firstRow("SELECT MAX(\"OrderID\") AS m FROM \"Orders\"").m as int == 1000000

        cleanup: "the rolled-back rows are dead space until VACUUM clears it (autovacuum would, later): cleared now, so a next run's index-only scans find every page all-visible again (Heap Fetches 0)"
        if (engine == "postgres") sqlFor("postgres").execute("VACUUM \"Orders\"")

        where:
        [engine, name] << ENGINES.collectMany { e -> ["insert-keys-only", "insert-with-indexes"].collect { [e, it] } }
    }

    def "[postgres] insert-with-indexes: every new order goes into 4 indexes, where insert-keys-only has 1 (the primary key's)"() {
        given:
        def sql = sqlFor("postgres")
        def during = inTx(sql) {
            stmts(script("insert-with-indexes")).findAll { it.startsWith("CREATE INDEX") }.each { sql.execute(it) }
            indexesOf(sql, "Orders")
        }

        expect:
        during as Set == ["Orders_pkey", "Orders_CustomerID", "Orders_OrderDate", "Orders_Status"] as Set
        indexesOf(sql, "Orders") == ["Orders_pkey"]
        !stmts(script("insert-keys-only")).any { it.contains("CREATE INDEX") }
    }

    // --- DATA -------------------------------------------------------------------------------------------------------

    private static final List<List> HISTORY = [
            [999616, "2024-12-31", "Open", "53.16"], [999474, "2024-12-31", "Open", "44.17"],
            [994168, "2024-12-24", "Shipped", "23.10"], [986703, "2024-12-15", "Shipped", "1.74"],
            [985782, "2024-12-14", "Shipped", "58.37"], [978661, "2024-12-06", "Shipped", "57.15"],
            [978523, "2024-12-06", "Shipped", "140.29"], [970721, "2024-11-27", "Shipped", "22.96"],
            [970477, "2024-11-26", "Shipped", "24.03"], [960023, "2024-11-14", "Shipped", "113.25"],
            [959189, "2024-11-13", "Shipped", "84.78"], [958825, "2024-11-13", "Shipped", "68.37"],
            [952041, "2024-11-05", "Cancelled", "8.50"], [943551, "2024-10-24", "Shipped", "37.52"],
            [943147, "2024-10-23", "Shipped", "32.88"], [935289, "2024-10-11", "Shipped", "48.62"],
            [929299, "2024-10-01", "Shipped", "37.44"], [925179, "2024-09-25", "Shipped", "34.69"],
            [924240, "2024-09-23", "Shipped", "14.62"], [917946, "2024-09-13", "Shipped", "26.80"]]
            .collect { [it[0], it[1], it[2], new BigDecimal(it[3] as String)] }

    /** 3 · 18's orders tile (OrdersPerMonth there): the orders of 2023 not cancelled, per month. */
    private static final List<List> ORDERS = [
            [1, 17106], [2, 17210], [3, 17543], [4, 17032], [5, 17226], [6, 17224], [7, 17091], [8, 13467], [9, 17089],
            [10, 17420], [11, 23092], [12, 23250]]

    /** The family on the slide: the wrapped form, the bare one, the orders both keep. */
    private static final List<List> PAIRS = [
            ["EXTRACT(YEAR FROM \"OrderDate\") = 2023", "\"OrderDate\" >= DATE '2023-01-01' AND \"OrderDate\" < DATE '2024-01-01'", 218014],
            ["\"Freight\" * 1.2 > 100", "\"Freight\" > 100 / 1.2", 220169],
            ["COALESCE(\"ShipRegion\", '') = ''", "\"ShipRegion\" IS NULL OR \"ShipRegion\" = ''", 853636]]

    private static final Map<String, Integer> STATUS = [Cancelled: 14730, Open: 10035, Shipped: 975235]


    /** PostgreSQL's guesses, from ANALYZE's sample (3 · 18's THE GUESS): 2,052 and 90,495 on ours, 2026-12-28. */
    private static final IntRange GUESS_WRAPPED = 2030..2075
    private static final IntRange GUESS_RANGE = 86000..95000
    /** The months PostgreSQL expects with no statistics on EXTRACT (3 · 18's 1,705). */
    private static final IntRange GUESS_GROUPS = 1690..1720

    // --- HELPERS ----------------------------------------------------------------------------------------------------

    private static final String DIR = "../courses/learnsql/series3-advanced/20-indexes/scripts/"

    private static String script(String name) { new File(DIR + name + ".sql").text }

    /** A script's statements, as the learner runs them one after the other (no ';' inside a statement). */
    private static List<String> stmts(String text) {
        text.split(";").collect { it.trim() }.findAll { it }
    }

    /** The SELECT of a script that wraps it in BEGIN, CREATE INDEX, EXPLAIN ANALYZE and ROLLBACK. */
    private static String selectOf(String text) {
        def s = stmts(text).find { it.startsWith("EXPLAIN ANALYZE") }
        s.substring("EXPLAIN ANALYZE".length()).trim()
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

    /** Runs a script statement by statement, as written (its own BEGIN and ROLLBACK); a plan per EXPLAIN. If it stops
     *  half-way, the transaction it opened is rolled back. */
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

    /** A relation's indexes, by name. */
    private static List<String> indexesOf(Sql sql, String table) {
        sql.rows("SELECT indexname FROM pg_indexes WHERE schemaname = 'northwind_co_l' AND tablename = ? ORDER BY indexname", [table])*.indexname
    }

    private static long sizeOf(Sql sql, String rel) {
        sql.firstRow("SELECT pg_relation_size(c.oid) AS b FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'northwind_co_l' AND c.relname = ?", [rel]).b as long
    }

    private static int pagesOf(Sql sql, String rel) { (sizeOf(sql, rel) / 8192) as int }

    /** Megabytes as pg_size_pretty prints them: rounded, 1 MB = 1,048,576 bytes. */
    private static int mb(long bytes) { Math.round(bytes / 1048576d) as int }

    /** "Buffers: shared hit=H read=R" under a step: the pages it touched. */
    private static int pagesTouched(List<String> plan, String name) {
        int i = plan.findIndexOf { l -> def m = STEP.matcher(l); m.matches() && m.group(1).startsWith(name) }
        def l = plan.drop(i + 1).find { it.contains("Buffers:") }
        (l =~ /(?:hit|read)=(\d+)/).collect { it[1] as int }.sum() as int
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
