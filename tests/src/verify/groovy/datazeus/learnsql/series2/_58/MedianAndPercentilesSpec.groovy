package datazeus.learnsql.series2._58

import datazeus.support.NorthwindCoGateSpec
import groovy.sql.Sql
import org.codehaus.groovy.control.CompilerConfiguration
import spock.lang.Unroll

import java.sql.SQLException

/**
 * VERIFIED spec = the PUBLISH GATE for Series 2 · lesson _58
 * "Median and Percentiles — WITHIN GROUP, and Why AVG Is Not the Answer".
 *
 * Runs on NORTHWIND COMPANY S (schema northwind_co_s) on BOTH engines, each re-checksummed against
 * `_dataset_info` before any assertion (NorthwindCoGateSpec). Every figure the video, the article,
 * the trailer and the koans put in front of a learner is asserted here. The lesson's scripts, and the
 * sections that run them:
 *
 *    average-and-median-customer                                   §1 the typical customer; the customers as bars
 *    (the video's drawings, no script)                             §1b the five functions on the dairy prices; WITHIN GROUP or OVER
 *    average-and-median-order, without-the-largest-order           §2 WITHIN GROUP; not one big order
 *    the-two-middle-rows, dairy-disc-and-cont                      §3 the two middle rows; CONT against DISC
 *    median-per-category                                           §4 a median per category
 *    days-to-ship-percentiles, days-to-ship-what-was-counted       §5 p95, p99 and MODE; what was counted
 *    dairy-ntile-quartiles                                         §6 NTILE buckets rows
 *    median-by-hand-integer-division, median-by-hand               §7 the median by hand
 *    average-median-stddev                                         §8 STDDEV, beside the median
 *    freight-average-and-median (the article's own)                §9b the article's notes
 *
 * §9 asserts the trailer's and the Short's numbers, §10 the data facts the lesson and the KOANS' comments lean on, and
 * §11 walks the koans file itself, as written, on both engines, in order — the predictions with their
 * answers, every other koan's blank filled — plus, on DuckDB, the comparison exactly as KoanBase makes it,
 * and the compile check.
 *
 * ── THE ENGINES DIFFER IN ONE PLACE, AND THE LESSON SAYS SO ─────────────────────────────────────
 * DuckDB divides two whole numbers into a fraction (11 / 2 = 5.5), PostgreSQL drops the fraction (5): the
 * by-hand median that keeps rows (n + 1) / 2 and (n + 2) / 2 keeps two rows on PostgreSQL and one on
 * DuckDB. §7 asserts each engine's answer, and that the lesson's fix gives the same on both.
 *
 * ── THE PROMISES THIS LESSON KEEPS ARE ASSERTED AGAINST THE LESSONS THAT MADE THEM ─────────────────
 * Series 2 · 56 closed on Leo's "the typical value, not just the average": §1 checks the UPSERT lesson's
 * article ends on it. Series 1 · 25 left STDDEV and the statistical set for this series: §8. The views
 * lesson's 468 orders with no invoice are the 468 with no ship date: §5 checks the views lesson's article
 * says 468, and that the two sets are the same orders.
 *
 * ── NOTHING HERE CREATES ANYTHING ──────────────────────────────────────────────────────────────
 * Every statement is a SELECT, so no transaction or rollback is needed.
 */
class MedianAndPercentilesSpec extends NorthwindCoGateSpec {

    // --- 1. THE TYPICAL CUSTOMER ---------------------------------------------------------------------------------

    def "the UPSERT lesson hands over to this one: its article ends on the typical value, not just the average"() {
        expect:
        new File("../courses/learnsql/series2-intermediate/56-upsert-and-merge/56-upsert-and-merge.mdx").text
                .contains("**Good: the typical value, not just the average.**")
    }

    @Unroll
    def "[#engine] the-ask: the average customer 126193.54, the median 22978.10 — Coastal Stores, 60th of 119; 30 above the average"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("average-and-median-customer"))) == norm([[126193.54, 22978.10]])
        db.firstRow(CUSTOMER_TOTALS + '''
            , r AS (SELECT "CustomerID", ROW_NUMBER() OVER (ORDER BY "Total") AS rn FROM customer_totals)
            SELECT c."CompanyName" AS name, (SELECT COUNT(*) FROM customer_totals) AS n
            FROM r JOIN "Customers" c ON c."CustomerID" = r."CustomerID" WHERE r.rn = 60''').with { [it.name, it.n as int] } == ["Coastal Stores", 119]
        (cellsOf(db, CUSTOMER_TOTALS + '''
            SELECT SUM(CASE WHEN "Total" > (SELECT AVG("Total") FROM customer_totals) THEN 1 ELSE 0 END) FROM customer_totals''')[0] as int) == 30
        norm(rowsOf(db, CUSTOMER_TOTALS + ''', a AS (SELECT AVG("Total") AS avg FROM customer_totals)
            SELECT ROUND(CAST(MAX(CASE WHEN "Total" < avg THEN "Total" END) AS NUMERIC), 2),
                   ROUND(CAST(MIN(CASE WHEN "Total" > avg THEN "Total" END) AS NUMERIC), 2)
            FROM customer_totals, a''')) == norm([[121607.73, 175249.70]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-picture: 119 bars, smallest first; the 60th is Coastal Stores with 59 either side; 30 reach above the average; bars 89 and 90 are the closest two; the top five bring in a quarter"() {
        given:
        def db = sqlFor(engine)
        def totals = rowsOf(db, CUSTOMER_TOTALS + 'SELECT ROUND(CAST("Total" AS NUMERIC), 0) FROM customer_totals ORDER BY "Total"').collect { dec(it[0]) as long }

        expect:
        totals == TRAILER_CUSTOMERS
        totals.size() == 119 && totals[59] == 22978L
        totals.count { it < 22978L } == 59 && totals.count { it > 22978L } == 59
        totals.count { it > 126193.54G } == 30
        [totals[88], totals[89]] == [121608L, 175250L]
        dec(cellsOf(db, CUSTOMER_TOTALS + '''SELECT ROUND(CAST(100 * SUM(t) / (SELECT SUM("Total") FROM customer_totals) AS NUMERIC), 1)
            FROM (SELECT "Total" AS t FROM customer_totals ORDER BY "Total" DESC LIMIT 5) top5''')[0]) == 25.5G

        where:
        engine << ENGINES
    }

    // --- 1b. THE FIVE FUNCTIONS; WITHIN GROUP OR OVER ------------------------------------------------------------

    @Unroll
    def "[#engine] the-family: on the ten dairy prices, CONT 22.90, DISC 15.74, MODE 43.12 (two products), NTILE(4) 1,1,1,2,2,2,3,3,4,4, average 26.49, STDDEV 16.40"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, '''SELECT ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "UnitPrice") AS NUMERIC), 2),
                                  PERCENTILE_DISC(0.5) WITHIN GROUP (ORDER BY "UnitPrice"),
                                  MODE() WITHIN GROUP (ORDER BY "UnitPrice"),
                                  ROUND(CAST(AVG("UnitPrice") AS NUMERIC), 2),
                                  ROUND(CAST(STDDEV("UnitPrice") AS NUMERIC), 2)
                           FROM "Products" WHERE "CategoryID" = 4''')) == norm([[22.90, 15.74, 43.12, 26.49, 16.40]])
        rowsOf(db, '''SELECT NTILE(4) OVER (ORDER BY "UnitPrice", "ProductID") FROM "Products" WHERE "CategoryID" = 4
                      ORDER BY "UnitPrice", "ProductID"''').collect { it[0] as int } == [1, 1, 1, 2, 2, 2, 3, 3, 4, 4]
        (cellsOf(db, 'SELECT COUNT(*) FROM "Products" WHERE "CategoryID" = 4 AND "UnitPrice" = 43.12')[0] as int) == 2
        norm(rowsOf(db, 'SELECT "UnitPrice" FROM "Products" WHERE "CategoryID" = 4 ORDER BY "UnitPrice", "ProductID"')).collect { it[0] } ==
                DAIRY.collect { dec(it) }
        ((15.74G + 30.06G) / 2) == 22.90G

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] aggregate-or-window: the ten dairy prices as the table holds them, sorted; ten rows in, one value out, 22.90; NTILE keeps all ten rows"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, 'SELECT "UnitPrice" FROM "Products" WHERE "CategoryID" = 4 ORDER BY "ProductID"')).collect { it[0] } ==
                ["43.12", "43.12", "11.15", "9.38", "12.73", "30.06", "11.10", "15.74", "53.04", "35.47"].collect { dec(it) }
        norm(rowsOf(db, '''SELECT ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "UnitPrice") AS NUMERIC), 2)
                           FROM "Products" WHERE "CategoryID" = 4''')) == norm([[22.90]])
        rowsOf(db, 'SELECT "UnitPrice", NTILE(4) OVER (ORDER BY "UnitPrice", "ProductID") FROM "Products" WHERE "CategoryID" = 4').size() == 10

        where:
        engine << ENGINES
    }

    // --- 2. WITHIN GROUP; NOT ONE BIG ORDER ----------------------------------------------------------------------

    @Unroll
    def "[#engine] the-shape: 10,000 orders, average 1501.70, CONT 1320.88, DISC 1320.86"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("average-and-median-order"))) == norm([[1501.70, 1320.88, 1320.86]])
        (cellsOf(db, 'SELECT COUNT(DISTINCT "OrderID") FROM "Order Details"')[0] as int) == 10000

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] not-one-order: the largest, 6030.80, left out — 9,999 orders, 1501.25 (45 cents) and 1320.86"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("without-the-largest-order"))) == norm([[1501.25, 1320.86]])
        dec(cellsOf(db, ORDER_VALUES + 'SELECT ROUND(MAX("Value"), 2) FROM order_values')[0]) == 6030.80G
        (cellsOf(db, ORDER_VALUES + 'SELECT COUNT(*) FROM order_values WHERE "Value" < (SELECT MAX("Value") FROM order_values)')[0] as int) == 9999
        1501.70G - 1501.25G == 0.45G
        norm(rowsOf(db, ORDER_VALUES + ''', m AS (SELECT PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "Value") AS med FROM order_values)
            SELECT ROUND(CAST(AVG(CASE WHEN "Value" > med THEN "Value" - med END) AS NUMERIC), 2),
                   ROUND(CAST(AVG(CASE WHEN "Value" < med THEN med - "Value" END) AS NUMERIC), 2)
            FROM order_values, m''')) == norm([[918.12, 556.47]])
        Math.round((1501.70 / 1320.88 - 1) * 100) == 14

        where:
        engine << ENGINES
    }

    // --- 3. THE TWO MIDDLE ROWS; CONT AGAINST DISC ---------------------------------------------------------------

    @Unroll
    def "[#engine] middle-pair: rows 5,000 and 5,001 are orders 5923 (1320.86) and 7827 (1320.89); CONT is their average"() {
        given:
        def rows = rowsOf(sqlFor(engine), script("the-two-middle-rows"))

        expect:
        norm(rows) == norm([[5000, 5923, 1320.86], [5001, 7827, 1320.89]])
        (1320.86G + 1320.89G) / 2 == 1320.875G

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] dairy: ten prices, DISC 15.74, CONT 22.90 — and no product costs 22.90"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("dairy-disc-and-cont"))) == norm([[15.74, 22.90]])
        norm(rowsOf(db, 'SELECT "UnitPrice" FROM "Products" WHERE "CategoryID" = 4 ORDER BY "UnitPrice", "ProductID"')).collect { it[0] } ==
                DAIRY.collect { dec(it) }
        db.firstRow('''SELECT "CategoryName" AS c FROM "Categories" WHERE "CategoryID" = 4''').c == "Dairy Products"
        (cellsOf(db, 'SELECT COUNT(*) FROM "Products" WHERE "UnitPrice" = 22.90')[0] as int) == 0

        where:
        engine << ENGINES
    }

    // --- 4. A MEDIAN PER CATEGORY --------------------------------------------------------------------------------

    @Unroll
    def "[#engine] per-category: 8 rows, and in all 8 the average sits above the median"() {
        given:
        def rows = norm(rowsOf(sqlFor(engine), script("median-per-category")))

        expect:
        rows == norm([["Beverages", 21.57, 21.08], ["Condiments", 23.48, 19.39], ["Confections", 29.29, 26.06],
                      ["Dairy Products", 26.49, 22.90], ["Grains/Cereals", 13.11, 9.84], ["Meat/Poultry", 38.97, 33.61],
                      ["Produce", 17.20, 12.79], ["Seafood", 22.00, 16.18]])
        rows.every { it[1] > it[2] }

        where:
        engine << ENGINES
    }

    // --- 5. p95, p99 AND MODE; WHAT WAS COUNTED ------------------------------------------------------------------

    @Unroll
    def "[#engine] days-to-ship: average 4.83, median 5, p95 7, p99 20, most common 7; at least 95 orders in 100 within 7 days"() {
        given:
        def db = sqlFor(engine)
        def within7 = db.firstRow('''SELECT SUM(CASE WHEN CAST("ShippedDate" AS DATE) - CAST("OrderDate" AS DATE) <= 7 THEN 1 ELSE 0 END) AS w,
                                            COUNT("ShippedDate") AS n FROM "Orders"''')

        expect:
        norm(rowsOf(db, script("days-to-ship-percentiles"))) == norm([[4.83, 5, 7, 20, 7]])
        (within7.w as int) == 9339
        (within7.w as int) * 100 >= (within7.n as int) * 95

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] ship-picture: 23 bars, days 2 to 24, the trailer's; none at 8 to 14; 98 in 100 within 7 days; 193 at 15 to 24, 13 to 25 a day; the p99 is 20"() {
        given:
        def db = sqlFor(engine)
        def days = rowsOf(db, '''SELECT CAST("ShippedDate" AS DATE) - CAST("OrderDate" AS DATE) AS d, COUNT(*) AS n FROM "Orders"
                                 WHERE "ShippedDate" IS NOT NULL GROUP BY 1 ORDER BY 1''').collect { [it[0] as int, it[1] as int] }

        expect:
        days == TRAILER_DAYS
        days*.get(0).min() == 2 && days*.get(0).max() == 24
        days.findAll { it[0] >= 8 && it[0] <= 14 } == []
        Math.round(days.findAll { it[0] <= 7 }.sum { it[1] } * 100 / days.sum { it[1] }) == 98
        days.findAll { it[0] >= 15 }.sum { it[1] } == 193
        days.findAll { it[0] >= 15 }.every { it[1] >= 13 && it[1] <= 25 }
        days.findAll { it[0] <= 7 }.every { it[1] <= 1600 }
        (cellsOf(db, '''SELECT PERCENTILE_DISC(0.99) WITHIN GROUP (ORDER BY CAST("ShippedDate" AS DATE) - CAST("OrderDate" AS DATE))
                        FROM "Orders"''')[0] as int) == 20

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-nulls: 9,532 shipped of 10,000, 468 not shipped, and the p95 of the shipped, 7 — the same 468 orders the views lesson found with no invoice"() {
        given:
        def db = sqlFor(engine)
        def same = db.firstRow('''SELECT (SELECT COUNT(*) FROM "Orders" o LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
                                          WHERE i."InvoiceID" IS NULL) AS unbilled,
                                         (SELECT COUNT(*) FROM "Orders" o LEFT JOIN "Invoices" i ON i."OrderID" = o."OrderID"
                                          WHERE i."InvoiceID" IS NULL AND o."ShippedDate" IS NULL) AS both_''')

        expect:
        norm(rowsOf(db, script("days-to-ship-what-was-counted"))) == norm([[10000, 9532, 468, 7]])
        [same.unbilled as int, same.both_ as int] == [468, 468]

        where:
        engine << ENGINES
    }

    def "the views lesson's article says 468"() {
        expect:
        new File("../courses/learnsql/series2-intermediate/22-views/22-views.mdx").text.contains("**468 and 468 — the same.**")
    }

    // --- 6. NTILE BUCKETS ROWS -----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] ntile: dairy in quartiles of 3, 3, 2 and 2 rows; Alpine Butter and Heritage Gouda, both 43.12, land in 3 and 4"() {
        given:
        def db = sqlFor(engine)
        def rows = rowsOf(db, script("dairy-ntile-quartiles"))
        def untied = rowsOf(db, '''SELECT "ProductName", "Quartile" FROM (SELECT "ProductName", "UnitPrice",
                                         NTILE(4) OVER (ORDER BY "UnitPrice") AS "Quartile" FROM "Products" WHERE "CategoryID" = 4) q
                                   WHERE "UnitPrice" = 43.12''')

        expect:
        rows.collect { it[2] as int } == [1, 1, 1, 2, 2, 2, 3, 3, 4, 4]
        rows.findAll { dec(it[1]) == 43.12G }.collect { [it[0], it[2] as int] } == [["Alpine Butter", 3], ["Heritage Gouda", 4]]
        untied.collect { it[1] as int }.sort() == [3, 4]
        norm(rowsOf(db, '''SELECT ROUND(CAST(PERCENTILE_CONT(0.25) WITHIN GROUP (ORDER BY "UnitPrice") AS NUMERIC), 2),
                                  ROUND(CAST(PERCENTILE_CONT(0.75) WITHIN GROUP (ORDER BY "UnitPrice") AS NUMERIC), 2)
                           FROM "Products" WHERE "CategoryID" = 4''')) == norm([[11.55, 41.21]])

        where:
        engine << ENGINES
    }

    // --- 7. THE MEDIAN BY HAND -----------------------------------------------------------------------------------

    @Unroll
    def "[#engine] no-percentile: rn IN ((n + 1) / 2, (n + 2) / 2) — DuckDB keeps one row, 30.06; PostgreSQL two, 22.90"() {
        given:
        def db = sqlFor(engine)

        expect:
        norm(rowsOf(db, script("median-by-hand-integer-division"))) == norm(engine == "duckdb" ? [[1, 30.06]] : [[2, 22.90]])
        norm(rowsOf(db, 'SELECT (10 + 1) / 2, (10 + 2) / 2')) == norm(engine == "duckdb" ? [[5.5, 6]] : [[5, 6]])

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the-pair: rn BETWEEN n / 2.0 AND n / 2.0 + 1 — ten rows, two kept, 22.90; nine rows, one kept, 15.74"() {
        given:
        def db = sqlFor(engine)
        def nine = script("median-by-hand").replace('WHERE "CategoryID" = 4', 'WHERE "CategoryID" = 4 AND "ProductID" <> 76')

        expect:
        norm(rowsOf(db, script("median-by-hand"))) == norm([[2, 22.90]])
        norm(rowsOf(db, nine)) == norm([[1, 15.74]])
        (cellsOf(db, 'SELECT MAX("ProductID") FROM "Products" WHERE "CategoryID" = 4')[0] as int) == 76

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] PostgreSQL refuses ROUND(PERCENTILE_CONT(…), 2) — the reason for CAST … AS NUMERIC"() {
        given:
        def q = 'SELECT ROUND(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "UnitPrice"), 2) FROM "Products"'

        expect:
        refused(sqlFor(engine), q) == (engine == "postgres")

        where:
        engine << ENGINES
    }

    // --- 8. STDDEV, BESIDE THE MEDIAN ----------------------------------------------------------------------------

    @Unroll
    def "[#engine] spread-stddev: 1501.70, 1320.88 and a STDDEV of 935.34 (Series 1 · 25's promise); STDDEV is STDDEV_SAMP, 935.34 against STDDEV_POP's 935.30, and 16.40 against 15.56 on the ten dairy prices; orders 6954 (1000.11) and 8472 (2999.92) on the line"() {
        given:
        def db = sqlFor(engine)
        def ov = db.firstRow('''WITH ov AS (SELECT "OrderID", SUM("UnitPrice" * "Quantity" * (1 - "Discount")) AS v FROM "Order Details" GROUP BY "OrderID")
                                SELECT ROUND(STDDEV(v), 2) AS sd, ROUND(STDDEV_SAMP(v), 2) AS samp, ROUND(STDDEV_POP(v), 2) AS pop,
                                       (SELECT ROUND(v, 2) FROM ov WHERE "OrderID" = 6954) AS o6954,
                                       (SELECT ROUND(v, 2) FROM ov WHERE "OrderID" = 8472) AS o8472
                                FROM ov''')
        def dairy = db.firstRow('''SELECT ROUND(STDDEV_SAMP("UnitPrice"), 2) AS samp, ROUND(STDDEV_POP("UnitPrice"), 2) AS pop
                                   FROM "Products" WHERE "CategoryID" = 4''')

        expect:
        norm(rowsOf(db, script("average-median-stddev"))) == norm([[1501.70, 1320.88, 935.34]])
        norm([[ov.sd, ov.samp, ov.pop, ov.o6954, ov.o8472]]) == norm([[935.34, 935.34, 935.30, 1000.11, 2999.92]])
        norm([[dairy.samp, dairy.pop]]) == norm([[16.40, 15.56]])

        where:
        engine << ENGINES
    }

    // --- 9. THE TRAILER ------------------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the trailer: the 119 customers' totals, 89 below the average; the ten dairy prices; the days histogram, none at 8 to 14"() {
        given:
        def db = sqlFor(engine)
        def totals = rowsOf(db, CUSTOMER_TOTALS + 'SELECT ROUND(CAST("Total" AS NUMERIC), 0) FROM customer_totals ORDER BY "Total"').collect { dec(it[0]) as long }
        def days = rowsOf(db, '''SELECT CAST("ShippedDate" AS DATE) - CAST("OrderDate" AS DATE) AS d, COUNT(*) AS n FROM "Orders"
                                 WHERE "ShippedDate" IS NOT NULL GROUP BY 1 ORDER BY 1''').collect { [it[0] as int, it[1] as int] }

        expect:
        totals == TRAILER_CUSTOMERS
        totals.count { it < 126193.54 } == 89
        totals[59] == 22978
        days == TRAILER_DAYS
        days.sum { it[1] } == 9532
        days.findAll { it[0] >= 8 && it[0] <= 14 } == []

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the Short: the ten dairy prices on the shelf, in order and named; tag 5 Rustic Butter 15.74 is DISC, tags 5 and 6 average to CONT's 22.90, and no product costs 22.90"() {
        given:
        def db = sqlFor(engine)
        def shelf = rowsOf(db, 'SELECT "ProductName", "UnitPrice" FROM "Products" WHERE "CategoryID" = 4 ORDER BY "UnitPrice", "ProductID"')
                .collect { [it[0], dec(it[1])] }

        expect:
        shelf == SHORT_SHELF.collect { [it[0], dec(it[1])] }
        shelf[4] == ["Rustic Butter", dec(15.74G)] && shelf[5] == ["Highland Yoghurt", dec(30.06G)]
        norm(rowsOf(db, script("dairy-disc-and-cont"))) == norm([[15.74, 22.90]])
        ((15.74G + 30.06G) / 2) == 22.90G
        (cellsOf(db, 'SELECT COUNT(*) FROM "Products" WHERE "UnitPrice" = 22.90')[0] as int) == 0

        where:
        engine << ENGINES
    }

    // --- 9b. THE ARTICLE'S OWN NOTES ------------------------------------------------------------------------------

    @Unroll
    def "[#engine] the article: freight 69.31 against 46.77; one order of 2,000,000 makes the average 1701.53 and moves the median a cent; the tied dairy pair's PERCENT_RANK and CUME_DIST; the top five's quarter; the days' shape"() {
        given:
        def db = sqlFor(engine)
        def ranks = rowsOf(db, '''SELECT "ProductName",
                   ROUND(CAST(PERCENT_RANK() OVER (ORDER BY "UnitPrice") AS NUMERIC), 3),
                   ROUND(CAST(CUME_DIST() OVER (ORDER BY "UnitPrice") AS NUMERIC), 3)
            FROM "Products" WHERE "CategoryID" = 4 ORDER BY "UnitPrice", "ProductID"''')

        expect:
        norm(rowsOf(db, script("freight-average-and-median"))) == norm([[69.31, 46.77]])
        norm(rowsOf(db, ORDER_VALUES + '''SELECT ROUND(CAST(AVG(v) AS NUMERIC), 2),
                   ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY v) AS NUMERIC), 2)
            FROM (SELECT "Value" AS v FROM order_values UNION ALL SELECT 2000000) x''')) == norm([[1701.53, 1320.89]])
        [dec(ranks[0][1]), dec(ranks[0][2])] == [0G, 0.1G].collect { dec(it) }
        ranks[7..8].collect { [it[0], dec(it[1]), dec(it[2])] } == [["Alpine Butter", dec(0.778G), dec(0.9G)], ["Heritage Gouda", dec(0.778G), dec(0.9G)]]
        [dec(ranks[9][1]), dec(ranks[9][2])] == [1G, 1G].collect { dec(it) }
        dec(cellsOf(db, CUSTOMER_TOTALS + '''SELECT ROUND(CAST(100 * SUM(t) / (SELECT SUM("Total") FROM customer_totals) AS NUMERIC), 1)
            FROM (SELECT "Total" AS t FROM customer_totals ORDER BY "Total" DESC LIMIT 5) top5''')[0]) == 25.5G
        TRAILER_DAYS.findAll { it[0] >= 2 && it[0] <= 7 }.every { it[1] >= 1515 && it[1] <= 1600 }
        TRAILER_DAYS.findAll { it[0] < 2 } == []
        TRAILER_DAYS.findAll { it[0] >= 15 }.sum { it[1] } == 193
        TRAILER_DAYS.findAll { it[0] <= 7 }.sum { it[1] } == 9339
        Math.round(9339 * 100 / 9532) == 98

        where:
        engine << ENGINES
    }

    // --- 10. THE DATA FACTS, AND WHAT THE KOANS STAND ON ---------------------------------------------------------

    @Unroll
    def "[#engine] the dataset is Northwind Company S"() {
        expect:
        ['Orders': 10000, 'Order Details': 25233, 'Customers': 120, 'Employees': 29, 'Products': 80, 'Categories': 8, 'Suppliers': 20,
         'Shippers': 4].every { t, n ->
            (sqlFor(engine).firstRow("SELECT count(*) AS n FROM \"${t}\"".toString()).n as int) == n
        }

        where:
        engine << ENGINES
    }

    @Unroll
    def "[#engine] the koan comments' facts are true"() {
        given:
        def db = sqlFor(engine)
        def one = { String q -> cellsOf(db, q)[0] }

        expect: "the schema notes: 10 products in every category; 2 is Condiments, 3 Confections; 4 couriers"
        db.rows('''SELECT "CategoryID" AS c, count(*) AS n FROM "Products" GROUP BY "CategoryID"''').every { (it.n as int) == 10 }
        db.rows('''SELECT "CategoryName" AS n FROM "Categories" WHERE "CategoryID" IN (2, 3) ORDER BY "CategoryID"''').collect { it.n } == ["Condiments", "Confections"]
        (one('SELECT COUNT(*) FROM "Orders" o JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"') as int) == 10000

        and: "koan 1: 25,233 lines, an average of 37.85 units; 12,834 of them (at least half) for 28 or fewer"
        dec(one('SELECT ROUND(AVG("Quantity"), 2) FROM "Order Details"')) == 37.85G
        (one('SELECT SUM(CASE WHEN "Quantity" <= 28 THEN 1 ELSE 0 END) FROM "Order Details"') as int) == 12834

        and: "koan 2: the confections' ten prices, in order"
        rowsOf(db, 'SELECT "UnitPrice" FROM "Products" WHERE "CategoryID" = 3 ORDER BY "UnitPrice", "ProductID"').collect { dec(it[0]) } ==
                CONFECTIONS.collect { dec(it) }

        and: "koan 5: 9,000 of the 10,000 orders' freight is at or under the p90, 122.69"
        (one('SELECT SUM(CASE WHEN "Freight" <= 122.69 THEN 1 ELSE 0 END) FROM "Orders"') as int) == 9000

        and: "koan 6: 2,577 orders have a ship region; their median freight on their own is 45.16"
        (one('SELECT COUNT("ShipRegion") FROM "Orders"') as int) == 2577
        dec(one('''SELECT ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY "Freight") AS NUMERIC), 2)
                   FROM "Orders" WHERE "ShipRegion" IS NOT NULL''')) == 45.16G

        and: "koan 8: the condiments' rows 5 and 6 are 18.48 and 20.30; the whole-number form keeps one row on DuckDB as the lesson runs it, and two with the koans' whole-number division on"
        rowsOf(db, 'SELECT "UnitPrice" FROM "Products" WHERE "CategoryID" = 2 ORDER BY "UnitPrice", "ProductID"').collect { dec(it[0]) }[4..5] ==
                [18.48G, 20.30G].collect { dec(it) }
        norm(rowsOf(db, CONDIMENTS_BY_HAND.replace("___", "rn IN ((n + 1) / 2, (n + 2) / 2)"))) ==
                norm(engine == "duckdb" ? [[1, 20.30]] : [[2, 19.39]])
        engine != "duckdb" || koansDivision(db) == norm([[2, 19.39]])

        and: "koan 10: DISC would give other answers for two couriers"
        norm(rowsOf(db, '''SELECT s."CompanyName", PERCENTILE_DISC(0.9) WITHIN GROUP (ORDER BY o."Freight")
                           FROM "Orders" o JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
                           GROUP BY s."ShipperID", s."CompanyName" ORDER BY s."ShipperID"''')).collect { it[1] } ==
                [121.99G, 129.32G, 122.90G, 119.23G].collect { dec(it) }

        where:
        engine << ENGINES
    }

    // --- 11. THE KOAN FILE ITSELF, WALKED AS WRITTEN ------------------------------------------------------------

    @Unroll
    def "[#engine] koan file, as written: all ten koans, in order, return exactly what they claim"() {
        expect:
        walkKoans(engine, sqlFor(engine)) == []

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
        def koans = loader.parseClass(koansSource(), "MedianAndPercentilesKoans.groovy")

        then:
        koans.name == "datazeus.learnsql.series2._58.MedianAndPercentilesKoans"
        koans.superclass.name == "datazeus._internal.NorthwindCoKoanBase"

        cleanup:
        loader?.close()
    }

    def "the koans file matches the video's koans slide: ten koans, its three names, three predictions, a whole one last"() {
        given:
        def titles = (koansSource() =~ /(?m)^    def "(.+?)"\(\)/).collect { it[1] }

        expect:
        titles == (ANSWERS.keySet() as List)
        titles.size() == 10
        titles[0] == "WITHIN GROUP: the median order line"
        titles[1] == "predict: DISC and CONT, ten confections"
        titles[2] == "a median per category: the order lines"
        titles.findAll { it.startsWith("predict:") } == [titles[1], titles[3], titles[5]]
        checkSql(titles[9]).trim() == "___"
        koansSource().contains("extends NorthwindCoKoanBase")
    }

    def "the video's editor mock quotes koan 1 verbatim, on the line its caret names"() {
        // ED_CODE, ED_CARET ("Ln : 82   Col : 41") and animFill (ANSWER WITHIN GROUP (ORDER BY "Quantity"))
        // hard-code koan 1's blank.
        given:
        def lines = koansSource().split("\n")

        expect:
        lines[81] == '            SELECT PERCENTILE_DISC(0.5) ___ AS "Median quantity"'
        lines[81].indexOf("___") == 40
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static final String CUSTOMER_TOTALS = '''
        WITH customer_totals AS (
          SELECT o."CustomerID", SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS "Total"
          FROM "Orders" o JOIN "Order Details" d ON d."OrderID" = o."OrderID"
          GROUP BY o."CustomerID"
        )
    '''

    private static final String ORDER_VALUES = '''
        WITH order_values AS (
          SELECT "OrderID", SUM("UnitPrice" * "Quantity" * (1 - "Discount")) AS "Value"
          FROM "Order Details" GROUP BY "OrderID"
        )
    '''

    private static final String CONDIMENTS_BY_HAND = '''
        WITH d AS (
          SELECT "UnitPrice", ROW_NUMBER() OVER (ORDER BY "UnitPrice", "ProductID") AS rn, COUNT(*) OVER () AS n
          FROM "Products" WHERE "CategoryID" = 2
        )
        SELECT COUNT(*), ROUND(CAST(AVG("UnitPrice") AS NUMERIC), 2) FROM d WHERE ___
    '''

    /** The Short's shelf (shorts/learnsql-series2-58-short-median, SHELF): Dairy Products, cheapest first. */
    private static final List<List> SHORT_SHELF = [["Heritage Butter", "9.38"], ["Classic Feta", "11.10"], ["Island Cheddar", "11.15"],
        ["Harvest Butter", "12.73"], ["Rustic Butter", "15.74"], ["Highland Yoghurt", "30.06"], ["Coastal Parmesan", "35.47"],
        ["Alpine Butter", "43.12"], ["Heritage Gouda", "43.12"], ["Smoked Feta", "53.04"]]

    private static final List<String> DAIRY = ["9.38", "11.10", "11.15", "12.73", "15.74", "30.06", "35.47", "43.12", "43.12", "53.04"]
    private static final List<String> CONFECTIONS = ["7.86", "8.41", "15.50", "17.57", "20.20", "31.92", "41.48", "49.17", "50.02", "50.73"]

    /** The trailer's dot strip: the 119 customers' totals, rounded to the unit, smallest first (intro.tsx, CUSTOMERS). */
    private static final List<Long> TRAILER_CUSTOMERS = [466, 1239, 1663, 1769, 2441, 2616, 2774, 3498, 3540, 4007, 4347, 4425, 4860, 4961, 5053,
        5762, 5824, 5848, 6211, 7240, 7854, 7909, 8153, 8283, 8579, 9006, 9176, 9729, 9798, 9944, 10353, 10411, 10480, 10736, 11251, 11620,
        11733, 12094, 12291, 12744, 13746, 13813, 14275, 14449, 14458, 14699, 14747, 15326, 16421, 17459, 17923, 18024, 18301, 18729, 19607,
        20329, 21608, 21668, 22110, 22978, 24980, 26698, 27729, 29389, 30071, 31292, 31460, 32396, 32969, 33606, 35408, 35743, 36866, 39026,
        40675, 45752, 51577, 66462, 73924, 77568, 80480, 87928, 90241, 91478, 102605, 105492, 111320, 111436, 121608, 175250, 186853,
        190596, 190734, 209435, 218568, 220161, 232002, 239492, 240109, 243725, 266861, 271948, 315270, 320741, 328298, 404086, 489641,
        501334, 523641, 564481, 584850, 593057, 642661, 690987, 698502, 769443, 783579, 786023, 797164].collect { it as long }

    /** The trailer's histogram: days from order to shipping, and how many orders (intro.tsx, DAYS). */
    private static final List<List<Integer>> TRAILER_DAYS = [[2, 1515], [3, 1547], [4, 1540], [5, 1567], [6, 1570], [7, 1600], [15, 19],
        [16, 25], [17, 16], [18, 21], [19, 13], [20, 24], [21, 17], [22, 18], [23, 24], [24, 16]]

    private static String script(String name) {
        new File("../courses/learnsql/series2-intermediate/58-median-and-percentiles/scripts/${name}.sql").text
    }

    /** True when the engine refuses the query. */
    private static boolean refused(Sql db, String q) {
        try { db.rows(q); false } catch (SQLException ignored) { true }
    }

    private static String koansSource() {
        new File("src/koans/groovy/datazeus/learnsql/series2/_58/MedianAndPercentilesKoans.groovy").text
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

    /** The queries a koan runs for you, in order: rows('''…''') — a prediction's. */
    private static List<String> givenQueries(String title) {
        (koanBody(title) =~ /(?s)rows\('''(.*?)'''\)/).collect { it[1] }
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
     * they claim (empty = all green). A prediction koan's given query is run and its cells compared with
     * the answers; every other koan's blank is filled and its result compared with shouldReturn's — a
     * single value (koan 1) with the first cell, a row list with the rows.
     */
    private List<String> walkKoans(String engine, Sql sql) {
        def failures = []
        ANSWERS.each { title, answers ->
            if (title.startsWith("predict:")) {
                def actual = givenQueries(title).collectMany { q -> cellsOf(sql, q) }.collect { plain(it) }
                if (actual != answers.collect { dec(it) }) failures << "${title}: ${actual} vs ${answers}".toString()
                return
            }
            String filled = fill(checkSql(title), answers)
            def expected = expectedOf(title)
            if (!(expected instanceof List)) {
                def got = cellsOf(sql, filled)[0]
                if (engine == "duckdb" && got != expected) failures << "${title} [KoanBase ==]: ${got} vs ${expected}".toString()
                if (plain(got) != plain(expected)) failures << "${title}: ${got} vs ${expected}".toString()
                return
            }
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

    /** The expected value shouldReturn declares: a row list or a single value, followed by the SQL. */
    private static Object expectedOf(String title) {
        def m = (koanBody(title) =~ /(?s)shouldReturn\(\s*(\[.*?\]|[^,\[]+?)\s*,\s*'''/)
        assert m.find(): "koan '${title}' declares no expected value"
        Eval.me(m.group(1))
    }

    private static List norm(List rows) { rows.collect { r -> (r as List).collect { plain(it) } } }

    /** THE INTENDED ANSWER FOR EACH BLANK, in koan order (fill-s258-koans.py in the kit used the same). */
    private static final Map<String, List<String>> ANSWERS = [
            "WITHIN GROUP: the median order line"                          : ['WITHIN GROUP (ORDER BY "Quantity")'],
            "predict: DISC and CONT, ten confections"                      : ["20.20", "26.06"],
            "a median per category: the order lines"                       : ['PERCENTILE_DISC(0.5) WITHIN GROUP (ORDER BY d."Quantity")'],
            "predict: one value, or every row"                             : ["1", "10"],
            "a percentile: freight's p90"                                  : ['ROUND(CAST(PERCENTILE_CONT(0.9) WITHIN GROUP (ORDER BY "Freight") AS NUMERIC), 2)'],
            "predict: a median over NULLs"                                 : ["10000", "45.16"],
            "NTILE: the products in four quartiles"                        : ['NTILE(4) OVER (ORDER BY "UnitPrice", "ProductID")'],
            "the median by hand: the condiments"                           : ["rn BETWEEN n / 2.0 AND n / 2.0 + 1"],
            "STDDEV: the confections' spread, two ways"                    : ['STDDEV_SAMP("UnitPrice")', 'STDDEV_POP("UnitPrice")'],
            "write the whole thing: freight per courier, median and p90"   : ['''SELECT s."CompanyName",
                   ROUND(CAST(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY o."Freight") AS NUMERIC), 2) AS "Median",
                   ROUND(CAST(PERCENTILE_CONT(0.9) WITHIN GROUP (ORDER BY o."Freight") AS NUMERIC), 2) AS "p90"
            FROM "Orders" o
            JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
            GROUP BY s."ShipperID", s."CompanyName"
            ORDER BY s."ShipperID"'''],
    ]

    private static Object plain(Object v) {
        v == null ? null : (v instanceof Number ? dec(v) : v)
    }

    /** Koan 8's whole-number form with the koans' setting (NorthwindCoKoanBase: SET integer_division = true),
     *  then the setting off again, so the gate's DuckDB divides as the lesson's does for every other test. */
    private List koansDivision(Sql db) {
        db.execute("SET integer_division = true")
        try {
            norm(rowsOf(db, CONDIMENTS_BY_HAND.replace("___", "rn IN ((n + 1) / 2, (n + 2) / 2)")))
        } finally {
            db.execute("SET integer_division = false")
        }
    }

    private static BigDecimal dec(Object v) { new BigDecimal(v.toString()).stripTrailingZeros() }
}
