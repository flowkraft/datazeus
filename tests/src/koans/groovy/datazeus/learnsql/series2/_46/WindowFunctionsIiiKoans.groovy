package datazeus.learnsql.series2._46

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 46   Window Functions III            ║
 * ║                                   Running Totals & Frames                ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _46  (Windows)   ./zeus.sh koans learnsql series2 _46  (macOS/Linux)
 *
 * KOANS 3, 7 AND 9 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     SUM(column) OVER (ORDER BY …)                     <- the total so far
 *     SUM(column) OVER (PARTITION BY … ORDER BY …)      <- so far, started again for each group
 *     AVG(column) OVER (ORDER BY … ROWS BETWEEN … AND …)   <- the rows you name
 *     … RANGE BETWEEN INTERVAL '…' PRECEDING AND …      <- a distance on the ORDER BY, not rows
 *
 *   1. AN ORDER BY IN THE OVER MAKES A RUNNING TOTAL: each row adds itself to the rows before
 *      it. PARTITION BY starts it again for each group: each product, each year.
 *   2. WITH AN ORDER BY, THE DEFAULT FRAME IS RANGE, from the first row to this one: every row
 *      that ties on the ORDER BY is taken at once, and gets the same figure. Say the frame in
 *      ROWS to go one row at a time, and give the ORDER BY a second key that cannot tie, like
 *      an ID.
 *   3. YOU CHOOSE THE FRAME: so many rows before, so many after, from the first row, to the
 *      last. ROWS counts rows; RANGE measures the ORDER BY's value, so on dates it counts days.
 *   4. LAST_VALUE READS THE FRAME'S LAST ROW, and the default frame ends at the current row:
 *      for the real last value, the frame must reach the end. FIRST_VALUE has no such trap.
 *   5. A WHERE BEFORE THE WINDOW TAKES ROWS AWAY FROM IT, frames too (Window Functions II): when
 *      a frame must reach back past the filter, run the window in a WITH step and filter outside.
 *   6. THE LINE NEED NOT BE A DATE: order the rows by any value, the biggest first if you like,
 *      and "so far" means from the top of that line down. A frame can also stop before this row.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS. The lesson looks at the orders
 * per month and their running total, December's orders day by day, one customer's orders and
 * freight, the weeks of 2024, the record month, and the customers who bring in half of the
 * orders. Here you read 2023's invoices and freight, the stock movements of the drinks, one
 * drink's sales and prices, five years of freight records, and every product's units sold.
 *
 * TWELVE KOANS, EASIEST FIRST:
 *   1    running total: 2023's freight, month by month
 *   2    PARTITION BY: each drink's stock, movement by movement
 *   3    predict: the default frame on a day with two movements
 *   4    ROWS: Highland Cider's stock, one movement at a time
 *   5    the frame in your words: 2023's invoices, each month between its neighbours
 *   6    days, not rows: Alpine Ale's sales in the 30 days up to each one
 *   7    predict: FIRST_VALUE and LAST_VALUE with no frame
 *   8    LAST_VALUE: Alpine Ale's latest price beside every change
 *   9    predict: a 3-month average in January
 *  10    a frame that stops early: the months that broke the freight record
 *  11    not a date: the products that sell half of all the units
 *  12    write the whole thing: 2023's first quarter of freight, so far this year and on average
 *
 * (LAG, LEAD and month over month are Window Functions II's koans: WindowFunctionsIiKoans, _45.)
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Products" — 80 rows, ten in each category. "ProductID", "ProductName", "CategoryID"
 *     (1 = Beverages), "UnitPrice", "UnitsInStock".
 *   "PriceChanges" — 255 rows, one per change of a product's price, 2020-03-05 .. 2024-11-04.
 *     "PriceChangeID", "ProductID", "ChangedDate" (a DATE), "OldPrice", "NewPrice". Every one
 *     of the 80 products changed price at least once; no product changed price twice on one day.
 *   "Invoices" — 9,532 rows, one per invoiced order. "InvoiceID", "OrderID", "InvoiceDate" (a
 *     DATE), "Amount", "Freight", "PaidDate".
 *   "StockMovements" — 29,264 rows, one per movement of stock in (+) or out (-). "MovementID",
 *     "ProductID", "MovementDate" (a DATE: a product can move several times in one day),
 *     "MovementType" ('Receipt', 'Sale', 'Return', 'Adjustment'), "Quantity". A product's
 *     movements add up to its "UnitsInStock".
 *   Two DATEs subtract into a whole number of days: DATE '2024-03-10' - DATE '2023-10-15' = 147.
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class WindowFunctionsIiiKoans extends NorthwindCoKoanBase {

    // 1) RUNNING TOTAL. 2023's freight per month, and beside each month the freight so far. Fill in
    //    the SUM(…) OVER (…).
    //    (The year's freight: 150119.17 by December. The months are summed unrounded and
    //    rounded once, at the end.)
    def "running total: 2023's freight, month by month"() {
        expect:
        shouldReturn([[10, 12164.32, 119829.74], [11, 13845.36, 133675.10], [12, 16444.07, 150119.17]], '''
            WITH monthly AS (
              SELECT EXTRACT(MONTH FROM "InvoiceDate") AS "Month", SUM("Freight") AS "Freight"
              FROM "Invoices"
              WHERE "InvoiceDate" >= DATE '2023-01-01' AND "InvoiceDate" < DATE '2024-01-01'
              GROUP BY "Month"
            ), running AS (
              SELECT "Month", ROUND("Freight", 2) AS "Freight",
                     ROUND(___, 2) AS "Freight so far"
              FROM monthly
            )
            SELECT * FROM running
            WHERE "Month" >= 10
            ORDER BY "Month"
        ''')
    }

    // 2) PARTITION BY: A RUNNING TOTAL PER GROUP. Each drink's stock, movement by movement: the
    //    running sum of "Quantity", started again for every product. The outer query keeps each
    //    drink's LAST movement, where the running stock should be exactly its "UnitsInStock".
    //    Fill in the PARTITION BY of the running stock.
    //    (Ten drinks, and every running stock lands on the shelf's count: Alpine Ale 88.)
    def "PARTITION BY: each drink's stock, movement by movement"() {
        expect:
        shouldReturn([["Alpine Ale", 88, 88], ["Classic Tonic", 51, 51], ["Golden Ale", 40, 40], ["Highland Ale", 17, 17],
                      ["Highland Cider", 18, 18], ["Island Ale", 27, 27], ["Meadow Cider", 68, 68], ["Nordic Ale", 99, 99],
                      ["Smoked Cider", 77, 77], ["Spiced Cola", 53, 53]], '''
            WITH running AS (
              SELECT p."ProductName", p."UnitsInStock",
                     SUM(m."Quantity") OVER (PARTITION BY ___
                                             ORDER BY m."MovementDate", m."MovementID"
                                             ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS "Running stock",
                     ROW_NUMBER() OVER (PARTITION BY m."ProductID"
                                        ORDER BY m."MovementDate" DESC, m."MovementID" DESC) AS rn
              FROM "StockMovements" m
              JOIN "Products" p ON p."ProductID" = m."ProductID"
              WHERE p."CategoryID" = 1
            )
            SELECT "ProductName", "Running stock", "UnitsInStock"
            FROM running
            WHERE rn = 1
            ORDER BY "ProductName"
        ''')
    }

    // 3) PREDICT: THE DEFAULT FRAME ON A DAY WITH TWO MOVEMENTS. Highland Cider (product 1) had
    //    114 in stock at the end of 2022-06-07. On 2022-06-08 it moved twice: a sale of 79
    //    (movement 12925), then a receipt of 6 (movement 12926). Its running stock, ordered by the
    //    date alone with the default frame, and ordered by date and movement with ROWS.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · the default frame's running stock on movement 12925 (the sale)
    //      · the ROWS frame's running stock on movement 12925
    //      · the default frame's running stock on movement 12926 (the receipt)
    def "predict: the default frame on a day with two movements"() {
        given: "the two frames, on the two movements of that day"
        def day = rows('''
            WITH running AS (
              SELECT "MovementID",
                     SUM("Quantity") OVER (ORDER BY "MovementDate") AS by_default,
                     SUM("Quantity") OVER (ORDER BY "MovementDate", "MovementID"
                                           ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS by_rows
              FROM "StockMovements"
              WHERE "ProductID" = 1
            )
            SELECT MAX(CASE WHEN "MovementID" = 12925 THEN by_default END),
                   MAX(CASE WHEN "MovementID" = 12925 THEN by_rows END),
                   MAX(CASE WHEN "MovementID" = 12926 THEN by_default END)
            FROM running
        ''')[0]

        expect:
        day[0] == ___
        day[1] == ___
        day[2] == ___
    }

    // 4) ROWS: ONE MOVEMENT AT A TIME. Highland Cider's running stock, row by row, up to
    //    2022-12-03, another day with two movements: the last three movements, newest first. Fill
    //    in the frame, from the first row to this one, counted in ROWS.
    //    (A receipt of 150 on 2022-11-03 took the stock to 167. On 2022-12-03 a sale of 143 took
    //    it to 24, then a receipt of 6 to 30. With the movement ID in the ORDER BY nothing ties,
    //    so RANGE would give the same rows here: say ROWS anyway, it is what you mean.)
    def "ROWS: Highland Cider's stock, one movement at a time"() {
        expect:
        shouldReturn([[15615, 6, 30], [15614, -143, 24], [15023, 150, 167]], '''
            SELECT "MovementID", "Quantity",
                   SUM("Quantity") OVER (ORDER BY "MovementDate", "MovementID"
                                         ___) AS "Stock"
            FROM "StockMovements"
            WHERE "ProductID" = 1 AND "MovementDate" <= DATE '2022-12-03'
            ORDER BY "MovementDate" DESC, "MovementID" DESC
            LIMIT 3
        ''')
    }

    // 5) THE FRAME, IN YOUR WORDS. 2023's invoices per month, and beside each month the average
    //    of three: the month before, the month itself and the month after. Fill in the frame.
    //    (June's 153 invoices sit between May's 171 and July's 176: 166.7 on average. January has
    //    no month before it in 2023, so its frame holds two months, and so does December's.)
    def "the frame in your words: 2023's invoices, each month between its neighbours"() {
        expect:
        shouldReturn([[1, 195, 191.0], [6, 153, 166.7], [12, 247, 223.0]], '''
            WITH monthly AS (
              SELECT EXTRACT(MONTH FROM "InvoiceDate") AS "Month", COUNT(*) AS "Invoices"
              FROM "Invoices"
              WHERE "InvoiceDate" >= DATE '2023-01-01' AND "InvoiceDate" < DATE '2024-01-01'
              GROUP BY "Month"
            ), averaged AS (
              SELECT "Month", "Invoices",
                     ROUND(AVG("Invoices") OVER (ORDER BY "Month" ___), 1) AS "With its neighbours"
              FROM monthly
            )
            SELECT * FROM averaged
            WHERE "Month" IN (1, 6, 12)
            ORDER BY "Month"
        ''')
    }

    // 6) DAYS, NOT ROWS. Alpine Ale's sales: the 'Sale' movements, whose "Quantity" is negative,
    //    so -"Quantity" is the number sold. Beside each sale, the units sold in the 30 days up to
    //    it: that day and the 30 before. Its sales are days or weeks apart, so no number of rows
    //    says "30 days". Fill in how far back the RANGE frame reaches, written the way THE SHAPE
    //    above writes it: DuckDB also takes a bare 30 here, and PostgreSQL refuses it.
    //    (16 December 2023 takes in the sales from 16 November on: 69 units. Christmas Eve had two
    //    sales, 17 and 18: RANGE takes the whole day at once, so both say 88.)
    def "days, not rows: Alpine Ale's sales in the 30 days up to each one"() {
        expect:
        shouldReturn([[22350, 18, 69], [22518, 17, 88], [22519, 18, 88]], '''
            WITH sales AS (
              SELECT m."MovementID", m."MovementDate", -m."Quantity" AS "Sold",
                     SUM(-m."Quantity") OVER (ORDER BY m."MovementDate"
                                              RANGE BETWEEN ___ PRECEDING AND CURRENT ROW) AS "Sold in 30 days"
              FROM "StockMovements" m
              JOIN "Products" p ON p."ProductID" = m."ProductID"
              WHERE p."ProductName" = 'Alpine Ale' AND m."MovementType" = 'Sale'
            )
            SELECT "MovementID", "Sold", "Sold in 30 days"
            FROM sales
            WHERE "MovementDate" >= DATE '2023-12-15' AND "MovementDate" < DATE '2024-01-01'
            ORDER BY "MovementDate", "MovementID"
        ''')
    }

    // 7) PREDICT: FIRST_VALUE AND LAST_VALUE WITH NO FRAME. Alpine Ale's five price changes,
    //    oldest first, set its price to 31.00, 32.53, 35.09, 36.76 and, the latest, 39.10. Beside
    //    each change: FIRST_VALUE and LAST_VALUE of the new price, ordered by the date, and no
    //    frame written.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · on how many of the five rows does LAST_VALUE say 39.10?
    //      · on how many does FIRST_VALUE say 31.00?
    def "predict: FIRST_VALUE and LAST_VALUE with no frame"() {
        given: "the two functions, counted"
        def counts = rows('''
            WITH alpine AS (
              SELECT LAST_VALUE(pc."NewPrice") OVER (ORDER BY pc."ChangedDate") AS "Last",
                     FIRST_VALUE(pc."NewPrice") OVER (ORDER BY pc."ChangedDate") AS "First"
              FROM "PriceChanges" pc
              JOIN "Products" p ON p."ProductID" = pc."ProductID"
              WHERE p."ProductName" = 'Alpine Ale'
            )
            SELECT SUM(CASE WHEN "Last" = 39.10 THEN 1 ELSE 0 END),
                   SUM(CASE WHEN "First" = 31.00 THEN 1 ELSE 0 END)
            FROM alpine
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
    }

    // 8) LAST_VALUE, TO THE END. Beside each of Alpine Ale's price changes, its latest price, read
    //    with LAST_VALUE, and beside that the price the "Products" table holds today, to check it.
    //    Fill in where the frame ends.
    //    (Every row should say 39.10 twice. DuckDB shows prices with four decimals.)
    def "LAST_VALUE: Alpine Ale's latest price beside every change"() {
        expect:
        shouldReturn([[31.00, 39.10, 39.10], [32.53, 39.10, 39.10], [35.09, 39.10, 39.10],
                      [36.76, 39.10, 39.10], [39.10, 39.10, 39.10]], '''
            SELECT pc."NewPrice",
                   LAST_VALUE(pc."NewPrice") OVER (ORDER BY pc."ChangedDate"
                                                   ROWS BETWEEN UNBOUNDED PRECEDING AND ___) AS "Latest price",
                   p."UnitPrice" AS "Price today"
            FROM "PriceChanges" pc
            JOIN "Products" p ON p."ProductID" = pc."ProductID"
            WHERE p."ProductName" = 'Alpine Ale'
            ORDER BY pc."ChangedDate"
        ''')
    }

    // 9) PREDICT: A 3-MONTH AVERAGE IN JANUARY. 2023's invoices per month, the WHERE keeping 2023
    //    only, and a 3-month moving average: this month and the two before. The facts you need:
    //    2023 had 195 invoices in January, 187 in February, 186 in March.
    //    BEFORE you run anything, replace each ___ with your answer:
    //     · January's 3-month average
    //     · February's 3-month average
    def "predict: a 3-month average in January"() {
        given: "the moving average, 2023 only"
        def averages = rows('''
            WITH monthly AS (
              SELECT EXTRACT(MONTH FROM "InvoiceDate") AS "Month", COUNT(*) AS "Invoices"
              FROM "Invoices"
              WHERE "InvoiceDate" >= DATE '2023-01-01' AND "InvoiceDate" < DATE '2024-01-01'
              GROUP BY "Month"
            ), averaged AS (
              SELECT "Month", ROUND(AVG("Invoices") OVER (ORDER BY "Month"
                                                          ROWS BETWEEN 2 PRECEDING AND CURRENT ROW), 1) AS "3-month average"
              FROM monthly
            )
            SELECT MAX(CASE WHEN "Month" = 1 THEN "3-month average" END),
                   MAX(CASE WHEN "Month" = 2 THEN "3-month average" END)
            FROM averaged
        ''')[0]

        expect:
        averages[0] == ___
        averages[1] == ___
    }

    // 10) A FRAME THAT STOPS EARLY. Every month's freight, January 2020 to December 2024, beside
    //     the best month BEFORE it: a month whose freight is higher broke the record, and the
    //     outer query keeps those months. Fill in the frame of the MAX, so that it holds every
    //     month before this one, and not this one.
    //     (January 2020 has no month before it, so it has nothing to beat. Seven months broke the
    //     record; the last, November 2024, beat December 2022's 16463.12.)
    def "a frame that stops early: the months that broke the freight record"() {
        expect:
        shouldReturn([[2020, 3, 10012.69, 8505.19], [2020, 5, 11282.91, 10012.69], [2020, 11, 12031.62, 11282.91],
                      [2020, 12, 12837.48, 12031.62], [2021, 11, 15015.93, 12837.48], [2022, 12, 16463.12, 15015.93],
                      [2024, 11, 20241.68, 16463.12]], '''
            WITH monthly AS (
              SELECT date_trunc('month', "InvoiceDate") AS "Month", SUM("Freight") AS "Freight"
              FROM "Invoices"
              GROUP BY 1
            ), records AS (
              SELECT "Month", "Freight",
                     MAX("Freight") OVER (ORDER BY "Month" ___) AS "Best before"
              FROM monthly
            )
            SELECT EXTRACT(YEAR FROM "Month") AS "Year", EXTRACT(MONTH FROM "Month") AS "Month number",
                   ROUND("Freight", 2) AS "Freight", ROUND("Best before", 2) AS "Best before"
            FROM records
            WHERE "Freight" > "Best before"
            ORDER BY "Month"
        ''')
    }

    // 11) THE LINE NEED NOT BE A DATE. Which products sell half of all the units? Put the
    //     products in a line, the best seller first, and add up their units as you go down. The
    //     outer query keeps the line until its total passes half. The 'Sale' movements have a
    //     negative "Quantity", so -"Quantity" is the number sold. Two products can sell the same
    //     number of units, and each must still get a total of its own. Fill in the running
    //     total's OVER (…).
    //     (All 80 products sold 928,726 units between them, so half is 464,363: the first eleven
    //     in the line pass it.)
    def "not a date: the products that sell half of all the units"() {
        expect:
        shouldReturn([["Rustic Granola", 79537, 79537], ["Orchard Nougat", 63799, 143336], ["Meadow Cider", 58533, 201869],
                      ["Island Shrimp", 47977, 249846], ["Heritage Butter", 46011, 295857], ["Orchard Salami", 34519, 330376],
                      ["Nordic Tomatoes", 29485, 359861], ["Island Olives", 28282, 388143], ["Meadow Tofu", 27922, 416065],
                      ["Rustic Butter", 25912, 441977], ["Rustic Toffee", 25112, 467089]], '''
            WITH sold AS (
              SELECT p."ProductID", p."ProductName", -SUM(m."Quantity") AS "Sold"
              FROM "StockMovements" m
              JOIN "Products" p ON p."ProductID" = m."ProductID"
              WHERE m."MovementType" = 'Sale'
              GROUP BY p."ProductID", p."ProductName"
            ), line AS (
              SELECT "ProductName", "Sold",
                     SUM("Sold") OVER (___) AS "Sold so far",
                     SUM("Sold") OVER () AS "All sold"
              FROM sold
            )
            SELECT "ProductName", "Sold", "Sold so far"
            FROM line
            WHERE "Sold so far" - "Sold" < "All sold" / 2
            ORDER BY "Sold so far"
        ''')
    }

    // 12) The whole thing — no scaffolding.
    //     THE QUESTION: for the first quarter of 2023, each month's freight, the freight so far that
    //     year, and a 3-month moving average.
    //       · one row per month, January to March 2023: the month's number ("Month", 1 to 3), its
    //         freight, the freight so far this year, and the average of this month and the two
    //         before it, each rounded to 2 decimals (round once, at the end)
    //       · the year so far starts again every January, but January's average takes in November
    //         and December 2022: the window must see them, so filter the quarter OUTSIDE it
    //       · by month
    //     (January: 12609.86, the year so far the same, and an average of 13904.28 with
    //     November's 12639.87 and December's 16463.12.)
    def "write the whole thing: 2023's first quarter of freight, so far this year and on average"() {
        expect:
        shouldReturn([[1, 12609.86, 12609.86, 13904.28], [2, 12659.80, 25269.66, 13910.93],
                      [3, 14532.52, 39802.18, 13267.39]], '''
            ___
        ''')
    }
}
