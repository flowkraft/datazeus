package datazeus.learnsql.series2._50

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 50   GROUPING SETS, ROLLUP & CUBE    ║
 * ║                               Subtotals and Grand Totals in One Pass     ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _50  (Windows)   ./zeus.sh koans learnsql series2 _50  (macOS/Linux)
 *
 * KOANS 5, 6 AND 7 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     SELECT a, b, SUM(x)
 *     FROM …
 *     GROUP BY GROUPING SETS ((a, b), (a), ())    <- name every grouping you want
 *          or  ROLLUP (a, b)                      <- (a, b), (a), ()       : a hierarchy
 *          or  CUBE (a, b)                        <- (a, b), (a), (b), ()  : each column in or out
 *
 *   1. GROUPING SETS IS SEVERAL GROUP BYs IN ONE PASS. Each set in the brackets is one grouping;
 *      () is the grand total. The rows are the rows a UNION ALL of those GROUP BYs would give.
 *   2. ROLLUP TOTALS FROM THE RIGHT: ROLLUP (a, b) is GROUPING SETS ((a, b), (a), ()). The order
 *      you write the columns in is the hierarchy. CUBE takes each column in or out: 2 columns, 4
 *      groupings. Inside one grouping the order changes nothing: (a, b) is the same grouping as (b, a).
 *   3. A TOTAL ROW HAS NULL IN THE COLUMN IT TOTALS, AND SO CAN A REAL ROW. GROUPING(a) is 1 on
 *      a row where a was totalled away, 0 where the NULL (or the value) is really in the data.
 *      Label the totals with GROUPING(), not with COALESCE alone.
 *   4. THE TOTAL ROWS ARE IN THE RESULT. Add every row up and each level counts the money again.
 *      And sum each measure at its own grain before you roll it up.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS. The lesson rolls up 2024's sales
 * per category and quarter, the customers per country and region, and the freight per country.
 * Here you count the orders per sales channel and per courier, the stock movements per year,
 * the products of two categories, the employees per manager, and the 2024 freight per courier.
 *
 * TEN KOANS, EASIEST FIRST:
 *   1    GROUPING SETS: orders per channel and year, and the totals
 *   2    equivalent: the UNION ALL report, in one GROUP BY
 *   3    ROLLUP: stock movements per year and type, and the totals
 *   4    each column in or out: the products of two categories
 *   5    predict: how many rows, ROLLUP against CUBE
 *   6    predict: where the NULLs land
 *   7    predict: every row added up
 *   8    a label from GROUPING: the employees per manager
 *   9    the grain: 2024's units and freight per courier
 *  10    write the whole thing: 2024's stock movements, labelled, the total last
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Orders" — 10,000 rows, one per order, 2020-01-01 to 2024-12-31. "OrderID", "OrderDate"
 *     (a TIMESTAMP), "ShipVia" (-> "Shippers"."ShipperID"), "Freight" (one figure per order),
 *     "Channel" ('EDI', 'Phone', 'Sales rep' or 'Web'; every channel took orders in every year).
 *   "Order Details" — 25,233 rows, one per order line. "OrderID", "ProductID", "Quantity".
 *   "Shippers" — 4 rows, the couriers. "ShipperID", "CompanyName".
 *   "StockMovements" — 29,264 rows, one per movement of stock in (+) or out (-). "ProductID",
 *     "MovementDate" (a DATE), "MovementType" ('Adjustment', 'Receipt', 'Return', 'Sale'),
 *     "Quantity".
 *   "Products" — 80 rows, ten in each category. "ProductID", "ProductName", "CategoryID",
 *     "Discontinued" (true or false).
 *   "Categories" — 8 rows. "CategoryID", "CategoryName".
 *   "Employees" — 29 rows. "EmployeeID", "FirstName", "LastName", "ReportsTo" (the
 *     "EmployeeID" of their manager; Maya Bauer, employee 1, reports to nobody: her "ReportsTo"
 *     is NULL).
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class GroupingSetsRollupCubeKoans extends NorthwindCoKoanBase {

    // 1) GROUPING SETS: SEVERAL GROUP BYs IN ONE PASS. The orders of 2023 and 2024: how many per
    //    channel and year, each channel's total over the two years, and the grand total. Fill in
    //    the grouping sets: one per kind of row you want.
    //    (Thirteen rows: two years and a total for each of the four channels, then the grand total,
    //    4,578. A total row has NULL in the column it totals.)
    def "GROUPING SETS: orders per channel and year, and the totals"() {
        expect:
        shouldReturn([["EDI", 2023, 218], ["EDI", 2024, 266], ["EDI", null, 484],
                      ["Phone", 2023, 541], ["Phone", 2024, 626], ["Phone", null, 1167],
                      ["Sales rep", 2023, 683], ["Sales rep", 2024, 521], ["Sales rep", null, 1204],
                      ["Web", 2023, 738], ["Web", 2024, 985], ["Web", null, 1723],
                      [null, null, 4578]], '''
            SELECT "Channel", EXTRACT(YEAR FROM "OrderDate") AS "Year", COUNT(*) AS "Orders"
            FROM "Orders"
            WHERE "OrderDate" >= DATE '2023-01-01' AND "OrderDate" < DATE '2025-01-01'
            GROUP BY GROUPING SETS (___)
            ORDER BY 1, 2
        ''')
    }

    // 2) EQUIVALENT: THE UNION ALL REPORT, IN ONE GROUP BY. 2024's orders counted three ways:
    //    per channel, per courier, and all of them. Series 2 · 48 would stack three GROUP BYs with
    //    UNION ALL, as below; that version is correct. Write the GROUP BY of the one-pass version,
    //    so that it returns EXACTLY the same rows.
    //    (The two groupings are not a hierarchy: a channel row has no courier, a courier row no
    //    channel. Neither ROLLUP nor CUBE gives exactly these rows.)
    def "equivalent: the UNION ALL report, in one GROUP BY"() {
        given: "the stacked version, which is correct"
        def stacked = rows('''
            SELECT o."Channel", NULL AS "Shipper", COUNT(*) AS "Orders"
            FROM "Orders" o
            WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
            GROUP BY o."Channel"
            UNION ALL
            SELECT NULL, s."CompanyName", COUNT(*)
            FROM "Orders" o
            JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
            WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
            GROUP BY s."CompanyName"
            UNION ALL
            SELECT NULL, NULL, COUNT(*)
            FROM "Orders" o
            WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
            ORDER BY 1, 2
        ''')

        expect: "your one pass returns the same rows"
        shouldReturn(stacked, '''
            SELECT o."Channel", s."CompanyName" AS "Shipper", COUNT(*) AS "Orders"
            FROM "Orders" o
            JOIN "Shippers" s ON s."ShipperID" = o."ShipVia"
            WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
            GROUP BY ___
            ORDER BY 1, 2
        ''')
    }

    // 3) ROLLUP: A HIERARCHY, TOTALLED FROM THE RIGHT. The stock movements of 2023 and 2024: the
    //    units per year and movement type, each YEAR's total, and the grand total. Fill in the
    //    columns of the ROLLUP, in the order that gives the year totals.
    //    (Eleven rows. More went out than came in: -3,988 units in 2023, -3,550 in 2024.)
    def "ROLLUP: stock movements per year and type, and the totals"() {
        expect:
        shouldReturn([[2023, "Adjustment", 34], [2023, "Receipt", 197317], [2023, "Return", 166],
                      [2023, "Sale", -201505], [2023, null, -3988],
                      [2024, "Adjustment", 47], [2024, "Receipt", 205593], [2024, "Return", 121],
                      [2024, "Sale", -209311], [2024, null, -3550],
                      [null, null, -7538]], '''
            SELECT EXTRACT(YEAR FROM "MovementDate") AS "Year", "MovementType", SUM("Quantity") AS "Units"
            FROM "StockMovements"
            WHERE "MovementDate" >= DATE '2023-01-01' AND "MovementDate" < DATE '2025-01-01'
            GROUP BY ROLLUP (___)
            ORDER BY 1, 2
        ''')
    }

    // 4) EACH COLUMN IN OR OUT. The products of two categories, Beverages and Seafood, counted
    //    per category and whether they are discontinued. ROLLUP would total each category; this
    //    report also wants the totals per "Discontinued" across both categories. Fill in the word.
    //    (Eight rows. One Beverages product is discontinued and no Seafood product is: a pair with
    //    no products gets no row. 19 of the 20 are still sold.)
    def "each column in or out: the products of two categories"() {
        expect:
        shouldReturn([["Beverages", false, 9], ["Beverages", true, 1], ["Beverages", null, 10],
                      ["Seafood", false, 10], ["Seafood", null, 10],
                      [null, false, 19], [null, true, 1], [null, null, 20]], '''
            SELECT c."CategoryName", p."Discontinued", COUNT(*) AS "Products"
            FROM "Products" p
            JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
            WHERE c."CategoryName" IN ('Beverages', 'Seafood')
            GROUP BY ___ (c."CategoryName", p."Discontinued")
            ORDER BY 1, 2
        ''')
    }

    // 5) PREDICT: HOW MANY ROWS, ROLLUP AGAINST CUBE. All 10,000 orders, per channel and year:
    //    once with ROLLUP ("Channel", year), once with CUBE ("Channel", year). The facts: 4
    //    channels, 5 years (2020 to 2024), and every channel took orders in every year.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the ROLLUP give?
    //      · how many rows does the CUBE give?
    def "predict: how many rows, ROLLUP against CUBE"() {
        given: "the same report, rolled up two ways"
        def counts = rows('''
            SELECT (SELECT COUNT(*) FROM (SELECT "Channel", EXTRACT(YEAR FROM "OrderDate") AS "Year", COUNT(*) AS "Orders"
                                          FROM "Orders"
                                          GROUP BY ROLLUP ("Channel", EXTRACT(YEAR FROM "OrderDate"))) t),
                   (SELECT COUNT(*) FROM (SELECT "Channel", EXTRACT(YEAR FROM "OrderDate") AS "Year", COUNT(*) AS "Orders"
                                          FROM "Orders"
                                          GROUP BY CUBE ("Channel", EXTRACT(YEAR FROM "OrderDate"))) t)
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
    }

    // 6) PREDICT: WHERE THE NULLS LAND. The employees counted per manager, with a grand total:
    //    GROUP BY ROLLUP ("ReportsTo"). 29 employees; every one of them has a manager except Maya
    //    Bauer, whose "ReportsTo" is NULL.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows have NULL in "ReportsTo"?
    //      · the smallest "Employees" count on those rows?
    def "predict: where the NULLs land"() {
        given: "the employees per manager, rolled up"
        def nulls = rows('''
            SELECT COUNT(*), MIN("Employees")
            FROM (SELECT "ReportsTo", COUNT(*) AS "Employees"
                  FROM "Employees"
                  GROUP BY ROLLUP ("ReportsTo")) t
            WHERE "ReportsTo" IS NULL
        ''')[0]

        expect:
        nulls[0] == ___
        nulls[1] == ___
    }

    // 7) PREDICT: EVERY ROW ADDED UP. Koan 5's two reports again, the 10,000 orders per channel
    //    and year. This time the "Orders" column of every row is added up: all of the ROLLUP's
    //    rows, then all of the CUBE's.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · the ROLLUP's rows, added up?
    //      · the CUBE's rows, added up?
    def "predict: every row added up"() {
        given: "every row of each report, summed"
        def sums = rows('''
            SELECT (SELECT SUM("Orders") FROM (SELECT COUNT(*) AS "Orders"
                                               FROM "Orders"
                                               GROUP BY ROLLUP ("Channel", EXTRACT(YEAR FROM "OrderDate"))) t),
                   (SELECT SUM("Orders") FROM (SELECT COUNT(*) AS "Orders"
                                               FROM "Orders"
                                               GROUP BY CUBE ("Channel", EXTRACT(YEAR FROM "OrderDate"))) t)
        ''')[0]

        expect:
        sums[0] == ___
        sums[1] == ___
    }

    // 8) A LABEL FROM GROUPING. The top of the company: Maya Bauer, the two sales managers, and the
    //    people who report to them, counted per manager, with a grand total. "Manager" is NULL
    //    twice: once for Maya, who reports to nobody, and once on the total row. Fill in the
    //    condition that is true ONLY on the total row, so it says 'All employees' and Maya's row
    //    says 'Nobody'.
    //    (Five rows: the three managers by name, Maya's row, the total of 14 last.)
    def "a label from GROUPING: the employees per manager"() {
        expect:
        shouldReturn([["Anna Jansen", 5], ["Hugo Vargas", 4], ["Maya Bauer", 4], ["Nobody", 1], ["All employees", 14]], '''
            WITH staff AS (
              SELECT e."EmployeeID", m."FirstName" || ' ' || m."LastName" AS "Manager"
              FROM "Employees" e
              LEFT JOIN "Employees" m ON m."EmployeeID" = e."ReportsTo"
              WHERE e."ReportsTo" IN (1, 2, 3) OR e."ReportsTo" IS NULL
            )
            SELECT CASE WHEN ___ THEN 'All employees'
                        ELSE COALESCE("Manager", 'Nobody') END AS "Manager",
                   COUNT(*) AS "Employees"
            FROM staff
            GROUP BY ROLLUP ("Manager")
            ORDER BY GROUPING("Manager"), "Manager"
        ''')
    }

    // 9) THE GRAIN. 2024's units and freight per courier, with a grand total. The units live on
    //    the order lines; the freight is ONE figure per ORDER. Summed over the lines, every
    //    order's freight is counted once per line: about three times too much, and the total
    //    with it. So per_order keeps one row per order: its courier, its freight once, and its
    //    units added up. Fill in per_order's GROUP BY.
    //    (Four couriers and the total: 220,309 units and 167,683.21 in freight.)
    def "the grain: 2024's units and freight per courier"() {
        expect:
        shouldReturn([["Federal Shipping", 20699, 15142.37], ["Northern Freight Lines", 10039, 7541.09],
                      ["Speedy Express", 161600, 124084.04], ["United Package", 27971, 20915.71],
                      [null, 220309, 167683.21]], '''
            WITH per_order AS (
              SELECT o."OrderID", o."ShipVia", o."Freight", SUM(d."Quantity") AS "Units"
              FROM "Orders" o
              JOIN "Order Details" d ON d."OrderID" = o."OrderID"
              WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
              GROUP BY ___
            )
            SELECT s."CompanyName" AS "Shipper", SUM(p."Units") AS "Units", ROUND(SUM(p."Freight"), 2) AS "Freight"
            FROM per_order p
            JOIN "Shippers" s ON s."ShipperID" = p."ShipVia"
            GROUP BY ROLLUP (s."CompanyName")
            ORDER BY GROUPING(s."CompanyName"), s."CompanyName"
        ''')
    }

    // 10) The whole thing — no scaffolding.
    //     THE QUESTION: 2024's stock movements, the units per movement type and one line for all
    //     of them, in ONE GROUP BY. Series 2 · 48's koan 8 built this report with UNION ALL.
    //       · columns "MovementType" and "Units" (the sum of "Quantity"), 2024's movements only
    //       · the total line says 'All movements': label it with GROUPING()
    //       · the types in alphabetical order, the total line LAST (sort on GROUPING() first)
    //     (Five lines; the total is -3,550.)
    def "write the whole thing: 2024's stock movements, labelled, the total last"() {
        expect:
        shouldReturn([["Adjustment", 47], ["Receipt", 205593], ["Return", 121], ["Sale", -209311],
                      ["All movements", -3550]], '''
            ___
        ''')
    }
}
