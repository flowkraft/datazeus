package datazeus.datamodeling.series1._20

import datazeus.support.GateSpec
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Data Modeling · Series 1 · lesson 20
 * "Many-to-Many & Junction Tables — When the Link Is the Real Thing".
 *
 * Every figure, statement and refusal the video, the article, the trailer, the Short and the checks
 * put in front of a learner is asserted here, on BOTH engines. The lesson's scripts, in its order:
 *
 *    1. build-order-lists                  — practice."Order Lists": 79 orders, products as text   §1
 *    2. first-order-lists                  — 1,6 · 3,5 · 1,2,4 · 1,2                                §1
 *    3. chai-by-list                       — LIKE '%1%': 53                                          §1
 *    4. chai-by-order-lines                — the truth: 10                                           §1
 *    5. product-numbers-with-a-1           — 11 (1 and 10–19)                                        §1
 *    6. order-line-pairs                   — 193 lines, 193 pairs                                    §2
 *    7. products-and-suppliers             — 20 products, 6 suppliers                                §2
 *    8. create-product-suppliers           — the junction, keyed by the pair, with a price           §3
 *    9. load-todays-suppliers              — 20                                                       §3
 *   10. tokyo-traders-products             — 5 before, 6 after                                        §3
 *   11. add-a-second-supplier-for-chai     — (1, 4, 17) accepted                                      §3
 *   12. add-the-same-supplier-again        — REFUSED: Key ("ProductID", "SupplierID")=(1, 4)          §3
 *   13. products-with-several-suppliers    — product 1, with 2                                        §3
 *
 * §4 holds the scripts to the course's conventions.
 * The checks-file sections went on 2026-12-29 with NorthwindModelChecks (owner: no koans outside
 * Learn SQL). The redo on Company S and PostgreSQL brings courses/datamodeling/checks/series1.sql.
 *
 * ── A SCHEMA OF ITS OWN ─────────────────────────────────────────────────────────────────
 * GateEngines hands every spec the SAME DuckDB copy and PostgreSQL; this lesson WRITES, so
 * everything it builds lives in `dm_s1_20` (every `practice` rewritten) and is dropped in cleanupSpec.
 */
class ManyToManySpec extends GateSpec {

    static final String SCHEMA = "dm_s1_20"

    def cleanupSpec() {
        ENGINES.each { e ->
            ["probe_customer", "probe_line", "probe_shipper", "probe_supply"].each { t -> sqlFor(e).execute("DROP TABLE IF EXISTS ${t}".toString()) }
            sqlFor(e).execute("DROP SCHEMA IF EXISTS ${SCHEMA} CASCADE".toString())
        }
    }

    // --- 1. The list in a column, and the answer it gives ------------------------------------

    @Unroll
    def "[#engine] the list table holds 79 orders; the first lists are 1,6 · 3,5 · 1,2,4 · 1,2"() {
        given:
        fresh(engine)

        when:
        sqlFor(engine).execute(script("build-order-lists"))

        then:
        (sqlFor(engine).firstRow("SELECT count(*) AS n FROM ${SCHEMA}.\"Order Lists\"".toString()).n as int) == 79
        sqlFor(engine).rows(script("first-order-lists")).collect { [it.OrderID as int, it.Products] } ==
                [[1, "1,6"], [2, "3,5"], [3, "1,2,4"], [4, "1,2"]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the list says 53 orders contain Chai; the order lines say 10; 11 product numbers contain a 1"() {
        given:
        fresh(engine)
        sqlFor(engine).execute(script("build-order-lists"))

        expect:
        (sqlFor(engine).firstRow(script("chai-by-list")).values().first() as int) == 53
        (sqlFor(engine).firstRow(script("chai-by-order-lines")).values().first() as int) == 10
        (sqlFor(engine).firstRow(script("product-numbers-with-a-1")).values().first() as int) == 11
        and: "the eleven are 1 and 10 to 19, as the slide lists them"
        sqlFor(engine).rows('''SELECT "ProductID" FROM "Products" WHERE CAST("ProductID" AS VARCHAR) LIKE '%1%' ORDER BY 1''')
                .collect { it.ProductID as int } == [1] + (10..19).toList()
        and: "the three facts sewn on in the trailer are order 1, product 1's"
        factsOfOrder1Product1(engine) == [3, dec("18"), dec("0.05")]

        where:
        engine << ENGINES
    }

    // --- 2. The honest junction and the one-to-many column -----------------------------------

    @Unroll
    def "[#engine] Order Details: 193 lines and 193 pairs; Products: 20 products over 6 suppliers"() {
        when:
        def pairs = sqlFor(engine).firstRow(script("order-line-pairs"))
        def ps = sqlFor(engine).firstRow(script("products-and-suppliers"))

        then:
        (pairs["Order lines"] as int) == 193 && (pairs.Pairs as int) == 193
        (ps.Products as int) == 20 && (ps.Suppliers as int) == 6

        where:
        engine << ENGINES
    }

    // --- 3. Product Suppliers: build, load, extend, refuse, answer -----------------------------

    @Unroll
    def "[#engine] product suppliers: 20 load, Tokyo Traders 5, Chai gets a second supplier, the pair again is refused, 1 product has 2"() {
        given:
        fresh(engine)
        sqlFor(engine).execute(script("create-product-suppliers"))

        when:
        int loaded = sqlFor(engine).executeUpdate(script("load-todays-suppliers"))
        int tokyoBefore = sqlFor(engine).firstRow(script("tokyo-traders-products")).values().first() as int
        def second = refusal(engine, script("add-a-second-supplier-for-chai"))
        def again = refusal(engine, script("add-the-same-supplier-again"))
        def several = sqlFor(engine).rows(script("products-with-several-suppliers"))
        int tokyoAfter = sqlFor(engine).firstRow(script("tokyo-traders-products")).values().first() as int

        then:
        loaded == 20
        tokyoBefore == 5
        second == null
        again != null
        if (engine == "postgres") {
            assert again.state == "23505"
            assert again.message == 'duplicate key value violates unique constraint "Product Suppliers_pkey"'
            assert again.detail == 'Key ("ProductID", "SupplierID")=(1, 4) already exists.'
        } else {
            assert again.message.contains('Duplicate key "ProductID: 1, SupplierID: 4" violates primary key constraint')
        }
        several.collect { [it.ProductID as int, it.Suppliers as int] } == [[1, 2]]
        tokyoAfter == 6
        and: "Chai's own supplier is Exotic Liquids (1), Tokyo Traders is supplier 4, and Chang's supplier is 1"
        sqlFor(engine).rows('SELECT "ProductID", "SupplierID" FROM "Products" WHERE "ProductID" IN (1, 2) ORDER BY 1').collect { [it.ProductID as int, it.SupplierID as int] } == [[1, 1], [2, 1]]
        sqlFor(engine).firstRow('SELECT "CompanyName" AS n FROM "Suppliers" WHERE "SupplierID" = 4').n == "Tokyo Traders"

        where:
        engine << ENGINES
    }

    // --- 4. The scripts keep the course's conventions -------------------------------------------

    def "every script reads Northwind UNQUALIFIED, writes to practice, loads in order, and stays short"() {
        given:
        def all = new File(SCRIPTS).listFiles().findAll { it.name.endsWith(".sql") }

        expect:
        all.size() == 13
        all.every { !(it.text =~ /(?i)\b(main|public)\./) }
        all.findAll { it.text =~ /(?i)\b(INSERT|CREATE)\b/ }.every { it.text.contains('practice."') }
        all.findAll { it.text =~ /(?i)INSERT[\s\S]*SELECT/ }.every { it.text =~ /(?i)ORDER BY/ }
        all.every { !it.text.contains("--") }
        all.every { f -> def l = f.text.readLines(); l.size() < 3 || l[1..-2].every { it.length() <= 45 } }
    }

    // --- helpers ------------------------------------------------------------------------------------

    static final String SCRIPTS = "../courses/datamodeling/series1-modeling-fundamentals/20-many-to-many-and-junction-tables/scripts"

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
