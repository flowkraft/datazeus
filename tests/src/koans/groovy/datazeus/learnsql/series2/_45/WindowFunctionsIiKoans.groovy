package datazeus.learnsql.series2._45

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 45   Window Functions II             ║
 * ║                                   LAG, LEAD & Month over Month           ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _45  (Windows)   ./zeus.sh koans learnsql series2 _45  (macOS/Linux)
 *
 * KOANS 2, 4 AND 8 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     LAG(column)    OVER (PARTITION BY … ORDER BY …)   <- the row before
 *     LEAD(column)   OVER (…)                           <- the row after
 *     LAG(column, n) OVER (…)                           <- n rows back (LEAD: n rows ahead)
 *
 *   1. LAG AND LEAD READ THE ROW BEFORE AND THE ROW AFTER, in the order the OVER's ORDER BY
 *      gives; PARTITION BY starts again for each group. The first row has nothing before it,
 *      and LAG gives NULL there; the last row has nothing after it, for LEAD.
 *   2. A WHERE BEFORE THE WINDOW TAKES ROWS AWAY FROM IT. The WHERE runs first, so LAG cannot
 *      read a row the WHERE removed. To keep the neighbours, run the window in a WITH step and
 *      filter outside it.
 *   3. A CHANGE IN PERCENT STARTS WITH 100.0, not 100: on PostgreSQL two whole numbers divide
 *      into a whole number, and the decimals are gone.
 *   4. THE PREVIOUS ROW IS NOT THE PREVIOUS MONTH (or year). When some months have no rows,
 *      LAG skips them. Build every month first (the spine of Series 2 · 10, the empty months
 *      counted 0), then LAG.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS. The lesson looks at one
 * customer's orders, the orders per month and Austria's months, and its practice sets every
 * product's price changes side by side. Here you follow ONE drink's prices, the drinks' changes
 * of 2024, and 2023's invoices and freight.
 *
 * TEN KOANS, EASIEST FIRST:
 *   1    LAG: Alpine Ale's price changes, each beside the price before
 *   2    predict: one NULL per product
 *   3    filter outside: the drinks' 2024 price changes, days since the one before
 *   4    predict: where the year filter goes
 *   5    LEAD: how long each Alpine Ale price lasted
 *   6    month over month: 2023's invoices
 *   7    twelve rows back: 2023's invoices beside the same month a year before
 *   8    predict: the row before is not the year before
 *   9    every year, even empty: Alpine Ale's price changes per year
 *  10    write the whole thing: 2023's first quarter of freight, beside the month before
 *
 * (Running totals and frames are Window Functions III's koans: WindowFunctionsIiiKoans, _46.)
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
 *   Two DATEs subtract into a whole number of days: DATE '2024-03-10' - DATE '2023-10-15' = 147.
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class WindowFunctionsIiKoans extends NorthwindCoKoanBase {

    // 1) LAG: THE ROW BEFORE. Alpine Ale changed its price five times. Beside each change, put the
    //    NEW price of the change before it. Fill in the LAG(…): which column it reads from the row
    //    before.
    //    (The data stores the old price too, in "OldPrice": the two columns should agree, except
    //    on the first change, which has nothing before it. DuckDB shows prices with four
    //    decimals: 31.0000 is 31.)
    def "LAG: Alpine Ale's price changes, each beside the price before"() {
        expect:
        shouldReturn([[29.11, 31.00, null], [31.00, 32.53, 31.00], [32.53, 35.09, 32.53],
                      [35.09, 36.76, 35.09], [36.76, 39.10, 36.76]], '''
            SELECT pc."OldPrice", pc."NewPrice",
                   LAG(___) OVER (ORDER BY pc."ChangedDate") AS "Price before"
            FROM "PriceChanges" pc
            JOIN "Products" p ON p."ProductID" = pc."ProductID"
            WHERE p."ProductName" = 'Alpine Ale'
            ORDER BY pc."ChangedDate"
        ''')
    }

    // 2) PREDICT: ONE NULL PER PRODUCT. The same LAG over all 255 price changes, started again for
    //    each product with PARTITION BY. The facts you need are in the schema notes above: 80
    //    products, each changed its price at least once.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many changes have no price before them (LAG gives NULL)?
    //      · how many have a price before them that equals their own "OldPrice"?
    def "predict: one NULL per product"() {
        given: "LAG per product, counted"
        def counts = rows('''
            WITH changes AS (
              SELECT "OldPrice",
                     LAG("NewPrice") OVER (PARTITION BY "ProductID" ORDER BY "ChangedDate") AS "Price before"
              FROM "PriceChanges"
            )
            SELECT COUNT(*) - COUNT("Price before"),
                   SUM(CASE WHEN "Price before" = "OldPrice" THEN 1 ELSE 0 END)
            FROM changes
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
    }

    // 3) FILTER OUTSIDE. The drinks' price changes of 2024, each with the days since that drink's
    //    change before. The WITH step reads EVERY change of the drinks, so LAG can reach back into
    //    2023 and before; fill in the outer WHERE that keeps 2024's.
    //    (Five changes. Meadow Cider changed twice in 2024, 87 days apart.)
    def "filter outside: the drinks' 2024 price changes, days since the one before"() {
        expect:
        shouldReturn([["Nordic Ale", 147], ["Highland Ale", 512], ["Meadow Cider", 305],
                      ["Meadow Cider", 87], ["Alpine Ale", 544]], '''
            WITH changes AS (
              SELECT p."ProductName", pc."ChangedDate",
                     pc."ChangedDate" - LAG(pc."ChangedDate") OVER (PARTITION BY pc."ProductID"
                                                                ORDER BY pc."ChangedDate") AS "Days since the one before"
              FROM "PriceChanges" pc
              JOIN "Products" p ON p."ProductID" = pc."ProductID"
              WHERE p."CategoryID" = 1
            )
            SELECT "ProductName", "Days since the one before"
            FROM changes
            WHERE ___
            ORDER BY "ChangedDate"
        ''')
    }

    // 4) PREDICT: WHERE THE YEAR FILTER GOES. All 2024 price changes, with LAG per product, the
    //    year filtered in two places. The facts you need: 2024 has 44 price changes, made by 35
    //    different products; 3 of those products had never changed their price before 2024.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many of the 44 have a change before them when the year is filtered IN THE SAME
    //        QUERY as the LAG?
    //      · how many when the LAG runs in a WITH step and the year is filtered OUTSIDE it?
    def "predict: where the year filter goes"() {
        given: "one LAG, the filter in two places"
        def sameQuery = firstCell('''
            SELECT COUNT("Before") FROM (
              SELECT LAG("ChangedDate") OVER (PARTITION BY "ProductID" ORDER BY "ChangedDate") AS "Before"
              FROM "PriceChanges"
              WHERE "ChangedDate" >= DATE '2024-01-01'
            ) t
        ''')
        def outside = firstCell('''
            WITH changes AS (
              SELECT "ChangedDate",
                     LAG("ChangedDate") OVER (PARTITION BY "ProductID" ORDER BY "ChangedDate") AS "Before"
              FROM "PriceChanges"
            )
            SELECT COUNT("Before") FROM changes
            WHERE "ChangedDate" >= DATE '2024-01-01'
        ''')

        expect:
        sameQuery == ___
        outside == ___
    }

    // 5) LEAD: THE ROW AFTER. How many days did each of Alpine Ale's prices last? From the day a
    //    price was set to the day of the next change. Fill in the LEAD(…).
    //    (The latest price, 39.10, is still on: nothing after it, so NULL.)
    def "LEAD: how long each Alpine Ale price lasted"() {
        expect:
        shouldReturn([[31.00, 25], [32.53, 163], [35.09, 597], [36.76, 544], [39.10, null]], '''
            SELECT pc."NewPrice",
                   LEAD(___) OVER (ORDER BY pc."ChangedDate") - pc."ChangedDate" AS "Days it lasted"
            FROM "PriceChanges" pc
            JOIN "Products" p ON p."ProductID" = pc."ProductID"
            WHERE p."ProductName" = 'Alpine Ale'
            ORDER BY pc."ChangedDate"
        ''')
    }

    // 6) MONTH OVER MONTH. 2023's invoices per month, beside the month before, and the change in
    //    percent. Fill in the change: this month minus the month before, divided by the month
    //    before, times 100.0 (100.0, not 100: on PostgreSQL two whole numbers divide into a whole
    //    number).
    //    (The last quarter: December's 247 invoices were 24.1 % up on November's 199.)
    def "month over month: 2023's invoices"() {
        expect:
        shouldReturn([[10, 173, 158, 9.5], [11, 199, 173, 15.0], [12, 247, 199, 24.1]], '''
            WITH monthly AS (
              SELECT EXTRACT(MONTH FROM "InvoiceDate") AS "Month", COUNT(*) AS "Invoices"
              FROM "Invoices"
              WHERE "InvoiceDate" >= DATE '2023-01-01' AND "InvoiceDate" < DATE '2024-01-01'
              GROUP BY "Month"
            ), with_before AS (
              SELECT "Month", "Invoices", LAG("Invoices") OVER (ORDER BY "Month") AS "Month before"
              FROM monthly
            )
            SELECT "Month", "Invoices", "Month before",
                   ROUND(___, 1) AS "Change %"
            FROM with_before
            WHERE "Month" >= 10
            ORDER BY "Month"
        ''')
    }

    // 7) TWELVE ROWS BACK. 2023's invoices per month, each beside the same month a year before.
    //    Every month from January 2020 to December 2024 has invoices, one row each, so a year
    //    back is always the same number of rows back. Fill in how many rows back LAG reads.
    //    (December 2023's 247 invoices were ten more than December 2022's 237.)
    def "twelve rows back: 2023's invoices beside the same month a year before"() {
        expect:
        shouldReturn([[10, 173, 166], [11, 199, 200], [12, 247, 237]], '''
            WITH monthly AS (
              SELECT EXTRACT(YEAR FROM "InvoiceDate") AS "Year", EXTRACT(MONTH FROM "InvoiceDate") AS "Month",
                     COUNT(*) AS "Invoices"
              FROM "Invoices"
              GROUP BY "Year", "Month"
            ), with_before AS (
              SELECT "Year", "Month", "Invoices",
                     LAG("Invoices", ___) OVER (ORDER BY "Year", "Month") AS "A year before"
              FROM monthly
            )
            SELECT "Month", "Invoices", "A year before"
            FROM with_before
            WHERE "Year" = 2023 AND "Month" >= 10
            ORDER BY "Month"
        ''')
    }

    // 8) PREDICT: THE ROW BEFORE IS NOT THE YEAR BEFORE. Alpine Ale's price changes counted per
    //    year, and beside each year, read with LAG, the year before and its count. The facts you
    //    need: Alpine Ale changed its price three times in 2021, once in 2023 and once in 2024,
    //    and never in 2020 or 2022.
    //    BEFORE you run anything, replace each ___ with your answer, for the 2023 row:
    //      · which year does LAG give as the year before?
    //      · and how many changes does it give for that year?
    def "predict: the row before is not the year before"() {
        given: "the years with a change, each beside the row before"
        def before2023 = rows('''
            WITH yearly AS (
              SELECT EXTRACT(YEAR FROM pc."ChangedDate") AS "Year", COUNT(*) AS "Changes"
              FROM "PriceChanges" pc
              JOIN "Products" p ON p."ProductID" = pc."ProductID"
              WHERE p."ProductName" = 'Alpine Ale'
              GROUP BY "Year"
            ), with_before AS (
              SELECT "Year", LAG("Year") OVER (ORDER BY "Year") AS "Year before",
                     LAG("Changes") OVER (ORDER BY "Year") AS "Changes before"
              FROM yearly
            )
            SELECT "Year before", "Changes before" FROM with_before WHERE "Year" = 2023
        ''')[0]

        expect:
        before2023[0] == ___
        before2023[1] == ___
    }

    // 9) EVERY YEAR, EVEN EMPTY. The same counts, each beside the CALENDAR year before. Build
    //    every year from 2020 to 2024 first and join Alpine Ale's changes onto it, so the years
    //    with no change count 0. Fill in the join that keeps every year.
    def "every year, even empty: Alpine Ale's price changes per year"() {
        expect:
        shouldReturn([[2020, 0, null], [2021, 3, 0], [2022, 0, 3], [2023, 1, 0], [2024, 1, 1]], '''
            WITH alpine AS (
              SELECT pc."PriceChangeID", pc."ChangedDate"
              FROM "PriceChanges" pc
              JOIN "Products" p ON p."ProductID" = pc."ProductID"
              WHERE p."ProductName" = 'Alpine Ale'
            ), yearly AS (
              SELECT s.y AS "Year", COUNT(a."PriceChangeID") AS "Changes"
              FROM generate_series(2020, 2024) AS s(y)
              ___ alpine a ON EXTRACT(YEAR FROM a."ChangedDate") = s.y
              GROUP BY s.y
            )
            SELECT "Year", "Changes", LAG("Changes") OVER (ORDER BY "Year") AS "Year before"
            FROM yearly
            ORDER BY "Year"
        ''')
    }

    // 10) The whole thing — no scaffolding.
    //     THE QUESTION: for the first quarter of 2023, each month's freight beside the month
    //     before, and the change in percent.
    //       · one row per month, January to March 2023: the month's number ("Month", 1 to 3), its
    //         freight and the month before's, each rounded to 2 decimals, and the change in
    //         percent, rounded to 1 (round once, at the end)
    //       · January's month before is December 2022: the window must see it, so filter the
    //         quarter OUTSIDE it
    //       · by month
    //     (January: 12609.86, beside December's 16463.12, is 23.4 % down.)
    def "write the whole thing: 2023's first quarter of freight, beside the month before"() {
        expect:
        shouldReturn([[1, 12609.86, 16463.12, -23.4], [2, 12659.80, 12609.86, 0.4],
                      [3, 14532.52, 12659.80, 14.8]], '''
            ___
        ''')
    }
}
