package datazeus.datamodeling.series1._15

import datazeus.support.GateSpec
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Data Modeling · Series 1 · lesson 15
 * "Grain & Keys — One Row per What, and What Makes It Unique".
 *
 * Every figure, statement and refusal the video, the article, the trailer, the Short and the checks
 * put in front of a learner is asserted here, on BOTH engines. The lesson's scripts, in its order:
 *
 *    1. order-1-lines                       — order 1 holds TWO products: 1 and 6                  §1
 *    2. create-order-lines-keyed-by-order   — Leo's guess, PRIMARY KEY ("OrderID")                 §2
 *    3. load-order-lines                    — REFUSED on key 1 (the ORDER BY makes it 1 on both)   §2
 *    4. count-your-order-lines              — 0: the refused load left nothing behind              §2
 *    5. drop-order-lines                    — the rebuild                                           §3
 *    6. create-order-lines-keyed-by-pair    — PRIMARY KEY ("OrderID", "ProductID")                 §3
 *    7. load-order-lines                    — 193 load                                              §3
 *    8. count-the-pairs                     — 193 rows, 193 pairs                                   §3
 *    9. insert-product-1-on-order-1-again   — REFUSED: Key ("OrderID", "ProductID")=(1, 1)          §3
 *   10. insert-product-1-on-order-2         — accepted: 194                                         §3
 *   11. candidate-keys                      — 25 customers, 25 ids, 25 names                        §4
 *   12. customer-keys · product-keys        — ALFKI … and 1 · 2 · 3                                  §4
 *
 * §5 holds the scripts to the course's conventions.
 * The checks-file sections went on 2026-12-29 with NorthwindModelChecks (owner: no koans outside
 * Learn SQL). The redo on Company S and PostgreSQL brings courses/datamodeling/checks/series1.sql.
 *
 * ── A SCHEMA OF ITS OWN ─────────────────────────────────────────────────────────────────
 * GateEngines hands every spec the SAME DuckDB copy and PostgreSQL; this lesson WRITES, so
 * everything it builds lives in `dm_s1_15` (every `practice` rewritten) and is dropped in cleanupSpec.
 */
class GrainAndKeysSpec extends GateSpec {

    static final String SCHEMA = "dm_s1_15"

    def cleanupSpec() {
        ENGINES.each { e ->
            ["probe_customer", "probe_line", "probe_shipper"].each { t -> sqlFor(e).execute("DROP TABLE IF EXISTS ${t}".toString()) }
            sqlFor(e).execute("DROP SCHEMA IF EXISTS ${SCHEMA} CASCADE".toString())
        }
    }

    // --- 1. What one row of the order lines is ----------------------------------------------

    @Unroll
    def "[#engine] order 1 holds two lines: product 1 at 18, qty 3, 0.05 off — and product 6 at 18.4, qty 5"() {
        expect:
        sqlFor(engine).rows(script("order-1-lines")).collect { [it.OrderID as int, it.ProductID as int, dec(it.UnitPrice), it.Quantity as int, dec(it.Discount)] } ==
                [[1, 1, dec("18"), 3, dec("0.05")], [1, 6, dec("18.4"), 5, dec("0")]]

        where:
        engine << ENGINES
    }

    // --- 2. Keyed by the order: the real rows refuse ------------------------------------------

    @Unroll
    def "[#engine] PRIMARY KEY (OrderID) refuses the real order lines on key 1, and nothing is loaded"() {
        given:
        fresh(engine)
        sqlFor(engine).execute(script("create-order-lines-keyed-by-order"))

        when:
        def refused = refusal(engine, script("load-order-lines"))

        then:
        refused != null
        if (engine == "postgres") {
            assert refused.state == "23505"
            assert refused.message == 'duplicate key value violates unique constraint "Order Details_pkey"'
            assert refused.detail == 'Key ("OrderID")=(1) already exists.'
        } else {
            assert refused.message.contains('PRIMARY KEY or UNIQUE constraint violation: duplicate key "1"')
        }
        (sqlFor(engine).firstRow(script("count-your-order-lines")).values().first() as int) == 0

        where:
        engine << ENGINES
    }

    // --- 3. Keyed by the pair: everything fits, and the pair is guarded -------------------------

    @Unroll
    def "[#engine] keyed by the pair: 193 load, 193 pairs, (1, 1) again refused, (2, 1) accepted — 194"() {
        given:
        fresh(engine)
        sqlFor(engine).execute(script("create-order-lines-keyed-by-order"))
        refusal(engine, script("load-order-lines"))
        sqlFor(engine).execute(script("drop-order-lines"))
        sqlFor(engine).execute(script("create-order-lines-keyed-by-pair"))

        when:
        int loaded = sqlFor(engine).executeUpdate(script("load-order-lines"))
        def pairs = sqlFor(engine).firstRow(script("count-the-pairs"))
        def again = refusal(engine, script("insert-product-1-on-order-1-again"))
        def other = refusal(engine, script("insert-product-1-on-order-2"))
        def after = sqlFor(engine).firstRow(script("count-the-pairs"))

        then:
        loaded == 193
        (pairs.Rows as int) == 193 && (pairs.Pairs as int) == 193
        again != null
        if (engine == "postgres") {
            assert again.state == "23505"
            assert again.message == 'duplicate key value violates unique constraint "Order Details_pkey"'
            assert again.detail == 'Key ("OrderID", "ProductID")=(1, 1) already exists.'
        } else {
            assert again.message.contains('Duplicate key "OrderID: 1, ProductID: 1" violates primary key constraint')
        }
        other == null
        (after.Rows as int) == 194 && (after.Pairs as int) == 194
        and: "order 2 held products 3 and 5 before — so product 1 on it was new"
        sqlFor(engine).rows('SELECT "ProductID" FROM "Order Details" WHERE "OrderID" = 2 ORDER BY 1').collect { it.ProductID as int } == [3, 5]

        where:
        engine << ENGINES
    }

    // --- 4. Candidate keys and the two key styles ----------------------------------------------

    @Unroll
    def "[#engine] 25 customers with 25 ids and 25 names; the first codes and the first product numbers"() {
        when:
        def c = sqlFor(engine).firstRow(script("candidate-keys"))

        then:
        [c.Customers, c.IDs, c.Names].collect { it as int } == [25, 25, 25]
        sqlFor(engine).rows(script("customer-keys")).collect { [it.CustomerID, it.CompanyName] } ==
                [["ALFKI", "Alfreds Futterkiste"], ["ANATR", "Ana Trujillo Emparedados y helados"], ["ANTON", "Antonio Moreno Taquería"]]
        sqlFor(engine).rows(script("product-keys")).collect { [it.ProductID as int, it.ProductName] } ==
                [[1, "Chai"], [2, "Chang"], [3, "Aniseed Syrup"]]
        and: "no Northwind customer code starts with NW, so the checks' NWCO1 is genuinely new"
        (sqlFor(engine).firstRow('''SELECT count(*) AS n FROM "Customers" WHERE "CustomerID" LIKE 'NW%' ''').n as int) == 0

        where:
        engine << ENGINES
    }

    // --- 5. The scripts keep the course's conventions -------------------------------------------

    def "every script reads Northwind UNQUALIFIED, writes to practice, loads in order, and stays short"() {
        given:
        def all = new File(SCRIPTS).listFiles().findAll { it.name.endsWith(".sql") }

        expect:
        all.size() == 12
        all.every { !(it.text =~ /(?i)\b(main|public)\./) }
        all.findAll { it.text =~ /(?i)\b(INSERT|CREATE|DROP)\b/ }.every { it.text.contains('practice."') }
        all.findAll { it.text =~ /(?i)INSERT[\s\S]*SELECT/ }.every { it.text =~ /(?i)ORDER BY/ }
        all.every { !it.text.contains("--") }
        all.every { f -> def l = f.text.readLines(); l.size() < 3 || l[1..-2].every { it.length() <= 45 } }
    }

    // --- helpers ------------------------------------------------------------------------------------

    static final String SCRIPTS = "../courses/datamodeling/series1-modeling-fundamentals/15-grain-and-keys/scripts"

    private static String script(String name) { mine(new File("${SCRIPTS}/${name}.sql").text) }

    /** Comments out, the trailing semicolon off, and `practice` renamed to this spec's schema. */
    private static String mine(String sql) {
        sql.readLines().collect { it.replaceFirst(/--.*$/, "") }.join("\n")
                .replaceAll(/\bpractice\b/, SCHEMA).trim().replaceFirst(/;\s*$/, "")
    }

    private void fresh(String engine) {
        sqlFor(engine).execute("DROP SCHEMA IF EXISTS ${SCHEMA} CASCADE".toString())
        sqlFor(engine).execute("CREATE SCHEMA ${SCHEMA}".toString())
    }

    /** null when the statement went through; otherwise what the engine said. */
    private Map refusal(String engine, String sql) {
        try {
            sqlFor(engine).execute(sql)
            return null
        } catch (SQLException e) {
            def server = e.respondsTo("getServerErrorMessage") ? e.serverErrorMessage : null
            return [state: e.SQLState, message: server?.message ?: e.message, detail: server?.detail]
        }
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
