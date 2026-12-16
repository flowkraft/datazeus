package datazeus.learnsql.series2._48

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _48
 * "UNION, INTERSECT, EXCEPT — Stacking and Reconciling Result Sets".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer and the koans put in front of a learner is asserted here. The lesson's scripts, and the
 * sections that run them:
 *
 *    customers-and-suppliers-union-all, union-different-column-counts-fails,
 *    union-columns-swapped                                                      §1 UNION ALL and its rules
 *    countries-union-all-count, countries-union-count, countries-intersect       §2 UNION vs UNION ALL, INTERSECT
 *    sales-2024-category-quarter-union-all-report                                §3 a report stacked from three GROUP BYs
 *    lost-orders-outage-count, lost-orders-intersect-confirmations,
 *    confirmed-orders-value, unconfirmed-orders-value                            §4 the case: our list and the courier's
 *    confirmation-files-union-all-count, confirmation-files-union-count,
 *    confirmations-except-lost-orders                                            §5 the file that came twice, the 8 not among the 177 lost
 *
 * §6 asserts the lesson's notes (the refusals, INTERSECT ALL and EXCEPT ALL, the FULL OUTER JOIN and NOT
 * EXISTS that agree, the JOIN that counts 181, NULL meeting NULL), §7 the trailer's numbers, §8 the data
 * facts the lesson and the KOANS' comments lean on, and §9 walks the koans file itself, as written, on
 * both engines, in order — the predictions with their answers, the choice with its letter (and the two
 * wrong queries proven wrong) — plus, on DuckDB, the comparison exactly as KoanBase makes it.
 *
 * ── THE PROMISES THIS LESSON KEEPS ARE ASSERTED AGAINST THE LESSONS THAT MADE THEM ─────────────────
 * Series 2 · 45 closed on Leo's wish, two lists that should agree and the rows in one but not the other:
 * §4 and §5 are it. Series 2 · 25 named the lost orders (Shipped, no ship date) and promised Speedy
 * Express's delivery confirmations against them: §4 checks the list is 2·25's (178 in all, 177 in the
 * outage window, the 178th placed after it) and the confirmations are Speedy Express's. The thread's 48
 * step: 164 confirmed by the courier's own word, 13 with no word at all, 164 + 13 = 177.
 *
 * ── NOTHING HERE CREATES ANYTHING ──────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class SetOperationsSpec extends NorthwindCoGateSpec {

    // --- 1. UNION ALL AND ITS RULES -----------------------------------------------------------------------------

    @Unroll
    def "[#engine] stack: customers and suppliers in one list, 140 rows; rows 11 to 13 are Belgium's, Meadow Dairy the supplier"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("customers-and-suppliers-union-all")).collect { [it.CompanyName, it.Country, it.Kind] }

        expect:
        rows.size() == 140
        rows.findAll { it[2] == "Customer" }.size() == 120
        rows.findAll { it[2] == "Supplier" }.size() == 20
        rows[10..12] == [["Alpine Fine Foods", "Belgium", "Customer"], ["Golden Foods", "Belgium", "Customer"], ["Meadow Dairy", "Belgium", "Supplier"]]

        and: "UNION gives the same 140: no customer and supplier share a name and a country"
        (db.firstRow('''SELECT COUNT(*) AS n FROM (SELECT "CompanyName", "Country" FROM "Customers"
                                                   UNION SELECT "CompanyName", "Country" FROM "Suppliers") t''').n as int) == 140

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] count-error: three columns, then two — refused; PostgreSQL 42601 at position 89"() {
        given:
        def r = refusal(engine, script("union-different-column-counts-fails"))

        expect:
        r != null
        engine == "postgres" ? (r.state == "42601" && r.message == "each UNION query must have the same number of columns" && r.position == 89)
                             : r.message.contains("Set operations can only apply to expressions with the same number of result columns")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] swapped: the suppliers' columns in the other order run with no error — Belgium under CompanyName, Meadow Dairy a country"() {
        given:
        def rows = sqlFor(engine).rows(script("union-columns-swapped")).collect { [it.CompanyName, it.Country, it.Kind] }

        expect:
        rows.size() == 140
        rows.take(2) == [["Belgium", "Meadow Dairy", "Supplier"], ["Brazil", "Baltic Producers", "Supplier"]]

        where:
        engine << ENGINES
    }

    // --- 2. UNION VS UNION ALL, INTERSECT -----------------------------------------------------------------------

    @Unroll
    def "[#engine] union-vs-all: the countries of both lists, 140 rows with UNION ALL, 21 countries with UNION"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow(script("countries-union-all-count")).Rows as int) == 140
        (db.firstRow(script("countries-union-count")).Rows as int) == 21

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] countries-both: INTERSECT, 14 countries with customers and suppliers; the first three Belgium, Brazil, Denmark"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("countries-intersect")).collect { it.Country }

        expect:
        rows.size() == 14
        rows.take(3) == ["Belgium", "Brazil", "Denmark"]

        and: "every supplier's country has a customer too, so the 21 are the customers' own"
        (db.firstRow('''SELECT COUNT(*) AS n FROM (SELECT "Country" FROM "Suppliers" EXCEPT SELECT "Country" FROM "Customers") t''').n as int) == 0

        and: "the slide's picture (owner 2026-12-16: the query left, a diagram of the two lists right): 21 customer countries, 14 supplier countries, the 14 shared and the 7 customer-only ones by name"
        rows == ["Belgium", "Brazil", "Denmark", "France", "Germany", "Ireland", "Italy",
                 "Mexico", "Norway", "Poland", "Portugal", "Sweden", "Switzerland", "USA"]
        (db.firstRow('SELECT COUNT(DISTINCT "Country") AS n FROM "Customers"').n as int) == 21
        (db.firstRow('SELECT COUNT(DISTINCT "Country") AS n FROM "Suppliers"').n as int) == 14
        db.rows('SELECT "Country" FROM "Customers" EXCEPT SELECT "Country" FROM "Suppliers" ORDER BY "Country"').collect { it.Country } ==
            ["Argentina", "Austria", "Canada", "Finland", "Netherlands", "Spain", "United Kingdom"]

        where:
        engine << ENGINES
    }

    // --- 3. A REPORT, STACKED -----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] three-group-bys: 41 rows; Seafood's quarters and its total, the grand total 3628572.55 (the subqueries lesson's)"() {
        given:
        def db = sqlFor(engine)
        def rows = db.rows(script("sales-2024-category-quarter-union-all-report")).collect { r ->
            def v = r.values().toList()
            [v[0], v[1] == null ? null : v[1] as int, dec(v[2])]
        }

        expect:
        rows.size() == 41
        (db.firstRow('''SELECT COUNT(*) AS n FROM "Categories"''').n as int) == 8
        rows.findAll { it[0] == "Seafood" } == [["Seafood", 1, 116233.31G], ["Seafood", 2, 107722.79G], ["Seafood", 3, 98366.47G],
                                                 ["Seafood", 4, 157717.34G], ["Seafood", null, 480039.91G]]
        rows.drop(38) == [["Seafood", 4, 157717.34G], ["Seafood", null, 480039.91G], [null, null, 3628572.55G]]

        and: "the grand total is 2024's sales, to the cent"
        dec(db.firstRow('''SELECT ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS t
                            FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                            WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01' ''').t) == 3628572.55G

        and: "the case's why (the-case, Leo): in 2024 orders grew, but invoicing fell; about 3.6 million ordered, only about 3.2 million invoiced"
        dec(db.firstRow('''SELECT ROUND(SUM("Amount"), 2) AS t FROM "Invoices"
                            WHERE "InvoiceDate" >= DATE '2024-01-01' AND "InvoiceDate" < DATE '2025-01-01' ''').t) == 3190372.69G
        dec(db.firstRow('''SELECT ROUND(SUM("Amount"), 2) AS t FROM "Invoices"
                            WHERE "InvoiceDate" >= DATE '2023-01-01' AND "InvoiceDate" < DATE '2024-01-01' ''').t) > 3190372.69G
        dec(db.firstRow('''SELECT ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS t
                            FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                            WHERE o."OrderDate" >= DATE '2023-01-01' AND o."OrderDate" < DATE '2024-01-01' ''').t) < 3628572.55G

        where:
        engine << ENGINES
    }

    // --- 4. THE CASE: OUR LIST, AND THE COURIER'S ---------------------------------------------------------------

    @Unroll
    def "[#engine] the-case: 177 lost orders from 49 customers; the 178th is 9449, placed 2024-10-29, with no confirmation (2·25 kept)"() {
        given:
        def db = sqlFor(engine)
        def ours = db.firstRow(script("lost-orders-outage-count"))
        def o9449 = db.firstRow('''SELECT o."OrderDate" AS d, o."Status" AS s, o."ShippedDate" AS sd,
                                          (SELECT COUNT(*) FROM "CourierConfirmations" c WHERE c."OrderID" = o."OrderID") AS n
                                   FROM "Orders" o WHERE o."OrderID" = 9449''')

        expect:
        [ours.Orders as int, ours.Customers as int] == [177, 49]
        (db.firstRow('''SELECT COUNT(*) AS n FROM "Orders" WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
                         AND "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01' ''').n as int) == 178
        [day(o9449.d), o9449.s, o9449.sd, o9449.n as int] == ["2024-10-29", "Shipped", null, 0]
        db.firstRow('''SELECT MIN("OrderDate") AS a, MAX("OrderDate") AS b FROM "Orders"
                       WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
                         AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31' ''')
                .with { [it.a.toString().take(10), it.b.toString().take(10)] } == ["2024-03-05", "2024-08-30"]

        and: "the courier's file is Speedy Express's: 189 rows for 172 orders, every one a delivery date"
        db.firstRow('''SELECT MIN(c."ShipperID") AS a, MAX(c."ShipperID") AS b, COUNT(*) AS n, COUNT(DISTINCT c."OrderID") AS o,
                              COUNT(c."DeliveredDate") AS dd FROM "CourierConfirmations" c''')
                .with { [it.a as int, it.b as int, it.n as int, it.o as int, it.dd as int] } == [1, 1, 189, 172, 189]
        db.firstRow('''SELECT "CompanyName" AS n FROM "Shippers" WHERE "ShipperID" = 1''').n == "Speedy Express"

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] intersect: our 177 INTERSECT the courier's order IDs, 164 rows; the first three 8000, 8006, 8011"() {
        given:
        def rows = sqlFor(engine).rows(script("lost-orders-intersect-confirmations")).collect { it.OrderID as int }

        expect:
        rows.size() == 164
        rows.take(3) == [8000, 8006, 8011]
        rows == rows.toUnique()

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] intersect-value and except: 164 worth 242383.04, 13 worth 14511.63; 164 + 13 = 177"() {
        given:
        def db = sqlFor(engine)
        def confirmed = db.firstRow(script("confirmed-orders-value"))
        def unconfirmed = db.firstRow(script("unconfirmed-orders-value"))
        def all = db.firstRow('''SELECT ROUND(SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")), 2) AS v
                                 FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
                                 WHERE o."Status" = 'Shipped' AND o."ShippedDate" IS NULL
                                   AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31' ''')

        expect:
        [confirmed.Orders as int, dec(confirmed.Value)] == [164, 242383.04G]
        [unconfirmed.Orders as int, dec(unconfirmed.Value)] == [13, 14511.63G]
        (confirmed.Orders as int) + (unconfirmed.Orders as int) == 177

        and: "the two values add up to the 177's, and the brief's 242,383.13 is not the figure"
        dec(all.v) == 256894.67G
        dec(confirmed.Value) + dec(unconfirmed.Value) == 256894.67G
        dec(confirmed.Value) != 242383.13G

        and: "the 13, first and last: 8022 of 2024-03-08 and 8863"
        db.rows('''SELECT "OrderID" AS id FROM "Orders" WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
                     AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31'
                   EXCEPT SELECT "OrderID" FROM "CourierConfirmations" ORDER BY 1''').collect { it.id as int }
                .with { [it.size(), it.first(), it.last()] } == [13, 8022, 8863]

        where:
        engine << ENGINES
    }

    // --- 5. THE FILE THAT CAME TWICE, AND THEIRS ONLY -----------------------------------------------------------

    @Unroll
    def "[#engine] resend: 16 December 172 rows, the re-send of 18 December 17 rows for 14 of the same orders; UNION ALL 189, UNION 172"() {
        given:
        def db = sqlFor(engine)
        def files = db.rows('''SELECT "ReceivedDate" AS r, COUNT(*) AS n, COUNT(DISTINCT "OrderID") AS o
                               FROM "CourierConfirmations" GROUP BY 1 ORDER BY 1''').collect { [day(it.r), it.n as int, it.o as int] }

        expect:
        files == [["2024-12-16", 172, 172], ["2024-12-18", 17, 14]]
        (db.firstRow('''SELECT COUNT(DISTINCT "OrderID") AS n FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-18'
                          AND "OrderID" IN (SELECT "OrderID" FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-16')''').n as int) == 14
        db.rows('''SELECT "OrderID" AS id FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-18'
                   GROUP BY 1 HAVING COUNT(*) > 1 ORDER BY 1''').collect { it.id as int } == [8753, 8862, 9024]
        (db.firstRow(script("confirmation-files-union-all-count")).Rows as int) == 189
        (db.firstRow(script("confirmation-files-union-count")).Orders as int) == 172

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] theirs-only: the courier's orders EXCEPT our 177, 8 — every one already shipped with a date"() {
        given:
        def rows = sqlFor(engine).rows(script("confirmations-except-lost-orders")).collect { [it.OrderID as int, day(it.OrderDate), day(it.ShippedDate)] }

        expect:
        rows.size() == 8
        rows.take(3) == [[8012, "2024-03-07", "2024-03-09"], [8273, "2024-04-17", "2024-04-20"], [8355, "2024-04-29", "2024-05-05"]]
        rows.every { it[2] != null }
        rows.collect { it[0] } == [8012, 8273, 8355, 8500, 8527, 8620, 8855, 8887]

        where:
        engine << ENGINES
    }

    // --- 6. THE LESSON'S NOTES ----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] notes: text over an integer — DuckDB casts, PostgreSQL refuses (42804); an ORDER BY inside a branch is a syntax error"() {
        given:
        def db = sqlFor(engine)
        def mixed = '''SELECT "CompanyName", "Country" FROM "Customers"
                       UNION ALL
                       SELECT "CompanyName", "SupplierID" FROM "Suppliers"'''
        def inside = refusal(engine, '''SELECT "CompanyName" FROM "Customers" ORDER BY "CompanyName"
                                        UNION ALL
                                        SELECT "CompanyName" FROM "Suppliers"''')

        expect:
        engine == "postgres" ? refusal(engine, mixed).with { it.state == "42804" && it.message == "UNION types character varying and integer cannot be matched" }
                             : db.rows(mixed).size() == 140
        inside != null
        inside.message.contains('syntax error at or near "UNION"')

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] notes: INTERSECT ALL 164, EXCEPT ALL 25; FULL OUTER JOIN 164 / 13 / 8 and NOT EXISTS 13 agree; a JOIN counts 181"() {
        given:
        def db = sqlFor(engine)
        def lost = '''SELECT "OrderID" FROM "Orders" WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
                        AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31' '''
        def count = { String q -> db.firstRow("SELECT COUNT(*) AS n FROM (${q}) t".toString()).n as int }

        expect:
        count("""SELECT "OrderID" FROM "CourierConfirmations" INTERSECT ALL ${lost}""") == 164
        count("""SELECT "OrderID" FROM "CourierConfirmations" EXCEPT ALL ${lost}""") == 25
        count("""SELECT "OrderID" FROM "CourierConfirmations" INTERSECT ${lost}""") == 164
        db.rows("""WITH lost AS (${lost}), courier AS (SELECT DISTINCT "OrderID" FROM "CourierConfirmations")
                   SELECT CASE WHEN c."OrderID" IS NULL THEN 'lost, no word' WHEN l."OrderID" IS NULL THEN 'confirmed, not lost' ELSE 'lost, confirmed' END AS w,
                          COUNT(*) AS n
                   FROM lost l FULL OUTER JOIN courier c ON c."OrderID" = l."OrderID" GROUP BY 1 ORDER BY 2 DESC""".toString())
                .collect { [it.w, it.n as int] } == [["lost, confirmed", 164], ["lost, no word", 13], ["confirmed, not lost", 8]]
        (db.firstRow('''SELECT COUNT(*) AS n FROM "Orders" o WHERE o."Status" = 'Shipped' AND o."ShippedDate" IS NULL
                          AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31'
                          AND NOT EXISTS (SELECT 1 FROM "CourierConfirmations" c WHERE c."OrderID" = o."OrderID")''').n as int) == 13
        (db.firstRow('''SELECT COUNT(*) AS n FROM "Orders" o JOIN "CourierConfirmations" c ON c."OrderID" = o."OrderID"
                        WHERE o."Status" = 'Shipped' AND o."ShippedDate" IS NULL
                          AND o."OrderDate" >= DATE '2024-03-04' AND o."OrderDate" < DATE '2024-08-31' ''').n as int) == 181

        and: "two rows per order on (ID, received date) 186, on (ID, delivered date) 172: a re-send carries the same delivery"
        count('''SELECT "OrderID", "ReceivedDate" FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-16'
                 UNION SELECT "OrderID", "ReceivedDate" FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-18' ''') == 186
        count('''SELECT "OrderID", "DeliveredDate" FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-16'
                 UNION SELECT "OrderID", "DeliveredDate" FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-18' ''') == 172

        and: "the 164 were delivered 3 to 10 days after they were ordered"
        db.firstRow("""WITH confirmed AS (${lost} INTERSECT SELECT "OrderID" FROM "CourierConfirmations")
                       SELECT MIN(c."DeliveredDate" - CAST(o."OrderDate" AS DATE)) AS a, MAX(c."DeliveredDate" - CAST(o."OrderDate" AS DATE)) AS b
                       FROM confirmed x JOIN "Orders" o ON o."OrderID" = x."OrderID"
                       JOIN "CourierConfirmations" c ON c."OrderID" = x."OrderID" """.toString()).with { [it.a as int, it.b as int] } == [3, 10]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] notes: in a set operation NULL meets NULL — UNION of two NULLs is one row, INTERSECT of two NULLs is one row"() {
        given:
        def db = sqlFor(engine)

        expect:
        (db.firstRow('''SELECT COUNT(*) AS n FROM (SELECT NULL AS x UNION SELECT NULL) t''').n as int) == 1
        (db.firstRow('''SELECT COUNT(*) AS n FROM (SELECT CAST(NULL AS INTEGER) AS x INTERSECT SELECT CAST(NULL AS INTEGER)) t''').n as int) == 1

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: the CAST runs on both (140 rows, suppliers' IDs as text: 1, 10, 11); FULL OUTER JOIN 164 / 13 / 8; NOT EXISTS gives EXCEPT's 13"() {
        given:
        def db = sqlFor(engine)
        def cast = db.rows(script("customer-and-supplier-ids-cast"))
        def uncast = script("customer-and-supplier-ids-cast").replace('CAST("SupplierID" AS VARCHAR)', '"SupplierID"')
        def outer = db.rows(script("lost-orders-full-outer-join")).collect { [it.State, it.Orders as int] }
        def notExists = db.rows(script("lost-orders-not-exists"))
        def except = db.rows('''SELECT "OrderID" FROM "Orders"
                                WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
                                  AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31'
                                EXCEPT
                                SELECT "OrderID" FROM "CourierConfirmations"
                                ORDER BY 1''').collect { it.OrderID as int }

        expect: "the CAST: 140 rows on both engines, the suppliers first, their IDs sorted as text"
        cast.size() == 140
        cast.take(3).collect { [it.ID as String, it.CompanyName, it.Kind] } ==
                [["1", "Juniper Orchards", "Supplier"], ["10", "Dune Orchards", "Supplier"], ["11", "Kestrel Producers", "Supplier"]]
        cast.findAll { it.Kind == "Supplier" }.size() == 20
        uncast != script("customer-and-supplier-ids-cast")
        engine == "postgres" ? refusal(engine, uncast).with { it.state == "42804" && it.message == "UNION types character varying and integer cannot be matched" }
                             : db.rows(uncast).size() == 140

        and: "S1·40's way: one pass, all three counts"
        outer == [["lost, confirmed", 164], ["lost, no word", 13], ["confirmed, not lost", 8]]

        and: "NOT EXISTS: the same 13 orders as EXCEPT, the first three 8022 YARR4, 8124 YARR4, 8152 OLIVE"
        notExists.collect { it.OrderID as int } == except
        except.size() == 13
        notExists.take(3).collect { [it.OrderID as int, day(it.OrderDate), it.CustomerID] } ==
                [[8022, "2024-03-08", "YARR4"], [8124, "2024-03-23", "YARR4"], [8152, "2024-03-27", "OLIVE"]]

        where:
        engine << ENGINES
    }

    // --- 7. THE TRAILER -----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: the 177 lost and the courier's 172 orders; the file came twice, 189 rows, 172 orders; 164 in both, 13 with no word"() {
        // learnsql-series2-48-set-operations/intro.tsx draws these numbers (CaseBeat, TwiceBeat, OverlapBeat).
        given:
        def db = sqlFor(engine)
        def n = { String q -> db.firstRow(q).values().toList()[0] as int }

        expect:
        (db.firstRow(script("lost-orders-outage-count")).Orders as int) == 177
        n('''SELECT COUNT(DISTINCT "OrderID") FROM "CourierConfirmations"''') == 172
        db.rows(script("lost-orders-intersect-confirmations")).size() == 164
        (db.firstRow(script("unconfirmed-orders-value")).Orders as int) == 13
        n('''SELECT COUNT(*) FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-16' ''') == 172
        n('''SELECT COUNT(*) FROM "CourierConfirmations" WHERE "ReceivedDate" = DATE '2024-12-18' ''') == 17
        (db.firstRow(script("confirmation-files-union-all-count")).Rows as int) == 189
        (db.firstRow(script("confirmation-files-union-count")).Orders as int) == 172

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short: our 177 and the courier's 172 orders; UNION 185, INTERSECT 164, EXCEPT 13, swapped EXCEPT 8"() {
        // The Short (redesigned 2026-12-15, owner: "the animation has nothing to do with UNION SQL SETS INTERESECT
        // ETC"): the two lists as two circles, each word lighting the rows it returns.
        given:
        def db = sqlFor(engine)
        def ours = '''SELECT "OrderID" FROM "Orders" WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
                        AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31' '''
        def courier = '''SELECT "OrderID" FROM "CourierConfirmations" '''
        def count = { String q -> db.firstRow("SELECT COUNT(*) AS n FROM (${q}) t".toString()).n as int }

        expect: "the two circles: our 177 orders, the courier's 172"
        count(ours) == 177
        count('''SELECT DISTINCT "OrderID" FROM "CourierConfirmations" ''') == 172

        and: "each word and the rows it returns: 13 + 164 + 8 = 185"
        count("${ours} UNION ${courier}") == 185
        count("${ours} INTERSECT ${courier}") == 164
        count("${ours} EXCEPT ${courier}") == 13
        count("${courier} EXCEPT ${ours}") == 8

        where:
        engine << ENGINES
    }

    // --- 8. THE DATA FACTS, AND WHAT THE KOANS STAND ON ---------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Customers': 120, 'Employees': 29, 'Products': 80, 'Categories': 8, 'Suppliers': 20, 'Shippers': 4,
         'PriceChanges': 255, 'StockMovements': 29264, 'Territories': 30, 'EmployeeTerritories': 45, 'CourierConfirmations': 189].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> db.firstRow(q).values().toList()[0] }

        expect: "the schema notes: Maya Bauer (1) reports to nobody; every employee's Region is NULL; 7,423 orders have no ShipRegion"
        db.firstRow('''SELECT "FirstName" AS f, "LastName" AS l, "ReportsTo" AS r FROM "Employees" WHERE "EmployeeID" = 1''')
                .with { [it.f, it.l, it.r] } == ["Maya", "Bauer", null]
        (one('''SELECT COUNT(*) FROM "Employees" WHERE "ReportsTo" IS NULL''') as int) == 1
        (one('''SELECT COUNT("Region") FROM "Employees"''') as int) == 0
        (one('''SELECT COUNT(*) - COUNT("ShipRegion") FROM "Orders"''') as int) == 7423
        db.rows('''SELECT "CategoryID" AS c, count(*) AS n FROM "Products" GROUP BY "CategoryID"''').every { (it.n as int) == 10 }

        and: "koans 2 and 5: 306 returns of 68 products, 200 adjustments of 75; 63 both, 80 either"
        db.rows('''SELECT "MovementType" AS t, COUNT(*) AS n, COUNT(DISTINCT "ProductID") AS p FROM "StockMovements"
                   WHERE "MovementType" IN ('Return', 'Adjustment') GROUP BY 1 ORDER BY 1''')
                .collect { [it.t, it.n as int, it.p as int] } == [["Adjustment", 200, 75], ["Return", 306, 68]]
        (one('''SELECT COUNT(*) FROM (SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Return'
                INTERSECT SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Adjustment') t''') as int) == 63

        and: "koan 3: of the drinks, Alpine Ale and Spiced Cola were never returned, Smoked Cider never adjusted"
        db.rows('''SELECT p."ProductName" AS n,
                          SUM(CASE WHEN m."MovementType" = 'Return' THEN 1 ELSE 0 END) AS r,
                          SUM(CASE WHEN m."MovementType" = 'Adjustment' THEN 1 ELSE 0 END) AS a
                   FROM "Products" p LEFT JOIN "StockMovements" m ON m."ProductID" = p."ProductID"
                   WHERE p."CategoryID" = 1 GROUP BY 1 ORDER BY 1''')
                .findAll { (it.r as int) == 0 || (it.a as int) == 0 }.collect { [it.n, (it.r as int) == 0, (it.a as int) == 0] } ==
                [["Alpine Ale", true, false], ["Smoked Cider", false, true], ["Spiced Cola", true, false]]

        and: "koan 7: 30 territories, the employees cover 21"
        (one('''SELECT COUNT(DISTINCT "TerritoryID") FROM "EmployeeTerritories"''') as int) == 21

        and: "koan 8: 2024's stock movements add up to -3,550"
        (one('''SELECT SUM("Quantity") FROM "StockMovements" WHERE "MovementDate" >= DATE '2024-01-01' AND "MovementDate" < DATE '2025-01-01' ''') as int) == -3550

        and: "koan 10: both products discontinued, last sold 2022-12-17 and 2023-03-15, one price change each in 2024"
        db.rows('''SELECT p."ProductName" AS n, p."Discontinued" AS d,
                          (SELECT MAX(m."MovementDate") FROM "StockMovements" m WHERE m."ProductID" = p."ProductID" AND m."MovementType" = 'Sale') AS s,
                          (SELECT COUNT(*) FROM "PriceChanges" c WHERE c."ProductID" = p."ProductID" AND c."ChangedDate" >= DATE '2024-01-01') AS c
                   FROM "Products" p WHERE p."ProductName" IN ('Alpine Sausages', 'Nordic Couscous') ORDER BY 1''')
                .collect { [it.n, it.d as boolean, day(it.s), it.c as int] } ==
                [["Alpine Sausages", true, "2022-12-17", 1], ["Nordic Couscous", true, "2023-03-15", 1]]

        and: "no two products share a name (so an EXCEPT on names gives the same rows as one on IDs)"
        (one('''SELECT COUNT(DISTINCT "ProductName") FROM "Products"''') as int) == 80

        where:
        engine << ENGINES
    }

    // --- 9. THE KOAN FILE ITSELF, WALKED AS WRITTEN ------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all ten koans, in order, return exactly what they claim"() {
        expect:
        walkKoans(engine, sqlFor(engine)) == []

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 7: only B returns the nine territories — A has EXCEPT the wrong way round, C keeps the 21 covered"() {
        given:
        def db = sqlFor(engine)
        def q = choices("choose: the territories nobody covers")

        expect:
        q.keySet() as List == ["A", "B", "C"]
        db.rows(q.A).size() == 0
        db.rows(q.C).size() == 21
        db.rows(q.B).collect { it.values().toList() } == expectedOf("choose: the territories nobody covers")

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
        def koans = loader.parseClass(koansSource(), "SetOperationsKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._48.SetOperationsKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: ten koans, its three names, three predictions, a choice, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "UNION ALL: one phone list, Maya Bauer's team and the shippers"
        titles[1] == "predict: UNION ALL against UNION"
        titles[2] == "INTERSECT: the drinks both returned and adjusted"
        titles.findAll { it.startsWith("predict:") } == [titles[1], titles[4], titles[8]]
        titles.findAll { it.startsWith("choose:") } == [titles[6]]
        checkSql(titles[9]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 100   Col : 20") and animFill (ANSWER s."CompanyName", s."Phone", 'Shipper') hard-code koan 1's blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[99] == '            SELECT ___'
        lines[99].indexOf("___") == 19
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/48-set-operations/scripts/${name}.sql").text
    }

    /** A date or a timestamp, as its day: both engines print it the same way. */
    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    /** Run a statement the engine should refuse; its SQLSTATE, message and (PostgreSQL) position, or null if it ran. */
    private Map refusal(String engine, String q) {
        try {
            sqlFor(engine).rows(q)
            return null
        } catch (java.sql.SQLException e) {
            def server = e.respondsTo("getServerErrorMessage") ? e.serverErrorMessage : null
            return [state: e.SQLState, message: server?.message ?: e.message, position: server?.position]
        }
    }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_48/SetOperationsKoans.groovy").text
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

    /** The queries a prediction koan runs for you, in order: firstCell('''…''') and rows('''…''')[0]. */
    private static List<String> givenQueries(String title) {
        (koanBody(title) =~ /(?s)(?:firstCell|rows)\('''(.*?)'''\)/).collect { it[1] }
    }

    /** The choice koan's finished queries, by letter. */
    private static Map<String, String> choices(String title) {
        def out = [:] as LinkedHashMap
        (koanBody(title) =~ /(?s)([A-Z]): '''(.*?)'''/).each { out[it[1]] = it[2] }
        out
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
     * Walk the ten koans in order, the way @Stepwise does. Returns the koans that did not return what
     * they claim (empty = all green). A prediction koan's given queries are run and their cells compared
     * with the answers; the choice runs the query its letter names; every other koan's blank is filled and
     * its result compared with shouldReturn's.
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        ANSWERS.each { title, answers ->
            if (title.startsWith("predict:")) {
                // every cell of every given query's first row, in order, by position
                def actual = givenQueries(title).collectMany { q -> cellsOf(sql, q) }.collect { it instanceof Number ? dec(it).toPlainString() : String.valueOf(it) }
                if (actual != answers) failures << "${title}: ${actual} vs ${answers}".toString()
                return
            }
            if (title.startsWith("choose:")) {
                String letter = answers[0].replace("'", "").trim().toUpperCase()
                def rows = sql.rows(choices(title)[letter]).collect { r -> r.values().toList() }
                if (rows != expectedOf(title)) failures << "${title}: ${letter} returned ${rows}".toString()
                return
            }
            String filled = fill(checkSql(title), answers)
            def expected = expectedOf(title)
            def got = engine == "duckdb" ? sql.rows(filled).collect { r -> r.values().toList() } : rowsOf(sql, filled)
            if (engine == "duckdb" && got != expected) failures << "${title} [KoanBase ==]: ${got} vs ${expected}".toString()
            if (norm(got) != norm(expected)) failures << "${title}: ${norm(got)} vs ${norm(expected)}".toString()
        }
        failures
    }

    /** The first row's cells, by position (a row map would merge two columns of the same name). */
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

    /** The expected value shouldReturn declares: a row list (followed by the SQL, or by the choice's queries[picked]). */
    private static Object expectedOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(\s*(\[.*?\])\s*,\s*(?:'''|queries\[picked\])/)
        assert m.find(): "koan '${title}' declares no expected value"
        Eval.me(m.group(1))
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s248-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "UNION ALL: one phone list, Maya Bauer's team and the shippers"      : ['s."CompanyName", s."Phone", \'Shipper\''],
            "predict: UNION ALL against UNION"                                    : ["506", "80"],
            "INTERSECT: the drinks both returned and adjusted"                    : ['INTERSECT'],
            "EXCEPT: the products never adjusted"                                 : ['SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = \'Adjustment\''],
            "predict: EXCEPT, both ways round"                                    : ["5", "12"],
            "the same rows with NOT EXISTS: the products never returned"          : ['m."ProductID" = p."ProductID"'],
            "choose: the territories nobody covers"                               : ["'B'"],
            "a stacked report: 2024's stock movements, per type and in all"       : ['NULL'],
            "predict: NULL meets NULL"                                            : ["1", "0"],
            "write the whole thing: price changed in 2024, not sold in 2024"      : ['''WITH changed_not_sold AS (
              SELECT "ProductID" FROM "PriceChanges"
              WHERE "ChangedDate" >= DATE '2024-01-01' AND "ChangedDate" < DATE '2025-01-01'
              EXCEPT
              SELECT "ProductID" FROM "StockMovements"
              WHERE "MovementType" = 'Sale' AND "MovementDate" >= DATE '2024-01-01' AND "MovementDate" < DATE '2025-01-01'
            )
            SELECT p."ProductName"
            FROM changed_not_sold c
            JOIN "Products" p ON p."ProductID" = c."ProductID"
            ORDER BY p."ProductName"'''],
    ]

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
