package datazeus.learnsql.series2._15

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 15   Multi-Table JOINs & Grain       ║
 * ║                                          When a Join Silently Drops or   ║
 * ║                                          Multiplies Your Rows            ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the query that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _15  (Windows)   ./zeus.sh koans learnsql series2 _15  (macOS/Linux)
 *
 * KOANS 3 AND 4 ARE PREDICTIONS: the query is written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * SOME OF THESE ARE DIAGNOSES: the comment shows a query somebody wrote and what it
 * returned. Say why it is wrong before you write the fix.
 *
 * ── WHAT ONE ROW STANDS FOR ─────────────────────────────────────────────────
 *
 *   "Orders"          one row = one order          "Freight" lives here
 *   "Order Details"   one row = one order line     "Quantity", "UnitPrice" live here
 *
 *   1. COUNT THE ROWS BEFORE AND AFTER EVERY JOIN. Joining the lines turns one order
 *      into as many rows as it has lines.
 *   2. AN INNER JOIN AFTER A LEFT JOIN DROPS WHAT THE LEFT JOIN KEPT.
 *   3. NARROW OR AGGREGATE BEFORE THE JOIN, in a table in brackets, not after it.
 *   4. SUM A COLUMN ONLY AT ITS OWN GRAIN. DISTINCT IS FOR COUNTS. After joining the
 *      lines, an order's freight is copied onto every line. SUM(DISTINCT …) removes repeated
 *      VALUES, not repeated orders — it is wrong the moment two orders share a freight.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, on DIFFERENT QUESTIONS. The lesson reports the Dairy products in May
 * 2024 and freight per customer, and its case file the shipped orders with no invoice.
 * Here: an employee's orders, every category on one day, freight per customer country,
 * orders, freight and sales per year, a few orders you write in yourself, one customer's
 * products, each sales rep's orders and territories, and every employee in 2024.
 *
 * TEN KOANS, EASIEST FIRST:
 *   1    count the rows after the join: Jonas's orders become lines
 *   2    diagnose: an INNER JOIN after a LEFT JOIN drops categories
 *   3    predict: LEFT all the way looks repaired
 *   4    predict: what one more join does to freight per country
 *   5    count what you mean: orders, not lines, per year
 *   6    SUM(DISTINCT) is wrong: two orders with the same freight
 *   7    through the bridge: lines and products for Kestrel Provisions
 *   8    aggregate first: each rep's 2024 orders and territories
 *   9    write the whole query: orders, freight and sales per year
 *  10    write the whole query: every employee's orders and units in 2024
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on
 * the PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP
 * THE DOUBLE QUOTES on every name, spelled as the schema spells them: DuckDB forgives a wrong
 * capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Orders" — 10000 rows, ONE PER ORDER. "OrderID" INTEGER, "CustomerID" VARCHAR,
 *     "EmployeeID" INTEGER, "OrderDate" TIMESTAMP (2020-01-01 to 2024-12-31),
 *     "ShipVia" INTEGER, "Freight" DECIMAL, "Status" VARCHAR, "Channel" VARCHAR.
 *     Many orders share the same freight value.
 *
 *   "Order Details" — 25233 rows, ONE PER ORDER LINE. "OrderID" INTEGER,
 *     "ProductID" INTEGER, "UnitPrice" DECIMAL, "Quantity" SMALLINT, "Discount" DECIMAL.
 *     Every order has between 1 and 6 lines.
 *
 *   "Products" — 80 rows. "ProductID" INTEGER, "ProductName" VARCHAR, "CategoryID" INTEGER.
 *   "Categories" — 8 rows. "CategoryID" INTEGER, "CategoryName" VARCHAR.
 *   "Customers" — 120 rows. "CustomerID" VARCHAR, "Country" VARCHAR (21 countries).
 *   "Employees" — 29 rows. "EmployeeID" INTEGER, "FirstName" VARCHAR, "LastName" VARCHAR.
 *     Only the nine sales reps (4 to 12) take orders; 1 to 3 and 13 to 29 take none.
 *   "EmployeeTerritories" — 45 rows, ONE PER REP AND TERRITORY. "EmployeeID" INTEGER,
 *     "TerritoryID" VARCHAR. Only the nine sales reps have territories.
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class MultiTableJoinsDuplicateRowsKoans extends NorthwindCoKoanBase {

    // 1) COUNT THE ROWS AFTER THE JOIN. Jonas Novak (employee 10) took 530 orders. Join each
    //    order to its order lines and count the rows. Fill in the condition that matches a line
    //    to its order.
    //    (530 orders, yet the koan expects 1321 rows: where do the extra rows come from?)
    def "count the rows after the join: Jonas's orders become lines"() {
        expect:
        shouldReturn 1321, '''
            SELECT count(*)
            FROM "Orders" o
            JOIN "Order Details" d ON ___
            WHERE o."EmployeeID" = 10
        '''
    }

    // 2) DIAGNOSE: AN INNER JOIN AFTER A LEFT JOIN. "Every category, and the units it sold on
    //    30 December 2024." Somebody wrote
    //        FROM "Categories" c
    //        LEFT JOIN "Products" p ...  LEFT JOIN "Order Details" d ...
    //        JOIN "Orders" o ON o."OrderID" = d."OrderID" AND <30 December 2024>
    //    and got 6 rows out of 8 categories. Which join threw two of them away, and why?
    //    Narrow FIRST instead: the brackets add up that day's lines per category, and every
    //    category is LEFT JOINed to that. Fill in the WHERE that keeps 30 December 2024,
    //    half-open ("OrderDate" is a TIMESTAMP).
    //    (Eight rows. Two categories sold nothing that day, so they come back empty.)
    def "diagnose: an INNER JOIN after a LEFT JOIN drops categories"() {
        expect:
        shouldReturn([["Beverages", 70], ["Condiments", null], ["Confections", 20], ["Dairy Products", 112],
                      ["Grains/Cereals", null], ["Meat/Poultry", 55], ["Produce", 84], ["Seafood", 118]], '''
            SELECT c."CategoryName", m."Units"
            FROM "Categories" c
            LEFT JOIN (SELECT p."CategoryID", sum(d."Quantity") AS "Units"
                       FROM "Products" p
                       JOIN "Order Details" d ON d."ProductID" = p."ProductID"
                       JOIN "Orders" o ON o."OrderID" = d."OrderID"
                       WHERE ___
                       GROUP BY p."CategoryID") AS m
              ON m."CategoryID" = c."CategoryID"
            ORDER BY c."CategoryName"
        ''')
    }

    // 3) PREDICT: LEFT ALL THE WAY LOOKS REPAIRED. The other "fix" for koan 2 is to make the
    //    last join LEFT too, and the query below does exactly that. The query is written for
    //    you; the prediction is yours. The facts you need: there are 8 categories, on
    //    30 December 2024 the company sold 459 units, and over all five years it sold 955168.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many categories does it count?
    //      · is its units total 459 or 955168?
    //    (Look at where the date test sits, and what a LEFT JOIN keeps.)
    def "predict: LEFT all the way looks repaired"() {
        given: "koan 2's query, with every join LEFT"
        def leftAllTheWay = rows('''
            SELECT count(DISTINCT c."CategoryID") AS "Categories", sum(d."Quantity") AS "Units"
            FROM "Categories" c
            LEFT JOIN "Products" p ON p."CategoryID" = c."CategoryID"
            LEFT JOIN "Order Details" d ON d."ProductID" = p."ProductID"
            LEFT JOIN "Orders" o
              ON o."OrderID" = d."OrderID"
             AND o."OrderDate" >= DATE '2024-12-30'
             AND o."OrderDate" <  DATE '2024-12-31'
        ''')[0]
        def categories = leftAllTheWay[0]
        def units = leftAllTheWay[1]

        expect:
        categories == ___
        units == ___
    }

    // 4) PREDICT: WHAT ONE MORE JOIN DOES TO FREIGHT. The two queries below add up the freight
    //    per customer country: the first over "Orders" alone, the second with the order lines
    //    joined. The queries are written for you; the predictions are yours. The facts you
    //    need: over "Orders" alone, customers in 21 countries paid freight, Germany's the most
    //    at 88364.1. An order has between 1 and 6 lines, and "Freight" is stored once per order.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many countries does the second query return?
    //      · did every country's freight grow by the same multiple (true or false)?
    //    (Each order's freight is counted once for every line it has.)
    def "predict: what one more join does to freight per country"() {
        given: "freight per country, over the orders alone"
        def alone = rows('''
            SELECT c."Country", SUM(o."Freight") AS "Freight"
            FROM "Customers" c
            JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
            GROUP BY c."Country"
        ''')

        and: "the same, with the order lines joined"
        def withLines = rows('''
            SELECT c."Country", SUM(o."Freight") AS "Freight"
            FROM "Customers" c
            JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
            JOIN "Order Details" d ON d."OrderID" = o."OrderID"
            GROUP BY c."Country"
        ''')
        int countries = withLines.size()

        // each country's freight with the lines, divided by its freight alone
        def aloneByCountry = alone.collectEntries { [it[0], it[1]] }
        def multiples = withLines.collect { it[1] / aloneByCountry[it[0]] }
        boolean sameMultipleForEveryCountry = multiples.unique().size() == 1

        expect:
        countries == ___
        sameMultipleForEveryCountry == ___
    }

    // 5) COUNT WHAT YOU MEAN. After joining the order lines, count(*) counts LINES: 4228, 4564,
    //    4910, 5516 and 6015 in the five years of orders. Fill in the count that gives each
    //    year's number of ORDERS.
    //    (The lesson on GROUP BY counted them over "Orders" alone. Same answer, one more join.)
    def "count what you mean: orders, not lines, per year"() {
        expect:
        shouldReturn([[2020, 1638], [2021, 1802], [2022, 1982], [2023, 2180], [2024, 2398]], '''
            SELECT EXTRACT(YEAR FROM o."OrderDate") AS "Year",
                   ___ AS "Orders"
            FROM "Orders" o
            JOIN "Order Details" d ON d."OrderID" = o."OrderID"
            GROUP BY EXTRACT(YEAR FROM o."OrderDate")
            ORDER BY "Year"
        ''')
    }

    // 6) SUM(DISTINCT) IS WRONG. Three orders written into the query — 101 and 102 both cost
    //    32.00, 103 costs 18.40 — after a join that gave each of them two lines.
    //    SUM(DISTINCT "Freight") returns 50.40: it keeps one 32.00 and throws the other ORDER's
    //    freight away. Make ONE ROW PER ORDER first, then sum: the brackets group the lines by
    //    order, and every line of an order carries that order's one freight. Fill in an
    //    aggregate of "Freight" that gives each order that one freight, once.
    //    (82.40 is 32 + 32 + 18.40. On real tables you sum freight over "Orders" alone, where
    //     one row is one order, as koan 9 does.)
    def "SUM(DISTINCT) is wrong: two orders with the same freight"() {
        expect:
        shouldReturn 82.40, '''
            SELECT SUM(u."Freight")
            FROM (SELECT "OrderID", ___ AS "Freight"
                  FROM (VALUES (101, 32.00), (101, 32.00),
                               (102, 32.00), (102, 32.00),
                               (103, 18.40), (103, 18.40)) AS t("OrderID", "Freight")
                  GROUP BY "OrderID") AS u
        '''
    }

    // 7) THROUGH THE BRIDGE. "Order Details" joins orders to products, many to many. Cross it
    //    from the customer's side: Kestrel Provisions (customer 'KESTR') placed 7 orders. How
    //    many order lines, and how many different products? Fill in what the second count counts.
    //    (No order lists a product twice. So why fewer products than lines?)
    def "through the bridge: lines and products for Kestrel Provisions"() {
        expect:
        shouldReturn([[13, 9]], '''
            SELECT count(*) AS "Lines",
                   count(DISTINCT ___) AS "Products"
            FROM "Orders" o
            JOIN "Order Details" d ON d."OrderID" = o."OrderID"
            WHERE o."CustomerID" = 'KESTR'
        ''')
    }

    // 8) AGGREGATE FIRST: TWO TABLES UNDER ONE PARENT. "Orders" and "EmployeeTerritories" both
    //    hang off "Employees", and neither has anything to do with the other. Somebody counted each
    //    sales rep's 2024 orders and territories in one query:
    //        FROM "Employees" e
    //        JOIN "Orders" o ON o."EmployeeID" = e."EmployeeID" AND <2024>
    //        JOIN "EmployeeTerritories" t ON t."EmployeeID" = e."EmployeeID"
    //    and Ravi Keller (4) came back with 1810 orders and 1810 territories: every one of his 362
    //    orders was paired with every one of his 5 territories. Count each in its own brackets, one
    //    row per rep, and only then join. Fill in what makes the territories' brackets one row per rep.
    //    (Nine rows, one per sales rep, each with 5 territories.)
    def "aggregate first: each rep's 2024 orders and territories"() {
        expect:
        shouldReturn([[4, "Ravi", 362, 5], [5, "Sven", 60, 5], [6, "Lukas", 191, 5],
                      [7, "Umberto", 344, 5], [8, "Lukas", 241, 5], [9, "Ines", 266, 5],
                      [10, "Jonas", 189, 5], [11, "Yara", 366, 5], [12, "Hugo", 379, 5]], '''
            SELECT e."EmployeeID", e."FirstName", o."Orders", t."Territories"
            FROM "Employees" e
            JOIN (SELECT "EmployeeID", count(*) AS "Orders"
                  FROM "Orders"
                  WHERE "OrderDate" >= DATE '2024-01-01'
                    AND "OrderDate" <  DATE '2025-01-01'
                  GROUP BY "EmployeeID") AS o
              ON o."EmployeeID" = e."EmployeeID"
            JOIN (SELECT "EmployeeID", count(*) AS "Territories"
                  FROM "EmployeeTerritories"
                  ___) AS t
              ON t."EmployeeID" = e."EmployeeID"
            ORDER BY e."EmployeeID"
        ''')
    }

    // 9) The whole query — no scaffolding.
    //    THE QUESTION: for each year, how many orders, how much freight, and how much in sales?
    //      · one row per year of "OrderDate" — EXTRACT(YEAR FROM …) — ordered by the year
    //      · four columns, in this order: year, orders, freight, sales
    //      · freight is summed where one row is one ORDER            -> "Orders" alone
    //      · sales are UnitPrice × Quantity × (1 − Discount), summed where one row is one
    //        ORDER LINE and ROUNDed to 2 decimals once, on the SUM   -> "Orders" JOIN "Order Details"
    //    AGGREGATE EACH IN ITS OWN BRACKETS, THEN JOIN THE TWO ON THE YEAR. If 2020's freight
    //    comes back as 386324.04, you summed it after joining the lines.
    //    (Five rows.)
    def "write the whole query: orders, freight and sales per year"() {
        expect:
        shouldReturn([[2020, 1638, 118631.17, 2474139.21],
                      [2021, 1802, 124538.05, 2728699.14],
                      [2022, 1982, 131007.41, 2903360.34],
                      [2023, 2180, 151193.04, 3282259.91],
                      [2024, 2398, 167683.21, 3628572.55]], '''
            ___
        ''')
    }

    // 10) The whole query again.
    //     THE QUESTION: for each employee, how many orders did they take in 2024, and how many
    //     units were on those orders?
    //       · one row per "Employees" row — ALL 29 — ordered by "EmployeeID"
    //       · four columns: "EmployeeID", "FirstName", the 2024 orders, the 2024 units
    //       · an employee with no 2024 orders shows two empty cells — empty, not 0: count and sum
    //         in brackets first, and the LEFT JOIN finds no row there for them, so both are NULL
    //       · 2024, half-open: on or after DATE '2024-01-01', before DATE '2025-01-01'
    //     TWO GRAINS AGAIN: orders are counted where one row is one order; units are summed over
    //     order lines. Count the orders after joining the lines and Hugo Dubois (12) has 990.
    //     (29 rows, 20 of them empty: only the nine sales reps take orders.)
    def "write the whole query: every employee's orders and units in 2024"() {
        expect:
        shouldReturn([[1, "Maya", null, null], [2, "Anna", null, null], [3, "Hugo", null, null],
                      [4, "Ravi", 362, 34218], [5, "Sven", 60, 5849], [6, "Lukas", 191, 17571],
                      [7, "Umberto", 344, 30853], [8, "Lukas", 241, 22109], [9, "Ines", 266, 24593],
                      [10, "Jonas", 189, 16660], [11, "Yara", 366, 32474], [12, "Hugo", 379, 35982],
                      [13, "Anna", null, null], [14, "Maya", null, null], [15, "Vera", null, null],
                      [16, "Rosa", null, null], [17, "Olga", null, null], [18, "Hugo", null, null],
                      [19, "Vera", null, null], [20, "Nils", null, null], [21, "Carla", null, null],
                      [22, "Elena", null, null], [23, "Sofia", null, null], [24, "Omar", null, null],
                      [25, "Ravi", null, null], [26, "Paula", null, null], [27, "Olga", null, null],
                      [28, "Klara", null, null], [29, "Anna", null, null]], '''
            ___
        ''')
    }
}
