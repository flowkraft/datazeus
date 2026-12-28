package datazeus.learnsql.series3._00

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 3 · 00   PIVOT & UNPIVOT                 ║
 * ║                     Turn Rows into a Cross-Tab Report, the Portable Way  ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series3 _00  (Windows)   ./zeus.sh koans learnsql series3 _00  (macOS/Linux)
 *
 * KOANS 4, 6 AND 9 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 * KOAN 10 IS THE WHOLE QUERY: its comment asks the question, and you write all of the SQL.
 * Nothing here writes: every koan is a SELECT, or DuckDB's PIVOT or UNPIVOT, which only read.
 *
 * If it comes back wrong, the hint shows what your query returned next to what it should.
 * Read the difference: it usually names the mistake. Fix the SQL, not the numbers.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     SELECT "Row",                                                     <- stays down the side
 *            SUM(CASE WHEN "Col" = 'a' THEN "Value" ELSE 0 END) AS "a",  <- one CASE per value: a column
 *            SUM("Value") FILTER (WHERE "Col" = 'b') AS "b"             <- the same cell, shorter
 *     FROM t
 *     GROUP BY "Row"                                                    <- one row per "Row"
 *
 *     PIVOT t ON "Col" USING SUM("Value") GROUP BY "Row"                <- DuckDB only: it finds the values
 *
 *     SELECT "ID", 'a' AS "Name", "a" AS "Value" FROM t                 <- columns into rows,
 *     UNION ALL                                                         <- one SELECT per column
 *     SELECT "ID", 'b', "b" FROM t
 *
 *   1. ROWS INTO COLUMNS: ONE CASE PER VALUE, inside SUM, COUNT or MAX.
 *   2. LIST THE VALUES FIRST. A value you leave out gives no error: its rows are in no column.
 *   3. AN EMPTY CELL IS NULL OR 0, SO DECIDE. The SUM of nothing is NULL; a count of nothing is 0.
 *   4. ONE VALUE PER CELL STILL NEEDS AN AGGREGATE. MAX of several values is the highest, not
 *      the latest: keep the latest row first, then pivot.
 *   5. COLUMNS INTO ROWS: UNION ALL KEEPS THE NULLS, UNPIVOT DROPS THEM (unless INCLUDE NULLS).
 *
 * FILTER runs on PostgreSQL, DuckDB and SQLite; CASE runs everywhere.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, on OTHER TABLES. The lesson reads the orders per channel and year, the
 * statuses per year, two customers' changes and one order's three dates. Here you read the
 * stock movements per type and year, the couriers' orders by status, the Seafood price
 * changes, the customers by country and segment, and the invoices' two dates.
 *
 * TEN KOANS, EASIEST FIRST:
 *    1  equivalent: CASE inside SUM, and FILTER, the same grid
 *    2  complete: the column list, every status
 *    3  the latest value first, then the pivot
 *    4  predict: an empty cell, NULL or 0
 *    5  an empty cell, decided: 0 where nothing happened
 *    6  predict: the columns DuckDB's PIVOT finds                      (DuckDB only)
 *    7  DuckDB's PIVOT: koan 1's grid, the short way                     (DuckDB only)
 *    8  STRING_AGG: every name in its cell
 *    9  predict: UNPIVOT, INCLUDE NULLS, and the rows                    (DuckDB only)
 *   10  write the whole thing: the invoice timeline, UNION ALL and its NULLs
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run, except the
 * three marked DuckDB only: PostgreSQL has no PIVOT and no UNPIVOT. KEEP THE DOUBLE QUOTES on
 * every column name, spelled as the schema spells them: DuckDB forgives a wrong capital letter
 * and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "StockMovements" — 29,264 rows, 2020 to 2024, one per movement of stock in (+) or out (-).
 *     "ProductID", "MovementDate" (a DATE), "MovementType" ('Adjustment', 'Receipt', 'Return'
 *     or 'Sale'), "Quantity" (units; a sale is negative).
 *   "Orders" — 10,000 rows. "OrderID", "OrderDate" (a TIMESTAMP), "ShipVia" (the courier:
 *     "Shippers"."ShipperID"; every order has one), "Status" (which values? koan 2 asks).
 *   "Shippers" — 4 rows, the couriers. "ShipperID", "CompanyName".
 *   "PriceChanges" — 255 rows, one per change of a product's price. "ProductID", "ChangedDate"
 *     (a DATE), "OldPrice", "NewPrice" (to the cent).
 *   "Products" — 80 rows, ten in each category. "ProductID", "ProductName", "CategoryID".
 *   "Categories" — 8 rows. "CategoryID", "CategoryName" (8 is 'Seafood').
 *   "Customers" — 120 rows. "CustomerID", "CompanyName", "Country", "Segment" ('Restaurant',
 *     'Retail' or 'Wholesale').
 *   "Invoices" — 9,532 rows, one per invoiced order. "InvoiceID", "OrderID", "InvoiceDate",
 *     "PaidDate" (DATEs; "PaidDate" is NULL while the invoice is not paid).
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class PivotAndUnpivotKoans extends NorthwindCoKoanBase {

    // 1) EQUIVALENT: CASE INSIDE SUM, AND FILTER, THE SAME GRID. The stock movements as a
    //    cross-tab: one row per "MovementType", one column per year, 2022 to 2024, and in each
    //    cell the units moved, the SUM of "Quantity". The 2022 column is written for you: one
    //    CASE inside SUM. Fill in the 2023 column the same way, with a CASE. Then fill in the
    //    2024 column with FILTER (WHERE …), written after SUM("Quantity"). Both forms fill a
    //    cell the same way, so the grid comes out the same.
    //    (Four rows. Receipts brought 183,777 units in, in 2022.)
    def "equivalent: CASE inside SUM, and FILTER, the same grid"() {
        expect:
        shouldReturn([["Adjustment", 66, 34, 47], ["Receipt", 183777, 197317, 205593],
                      ["Return", 131, 166, 121], ["Sale", -180327, -201505, -209311]], '''
            SELECT "MovementType",
                   SUM(CASE WHEN EXTRACT(YEAR FROM "MovementDate") = 2022 THEN "Quantity" ELSE 0 END) AS "2022",
                   SUM(___) AS "2023",
                   SUM("Quantity") ___ AS "2024"
            FROM "StockMovements"
            GROUP BY "MovementType"
            ORDER BY "MovementType"
        ''')
    }

    // 2) COMPLETE: THE COLUMN LIST, EVERY STATUS. Each courier's orders by status: one row per
    //    courier, one column per "Status", and the All orders column to check the grid against.
    //    Which statuses are there? Do not guess: list them first, in CloudBeaver, with a query of
    //    your own. Then fill in one column per status, A to Z, each named after its status: a
    //    CASE inside SUM, as in koan 1, that counts the orders of that status.
    //    A status you leave out gives no error: its orders are simply in no column, and the row's
    //    status columns no longer add up to its All orders.
    //    (Four rows. Speedy Express carries 7,513 orders; the four couriers, all 10,000.)
    def "complete: the column list, every status"() {
        expect:
        shouldReturn([["Federal Shipping", 11, 11, 809, 831], ["Northern Freight Lines", 7, 3, 501, 511],
                      ["Speedy Express", 140, 78, 7295, 7513], ["United Package", 17, 13, 1115, 1145]], '''
            SELECT s."CompanyName" AS "Courier",
                   ___,
                   COUNT(*) AS "All orders"
            FROM "Orders" o
            JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
            GROUP BY s."CompanyName"
            ORDER BY s."CompanyName"
        ''')
    }

    // 3) THE LATEST VALUE FIRST, THEN THE PIVOT. A price board for Seafood (category 8): one row
    //    per product, one column per year, 2022 and 2023, and in each cell the price the product
    //    was set to at its LAST change of that year. "PriceChanges" keeps one row per change, so
    //    a cell can have several rows behind it, and MAX of them is the HIGHEST price, not the
    //    last. So the WITH numbers the changes first, and the pivot keeps rn = 1. Fill in the
    //    window of ROW_NUMBER: number each product's changes of each year on their own, from 1,
    //    newest first.
    //    CAREFUL: DuckDB lets the window use "Year", the name made in this same SELECT, so that
    //    passes here, and PostgreSQL refuses it: write the year out again, as the SELECT does.
    //    (Ten rows. Stone Mussels changed three times in 2022: 40.33 in April, 38.12 in August,
    //    39.4 in October, so its 2022 cell is 39.4. A year with no change stays NULL: a price of
    //    0 would be a lie.)
    def "the latest value first, then the pivot"() {
        expect:
        shouldReturn([["Island Shrimp", 14.34, null], ["Old Town Kelp", null, 36.30], ["Old Town Salmon", 12.04, null],
                      ["Riverside Herring", null, 20.97], ["Riverside Kelp", 14.87, 15.45], ["Rustic Herring", 36.11, 38.48],
                      ["Rustic Kelp", null, 16.34], ["Spiced Mussels", null, 16.14], ["Stone Mussels", 39.40, null],
                      ["Valley Caviar", 9.82, 10.24]], '''
            WITH latest AS (
              SELECT p."ProductName", EXTRACT(YEAR FROM pc."ChangedDate") AS "Year", pc."NewPrice",
                     ROW_NUMBER() OVER (___) AS rn
              FROM "PriceChanges" pc
              JOIN "Products" p ON p."ProductID" = pc."ProductID"
              WHERE p."CategoryID" = 8
            )
            SELECT "ProductName",
                   MAX(CASE WHEN "Year" = 2022 THEN "NewPrice" END) AS "2022",
                   MAX(CASE WHEN "Year" = 2023 THEN "NewPrice" END) AS "2023"
            FROM latest
            WHERE rn = 1 AND "Year" IN (2022, 2023)
            GROUP BY "ProductName"
            ORDER BY "ProductName"
        ''')
    }

    // 4) PREDICT: AN EMPTY CELL, NULL OR 0. Riverside Kelp had 47 stock movements in 2024, and
    //    not one of them was a return. The query below is that one cell of a returns grid,
    //    written three ways.
    //    BEFORE you run anything, replace each ___ with your answer (null for an empty cell):
    //      · the SUM of the CASE with no ELSE?
    //      · the SUM of the same CASE with ELSE 0?
    //      · the COUNT of the CASE with ELSE 0?
    def "predict: an empty cell, NULL or 0"() {
        given: "one cell, three ways"
        def r = rows('''
            SELECT SUM(CASE WHEN m."MovementType" = 'Return' THEN 1 END),
                   SUM(CASE WHEN m."MovementType" = 'Return' THEN 1 ELSE 0 END),
                   COUNT(CASE WHEN m."MovementType" = 'Return' THEN 1 ELSE 0 END)
            FROM "StockMovements" m
            JOIN "Products" p ON p."ProductID" = m."ProductID"
            WHERE p."ProductName" = 'Riverside Kelp'
              AND m."MovementDate" >= DATE '2024-01-01' AND m."MovementDate" < DATE '2025-01-01'
        ''')[0]

        expect:
        r[0] == ___
        r[1] == ___
        r[2] == ___
    }

    // 5) AN EMPTY CELL, DECIDED: 0 WHERE NOTHING HAPPENED. Each Seafood product's stock
    //    movements of 2024, in two columns: how many were returns, and how many were adjustments.
    //    For a count, 0 is the truth: a product with none shows 0 in that cell, and keeps its
    //    row. Fill in the two cells, each a count made with a CASE (koan 4 shows which one
    //    gives 0).
    //    (Ten rows, one per Seafood product. Riverside Kelp and Spiced Mussels had neither;
    //    Stone Mussels had 2 returns and 1 adjustment.)
    def "an empty cell, decided: 0 where nothing happened"() {
        expect:
        shouldReturn([["Island Shrimp", 1, 0], ["Old Town Kelp", 1, 1], ["Old Town Salmon", 0, 1], ["Riverside Herring", 2, 0],
                      ["Riverside Kelp", 0, 0], ["Rustic Herring", 1, 2], ["Rustic Kelp", 0, 1], ["Spiced Mussels", 0, 0],
                      ["Stone Mussels", 2, 1], ["Valley Caviar", 1, 0]], '''
            SELECT p."ProductName",
                   ___ AS "Returns",
                   ___ AS "Adjustments"
            FROM "StockMovements" m
            JOIN "Products" p ON p."ProductID" = m."ProductID"
            WHERE p."CategoryID" = 8
              AND m."MovementDate" >= DATE '2024-01-01' AND m."MovementDate" < DATE '2025-01-01'
            GROUP BY p."ProductName"
            ORDER BY p."ProductName"
        ''')
    }

    // 6) PREDICT: THE COLUMNS DUCKDB'S PIVOT FINDS. DuckDB ONLY. PIVOT runs a GROUP BY on two
    //    columns, here the courier and the status, and turns the status sideways: one column for
    //    each status it FINDS in the rows, beside the courier. The long form, GROUP BY the
    //    courier and the status, gives 8 rows on 2023's orders and 12 rows on 2024's; all 4
    //    couriers have orders in both years. The same PIVOT runs below, once on each year.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many columns does a row of the 2023 grid have?
    //      · and a row of the 2024 grid?
    def "predict: the columns DuckDB's PIVOT finds"() {
        given: "one PIVOT, on two years"
        def in2023 = rows('''
            PIVOT (SELECT s."CompanyName" AS "Courier", o."Status"
                   FROM "Orders" o
                   JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
                   WHERE o."OrderDate" >= DATE '2023-01-01' AND o."OrderDate" < DATE '2024-01-01')
            ON "Status"
            USING COUNT(*)
            GROUP BY "Courier"
        ''')[0]
        def in2024 = rows('''
            PIVOT (SELECT s."CompanyName" AS "Courier", o."Status"
                   FROM "Orders" o
                   JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
                   WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01')
            ON "Status"
            USING COUNT(*)
            GROUP BY "Courier"
        ''')[0]

        expect:
        in2023.size() == ___
        in2024.size() == ___
    }

    // 7) DUCKDB'S PIVOT: KOAN 1'S GRID, THE SHORT WAY. DuckDB ONLY. The same grid as koan 1, one
    //    row per movement type and one column per year, written with PIVOT and no list of the
    //    years: PIVOT makes a column for every year it finds in the rows it is given (the WHERE
    //    gives it 2022 to 2024). Fill in what comes after ON, the column that goes sideways, and
    //    after USING, what goes in each cell.
    def "DuckDB's PIVOT: koan 1's grid, the short way"() {
        expect:
        shouldReturn([["Adjustment", 66, 34, 47], ["Receipt", 183777, 197317, 205593],
                      ["Return", 131, 166, 121], ["Sale", -180327, -201505, -209311]], '''
            PIVOT (SELECT "MovementType", EXTRACT(YEAR FROM "MovementDate") AS "Year", "Quantity"
                   FROM "StockMovements"
                   WHERE "MovementDate" >= DATE '2022-01-01')
            ON ___
            USING ___
            GROUP BY "MovementType"
            ORDER BY "MovementType"
        ''')
    }

    // 8) STRING_AGG: EVERY NAME IN ITS CELL. The customers of Germany and the Netherlands as a
    //    grid: one row per country, one column per "Segment", and in each cell the companies'
    //    names, A to Z, joined by '; '. A cell holds several names, so MAX will not do:
    //    STRING_AGG joins them, in the order its own ORDER BY gives. Fill in the three cells.
    //    (Germany has three customers in each segment; the Netherlands has four restaurants, one
    //    wholesaler and no retailer, so its Retail cell stays NULL. STRING_AGG is PostgreSQL's,
    //    DuckDB's and SQL Server's name; Oracle says LISTAGG, MySQL GROUP_CONCAT.)
    def "STRING_AGG: every name in its cell"() {
        expect:
        shouldReturn([["Germany", "Amber Grocers; Dune Traders; Quayside Traders",
                                  "Bramble Grocers; Coastal Foods; Willow Market",
                                  "Iberian Food Hall; Pampas Supermarket; Valley Trading"],
                      ["Netherlands", "Amber Fine Foods; Amber Kitchen; Upland Wholefoods; Willow Pantry",
                                      null,
                                      "Kestrel Trading"]], '''
            SELECT "Country",
                   ___ AS "Restaurant",
                   ___ AS "Retail",
                   ___ AS "Wholesale"
            FROM "Customers"
            WHERE "Country" IN ('Germany', 'Netherlands')
            GROUP BY "Country"
            ORDER BY "Country"
        ''')
    }

    // 9) PREDICT: UNPIVOT, INCLUDE NULLS, AND THE ROWS. DuckDB ONLY. An invoice keeps two dates
    //    side by side: "InvoiceDate", and "PaidDate", NULL while it is not paid. 2,103 invoices
    //    are dated 2024, and 281 of them are not paid yet. Both queries below turn the two date
    //    columns into rows: one row per invoice and date.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does UNPIVOT … ON … INTO NAME … VALUE … give?
    //      · and UNPIVOT INCLUDE NULLS (… FOR … IN (…))?
    //    CAREFUL: INCLUDE NULLS goes only in the second form. Right after UNPIVOT in the first
    //    form, it is a syntax error.
    def "predict: UNPIVOT, INCLUDE NULLS, and the rows"() {
        given: "the invoices of 2024, their two dates turned into rows, two ways"
        def unpivot = rows('''
            SELECT COUNT(*) AS "Rows"
            FROM (UNPIVOT (SELECT "InvoiceID", "InvoiceDate", "PaidDate"
                           FROM "Invoices"
                           WHERE "InvoiceDate" >= DATE '2024-01-01')
                  ON "InvoiceDate", "PaidDate"
                  INTO NAME "Event" VALUE "Date")
        ''')[0]
        def includeNulls = rows('''
            SELECT COUNT(*) AS "Rows"
            FROM (SELECT "InvoiceID", "InvoiceDate", "PaidDate"
                  FROM "Invoices"
                  WHERE "InvoiceDate" >= DATE '2024-01-01') i
            UNPIVOT INCLUDE NULLS ("Date" FOR "Event" IN ("InvoiceDate", "PaidDate"))
        ''')[0]

        expect:
        unpivot[0] == ___
        includeNulls[0] == ___
    }

    // 10) The whole thing — no scaffolding.
    //    THE QUESTION: the invoices of 2024 as a timeline, one row per invoice and date, written
    //    the portable way; then a check of it, per event: its rows, and how many have a date.
    //      · the timeline: one SELECT per date column, "InvoiceDate" and "PaidDate", glued with
    //        UNION ALL; each row is the "InvoiceID", the column's name as text ('InvoiceDate' or
    //        'PaidDate') as "Event", and its value as "Date"
    //      · the invoices of 2024 are those with an "InvoiceDate" from 2024-01-01 on: keep them
    //        in each SELECT
    //      · then, from the timeline: columns "Event", the rows, the rows with a date
    //      · one row per event, in "Event" order
    //    CAREFUL: DuckDB's UNPIVOT INCLUDE NULLS gives the same timeline, so it passes here, and
    //    PostgreSQL has no UNPIVOT. Write UNION ALL: it runs in CloudBeaver too.
    //    (Two rows. 281 invoices of 2024 are not paid: their PaidDate rows are kept, with NULL.)
    def "write the whole thing: the invoice timeline, UNION ALL and its NULLs"() {
        expect:
        shouldReturn([["InvoiceDate", 2103, 2103], ["PaidDate", 2103, 1822]], '''
            ___
        ''')
    }
}
