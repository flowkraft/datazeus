package datazeus.learnsql.series2._22

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _22
 * "VIEWs, CREATE TABLE AS & Temp Tables — Save the Query, or Save Its Answer".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer, the short and the koans put in front of a learner is asserted here. The lesson's
 * scripts, and the sections that run them:
 *
 *    customer-totals-after-the-cte                                            §1 a CTE exists only in its own query
 *    customer-totals-view, customer-totals-next-day                           §1 the step, saved as a view
 *    order-lines-view, germany-sales-from-the-view,
 *    sales-and-freight-from-the-view, count-the-view                          §2 the join, saved; one row per line
 *    order-totals-view, order-totals-check                                    §3 one row per order, both right
 *    unbilled-view-and-snapshot, unbilled-view-and-snapshot-counts            §4 a table saves the answer
 *    germany-orders-temp-table, germany-orders-temp-table-check               §5 a table for one session
 *    customer-totals-add-a-column                                             §6 new columns go at the end
 *
 * §7 asserts the data facts the lesson leans on and every number the KOANS' comments state, and §8
 * walks the koans file itself, as written, on both engines, in order, in one transaction — a koan's
 * view is there for the koans after it, as on the learner's single connection — plus, on DuckDB, the
 * comparison exactly as KoanBase makes it (the whole multi-statement string through Sql.rows, Groovy ==).
 *
 * ── NOTHING THIS GATE CREATES OUTLIVES ITS TEST ─────────────────────────────────────────────
 * The engines are shared by every spec of the run (GateEngines), and with PGHOST set the PostgreSQL is
 * a real DataPallas install. So every feature that creates a view or a table runs inside ONE
 * transaction that is rolled back at the end (inRollback): both engines roll back CREATE VIEW,
 * CREATE TABLE AS and CREATE TEMP TABLE. A statement PostgreSQL refuses aborts its transaction, so
 * each refusal is asserted in a transaction of its own.
 *
 * ── THE FREIGHT LEO RECOGNISES IS THE JOINS LESSON'S ────────────────────────────────────────
 * freight-too's 2161332.75 is compared with Series 2 · 15's own script (company-freight-two-ways),
 * and create-view's 126193.54 with Series 2 · 20's (average-customer-with). If either lesson's script
 * changes, this gate fails.
 *
 * ── THE PROMISE TO 2·55, MEASURED (not shown: no number before it is shown) ──────────────────
 * view-and-table says the view and the table agree "for now", and that the lesson on INSERT and
 * UPDATE adds the missing invoices and reads both again. §4 simulates that INSERT — the 164 orders the
 * courier confirmed but nobody dated — and asserts what 2·55 will show: the view 304, the table 468.
 */
class ViewsSpec extends NorthwindCoGateSpec {

    static final String S15 = "../courses/learnsql/series2-intermediate/15-multi-table-joins-duplicate-rows/scripts/"
    static final String S20 = "../courses/learnsql/series2-intermediate/20-ctes/scripts/"

    // --- 1. A CTE EXISTS ONLY IN ITS OWN QUERY; THE STEP, SAVED AS A VIEW ---------------------------------------

    @Unroll
    def "[#engine] the-ask: after the CTEs lesson's semicolon, customer_totals does not exist"() {
        when:
        inRollback(engine) { Sql sql -> sql.rows(script("customer-totals-after-the-cte")) }

        then: "the-ask's error card is CloudBeaver's PostgreSQL error, word for word"
        SQLException e = thrown()
        engine == "postgres" ? (e.SQLState == "42P01" && e.message.startsWith('ERROR: relation "customer_totals" does not exist'))
                             : (e.message.contains("customer_totals") && e.message.contains("does not exist"))

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] create-view and next-day: the average customer 126193.54, as in the CTEs lesson; the top three customers"() {
        given:
        def r = inRollback(engine) { Sql sql ->
            def avg = runScript(sql, script("customer-totals-view"))
            [avg   : avg,
             top   : runScript(sql, script("customer-totals-next-day")),
             kind  : kindOf(sql, "customer_totals"),
             cte   : sql.firstRow(new File(S20 + "average-customer-with.sql").text),
             rows  : sql.firstRow('SELECT count(*) AS n FROM customer_totals').n as int]
        }

        expect: "create-view's card"
        r.avg.collect { dec(it["Average customer"]) } == [dec("126193.54")]

        and: "the same figure the CTEs lesson's WITH gave"
        dec(r.cte["Average customer"]) == dec("126193.54")

        and: "a view: the database lists it as a VIEW, over the 119 customers who ordered"
        r.kind == "VIEW"
        r.rows == 119

        and: "next-day's card"
        r.top.collect { [it.CompanyName, dec(it.Total)] } ==
                [["Fjord Foods", dec("797164")], ["Yarrow Pantry", dec("786022.56")], ["Quayside Traders", dec("783579.03")]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] next-day's note: information_schema.views gives the stored query back, as the database rewrote it"() {
        given:
        String d = inRollback(engine) { Sql sql ->
            runScript(sql, script("customer-totals-view"))
            sql.firstRow("SELECT view_definition AS d FROM information_schema.views WHERE table_name = 'customer_totals'").d as String
        }

        expect: "the query is there: the join and the grouping"
        d.contains('"Order Details"')
        d.contains("GROUP BY")

        and: "rewritten, not as typed: PostgreSQL adds casts, DuckDB drops the quotes it does not need"
        engine == "postgres" ? d.contains("::numeric") : (d.contains("o.CustomerID") && !d.contains('"CustomerID"'))

        where:
        engine << ENGINES
    }

    // --- 2. THE JOIN, SAVED AS A VIEW: ONE ROW PER ORDER LINE ----------------------------------------------

    @Unroll
    def "[#engine] order_lines: Germany 1843311.18; sales 15017031.15 right, freight 2161332.75 — the joins lesson's wrong freight"() {
        given:
        def r = inRollback(engine) { Sql sql ->
            runScript(sql, script("order-lines-view"))
            [germany: sql.firstRow(script("germany-sales-from-the-view")),
             both   : sql.firstRow(script("sales-and-freight-from-the-view")),
             count  : sql.firstRow(script("count-the-view")),
             order1 : sql.rows('SELECT "ProductID", "Freight" FROM order_lines WHERE "OrderID" = 1'),
             s15    : sql.firstRow(new File(S15 + "company-freight-two-ways.sql").text),
             sales  : sql.firstRow('''SELECT ROUND(SUM("UnitPrice" * "Quantity" * (1 - "Discount")), 2) AS s FROM "Order Details"''')]
        }

        expect: "no-parameters' card"
        dec(r.germany.Sales) == dec("1843311.18")

        and: "freight-too's card, and the trailer's two sums"
        [dec(r.both.Sales), dec(r.both.Freight)] == [dec("15017031.15"), dec("2161332.75")]

        and: "the sales are right: the order lines alone give the same total"
        dec(r.sales.s) == dec("15017031.15")

        and: "Leo's 'I know that number: 2161332.75': the joins lesson's freight after the join, and its truth 693052.88"
        dec(r.s15["After the join"]) == dec("2161332.75")
        dec(r.s15["Orders alone"]) == dec("693052.88")

        and: "count-the-view's card: 25233 rows for 10000 orders; the real freight 693052.88"
        [r.count["View rows"] as int, r.count.Orders as int, dec(r.count["Real freight"])] == [25233, 10000, dec("693052.88")]

        and: "the trailer's rows behind the glass: order 1 has two lines, products 60 and 57, each carrying its freight 38.4"
        r.order1.collect { [it.ProductID as int, dec(it.Freight)] } as Set == [[60, dec("38.4")], [57, dec("38.4")]] as Set

        where:
        engine << ENGINES
    }

    // --- 3. ONE ROW PER ORDER, BOTH RIGHT AT ONCE ------------------------------------------------------------

    @Unroll
    def "[#engine] order_totals: 10000 rows, the sales 15017031.15 and the real freight 693052.88 at once"() {
        given:
        def r = inRollback(engine) { Sql sql ->
            runScript(sql, script("order-totals-view"))
            [check   : sql.firstRow(script("order-totals-check")),
             distinct: sql.firstRow('SELECT count(DISTINCT "OrderID") AS n FROM order_totals').n as int,
             noLines : sql.firstRow('''SELECT count(*) AS n FROM "Orders" o
                                       WHERE NOT EXISTS (SELECT 1 FROM "Order Details" d WHERE d."OrderID" = o."OrderID")''').n as int]
        }

        expect: "both-right's card"
        [r.check.Rows as int, dec(r.check.Sales), dec(r.check.Freight)] == [10000, dec("15017031.15"), dec("693052.88")]

        and: "one row per order, and no order is lost by the JOIN (every order has lines)"
        r.distinct == 10000
        r.noLines == 0

        where:
        engine << ENGINES
    }

    // --- 4. A TABLE SAVES THE ANSWER ----------------------------------------------------------------------------

    @Unroll
    def "[#engine] unbilled_orders and unbilled_snapshot: 468 and 468 — a VIEW and a BASE TABLE"() {
        given:
        def r = inRollback(engine) { Sql sql ->
            runScript(sql, script("unbilled-view-and-snapshot"))
            [counts: sql.firstRow(script("unbilled-view-and-snapshot-counts")),
             view  : kindOf(sql, "unbilled_orders"),
             table : kindOf(sql, "unbilled_snapshot")]
        }

        expect: "view-and-table's card"
        [r.counts.View as int, r.counts.Table as int] == [468, 468]
        r.view == "VIEW"
        r.table == "BASE TABLE"

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the promise to 2·55: write the 164 missing invoices, and the view says 304 while the table still says 468"() {
        given:
        def r = inRollback(engine) { Sql sql ->
            runScript(sql, script("unbilled-view-and-snapshot"))
            int before = sql.firstRow('SELECT count(*) AS n FROM "Invoices"').n as int
            sql.execute('''INSERT INTO "Invoices" ("InvoiceID", "OrderID", "InvoiceDate", "Amount", "Freight", "PaidDate")
                           SELECT 900000 + row_number() OVER (ORDER BY o."OrderID"), o."OrderID", DATE '2024-12-31', 0, 0, NULL
                           FROM "Orders" o
                           WHERE o."ShippedDate" IS NULL
                             AND o."OrderID" IN (SELECT "OrderID" FROM "CourierConfirmations")
                             AND o."OrderID" NOT IN (SELECT "OrderID" FROM "Invoices")''')
            [before: before,
             after : sql.firstRow('SELECT count(*) AS n FROM "Invoices"').n as int,
             counts: sql.firstRow(script("unbilled-view-and-snapshot-counts"))]
        }

        expect: "the view runs again on today's rows; the table kept its answer"
        r.after - r.before == 164
        [r.before, r.after] == [9532, 9696]
        [r.counts.View as int, r.counts.Table as int] == [304, 468]

        where:
        engine << ENGINES
    }

    // --- 5. A TABLE FOR ONE SESSION -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] germany_orders: 1193 orders, 1843311.18 — the view's Germany sales — and 88364.1 of freight, counted once"() {
        given:
        def r = inRollback(engine) { Sql sql ->
            runScript(sql, script("germany-orders-temp-table"))
            [check: sql.firstRow(script("germany-orders-temp-table-check")),
             kind : kindOf(sql, "germany_orders"),
             truth: sql.firstRow('''SELECT count(*) AS n, ROUND(SUM("Freight"), 2) AS f FROM "Orders" WHERE "ShipCountry" = 'Germany' ''')]
        }

        expect: "temp-result's card"
        [r.check.Orders as int, dec(r.check.Sales), dec(r.check.Freight)] == [1193, dec("1843311.18"), dec("88364.1")]

        and: "a table for one session, and its freight is Orders' own, once per order"
        r.kind == "LOCAL TEMPORARY"
        [r.truth.n as int, dec(r.truth.f)] == [1193, dec("88364.1")]

        where:
        engine << ENGINES
    }

    // --- 6. NEW COLUMNS GO AT THE END ---------------------------------------------------------------------------------

    static final String CT_BODY = '''
        FROM "Orders" o
        JOIN "Order Details" d ON d."OrderID" = o."OrderID"
        GROUP BY o."CustomerID"'''
    static final String TOTAL = 'SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount"))'
    static final Map<String, String> CHANGES = [
            moved  : "CREATE OR REPLACE VIEW customer_totals AS SELECT COUNT(DISTINCT o.\"OrderID\") AS \"Orders\", o.\"CustomerID\", ${TOTAL} AS \"Total\" ${CT_BODY}".toString(),
            renamed: "CREATE OR REPLACE VIEW customer_totals AS SELECT o.\"CustomerID\", ${TOTAL} AS \"Sales\" ${CT_BODY}".toString(),
            dropped: "CREATE OR REPLACE VIEW customer_totals AS SELECT o.\"CustomerID\" ${CT_BODY}".toString(),
    ]

    @Unroll
    def "[#engine] change-a-view: CREATE OR REPLACE with a new column at the end works on both engines"() {
        given:
        def cols = inRollback(engine) { Sql sql ->
            runScript(sql, script("customer-totals-view"))
            runScript(sql, script("customer-totals-add-a-column"))
            def names = []
            sql.eachRow('SELECT * FROM customer_totals LIMIT 1', { meta -> (1..meta.columnCount).each { names << meta.getColumnLabel(it) } }, { })
            names
        }

        expect:
        cols == ["CustomerID", "Total", "Orders"]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] change-a-view: '#change' — PostgreSQL refuses, DuckDB lets it through"() {
        when:
        String error = null
        try {
            inRollback(engine) { Sql sql ->
                runScript(sql, script("customer-totals-view"))
                sql.execute(CHANGES[change])
            }
        } catch (SQLException e) {
            error = e.message
        }

        then:
        engine == "postgres" ? error?.contains(pgError) : error == null

        where:
        [engine, change, pgError] << ENGINES.collectMany { e ->
            [[e, "moved", 'cannot change name of view column "CustomerID" to "Orders"'],
             [e, "renamed", 'cannot change name of view column "Total" to "Sales"'],
             [e, "dropped", 'cannot drop columns from view']]
        }
    }

    @Unroll
    def "[#engine] DROP VIEW while another view reads it: PostgreSQL refuses, DuckDB drops it and the other view breaks"() {
        when:
        String dropError = null
        String readError = null
        int topCustomers = -1
        try {
            inRollback(engine) { Sql sql ->
                runScript(sql, script("customer-totals-view"))
                sql.execute('CREATE VIEW top_customers AS SELECT * FROM customer_totals WHERE "Total" > 200000')
                topCustomers = sql.firstRow('SELECT count(*) AS n FROM top_customers').n as int
                try { sql.execute('DROP VIEW customer_totals') } catch (SQLException e) { dropError = e.message; throw e }
                try { sql.rows('SELECT * FROM top_customers') } catch (SQLException e) { readError = e.message }
            }
        } catch (SQLException ignored) { }

        then:
        topCustomers == 26
        engine == "postgres" ? dropError?.contains("cannot drop view customer_totals because other objects depend on it")
                             : (dropError == null && readError?.contains("customer_totals"))

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] SELECT INTO: PostgreSQL makes the table, DuckDB refuses — CREATE TABLE AS works on both"() {
        when:
        String error = null
        Integer rows = null
        try {
            inRollback(engine) { Sql sql ->
                sql.execute('SELECT "OrderID" INTO unbilled_into FROM "Orders" WHERE "ShippedDate" IS NULL')
                rows = sql.firstRow('SELECT count(*) AS n FROM unbilled_into').n as int
            }
        } catch (SQLException e) {
            error = e.message
        }
        def ctas = inRollback(engine) { Sql sql ->
            sql.execute('CREATE TABLE unbilled_ctas AS SELECT "OrderID" FROM "Orders" WHERE "ShippedDate" IS NULL')
            sql.firstRow('SELECT count(*) AS n FROM unbilled_ctas').n as int
        }

        then:
        engine == "postgres" ? (error == null && rows == ctas) : error?.contains("SELECT INTO not supported")
        ctas > 0

        where:
        engine << ENGINES
    }

    // --- 7. THE DATA FACTS, AND WHAT THE KOANS STAND ON ---------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Order Details': 25233, 'Products': 80, 'Customers': 120, 'Categories': 8, 'Suppliers': 20,
         'StockMovements': 29264, 'Invoices': 9532].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> db.firstRow(q).values().toList() }

        expect: "the schema box: 74 products still sold, every product in stock, every supplier supplies one"
        (one('SELECT count(*) FROM "Products" WHERE NOT "Discontinued"')[0] as int) == 74
        (one('SELECT count(*) FROM "Products" WHERE "UnitsInStock" <= 0 OR "UnitsInStock" IS NULL')[0] as int) == 0
        (one('''SELECT count(*) FROM "Suppliers" s WHERE NOT EXISTS (SELECT 1 FROM "Products" p WHERE p."SupplierID" = s."SupplierID")''')[0] as int) == 0
        db.rows('SELECT DISTINCT "MovementType" AS t FROM "StockMovements" ORDER BY 1')*.t == ["Adjustment", "Receipt", "Return", "Sale"]

        and: "koan 3: every movement is of exactly one product; the stock sums to 5015 over Products, and far more over the view"
        (one('''SELECT count(*) FROM "StockMovements" m WHERE NOT EXISTS (SELECT 1 FROM "Products" p WHERE p."ProductID" = m."ProductID")''')[0] as int) == 0
        dec(one('SELECT SUM("UnitsInStock") FROM "Products"')[0]) == dec("5015")
        dec(one('''SELECT SUM(p."UnitsInStock") FROM "StockMovements" m JOIN "Products" p ON p."ProductID" = m."ProductID"''')[0]) == dec("1714807")

        and: "koan 2: ten beverages, and LIMIT 3 cuts cleanly"
        def bev = db.rows('''SELECT p."UnitPrice" AS u FROM "Products" p JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
                             WHERE c."CategoryName" = 'Beverages' ORDER BY p."UnitPrice" DESC''')
        bev.size() == 10
        dec(bev[2].u) > dec(bev[3].u)

        and: "koan 7: the third and fourth categories' stock values differ (LIMIT 3 cuts cleanly)"
        def cat = db.rows('''SELECT SUM(p."UnitsInStock" * p."UnitCost") AS v FROM "Products" p GROUP BY p."CategoryID" ORDER BY v DESC''')
        dec(cat[2].v) > dec(cat[3].v)

        and: "koan 8: twenty supplier names, all different; the third and fourth product counts differ"
        (one('SELECT count(DISTINCT "CompanyName") FROM "Suppliers"')[0] as int) == 20
        def sp = db.rows('SELECT count(*) AS n FROM "Products" GROUP BY "SupplierID" ORDER BY n DESC')
        (sp[2].n as int) > (sp[3].n as int)

        and: "koan 9: eight categories; koan 10: fourteen countries have a supplier"
        db.rows('''SELECT c."CategoryID" FROM "Categories" c JOIN "Products" p ON p."CategoryID" = c."CategoryID"
                   WHERE NOT p."Discontinued" GROUP BY c."CategoryID"''').size() == 8
        (one('SELECT count(DISTINCT "Country") FROM "Suppliers"')[0] as int) == 14

        and: "koan 10: counted after the join, Switzerland shows 11 suppliers"
        (one('''SELECT count(*) FROM "Suppliers" s JOIN "Products" p ON p."SupplierID" = s."SupplierID" WHERE s."Country" = 'Switzerland' ''')[0] as int) == 11

        where:
        engine << ENGINES
    }

    // --- 8. THE KOAN FILE ITSELF, WALKED AS WRITTEN ---------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all ten koans, in order on one connection, return exactly what they claim"() {
        given:
        def failures = inRollback(engine) { Sql sql -> walkKoans(engine, sql) }

        expect:
        failures == []

        where:
        engine << ENGINES
    }

    def "the koans file compiles, the way zeus koans compiles it"() {
        // Copied from Series 2 · 15's spec (owner 2026-12-02: "add a compile check for the koans file to
        // the spec"). The walk above runs each koan's SQL out of the file's TEXT, so a koans file that does
        // not compile would still pass it.
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "ViewsKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._22.ViewsKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: ten koans, its three names, a prediction, an equivalence, two whole ones last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "save it, then read it: a view of the products still sold"
        titles[1] == "a view takes no parameters: the beverages, with WHERE"
        titles[2] == "predict: one row per what? count the stock-movements view"
        koanBody(titles[2]).contains("viewRows == ___") && koanBody(titles[2]).contains("sumIsTheStock == ___")
        titles.findAll { koanBody(it).contains("shouldReturn(nested,") } == ["equivalent: the supplier query, saved as a view"]
        checkSql(titles[8]).trim() == "___"
        checkSql(titles[9]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 94   Col : 20") and animFill (ANSWER "VIEW") hard-code koan 1's blank line.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[93] == "            CREATE ___ products_on_sale AS"
        lines[93].indexOf("___") == 19
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/22-views/scripts/${name}.sql").text
    }

    /** Run every statement of a script on one connection; the last statement's rows come back. */
    private static List runScript(Sql sql, String text) {
        def stmts = statements(text)
        stmts.dropRight(1).each { sql.execute(it) }
        String last = stmts.last()
        String head = last.trim().toUpperCase()
        if (head.startsWith("SELECT") || head.startsWith("WITH")) return sql.rows(last)
        sql.execute(last)
        return []
    }

    private static List<String> statements(String text) {
        text.split(/;\s*(\n|$)/).collect { it.trim() }
            .findAll { it && !it.readLines().every { l -> !l.trim() || l.trim().startsWith("--") } }
    }

    /** One transaction, always rolled back: nothing a test creates outlives it (see the header). */
    private <T> T inRollback(String engine, Closure<T> work) {
        Sql sql = sqlFor(engine)
        def c = sql.connection
        boolean auto = c.autoCommit
        c.autoCommit = false
        try {
            return work(sql)
        } finally {
            c.rollback()
            c.autoCommit = auto
        }
    }

    private static String kindOf(Sql sql, String name) {
        sql.firstRow("SELECT table_type AS t FROM information_schema.tables WHERE table_name = '${name}'".toString())?.t
    }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_22/ViewsKoans.groovy").text
    }

    private static String koanBody(String title) {
        def src = koansSource()
        int at = src.indexOf('def "' + title + '"()')
        assert at >= 0: "no koan titled '${title}' in the koans file — it was renamed or removed"
        int next = src.indexOf('\n    def "', at + 1)
        next < 0 ? src.substring(at) : src.substring(at, next)
    }

    /** The SQL handed to shouldReturn — the one the learner fills. */
    private static String checkSql(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(.*?,\s*'''(.*?)'''\)/)
        assert m.find(): "koan '${title}' has no shouldReturn(…, '''…''')"
        m.group(1)
    }

    private static List<String> givens(String title) {
        (koanBody(title) =~ /(?s)db\.execute\('''(.*?)'''\)/).collect { it[1] }
    }

    private static String nestedSql(String title) {
        def m = (koanBody(title) =~ /(?s)def nested = rows\('''(.*?)'''\)/)
        m.find() ? m.group(1) : null
    }

    private static List<String> firstCells(String title) {
        (koanBody(title) =~ /firstCell\('(.*?)'\)/).collect { it[1] }
    }

    /** Replace each blank outside a // comment line with the next answer. */
    private static String fill(String text, List<String> answers) {
        def out = new StringBuilder()
        int k = 0
        text.split("\n", -1).eachWithIndex { line, i ->
            if (i) out << "\n"
            if (line.trim().startsWith("//")) { out << line; return }
            while (line.contains("___")) {
                assert k < answers.size(): "more blanks than answers"
                int at = line.indexOf("___")
                line = line.substring(0, at) + answers[k++] + line.substring(at + 3)
            }
            out << line
        }
        assert k == answers.size(): "${answers.size()} answers for ${k} blanks"
        out.toString()
    }

    /**
     * Walk the ten koans in order on ONE connection, the way @Stepwise and KoanBase's single `db` do.
     * Returns the koans that did not return what they claim (empty = all green).
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        ANSWERS.each { title, answers ->
            givens(title).each { sql.execute(it) }
            def body = koanBody(title)
            if (body.contains("viewRows == ___")) {           // koan 3: the prediction
                def cells = firstCells(title)
                def rows = sql.firstRow(cells[0]).values().toList()[0]
                def sum = sql.firstRow(cells[1]).values().toList()[0]
                def actual = [dec(rows).toPlainString(), (dec(sum) == dec("5015")).toString()]
                if (actual != answers) failures << "${title}: ${actual} vs ${answers}".toString()
                return
            }
            String filled = fill(checkSql(title), answers)
            def nested = nestedSql(title)
            def expectedRaw = nested != null ? sql.rows(nested).collect { r -> r.values().toList() } : expectedOf(title)
            List actualRaw
            if (engine == "duckdb") {
                // EXACTLY as KoanBase: the whole string through Sql.rows, compared by Groovy ==
                actualRaw = sql.rows(filled).collect { r -> r.values().toList() }
                if (actualRaw != expectedRaw) failures << "${title} [KoanBase ==]: ${actualRaw} vs ${expectedRaw}".toString()
            } else {
                actualRaw = runScript(sql, filled).collect { r -> r.values().toList() }
            }
            if (norm(actualRaw) != norm(expectedRaw)) failures << "${title}: ${norm(actualRaw)} vs ${norm(expectedRaw)}".toString()
        }
        failures
    }

    private static List expectedOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(\s*(\[.*?\])\s*,\s*'''/)
        assert m.find(): "koan '${title}' declares no expected rows"
        Eval.me(m.group(1)) as List
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s222-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "save it, then read it: a view of the products still sold"         : ["VIEW"],
            "a view takes no parameters: the beverages, with WHERE"            : ['''"CategoryName" = 'Beverages\''''],
            "predict: one row per what? count the stock-movements view"        : ["29264", "false"],
            "one row per product: the stock and the movements, both right"     : ['''SELECT p."ProductID", p."UnitsInStock", COUNT(*) AS "Movements"
            FROM "Products" p
            JOIN "StockMovements" m ON m."ProductID" = p."ProductID"
            GROUP BY p."ProductID", p."UnitsInStock"'''],
            "equivalent: the supplier query, saved as a view"                  : ['''SELECT "SupplierID", COUNT(*) AS "Products",
                   SUM("UnitsInStock" * "UnitCost") AS "Stock value"
            FROM "Products"
            GROUP BY "SupplierID"'''],
            "save the answer: today's products on sale, as a table"            : ['''CREATE TABLE on_sale_today AS
            SELECT * FROM products_on_sale'''],
            "a table for one session: stock value per category"                : ['''CREATE TEMP TABLE category_stock AS
            SELECT c."CategoryName", SUM(p."UnitsInStock" * p."UnitCost") AS "Stock value"
            FROM "Products" p
            JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
            GROUP BY c."CategoryName"'''],
            "change a view: the new column goes at the end"                    : ['''SELECT s."CompanyName", COUNT(*) AS "Products", SUM(p."UnitsInStock") AS "Units"
            FROM "Suppliers" s
            JOIN "Products" p ON p."SupplierID" = s."SupplierID"
            GROUP BY s."CompanyName"'''],
            "write the whole thing: a view of the categories, and its read"    : ['''CREATE VIEW category_prices AS
            SELECT c."CategoryName", COUNT(*) AS "Products", ROUND(AVG(p."UnitPrice"), 2) AS "Average price"
            FROM "Categories" c
            JOIN "Products" p ON p."CategoryID" = c."CategoryID"
            WHERE NOT p."Discontinued"
            GROUP BY c."CategoryName";

            SELECT *
            FROM category_prices
            WHERE "Average price" > 25
            ORDER BY "Average price" DESC'''],
            "write the whole thing: suppliers counted at their own grain"      : ['''CREATE TEMP TABLE supplier_units AS
            SELECT "SupplierID", COUNT(*) AS "Products", SUM("UnitsInStock") AS "Units"
            FROM "Products"
            GROUP BY "SupplierID";

            SELECT s."Country", COUNT(*) AS "Suppliers", SUM(u."Products") AS "Products", SUM(u."Units") AS "Units"
            FROM supplier_units u
            JOIN "Suppliers" s ON s."SupplierID" = u."SupplierID"
            GROUP BY s."Country"
            HAVING COUNT(*) > 1
            ORDER BY "Units" DESC'''],
    ]

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
