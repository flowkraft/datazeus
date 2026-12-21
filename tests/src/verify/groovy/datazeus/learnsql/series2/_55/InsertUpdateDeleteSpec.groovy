package datazeus.learnsql.series2._55

import datazeus.support.NorthwindCoGateSpec
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _55
 * "INSERT, UPDATE, DELETE & Transactions — Change the Data, Safely".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer and the koans put in front of a learner is asserted here. The lesson's scripts, and the
 * sections that run them:
 *
 *    lost-orders-intersect-confirmations                          §1 the ask: 2·48's 164, its own script
 *    confirmations-delete-one-order-rolled-back                   §2 a way back first: 187, then 189
 *    undated-orders-with-confirmations, -one-confirmation-each    §3 the WHERE as a SELECT: 181 rows, 164 orders
 *    ship-dates-update-without-guard, ship-dates-update           §4 the guard: 172 and eight good dates moved; 164
 *    invoices-insert-select, invoices-and-undated-count           §5 164 invoices, and the count to check
 *    unbilled-view-and-snapshot-count, rollback-and-count         §6 2·22's view and snapshot, then ROLLBACK
 *    confirmations-delete-extra-copies                            §7 2·35's extra copies deleted, rolled back
 *    confirmations-copy-truncate-commit                           §8 COMMIT, on a copy
 *
 * §9 asserts the trailer's numbers, §10 the data facts the lesson and the KOANS' comments lean on, and
 * §11 walks the koans file itself, as written, on both engines, in order — the predictions with their
 * answers, every write koan inside a transaction rolled back — plus the compile check. §12 runs the three
 * slides the video's 2026-12-17 checklist run added, their SQL as on screen: three-writes, update-two-ways,
 * which-databases. §10b runs the article's own notes: shippers-three-statements-rolled-back and
 * views-lesson-view-and-snapshot.
 *
 * ── EVERY WRITE IS ROLLED BACK ──────────────────────────────────────────────────────────────────
 * The lesson changes data, so this spec does too, and never keeps a change: run() sends a ROLLBACK after
 * every script, whatever happened; the two objects 2·22 created (the view and the snapshot) and the copy
 * the COMMIT slide makes are dropped again, in a cleanup that runs even when a check fails. The DuckDB
 * engine is a throwaway copy of the file (GateEngines), so the shipped file is never touched at all; on a
 * PostgreSQL the next spec sees exactly the data this one saw.
 *
 * ── THE PROMISES THIS LESSON KEEPS ARE ASSERTED AGAINST THE LESSONS THAT MADE THEM ─────────────────
 * 2·50 closed on Leo's "from reading the data to changing it": §1. 2·48 handed over the 164 confirmed
 * orders and their invoices: §1 runs 2·48's own script, §5 counts against its 164 and 13. 2·22 promised to
 * add the invoices and read its view and snapshot again: §6 runs 2·22's own script to make them. 2·35
 * numbered the 17 extra copies and said deleting them comes later: §7 checks against 2·35's script. The
 * thread's 2·55 step (the confirmed ship dates and the invoices in one transaction, then ROLLBACK): §4–§6.
 */
class InsertUpdateDeleteSpec extends NorthwindCoGateSpec {

    // --- 1. THE ASK ---------------------------------------------------------------------------------------------

    def "the ask's query is the set operations lesson's script, byte for byte"() {
        expect:
        script("lost-orders-intersect-confirmations") ==
                new File("${S2}/48-set-operations/scripts/lost-orders-intersect-confirmations.sql").text
    }

    @Unroll
    def "[#engine] the-ask: 164 orders, marked shipped, no ship date, and confirmed; the first three 8000, 8006, 8011"() {
        given:
        def ids = selects(run(engine, script("lost-orders-intersect-confirmations")))[0].collect { it[0] as int }

        expect:
        ids.size() == 164
        ids.take(3) == [8000, 8006, 8011]

        where:
        engine << ENGINES
    }

    // --- 2. A WAY BACK FIRST ------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] safe-first: order 8000's two confirmations deleted inside BEGIN — 187 rows; after the ROLLBACK, 189"() {
        given:
        def out = run(engine, script("confirmations-delete-one-order-rolled-back"))

        expect:
        writes(out) == [2]
        selects(out).collect { it[0][0] as int } == [187, 189]

        where:
        engine << ENGINES
    }

    // --- 3. THE WHERE AS A SELECT -------------------------------------------------------------------------------

    @Unroll
    def "[#engine] select-first: 181 rows for 164 orders, order 8000 twice; one-per-order: 164 rows, the same 164 orders"() {
        given:
        def all = selects(run(engine, script("undated-orders-with-confirmations")))[0]
        def one = selects(run(engine, script("undated-orders-one-confirmation-each")))[0]

        expect:
        all.size() == 181
        all.collect { it[0] as int }.unique().size() == 164
        all.take(3).collect { [it[0] as int, it[1], day(it[2])] } == [[8000, null, "2024-03-11"], [8000, null, "2024-03-11"], [8006, null, "2024-03-13"]]
        one.size() == 164
        one.collect { it[0] as int } == all.collect { it[0] as int }.unique()
        one.take(3).collect { [it[0] as int, it[1], day(it[2])] } == [[8000, null, "2024-03-11"], [8006, null, "2024-03-13"], [8011, null, "2024-03-10"]]
        one.collect { it[0] as int } == selects(run(engine, script("lost-orders-intersect-confirmations")))[0].collect { it[0] as int }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the courier's extra copies: 17 extra rows among the undated orders, every copy with the same date"() {
        given:
        def db = sqlFor(engine)

        expect:
        (one(db, '''SELECT COUNT(*) - COUNT(DISTINCT o."OrderID") FROM "Orders" o
                    JOIN "CourierConfirmations" c ON c."OrderID" = o."OrderID" WHERE o."ShippedDate" IS NULL''') as int) == 17
        (one(db, '''SELECT COUNT(*) FROM (SELECT "OrderID" FROM "CourierConfirmations" GROUP BY "OrderID"
                    HAVING COUNT(DISTINCT "DeliveredDate") > 1) t''') as int) == 0

        where:
        engine << ENGINES
    }

    // --- 4. THE GUARD, AND THE UPDATE ---------------------------------------------------------------------------

    @Unroll
    def "[#engine] the-guard: without IS NULL, 172 rows updated; 8012 goes from the 9th of March to the 11th, and back after the ROLLBACK"() {
        given:
        def out = run(engine, script("ship-dates-update-without-guard"))
        def after = one(sqlFor(engine), '''SELECT "ShippedDate" FROM "Orders" WHERE "OrderID" = 8012''')

        expect:
        writes(out) == [172]
        selects(out)[0].collect { [it[0] as int, day(it[1])] } == [[8012, "2024-03-11"]]
        day(after) == "2024-03-09"

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-guard: all eight orders already dated move, every one by exactly two days"() {
        given:
        def update = statements(script("ship-dates-update-without-guard"))[1]
        def out = run(engine, "BEGIN;\n${update};\n${EIGHT_SQL};\nROLLBACK;\n${EIGHT_SQL};".toString())
        def moved = selects(out)[0].collect { [it[0] as int, day(it[1])] }
        def before = selects(out)[1].collect { [it[0] as int, day(it[1])] }

        expect:
        before == EIGHT.collect { [it[0], it[1]] }
        moved == EIGHT.collect { [it[0], it[2]] }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-update: the guard back in, 164 rows updated on both engines; with the copies still in, DuckDB says 181 and PostgreSQL 164"() {
        given:
        def guarded = writes(run(engine, script("ship-dates-update")))
        def noStep = writes(run(engine, '''BEGIN;
UPDATE "Orders" AS o
SET "ShippedDate" = c."DeliveredDate"
FROM "CourierConfirmations" c
WHERE c."OrderID" = o."OrderID"
  AND o."ShippedDate" IS NULL;'''))

        expect:
        guarded == [164]
        noStep == [engine == "duckdb" ? 181 : 164]

        where:
        engine << ENGINES
    }

    // --- 5. THE INVOICES, AND THE COUNT TO CHECK ----------------------------------------------------------------

    @Unroll
    def "[#engine] the-invoices: 164 rows inserted, InvoiceIDs 9533 to 9696, each amount its lines rounded to the cent"() {
        given:
        def out = run(engine, script("ship-dates-update") + "\n" + script("invoices-insert-select") + '''
SELECT MIN("InvoiceID"), MAX("InvoiceID"), COUNT(*) FROM "Invoices" WHERE "InvoiceID" > 9532;
SELECT COUNT(*) FROM "Invoices" i
JOIN (SELECT "OrderID", SUM(ROUND("UnitPrice" * "Quantity" * (1 - "Discount"), 2)) AS per_line FROM "Order Details" GROUP BY "OrderID") s
  ON s."OrderID" = i."OrderID"
WHERE i."InvoiceID" > 9532 AND i."Amount" = s.per_line;''')

        expect:
        writes(out) == [164, 164]
        selects(out)[0][0].collect { it as int } == [9533, 9696, 164]
        (selects(out)[1][0][0] as int) == 164

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the house rule the INSERT copies: all 9,532 invoices are their lines rounded per line, the order's freight, its ship date; InvoiceID has no default"() {
        given:
        def db = sqlFor(engine)

        expect:
        db.firstRow('''SELECT COUNT(*) AS n,
                              SUM(CASE WHEN i."Amount" = s.per_line AND i."Freight" = o."Freight"
                                        AND i."InvoiceDate" = CAST(o."ShippedDate" AS DATE) THEN 1 ELSE 0 END) AS same
                       FROM "Invoices" i JOIN "Orders" o ON o."OrderID" = i."OrderID"
                       JOIN (SELECT "OrderID", SUM(ROUND("UnitPrice" * "Quantity" * (1 - "Discount"), 2)) AS per_line
                             FROM "Order Details" GROUP BY "OrderID") s ON s."OrderID" = i."OrderID"''')
                .with { [it.n as int, it.same as int] } == [9532, 9532]
        (one(db, '''SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'Invoices'
                    AND column_name = 'InvoiceID' AND column_default IS NOT NULL''') as int) == 0

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-fix: 9,696 invoices and 13 outage orders still undated — the set operations lesson's 164 and 13"() {
        given:
        def out = run(engine, script("ship-dates-update") + "\n" + script("invoices-insert-select") + "\n" + script("invoices-and-undated-count"))
        def never = selects(run(engine, new File("${S2}/48-set-operations/scripts/lost-orders-not-exists.sql").text))[0]

        expect:
        selects(out)[0][0].collect { it as int } == [9696, 13]
        never.size() == 13
        9696 - 9532 == 164

        where:
        engine << ENGINES
    }

    // --- 6. 2·22'S VIEW AND SNAPSHOT, THEN ROLLBACK -------------------------------------------------------------

    @Unroll
    def "[#engine] read-both-again: 2·22's objects say 468 and 468; with the invoices in, the view says 304 and the snapshot still 468"() {
        given:
        def out = run(engine, views22() + "\n" + script("unbilled-view-and-snapshot-count") + "\n" +
                script("ship-dates-update") + "\n" + script("invoices-insert-select") + "\n" + script("unbilled-view-and-snapshot-count"))

        expect:
        selects(out).collect { it[0].collect { c -> c as int } } == [[468, 468], [304, 468]]
        script("unbilled-view-and-snapshot-count").contains("unbilled_orders")
        script("unbilled-view-and-snapshot-count").contains("unbilled_snapshot")

        cleanup:
        dropViews22(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] rollback: 9,532 invoices, 177 outage orders undated, the view back to 468"() {
        given:
        def out = run(engine, views22() + "\n" + script("ship-dates-update") + "\n" + script("invoices-insert-select") + "\n" +
                script("rollback-and-count"))

        expect:
        selects(out).collect { it[0].collect { c -> c as int } } == [[9532, 177, 468]]

        cleanup:
        dropViews22(engine)

        where:
        engine << ENGINES
    }

    // --- 7. 2·35'S EXTRA COPIES, DELETED AND ROLLED BACK --------------------------------------------------------

    @Unroll
    def "[#engine] delete-extra-copies: 17 as a SELECT first (2·35's numbering), 17 deleted, 172 rows for 172 orders; 189 after the ROLLBACK"() {
        given:
        def db = sqlFor(engine)
        def out = run(engine, script("confirmations-delete-extra-copies"))
        def kept35 = selects(run(engine, new File("${S2}/35-window-functions-i/scripts/courier-confirmations-one-per-order.sql").text))[0][0][0]

        expect:
        (one(db, '''WITH numbered AS (SELECT "ConfirmationID", ROW_NUMBER() OVER (PARTITION BY "OrderID"
                                      ORDER BY "ReceivedDate", "ConfirmationID") AS rn FROM "CourierConfirmations")
                    SELECT COUNT(*) FROM numbered WHERE rn > 1''') as int) == 17
        (kept35 as int) == 172
        writes(out) == [17]
        selects(out)[0][0].collect { it as int } == [172, 172]
        (one(db, '''SELECT COUNT(*) FROM "CourierConfirmations"''') as int) == 189

        where:
        engine << ENGINES
    }

    // --- 8. COMMIT, ON A COPY -----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] commit-on-a-copy: TRUNCATE and COMMIT keep 0 rows; the copy is dropped, the courier's file still 189"() {
        given:
        def out = run(engine, script("confirmations-copy-truncate-commit"))
        def db = sqlFor(engine)

        expect:
        selects(out).collect { it[0][0] as int } == [0]
        (one(db, '''SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'confirmations_copy' ''') as int) == 0
        (one(db, '''SELECT COUNT(*) FROM "CourierConfirmations"''') as int) == 189

        cleanup:
        run(engine, "DROP TABLE IF EXISTS confirmations_copy;")

        where:
        engine << ENGINES
    }

    // --- 9. THE TRAILER -----------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: 189 -> 187 -> 189; 181 rows for 164 orders, 8000 twice, then 8006 and 8011; the eight dates +2; 9,532 -> 9,696 -> 9,532"() {
        given:
        def db = sqlFor(engine)
        def stack = selects(run(engine, script("undated-orders-with-confirmations")))[0].take(4).collect { [it[0] as int, day(it[2])] }
        def invoices = selects(run(engine, script("ship-dates-update") + "\n" + script("invoices-insert-select") + '''
SELECT COUNT(*) FROM "Invoices";
ROLLBACK;
SELECT COUNT(*) FROM "Invoices";'''))

        expect:
        stack == [[8000, "2024-03-11"], [8000, "2024-03-11"], [8006, "2024-03-13"], [8011, "2024-03-10"]]
        invoices.collect { it[0][0] as int } == [9696, 9532]
        (one(db, '''SELECT COUNT(*) FROM "CourierConfirmations" WHERE "OrderID" = 8000''') as int) == 2
        EIGHT.every { it[2] == plusTwo(it[1]) }

        where:
        engine << ENGINES
    }

    // --- 9b. THE SHORT (learnsql-series2-55-short-writes: "DELETE vs TRUNCATE vs DROP", every claim as on screen) ---

    @Unroll
    def "[#engine] the Short: DELETE with WHERE takes courier 4 (1 row, 3 stay); TRUNCATE takes every row and keeps the 3 columns; after the ROLLBACK the 4 couriers"() {
        given:
        def out = run(engine, SHORT_DELETE_TRUNCATE)
        def s = selects(out).collect { rows -> rows.collect { r -> (r as List).collect { it instanceof Number ? (it as int) : it } }.sort { it[0] } }

        expect:
        s[0] == SHORT_FOUR
        writes(out) == [1]
        s[1] == SHORT_FOUR.take(3)
        s[2] == []
        s[3] == [[3]]
        s[4] == SHORT_FOUR

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short: DROP TABLE removes the table, a SELECT on it fails with 'does not exist'; inside a transaction, ROLLBACK brings the table and its 4 couriers back"() {
        when:
        def out = run(engine, SHORT_DROP_GONE)
        run(engine, SHORT_DROP)

        then:
        def e = thrown(SQLException)
        e.message =~ /(?i)does not exist/
        selects(out).collect { rows -> rows.collect { (it[0] as int) } } == [[0], [4]]
        (one(sqlFor(engine), 'SELECT COUNT(*) FROM "Shippers"') as int) == 4

        where:
        engine << ENGINES
    }

    // --- 10. THE DATA FACTS, AND WHAT THE KOANS STAND ON --------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Order Details': 25233, 'Invoices': 9532, 'CourierConfirmations': 189, 'Products': 80,
         'PriceChanges': 255, 'Suppliers': 20, 'Shippers': 4, 'StockMovements': 29264].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the lesson's data facts: 189 confirmations for 172 orders; 177 outage orders undated; 8 confirmed orders already dated"() {
        given:
        def db = sqlFor(engine)

        expect:
        (one(db, '''SELECT COUNT(DISTINCT "OrderID") FROM "CourierConfirmations"''') as int) == 172
        (one(db, '''SELECT COUNT(*) FROM "Orders" WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
                    AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31' ''') as int) == 177
        (one(db, '''SELECT COUNT(DISTINCT o."OrderID") FROM "Orders" o JOIN "CourierConfirmations" c ON c."OrderID" = o."OrderID"
                    WHERE o."ShippedDate" IS NOT NULL''') as int) == 8

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)

        expect: "the schema notes: 6 discontinued products; PriceChanges 1 to 255, each product's last NewPrice its UnitPrice; StockMovements 1 to 29264, four types, no OrderID on a receipt"
        (one(db, '''SELECT COUNT(*) FROM "Products" WHERE "Discontinued"''') as int) == 6
        db.firstRow('''SELECT MIN("PriceChangeID") AS a, MAX("PriceChangeID") AS b FROM "PriceChanges"''').with { [it.a as int, it.b as int] } == [1, 255]
        (one(db, '''SELECT COUNT(*) FROM "Products" p JOIN (SELECT "ProductID", "NewPrice", ROW_NUMBER() OVER (PARTITION BY "ProductID"
                    ORDER BY "ChangedDate" DESC, "PriceChangeID" DESC) AS rn FROM "PriceChanges") l
                    ON l."ProductID" = p."ProductID" AND l.rn = 1 WHERE l."NewPrice" = p."UnitPrice"''') as int) == 80
        db.firstRow('''SELECT MIN("MovementID") AS a, MAX("MovementID") AS b FROM "StockMovements"''').with { [it.a as int, it.b as int] } == [1, 29264]
        db.rows('''SELECT DISTINCT "MovementType" AS t FROM "StockMovements" ORDER BY 1''').collect { it.t } == ["Adjustment", "Receipt", "Return", "Sale"]
        (one(db, '''SELECT COUNT("OrderID") FROM "StockMovements" WHERE "MovementType" = 'Receipt' ''') as int) == 0

        and: "koans 2 and 3: supplier 3 has seven products, Nordic Couscous (18.37) the discontinued one"
        db.rows('''SELECT "ProductName" AS n, "UnitPrice" AS p FROM "Products" WHERE "SupplierID" = 3 AND "Discontinued"''')
                .collect { [it.n, dec(it.p)] } == [["Nordic Couscous", 18.37G]]
        (one(db, '''SELECT COUNT(*) FROM "Products" WHERE "SupplierID" = 3''') as int) == 7

        and: "koans 4, 5 and 8: 58 products with units on order, 5 of them discontinued; Classic Feta, the sixth, has 0"
        (one(db, '''SELECT COUNT(*) FROM "Products" WHERE "UnitsOnOrder" > 0''') as int) == 58
        (one(db, '''SELECT COUNT(*) FROM "Products" WHERE "UnitsOnOrder" > 0 AND "Discontinued"''') as int) == 5
        db.rows('''SELECT "ProductName" AS n FROM "Products" WHERE "Discontinued" AND "UnitsOnOrder" = 0''').collect { it.n } == ["Classic Feta"]

        and: "koan 6: the supplier numbers are 1 to 20, and none of them is called Fjord Smokehouse or Cedar Mills"
        db.firstRow('''SELECT MIN("SupplierID") AS a, MAX("SupplierID") AS b, COUNT(*) AS n FROM "Suppliers"''').with { [it.a as int, it.b as int, it.n as int] } == [1, 20, 20]
        (one(db, '''SELECT COUNT(*) FROM "Suppliers" WHERE "CompanyName" IN ('Fjord Smokehouse', 'Cedar Mills')''') as int) == 0

        and: "koan 9: each of supplier 3's seven products has two price changes or more, and never two on one day"
        (one(db, '''SELECT COUNT(*) FROM (SELECT "ProductID" FROM "PriceChanges" WHERE "ProductID" IN (SELECT "ProductID" FROM "Products" WHERE "SupplierID" = 3)
                    GROUP BY "ProductID" HAVING COUNT(*) > 1) t''') as int) == 7

        and: "koan 10: UnitsInStock is the sum of the movements on all 80 products; 75 and 7 before the count; no movement in 2025"
        (one(db, '''SELECT COUNT(*) FROM "Products" p JOIN (SELECT "ProductID", SUM("Quantity") AS q FROM "StockMovements" GROUP BY "ProductID") m
                    ON m."ProductID" = p."ProductID" WHERE m.q = p."UnitsInStock"''') as int) == 80
        db.rows('''SELECT "ProductName" AS n, "UnitsInStock" AS u FROM "Products" WHERE "ProductID" IN (2, 8) ORDER BY "ProductID"''')
                .collect { [it.n, it.u as int] } == [["Stone Chutney", 75], ["Stone Mussels", 7]]
        (one(db, '''SELECT COUNT(*) FROM "StockMovements" WHERE "MovementDate" >= DATE '2025-01-01' ''') as int) == 0

        and: "koan 11: no product and date twice in PriceChanges; supplier 3's six price changes of 2024"
        (one(db, '''SELECT COUNT(*) FROM (SELECT "ProductID", "ChangedDate" FROM "PriceChanges" GROUP BY 1, 2 HAVING COUNT(*) > 1) t''') as int) == 0
        (one(db, '''SELECT COUNT(*) FROM "PriceChanges" WHERE "ProductID" IN (SELECT "ProductID" FROM "Products" WHERE "SupplierID" = 3)
                    AND "ChangedDate" >= DATE '2024-01-01' ''') as int) == 6

        and: "koan 13: three Italian suppliers, ten products, eight with units on order (Alpine Butter and Classic Feta have 0)"
        (one(db, '''SELECT COUNT(*) FROM "Suppliers" WHERE "Country" = 'Italy' ''') as int) == 3
        db.rows('''SELECT "ProductName" AS n, "UnitsOnOrder" AS u FROM "Products"
                   WHERE "SupplierID" IN (SELECT "SupplierID" FROM "Suppliers" WHERE "Country" = 'Italy') ORDER BY "ProductID"''')
                .with { rs -> [rs.size(), rs.count { (it.u as int) > 0 }, rs.findAll { (it.u as int) == 0 }.collect { it.n }] } ==
                [10, 8, ["Alpine Butter", "Classic Feta"]]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 11's comment: the GROUP BY ... HAVING delete takes 25 rows, not 6, and leaves 236"() {
        given:
        def out = run(engine, "BEGIN;\n" + KOAN11_SETUP + ''';
DELETE FROM "PriceChanges"
WHERE "ProductID" IN (SELECT "ProductID" FROM "PriceChanges"
                      GROUP BY "ProductID", "ChangedDate" HAVING COUNT(*) > 1);
SELECT COUNT(*) FROM "PriceChanges";''')

        expect:
        writes(out) == [6, 25]
        (selects(out)[0][0][0] as int) == 236
        (one(sqlFor(engine), '''SELECT COUNT(*) FROM "PriceChanges"''') as int) == 255

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 9: one source row per product, 7 rows on both engines; with every price change left in, DuckDB reports 26 and PostgreSQL 7"() {
        given:
        def update = { String where -> "BEGIN;\n" + fill(changeOf(KOAN9).statement, [where]) + ";\n" + changeOf(KOAN9).check + ";" }
        def right = run(engine, update(ANSWERS[KOAN9][0]))
        def wrong = run(engine, update('FROM last_change c WHERE c."ProductID" = p."ProductID" AND p."SupplierID" = 3'))

        expect:
        writes(right) == [7]
        writes(wrong) == [engine == "duckdb" ? 26 : 7]
        // Which of a product's prices the careless UPDATE writes is the engine's choice: on 2026-12-20 the right one on
        // DuckDB 1.4.5 and PostgreSQL 16, by luck, and wrong ones on DuckDB 2.0.1. So the koan checks the number of rows.
        changeOf(KOAN9).reports == 7

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 10: a subquery that returns one row per movement, with no SUM, fails"() {
        given:
        def c = changeOf(KOAN10)

        when:
        run(engine, "BEGIN;\n" + c.setup + ";\n" + fill(c.statement, ['SELECT m."Quantity" FROM "StockMovements" m WHERE m."ProductID" = "Products"."ProductID"']) + ";")

        then:
        def e = thrown(SQLException)
        e.message.toLowerCase().contains("more than one row returned by a subquery")

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] koan 13: the INSERT has to run first; after the UPDATE, nothing is on order and it adds 0 rows"() {
        given:
        def two = statements(ANSWERS[KOAN13][0])

        expect:
        two.size() == 2
        writes(run(engine, "BEGIN;\n" + two[0] + ";\n" + two[1] + ";")) == [8, 8]
        writes(run(engine, "BEGIN;\n" + two[1] + ";\n" + two[0] + ";")) == [8, 0]

        where:
        engine << ENGINES
    }

    // --- 10b. THE ARTICLE'S OWN NOTES (keep blocks: scripts/shippers-three-statements-rolled-back, views-lesson-view-and-snapshot) --

    @Unroll
    def "[#engine] article: the three Shippers statements inside BEGIN ... ROLLBACK — 2 rows inserted, 1 updated, 2 deleted; the last 2 of 6 couriers before the DELETE; 4 after the ROLLBACK"() {
        given:
        def out = run(engine, article("shippers-three-statements-rolled-back") + '\nSELECT COUNT(*) FROM "Shippers";')

        expect:
        writes(out) == [2, 1, 2]
        selects(out)[0].size() == 6
        selects(out)[0].takeRight(2).collect { [it[0] as int, it[1], it[2]] } ==
                [[5, "Harbour Freight", "+44 20 7946 0199"], [6, "Bay Parcel", "+1 206 555 0188"]]
        (selects(out)[1][0][0] as int) == 4

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: an error inside the transaction — PostgreSQL refuses what follows until ROLLBACK, DuckDB carries on at 187; 189 after the ROLLBACK on both"() {
        given:
        def conn = sqlFor(engine).connection
        def exec = { String q -> def st = conn.createStatement(); try { st.execute(q) ? st.resultSet.with { it.next(); it.getObject(1) } : st.updateCount } finally { st.close() } }
        def errors = []
        def inside = null
        try {
            exec("BEGIN")
            exec('DELETE FROM "CourierConfirmations" WHERE "OrderID" = 8000')
            try { exec('SELECT COUNT(*) FROM "CourierConfirmations" WHERE "OrderIDx" = 8000') } catch (SQLException e) { errors << e.message }
            try { inside = exec('SELECT COUNT(*) AS "Rows" FROM "CourierConfirmations"') } catch (SQLException e) { errors << e.message }
        } finally {
            try { exec("ROLLBACK") } catch (SQLException ignored) { }
        }
        def after = one(sqlFor(engine), 'SELECT COUNT(*) FROM "CourierConfirmations"')

        expect:
        errors[0].contains("OrderIDx")
        engine == "postgres" ? (errors.size() == 2 && errors[1].contains("current transaction is aborted") && inside == null)
                             : (errors.size() == 1 && (inside as int) == 187)
        (after as int) == 189

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: the courier confirmed 11 orders twice and 3 orders three times: 17 extra rows, the same delivery date on every one"() {
        expect:
        sqlFor(engine).firstRow('''SELECT SUM(CASE WHEN n = 2 THEN 1 ELSE 0 END) AS twice, SUM(CASE WHEN n = 3 THEN 1 ELSE 0 END) AS thrice,
                       SUM(n - 1) AS extra, MAX(n) AS most, MAX(days) AS days
                FROM (SELECT "OrderID", COUNT(*) AS n, COUNT(DISTINCT "DeliveredDate") AS days
                      FROM "CourierConfirmations" GROUP BY "OrderID") t''')
                .with { [it.twice as int, it.thrice as int, it.extra as int, it.most as int, it.days as int] } == [11, 3, 17, 3, 1]

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: round each line, then add — all 9,532; rounded once 8,648 (884 off); not rounded 3,342"() {
        expect:
        sqlFor(engine).firstRow('''SELECT COUNT(*) AS n,
                       SUM(CASE WHEN i."Amount" = s.unrounded THEN 1 ELSE 0 END) AS raw,
                       SUM(CASE WHEN i."Amount" = ROUND(s.unrounded, 2) THEN 1 ELSE 0 END) AS once
                FROM "Invoices" i
                JOIN (SELECT "OrderID", SUM("UnitPrice" * "Quantity" * (1 - "Discount")) AS unrounded
                      FROM "Order Details" GROUP BY "OrderID") s ON s."OrderID" = i."OrderID"''')
                .with { [it.n as int, it.raw as int, it.once as int] } == [9532, 3342, 8648]
        9532 - 8648 == 884

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: the views lesson's two statements before the fix say 468 and 468; created after the INSERT, the snapshot would save 304"() {
        given:
        dropViews22(engine)
        def before = run(engine, article("views-lesson-view-and-snapshot") + "\n" + script("unbilled-view-and-snapshot-count"))
        dropViews22(engine)
        def inside = run(engine, script("ship-dates-update") + "\n" + script("invoices-insert-select") + "\n" +
                article("views-lesson-view-and-snapshot") + '\nSELECT COUNT(*) FROM unbilled_snapshot;')

        expect:
        article("views-lesson-view-and-snapshot") == views22()
        selects(before).collect { it[0].collect { c -> c as int } } == [[468, 468]]
        selects(inside).collect { it[0].collect { c -> c as int } } == [[304]]

        cleanup:
        dropViews22(engine)

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] article: the 164 new invoices add up to 9 cents more than the set operations lesson's total, which rounded once"() {
        given:
        def once = sqlFor(engine).firstRow(new File("${S2}/48-set-operations/scripts/confirmed-orders-value.sql").text.trim().replaceAll(/;$/, ''))
        def out = run(engine, script("ship-dates-update") + "\n" + script("invoices-insert-select") +
                '\nSELECT SUM("Amount") FROM "Invoices" WHERE "InvoiceID" > 9532;')

        expect:
        (once.Orders as int) == 164
        dec(once.Value) == dec("242383.04")
        dec(selects(out)[0][0][0]) == dec("242383.13")
        dec(selects(out)[0][0][0]) - dec(once.Value) == dec("0.09")

        where:
        engine << ENGINES
    }

    def "article: the keep blocks run the article's own scripts, and the page says what this spec measured"() {
        given:
        def mdx = new File("${S2}/55-insert-update-delete/55-insert-update-delete.mdx").text

        expect:
        ["shippers-three-statements-rolled-back", "views-lesson-view-and-snapshot"].every { n ->
            mdx.contains("```sql\n" + article(n).trim() + "\n```")
        }
        ["189 rows for 172 orders, so 17 extra rows", "177 are marked Shipped but have no ship date", "11 orders twice and 3 orders three times",
         "Shippers has its 4 original rows", "the last 2 of 6 rows, before the DELETE", "the table has 187 rows inside the transaction",
         "only the orders with no invoice: 468 orders", "it will contain only 304 orders", "the new invoices get the numbers 9533 to 9696",
         "884 of them come out different", "only 3,342 match", "add up to 242,383.13, which is 9 cents more than the 242,383.04",
         "Seed Data / Apps", "drops the northwind_co_s schema and creates it again"].every { mdx.contains(it) }
        // the old article's words, rewritten with the video on 2026-12-20
        ["Inserted Rows", "way back", "Later is now", "keeps itself", " guard"].every { !mdx.contains(it) }
    }

    // --- 11. THE KOAN FILE ITSELF, WALKED AS WRITTEN ------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all thirteen koans, in order, return exactly what they claim, and leave the data as it was"() {
        given:
        def db = sqlFor(engine)
        def before = fingerprint(db)

        expect:
        walkKoans(engine) == []
        fingerprint(db) == before

        where:
        engine << ENGINES
    }

    def "the koans file compiles, the way zeus koans compiles it, against a KoanBase that has shouldChange"() {
        // Copied from Series 2 · 15's spec (owner 2026-12-02: "add a compile check for the koans file to
        // the spec"). The walk above runs each koan's SQL out of the file's TEXT, so a koans file that does
        // not compile would still pass it.
        given:
        def config = new CompilerConfiguration()
        config.classpathList = ["src/koans/groovy"]
        def loader = new GroovyClassLoader(getClass().classLoader, config)

        when:
        def koans = loader.parseClass(koansSource(), "InsertUpdateDeleteKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._55.InsertUpdateDeleteKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"
        koans.superclass.superclass.declaredMethods.any { it.name == "shouldChange" }

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: thirteen koans, its three names, four predictions, two diagnoses, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 13
        titles[0] == "predict: BEGIN, a DELETE, then ROLLBACK"
        titles[1] == "SELECT before the UPDATE: a supplier's price rise"
        titles[2] == "UPDATE: the price rise itself"
        titles.findAll { it.startsWith("predict:") } == [titles[0], titles[4], titles[7], titles[11]]
        titles.findAll { it.startsWith("diagnose:") } == [titles[3], titles[10]]
        changeOf(titles[12]).statement.trim() == "___"
    }

    def "koan 1's first blank is on the line the video file's editor mock names (no slide shows the mock)"() {
        // ED_CARET ("Ln : 104   Col : 19") and animFill (ANSWER 74) hard-code koan 1's first blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[103] == '        inside == ___'
        lines[103].indexOf("___") == 18
    }

    // --- 12. THE VIDEO'S 2026-12-17 SLIDES: three-writes, update-two-ways, which-databases (their SQL as on screen) --

    /** three-writes: the drawing's three statements, as on screen, inside BEGIN ... ROLLBACK. */
    private static final String THREE_WRITES = '''BEGIN;
SELECT "ShipperID", "CompanyName", "Phone" FROM "Shippers" ORDER BY "ShipperID";
INSERT INTO "Shippers" ("ShipperID", "CompanyName", "Phone")
VALUES (5, 'Harbour Freight', '+44 20 7946 0175'),
       (6, 'Bay Parcel', '+1 206 555 0188');
SELECT "ShipperID", "CompanyName", "Phone" FROM "Shippers" ORDER BY "ShipperID";
UPDATE "Shippers" SET "Phone" = '+44 20 7946 0199'
WHERE "ShipperID" = 5;
SELECT "Phone" FROM "Shippers" WHERE "ShipperID" = 5;
DELETE FROM "Shippers"
WHERE "ShipperID" IN (5, 6);
SELECT COUNT(*) FROM "Shippers";
ROLLBACK;'''

    @Unroll
    def "[#engine] three-writes: the four couriers as drawn; 2 rows inserted, 1 updated, 2 deleted; 4, 6, 4 couriers; the new phone"() {
        given:
        def out = run(engine, THREE_WRITES)
        def s = selects(out)

        expect:
        s[0].collect { [it[0] as int, it[1], it[2]] } == [[1, "Speedy Express", "+44 20 7946 0101"], [2, "United Package", "+49 30 901820"],
                                                          [3, "Federal Shipping", "+1 206 555 0199"], [4, "Northern Freight Lines", "+46 8 505 000"]]
        writes(out) == [2, 1, 2]
        s[1].size() == 6
        s[1].takeRight(2).collect { [it[0] as int, it[1], it[2]] } == [[5, "Harbour Freight", "+44 20 7946 0175"], [6, "Bay Parcel", "+1 206 555 0188"]]
        s[2][0][0] == "+44 20 7946 0199"
        (s[3][0][0] as int) == 4
        (one(sqlFor(engine), 'SELECT COUNT(*) FROM "Shippers"') as int) == 4

        where:
        engine << ENGINES
    }

    /** update-two-ways: the left card (the standard way) and the right card (UPDATE ... FROM), as on screen. */
    private static final String TWO_WAYS_STANDARD = '''UPDATE "Orders"
SET "ShippedDate" = (
  SELECT MIN(c."DeliveredDate")
  FROM "CourierConfirmations" c
  WHERE c."OrderID" = "Orders"."OrderID")
WHERE "ShippedDate" IS NULL
  AND EXISTS (
    SELECT 1 FROM "CourierConfirmations" c
    WHERE c."OrderID" = "Orders"."OrderID");'''
    private static final String TWO_WAYS_FROM = '''WITH one_per_order AS (
  SELECT "OrderID", "DeliveredDate",
    ROW_NUMBER() OVER (PARTITION BY "OrderID"
      ORDER BY "ReceivedDate", "ConfirmationID") AS rn
  FROM "CourierConfirmations"
)
UPDATE "Orders" AS o
SET "ShippedDate" = c."DeliveredDate"
FROM one_per_order c
WHERE c."OrderID" = o."OrderID"
  AND c.rn = 1
  AND o."ShippedDate" IS NULL;'''
    private static final String CONFIRMED_DATES = '''SELECT "OrderID", "ShippedDate" FROM "Orders"
WHERE "OrderID" IN (SELECT "OrderID" FROM "CourierConfirmations") ORDER BY "OrderID";'''

    @Unroll
    def "[#engine] update-two-ways: the standard way and UPDATE ... FROM, as on screen, 164 rows each and the same dates on all 172 confirmed orders; without MIN the standard way fails"() {
        given:
        def std = run(engine, "BEGIN;\n" + TWO_WAYS_STANDARD + "\n" + CONFIRMED_DATES + "\nROLLBACK;")
        def from = run(engine, "BEGIN;\n" + TWO_WAYS_FROM + "\n" + CONFIRMED_DATES + "\nROLLBACK;")
        String err = null
        try {
            run(engine, "BEGIN;\n" + TWO_WAYS_STANDARD.replace('MIN(c."DeliveredDate")', 'c."DeliveredDate"') + "\nROLLBACK;")
        } catch (SQLException e) {
            err = e.message
        }

        expect:
        writes(std) == [164]
        writes(from) == [164]
        selects(std)[0].size() == 172
        selects(std)[0].every { it[1] != null }
        selects(std)[0].collect { [it[0] as int, day(it[1])] } == selects(from)[0].collect { [it[0] as int, day(it[1])] }
        err != null && err.toLowerCase().contains("more than one row")
        (one(sqlFor(engine), '''SELECT COUNT(*) FROM "Orders" WHERE "ShippedDate" IS NULL
            AND "OrderID" IN (SELECT "OrderID" FROM "CourierConfirmations")''') as int) == 164

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] which-databases: START TRANSACTION opens a transaction as BEGIN does, and a TRUNCATE inside it is rolled back: 0 rows inside, 189 after"() {
        given:
        def out = run(engine, '''CREATE TABLE confirmations_copy AS
SELECT * FROM "CourierConfirmations";
START TRANSACTION;
TRUNCATE confirmations_copy;
SELECT COUNT(*) FROM confirmations_copy;
ROLLBACK;
SELECT COUNT(*) FROM confirmations_copy;
DROP TABLE confirmations_copy;''')

        expect:
        (selects(out)[0][0][0] as int) == 0
        (selects(out)[1][0][0] as int) == 189

        cleanup:
        run(engine, "DROP TABLE IF EXISTS confirmations_copy;")

        where:
        engine << ENGINES
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static final String S2 = "../courses/learnsql/series2-intermediate"

    private static String script(String name) {
        new File("${S2}/55-insert-update-delete/scripts/${name}.sql").text
    }

    /** An article script (the keep blocks quote them verbatim). */
    private static String article(String name) { script(name) }

    /** 2·22's own script: CREATE VIEW unbilled_orders, CREATE TABLE unbilled_snapshot. */
    private static String views22() {
        new File("${S2}/22-views/scripts/unbilled-view-and-snapshot.sql").text
    }

    private void dropViews22(String engine) {
        run(engine, "DROP TABLE IF EXISTS unbilled_snapshot;\nDROP VIEW IF EXISTS unbilled_orders;")
    }

    /** The eight confirmed orders that already had a ship date: [order, its ship date, the courier's date]. */
    private static final List EIGHT = [[8012, "2024-03-09", "2024-03-11"], [8273, "2024-04-20", "2024-04-22"],
                                       [8355, "2024-05-05", "2024-05-07"], [8500, "2024-05-25", "2024-05-27"],
                                       [8527, "2024-05-28", "2024-05-30"], [8620, "2024-06-18", "2024-06-20"],
                                       [8855, "2024-07-24", "2024-07-26"], [8887, "2024-08-14", "2024-08-16"]]
    private static final String EIGHT_SQL = '''SELECT "OrderID", "ShippedDate" FROM "Orders"
WHERE "OrderID" IN (8012, 8273, 8355, 8500, 8527, 8620, 8855, 8887) ORDER BY "OrderID"'''

    /** The Short's table: the four couriers of Shippers, its only three columns. */
    private static final List SHORT_FOUR = [[1, "Speedy Express", "+44 20 7946 0101"], [2, "United Package", "+49 30 901820"],
                                            [3, "Federal Shipping", "+1 206 555 0199"], [4, "Northern Freight Lines", "+46 8 505 000"]]

    /** The Short's slides 2 and 3, the SQL as on screen, one after the other, inside BEGIN ... ROLLBACK (slide 5:
     *  PostgreSQL and DuckDB roll a TRUNCATE back). The columns' count stands for "the table stays, with its columns". */
    private static final String SHORT_DELETE_TRUNCATE = '''BEGIN;
SELECT * FROM "Shippers";
DELETE FROM "Shippers"
WHERE "ShipperID" = 4;
SELECT * FROM "Shippers";
TRUNCATE TABLE "Shippers";
SELECT * FROM "Shippers";
SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'Shippers' AND table_schema = current_schema();
ROLLBACK;
SELECT * FROM "Shippers";'''

    /** The Short's slide 4 inside BEGIN: after DROP TABLE no table "Shippers" is left; after the ROLLBACK it is back. */
    private static final String SHORT_DROP_GONE = '''BEGIN;
DROP TABLE "Shippers";
SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'Shippers' AND table_schema = current_schema();
ROLLBACK;
SELECT COUNT(*) FROM "Shippers";'''

    /** The Short's slide 4, as on screen, inside BEGIN: DROP TABLE, then the SELECT that fails (run() rolls back). */
    private static final String SHORT_DROP = '''BEGIN;
DROP TABLE "Shippers";
SELECT * FROM "Shippers";'''

    private static String plusTwo(String day) { java.time.LocalDate.parse(day).plusDays(2).toString() }

    /** Koan 11's setup: supplier 3's six price changes of 2024, copied once more with IDs 256 to 261. */
    private static final String KOAN11_SETUP = '''INSERT INTO "PriceChanges"
SELECT 255 + ROW_NUMBER() OVER (ORDER BY "PriceChangeID"), "ProductID", "ChangedDate", "OldPrice", "NewPrice"
FROM "PriceChanges"
WHERE "ProductID" IN (SELECT "ProductID" FROM "Products" WHERE "SupplierID" = 3)
  AND "ChangedDate" >= DATE '2024-01-01\''''

    /** A script's statements, its -- comment lines left out, split on the semicolon that ends a line. */
    private static List<String> statements(String text) {
        text.readLines().findAll { !it.trim().startsWith("--") }.join("\n")
            .split(/;\s*(\n|$)/).collect { it.trim() }.findAll { it }
    }

    /**
     * EVERY STATEMENT OF `text`, RUN LITERALLY, IN ORDER, ON THE ENGINE'S ONE CONNECTION (BEGIN, UPDATE, ROLLBACK
     * and all), and a ROLLBACK after the last whatever happened (its error, when no transaction is open, is
     * ignored). Each result: [sql, rows] for a statement that returns rows, [sql, count] for one that does not.
     */
    private List run(String engine, String text) {
        def conn = sqlFor(engine).connection
        assert conn != null: "the gate's ${engine} Sql holds no single connection"
        def out = []
        try {
            statements(text).each { s ->
                def st = conn.createStatement()
                try {
                    if (st.execute(s)) {
                        def rs = st.resultSet
                        int n = rs.metaData.columnCount
                        def rows = []
                        while (rs.next()) rows << (1..n).collect { rs.getObject(it) }
                        out << [sql: s, rows: rows]
                    } else {
                        out << [sql: s, count: st.updateCount]
                    }
                } finally {
                    st.close()
                }
            }
        } finally {
            def st = conn.createStatement()
            try { st.execute("ROLLBACK") } catch (SQLException ignored) { } finally { st.close() }
        }
        out
    }

    /** The result sets, in order. */
    private static List selects(List out) { out.findAll { it.rows != null }.collect { it.rows } }

    /** The rows-affected counts of the INSERTs, UPDATEs and DELETEs (a WITH in front included), in order. */
    private static List<Integer> writes(List out) {
        out.findAll { it.rows == null && !(it.sql =~ /(?i)^(BEGIN|COMMIT|ROLLBACK|CREATE|DROP|TRUNCATE)\b/) }.collect { it.count as int }
    }

    private static Object one(def db, String q) {
        def out = null
        db.eachRow(q) { r -> if (out == null) out = r.getObject(1) }
        out
    }

    /** A date or a timestamp, as its day: both engines print it the same way. */
    private static String day(Object v) { v == null ? null : v.toString().take(10) }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }

    private static Object plain(Object v) { v == null ? null : (v instanceof Number ? dec(v) : v) }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** What the koans change, summed: the walk must leave every figure as it found it. */
    private static List fingerprint(def db) {
        def r = db.firstRow('''SELECT (SELECT COUNT(*) FROM "Products") AS p, (SELECT SUM("UnitPrice") FROM "Products") AS ps,
                                      (SELECT SUM("UnitsOnOrder") FROM "Products") AS po, (SELECT COUNT(*) FROM "PriceChanges") AS pc,
                                      (SELECT SUM("UnitsInStock") FROM "Products") AS ps2, (SELECT COUNT(*) FROM "Suppliers") AS su,
                                      (SELECT COUNT(*) FROM "StockMovements") AS sm, (SELECT COUNT(*) FROM "Shippers") AS sh,
                                      (SELECT COUNT(*) FROM information_schema.tables
                                       WHERE table_name IN ('on_order', 'on_order_snapshot', 'shippers_copy')) AS leftovers''')
        [r.p as int, dec(r.ps), r.po as long, r.pc as int, r.ps2 as long, r.su as int, r.sm as int, r.sh as int, r.leftovers as int]
    }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_55/InsertUpdateDeleteKoans.groovy").text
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

    /** A write koan's shouldChange(expected, '''statement''', '''check''' [, ['''setup''']] [, rows it must report]), in its parts. */
    private static Map changeOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldChange\(\s*(\[.*?\])\s*,\s*'''(.*?)'''\s*,\s*'''(.*?)'''\s*(?:,\s*\[\s*(?:'''(.*?)'''\s*)?\]\s*(?:,\s*(\d+)\s*)?)?\)/)
        assert m.find(): "koan '${title}' has no shouldChange(…)"
        [expected: Eval.me(m.group(1)), statement: m.group(2), check: m.group(3), setup: m.group(4), reports: m.group(5) as Integer]
    }

    /** The prediction's own statements, in order: db.execute / firstCell / db.executeUpdate / rows(…)[0]. */
    private static List<List<String>> predictionSteps(String title) {
        (koanBody(title) =~ /(db\.execute|firstCell|db\.executeUpdate|rows)\('([^'\n]*)'\)/).collect { [it[1], it[2]] }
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
     * Walk the thirteen koans in order, the way @Stepwise does. Returns the koans that did not return what they
     * claim (empty = all green). A prediction runs its own statements (its BEGIN and ROLLBACK included) and
     * its values are compared with the answers; a write koan runs its setup, the filled statement and its
     * check inside one transaction, rolled back, as KoanBase.shouldChange does; koan 2 is a plain query.
     * On DuckDB the comparison is also made exactly as KoanBase makes it (Groovy ==, no normalising).
     */
    private List<String> walkKoans(String engine) {
        def failures = []
        def db = sqlFor(engine)
        ANSWERS.each { title, answers ->
            if (title.startsWith("predict:")) {
                def values = predict(engine, title)
                def got = values.collect { it instanceof Number ? dec(it).toPlainString() : String.valueOf(it) }
                if (got != answers) failures << "${title}: ${got} vs ${answers}".toString()
                return
            }
            if (koanBody(title).contains("shouldReturn(")) {
                def filled = fill(checkSql(title), answers)
                def expected = Eval.me((koanBody(title) =~ /(?s)shouldReturn\(\s*(\[.*?\])\s*,\s*'''/).with { it.find(); it.group(1) })
                def got = selects(run(engine, filled))[0]
                if (engine == "duckdb" && db.rows(filled).collect { r -> r.values().toList() } != expected) failures << "${title} [KoanBase ==]".toString()
                if (norm(got) != norm(expected)) failures << "${title}: ${norm(got)} vs ${norm(expected)}".toString()
                return
            }
            def c = changeOf(title)
            def text = "BEGIN;\n" + (c.setup ? c.setup + ";\n" : "") + fill(c.statement, answers) + ";\n" + c.check + ";"
            def out = run(engine, text)
            def got = selects(out).last()
            if (c.reports != null && writes(out).last() != c.reports) failures << "${title}: ${writes(out).last()} rows reported, not ${c.reports}".toString()
            if (engine == "duckdb" && got != c.expected) failures << "${title} [KoanBase ==]: ${got} vs ${c.expected}".toString()
            if (norm(got) != norm(c.expected)) failures << "${title}: ${norm(got)} vs ${norm(c.expected)}".toString()
        }
        failures
    }

    /**
     * A prediction koan's statements, run in order on one connection as the koan runs them: db.execute runs,
     * firstCell gives its first cell, db.executeUpdate its rows-affected count, rows(…)[0] its first row's cells.
     */
    private List predict(String engine, String title) {
        def conn = sqlFor(engine).connection
        def values = []
        try {
            predictionSteps(title).each { kind, q ->
                def st = conn.createStatement()
                try {
                    boolean isRs = st.execute(q)
                    if (kind == "firstCell" || kind == "rows") {
                        assert isRs: "${title}: ${q} returned no rows"
                        def rs = st.resultSet
                        rs.next()
                        def cells = (1..rs.metaData.columnCount).collect { rs.getObject(it) }
                        values.addAll(kind == "firstCell" ? [cells[0]] : cells)
                    } else if (kind == "db.executeUpdate") {
                        values << st.updateCount
                    }
                } finally {
                    st.close()
                }
            }
        } finally {
            def st = conn.createStatement()
            try { st.execute("ROLLBACK") } catch (SQLException ignored) { } finally { st.close() }
            run(engine, "DROP TABLE IF EXISTS shippers_copy;")
        }
        values
    }

    private static final String KOAN9 = "UPDATE … FROM: the last price change, cancelled"
    private static final String KOAN10 = "the standard way, a subquery in SET: the stock, corrected"
    private static final String KOAN13 = "write the whole thing: the Italian deliveries, received"

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s255-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "predict: BEGIN, a DELETE, then ROLLBACK"                     : ["74", "80"],
            "SELECT before the UPDATE: a supplier's price rise"           : ['"SupplierID" = 3 AND NOT "Discontinued"'],
            "UPDATE: the price rise itself"                               : ['"UnitPrice" = ROUND("UnitPrice" * 1.05, 2)'],
            "diagnose: an UPDATE with no WHERE"                           : ['"Discontinued"'],
            "predict: the number of rows an UPDATE reports"               : ["6", "5"],
            "INSERT … VALUES: two new suppliers"                          : ['''VALUES (21, 'Fjord Smokehouse', 'Norway'),
                   (22, 'Cedar Mills', 'Canada')'''],
            "INSERT … SELECT: the price rise, recorded"                   : ['''SELECT (SELECT MAX("PriceChangeID") FROM "PriceChanges") + ROW_NUMBER() OVER (ORDER BY "ProductID"),
                   "ProductID", DATE '2025-01-01', "UnitPrice", ROUND("UnitPrice" * 1.05, 2)
            FROM "Products"
            WHERE "SupplierID" = 3 AND NOT "Discontinued"'''],
            "predict: a view and a snapshot after the change"             : ["53", "58"],
            "UPDATE … FROM: the last price change, cancelled"             : ['''FROM last_change c
            WHERE c."ProductID" = p."ProductID"
              AND c.rn = 1
              AND p."SupplierID" = 3'''],
            "the standard way, a subquery in SET: the stock, corrected"   : ['''SELECT SUM(m."Quantity")
                FROM "StockMovements" m
                WHERE m."ProductID" = "Products"."ProductID"'''],
            "diagnose: a DELETE that took every copy"                     : ['''SELECT "PriceChangeID",
                       ROW_NUMBER() OVER (PARTITION BY "ProductID", "ChangedDate" ORDER BY "PriceChangeID") AS rn
                FROM "PriceChanges"'''],
            "predict: one COMMIT, then one ROLLBACK"                      : ["0", "3"],
            "write the whole thing: the Italian deliveries, received"     : ['''INSERT INTO "StockMovements" ("MovementID", "ProductID", "MovementDate", "MovementType", "Quantity")
            SELECT (SELECT MAX("MovementID") FROM "StockMovements") + ROW_NUMBER() OVER (ORDER BY "ProductID"),
                   "ProductID", DATE '2025-01-02', 'Receipt', "UnitsOnOrder"
            FROM "Products"
            WHERE "SupplierID" IN (SELECT "SupplierID" FROM "Suppliers" WHERE "Country" = 'Italy')
              AND "UnitsOnOrder" > 0;
            UPDATE "Products"
            SET "UnitsInStock" = "UnitsInStock" + "UnitsOnOrder",
                "UnitsOnOrder" = 0
            WHERE "SupplierID" IN (SELECT "SupplierID" FROM "Suppliers" WHERE "Country" = 'Italy')
              AND "UnitsOnOrder" > 0;'''],
    ]
}
