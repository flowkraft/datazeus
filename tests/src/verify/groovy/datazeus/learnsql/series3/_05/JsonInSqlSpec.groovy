package datazeus.learnsql.series3._05

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Series 3 · lesson _05
 * "JSON in SQL — Query Semi-Structured Data Without Leaving the Database".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video's first draft (silent, 2026-12-27)
 * and its trailer put in front of a learner is asserted here; the article, the koans and the Short come after the
 * owner's Studio check and add their own sections then. The lesson's scripts, and the sections that run them:
 *
 *    one-payload                                                   §1 one payload: web order 1, order 17
 *    arrow-keeps-json, double-arrow-gives-text,
 *    finland-with-one-arrow, finland-with-two-arrows               §2 -> keeps JSON, ->> gives text
 *    finland-every-payload, broken-payloads                        §3 two payloads are not JSON: find them first
 *    countries                                                     §4 the countries of the valid payloads
 *    missing-or-null                                               §5 a missing key and a JSON null
 *    items-as-rows                                                 §6 the item list into rows
 *    amount-cast-fails, amount-replace,
 *    order-17-in-order-details, amount-try-cast                    §7 a price sent as text with a comma
 *    empty-lists-dropped, empty-lists-kept                         §8 an empty list drops its order from a join
 *    the-check, the-eight                                          §9 finance's check: 2757 orders match, 8 named
 *    one-order-as-json                                             §10 rows back into JSON
 *
 * §11 asserts the trailer's numbers.
 *
 * ── TWO FORMS WHERE THE ENGINES DIFFER, AND ONLY THERE ───────────────────────────────────────────
 * A script x.sql that has a twin x-postgresql.sql is written in DuckDB's form; the twin is PostgreSQL's, the form the
 * video's slides show (DuckDB's swap named on the slide's badge; a pair slide shows the two side by side). They differ in the JSON functions only: json_valid / IS JSON, unnest of a JSON[] /
 * json_array_elements, to_json(list(json_object ...)) / json_agg(json_build_object ...). Each engine refuses the other's
 * form (asserted, §12), and each pair returns the same rows (asserted per section). A script without a twin runs
 * unchanged on both. TRY_CAST is DuckDB's alone: PostgreSQL 16 refuses it (asserted, §7).
 *
 * ── THE HAND-OVER ─────────────────────────────────────────────────────────────────────────────────
 * Series 3 · 00 ends on Mnemosyne's "Next lesson: JSON in SQL." and Leo's "Good: data that doesn't come in neat
 * columns."; that lesson has no article yet (its video is a silent draft), so the hand-over is asserted when its
 * article is written, as 3 · 00's spec reads Series 2 · 60's. This lesson makes no forward reference inside Series 3;
 * indexing a JSON field stays on curriculum.yaml's list for Series 4 · 00's brief and the video promises nothing.
 *
 * ── NOTHING HERE CREATES ANYTHING ─────────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class JsonInSqlSpec extends NorthwindCoGateSpec {

    // --- 1. ONE PAYLOAD --------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-payload: web order 1 is order 17 (WEB-17), sent to Tampere, Finland, with 5 items, one price '19,96'; 2765 payloads in all"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("one-payload"))) == norm([[PAYLOAD_1]])
        (cellsOf(db, 'SELECT "OrderID" FROM "WebOrders" WHERE "WebOrderID" = 1')[0] as int) == 17
        // the sketch's rows: the first three web orders are orders 17, 20 and 31
        norm(rowsOf(db, 'SELECT "OrderID" FROM "WebOrders" WHERE "WebOrderID" <= 3 ORDER BY "WebOrderID"')) == norm([[17], [20], [31]])
        (cellsOf(db, 'SELECT COUNT(*) FROM "WebOrders"')[0] as int) == 2765

        where:
        engine << ENGINES
    }

    // --- 2. -> KEEPS JSON, ->> GIVES TEXT --------------------------------------------------------------------------

    @Unroll
    def "[#engine] two-arrows: -> returns \"Finland\" with its quotes, ->> returns Finland; = 'Finland' is true with ->>"() {
        given:
        def db = sqlFor(engine)

        expect:
        plain(cellsOf(db, script("arrow-keeps-json"))[0]) == '"Finland"'
        plain(cellsOf(db, script("double-arrow-gives-text"))[0]) == "Finland"
        cellsOf(db, script("finland-with-two-arrows"))[0] == true

        where:
        engine << ENGINES
    }

    def "[postgres] the-quotes: JSON = 'Finland' is refused: 42883, operator does not exist: json = unknown, with the hint"() {
        when:
        String m = refusal(sqlFor("postgres"), script("finland-with-one-arrow"))

        then:
        m.contains("operator does not exist: json = unknown")
        m.contains("No operator matches the given name and argument types. You might need to add explicit type casts.")
    }

    def "[duckdb] the-quotes: JSON = 'Finland' is refused too: DuckDB reads 'Finland' as JSON, and Finland without quotes is not JSON"() {
        when:
        String m = refusal(sqlFor("duckdb"), script("finland-with-one-arrow"))

        then:
        m.contains('Malformed JSON at byte 0 of input: unexpected character')
        m.contains('Input: "Finland"')
    }

    // --- 3. TWO PAYLOADS ARE NOT JSON ------------------------------------------------------------------------------

    def "[postgres] the-broken: the count over every payload stops: 22P02 invalid input syntax for type json, the input ended unexpectedly"() {
        when:
        String m = refusal(sqlFor("postgres"), script("finland-every-payload"))

        then:
        m.contains("invalid input syntax for type json")
        m.contains("The input string ended unexpectedly.")
    }

    def "[duckdb] the-broken: DuckDB stops too: malformed JSON, unexpected end of data"() {
        when:
        String m = refusal(sqlFor("duckdb"), script("finland-every-payload"))

        then:
        m.contains("Malformed JSON")
        m.contains("unexpected end of data")
    }

    @Unroll
    def "[#engine] valid-first: two payloads are not valid JSON, web orders 547 (order 3652) and 2180 (order 8535); 2763 are"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("broken-payloads", engine))) == norm([[547, 3652], [2180, 8535]])
        (cellsOf(db, "SELECT COUNT(*) FROM \"WebOrders\" WHERE ${valid(engine)}")[0] as int) == 2763
        2765 - 2 == 2763

        where:
        engine << ENGINES
    }

    def "[duckdb] valid-first: DuckDB has no IS JSON"() {
        expect:
        refusal(sqlFor("duckdb"), 'SELECT COUNT(*) FROM "WebOrders" WHERE "Payload" IS JSON') != null
    }

    def "[postgres] valid-first: PostgreSQL 16 has no json_valid"() {
        expect:
        refusal(sqlFor("postgres"), 'SELECT COUNT(*) FROM "WebOrders" WHERE json_valid("Payload")') != null
    }

    // --- 4. THE COUNTRIES -------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-countries: 21 rows, Germany 324 first, Finland 275 fourth, no country 145; 2763 in all"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("countries", engine))) == norm(COUNTRIES)
        COUNTRIES.size() == 21
        COUNTRIES.collect { it[1] as int }.sum() == 2763

        where:
        engine << ENGINES
    }

    // --- 5. A MISSING KEY AND A JSON NULL ---------------------------------------------------------------------------

    @Unroll
    def "[#engine] missing-or-null: 111 payloads have no ship_to key, 145 no address; 145 - 111 = 34 send ship_to as null"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("missing-or-null", engine))) == norm([[111, 145]])
        145 - 111 == 34
        // the test in the SELECT list, as the script has it: with these two tests in a WHERE, DuckDB cast the broken payloads too
        (cellsOf(db, """SELECT SUM(CASE WHEN (p -> 'ship_to') IS NOT NULL AND (p ->> 'ship_to') IS NULL THEN 1 ELSE 0 END)
                        FROM (SELECT CAST("Payload" AS JSON) AS p FROM "WebOrders" WHERE ${valid(engine)}) AS w""")[0] as int) == 34

        where:
        engine << ENGINES
    }

    def "[duckdb] missing-or-null: without the brackets DuckDB applies IS NULL to 'ship_to' first and refuses the query"() {
        expect:
        refusal(sqlFor("duckdb"), '''SELECT CAST("Payload" AS JSON) -> 'ship_to' IS NULL FROM "WebOrders" WHERE "WebOrderID" = 1''')
                .contains("json_extract(JSON, BOOLEAN)")
    }

    // --- 6. THE ITEM LIST INTO ROWS ---------------------------------------------------------------------------------

    @Unroll
    def "[#engine] items-as-rows: web order 1's 5 items, one row each, every value text; P0057 at '19,96'"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("items-as-rows", engine))) == norm(ITEMS_1)

        where:
        engine << ENGINES
    }

    // --- 7. A PRICE SENT AS TEXT WITH A COMMA -----------------------------------------------------------------------

    def "[postgres] text-until-cast: CAST of '19,96' is refused: invalid input syntax for type numeric"() {
        expect:
        refusal(sqlFor("postgres"), script("amount-cast-fails", "postgres")).contains('invalid input syntax for type numeric: "19,96"')
    }

    def "[duckdb] text-until-cast: CAST of '19,96' is refused: could not convert string to DECIMAL(10,2)"() {
        expect:
        refusal(sqlFor("duckdb"), script("amount-cast-fails")).contains('Could not convert string "19,96" to DECIMAL(10,2)')
    }

    @Unroll
    def "[#engine] the-amount: REPLACE the comma and the amount is 2539.21, what Order Details holds for order 17"() {
        given:
        def db = sqlFor(engine)

        expect:
        plain(cellsOf(db, script("amount-replace", engine))[0]) == plain(2539.21)
        plain(cellsOf(db, script("order-17-in-order-details"))[0]) == plain(2539.21)

        where:
        engine << ENGINES
    }

    def "[duckdb] try-cast: TRY_CAST turns '19,96' into NULL and SUM skips it: 2359.57, 179.64 = 9 x 19.96 short"() {
        expect:
        plain(cellsOf(sqlFor("duckdb"), script("amount-try-cast"))[0]) == plain(2359.57)
        2539.21 - 2359.57 == 179.64
        9 * 19.96 == 179.64
    }

    def "[postgres] try-cast: PostgreSQL 16 has no TRY_CAST"() {
        expect:
        refusal(sqlFor("postgres"), script("amount-try-cast")) != null
    }

    // --- 8. AN EMPTY LIST DROPS ITS ORDER FROM A JOIN ---------------------------------------------------------------

    @Unroll
    def "[#engine] empty-lists: CROSS JOIN LATERAL keeps 2757 orders, LEFT JOIN LATERAL ... ON true keeps all 2763; 6 sent no items"() {
        given:
        def db = sqlFor(engine)

        expect:
        (cellsOf(db, script("empty-lists-dropped", engine))[0] as int) == 2757
        (cellsOf(db, script("empty-lists-kept", engine))[0] as int) == 2763
        2763 - 2757 == 6

        where:
        engine << ENGINES
    }

    // --- 9. FINANCE'S CHECK ----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-check: 2757 orders sent 6898 lines and Order Details has all 6898, same product, quantity and price"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("the-check", engine))) == norm([[2757, 6898, 6898]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-eight: the other 8 by name, 6 with no items and 2 not valid JSON; 2757 + 8 = 2765"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("the-eight", engine))) == norm(THE_EIGHT)
        THE_EIGHT.count { it[2] == "no items" } == 6
        THE_EIGHT.count { it[2] == "not valid JSON" } == 2
        2757 + THE_EIGHT.size() == 2765

        where:
        engine << ENGINES
    }

    // --- 10. ROWS BACK INTO JSON -----------------------------------------------------------------------------------

    def "[duckdb] build-json: order 5001's two lines as a JSON list, product 8 x 12 and 24 x 24; its payload (web order 917) sent none"() {
        given:
        def db = sqlFor("duckdb")

        expect:
        plain(cellsOf(db, script("one-order-as-json"))[0]) == '[{"ProductID":8,"Quantity":12},{"ProductID":24,"Quantity":24}]'
        norm(rowsOf(db, 'SELECT "ProductID", "Quantity" FROM "Order Details" WHERE "OrderID" = 5001 ORDER BY "ProductID"')) == norm([[8, 12], [24, 24]])
        norm(rowsOf(db, '''SELECT "WebOrderID", json_array_length(CAST("Payload" AS JSON) -> 'items') FROM "WebOrders"
                           WHERE "OrderID" = 5001''')) == norm([[917, 0]])
    }

    def "[postgres] build-json: json_agg gives the same list, written with spaces"() {
        expect:
        plain(cellsOf(sqlFor("postgres"), script("one-order-as-json", "postgres"))[0]) ==
                '[{"ProductID" : 8, "Quantity" : 12}, {"ProductID" : 24, "Quantity" : 24}]'
    }

    // --- 11. THE TRAILER --------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: \"Finland\" and Finland; the count stops on a cut-off payload, json_valid finds 547 and 2180; 5 items, 5 rows; 6898 lines sent, 6898 found"() {
        given:
        def db = sqlFor(engine)

        expect:
        plain(cellsOf(db, script("arrow-keeps-json"))[0]) == '"Finland"'
        plain(cellsOf(db, script("double-arrow-gives-text"))[0]) == "Finland"
        refusal(db, script("finland-every-payload")) != null
        norm(rowsOf(db, script("broken-payloads", engine))).collect { it[0] } == norm([[547], [2180]]).collect { it[0] }
        norm(rowsOf(db, script("items-as-rows", engine))) == norm(ITEMS_1)
        norm(rowsOf(db, script("the-check", engine))).collect { it[1..2] } == norm([[6898, 6898]])

        where:
        engine << ENGINES
    }

    // --- 12. EACH ENGINE REFUSES THE OTHER'S FORM --------------------------------------------------------------------

    def "the twins: every x-postgresql.sql has its x.sql; DuckDB refuses the PostgreSQL form and PostgreSQL the DuckDB form"() {
        given:
        def twins = new File(DIR).listFiles().findAll { it.name.endsWith("-postgresql.sql") }.collect { it.name - "-postgresql.sql" }.sort()

        expect:
        twins == ["amount-cast-fails", "amount-replace", "broken-payloads", "countries", "empty-lists-dropped", "empty-lists-kept",
                  "items-as-rows", "missing-or-null", "one-order-as-json", "the-check", "the-eight"]
        twins.every { new File(DIR + it + ".sql").exists() }
        twins.findAll { refusal(sqlFor("duckdb"), script(it, "postgres")) == null } == []
        // amount-cast-fails fails on both engines by design (the comma); there the refusal must be the function, not the price
        twins.findAll { it != "amount-cast-fails" && refusal(sqlFor("postgres"), script(it)) == null } == []
        refusal(sqlFor("postgres"), script("amount-cast-fails")).contains("json")
    }

    // --- DATA -------------------------------------------------------------------------------------------------------

    private static final String PAYLOAD_1 = '{"order_ref": "WEB-17", "customer": "GOLDE", "placed_at": "2020-01-04T08:20", ' +
            '"ship_to": {"city": "Tampere", "country": "Finland"}, "items": [' +
            '{"sku": "P0054", "qty": 8, "unit_price": 57.99, "discount": 0.15}, ' +
            '{"sku": "P0057", "qty": 9, "unit_price": "19,96", "discount": 0}, ' +
            '{"sku": "P0028", "qty": 80, "unit_price": 9.46, "discount": 0.15}, ' +
            '{"sku": "P0047", "qty": 5, "unit_price": 24.77, "discount": 0.05}, ' +
            '{"sku": "P0071", "qty": 28, "unit_price": 36.25, "discount": 0.05}]}'

    private static final List<List> COUNTRIES = [
            ["Germany", 324], ["USA", 318], ["Spain", 315], ["Finland", 275], ["Brazil", 254], ["Belgium", 235],
            ["Norway", 180], [null, 145], ["Mexico", 121], ["France", 108], ["Canada", 87], ["Argentina", 82],
            ["Sweden", 74], ["Poland", 65], ["Ireland", 45], ["Italy", 43], ["Portugal", 32], ["Netherlands", 23],
            ["Denmark", 18], ["Austria", 11], ["Switzerland", 8]]

    private static final List<List> ITEMS_1 = [
            ["P0054", "8", "57.99"], ["P0057", "9", "19,96"], ["P0028", "80", "9.46"], ["P0047", "5", "24.77"], ["P0071", "28", "36.25"]]

    private static final List<List> THE_EIGHT = [
            [126, 1211, "no items"], [547, 3652, "not valid JSON"], [917, 5001, "no items"], [1446, 6601, "no items"],
            [1475, 6683, "no items"], [1824, 7700, "no items"], [2052, 8202, "no items"], [2180, 8535, "not valid JSON"]]

    // --- HELPERS ----------------------------------------------------------------------------------------------------

    private static final String DIR = "../courses/learnsql/series3-advanced/05-json-in-sql/scripts/"

    /** The script as the engine runs it: PostgreSQL takes x-postgresql.sql when the script has that twin. */
    private static String script(String name, String engine = "duckdb") {
        def twin = new File(DIR + name + "-postgresql.sql")
        (engine == "postgres" && twin.exists() ? twin : new File(DIR + name + ".sql")).text
    }

    /** The filter that keeps the valid payloads, in the engine's own words. */
    private static String valid(String engine) { engine == "postgres" ? '"Payload" IS JSON' : 'json_valid("Payload")' }

    /** The engine's error message when it refuses the query, null when it runs it. */
    private static String refusal(Sql db, String q) {
        try { db.rows(q); null } catch (SQLException e) { e.message }
    }

    /** The first row's cells, by position. */
    private static List cellsOf(Sql sql, String q) {
        List out = null
        sql.eachRow(q) { r -> if (out == null) out = (1..r.getMetaData().columnCount).collect { i -> r.getObject(i) } }
        out
    }

    /** Every row's cells, by position. */
    private static List rowsOf(Sql sql, String q) {
        List out = []
        sql.eachRow(q) { r -> out << (1..r.getMetaData().columnCount).collect { i -> r.getObject(i) } }
        out
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** Numbers by value (DuckDB's BIGINT count and PostgreSQL's NUMERIC sum compare as numbers), anything else
     *  (PostgreSQL's json, DuckDB's JSON) by its text. */
    private static Object plain(Object v) {
        if (v == null) return null
        if (v instanceof Number) return new BigDecimal(v.toString()).stripTrailingZeros()
        v.toString()
    }
}
