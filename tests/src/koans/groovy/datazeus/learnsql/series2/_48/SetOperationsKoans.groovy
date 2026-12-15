package datazeus.learnsql.series2._48

import datazeus._internal.KoanHint
import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 48   UNION, INTERSECT, EXCEPT        ║
 * ║                                   Stacking and Reconciling Result Sets   ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _48  (Windows)   ./zeus.sh koans learnsql series2 _48  (macOS/Linux)
 *
 * KOANS 2, 5 AND 9 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 * KOAN 7 IS A CHOICE: three finished queries, one of them right. Read them, don't run them.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     SELECT "ProductID" FROM … WHERE "MovementType" = 'Return'
 *     UNION ALL | UNION | INTERSECT | EXCEPT
 *     SELECT "ProductID" FROM … WHERE "MovementType" = 'Adjustment'
 *     ORDER BY …                                       <- one ORDER BY, at the very end
 *
 *   1. UNION ALL PUTS THE SECOND LIST'S ROWS UNDER THE FIRST. Both SELECTs need the same number
 *      of columns, in the same order, with types that match; the names come from the FIRST
 *      SELECT. The database matches the columns by position: swap two text columns and it runs,
 *      with no error, and a wrong list.
 *   2. UNION REMOVES THE COPIES OF WHOLE ROWS; UNION ALL keeps every row. Use UNION ALL unless you
 *      want the copies gone: removing them is extra work, and sometimes the copies are the count
 *      you need.
 *   3. INTERSECT KEEPS THE ROWS THAT ARE IN BOTH LISTS; EXCEPT the rows of the first list that are
 *      not in the second. EXCEPT has a direction: A EXCEPT B is not B EXCEPT A. Both drop copies.
 *   4. IN A SET OPERATION, TWO NULLS COUNT AS THE SAME ROW. With = they never match (Series 1's
 *      three-valued logic); INTERSECT, EXCEPT and UNION compare whole rows, and NULL meets NULL.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS. The lesson stacks the customers
 * and the suppliers, reports 2024's sales per category, and holds the lost orders against the
 * courier's confirmations. Here you read the employees and the shippers, the stock movements of
 * the products, the sales territories and the price changes.
 *
 * TEN KOANS, EASIEST FIRST:
 *   1    UNION ALL: one phone list, Maya Bauer's team and the shippers
 *   2    predict: UNION ALL against UNION
 *   3    INTERSECT: the drinks both returned and adjusted
 *   4    EXCEPT: the products never adjusted
 *   5    predict: EXCEPT, both ways round
 *   6    the same rows with NOT EXISTS: the products never returned
 *   7    choose: the territories nobody covers
 *   8    a stacked report: 2024's stock movements, per type and in all
 *   9    predict: NULL meets NULL
 *  10    write the whole thing: price changed in 2024, not sold in 2024
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Employees" — 29 rows. "EmployeeID", "FirstName", "LastName", "HomePhone", "Region" (NULL
 *     for every employee: they all work in London), "ReportsTo" (the "EmployeeID" of their
 *     manager; Maya Bauer, employee 1, reports to nobody).
 *   "Shippers" — 4 rows. "ShipperID", "CompanyName", "Phone".
 *   "Products" — 80 rows, ten in each category. "ProductID", "ProductName", "CategoryID"
 *     (1 = Beverages), "Discontinued" (true or false).
 *   "StockMovements" — 29,264 rows, one per movement of stock in (+) or out (-). "MovementID",
 *     "ProductID", "MovementDate" (a DATE), "MovementType" ('Receipt', 'Sale', 'Return',
 *     'Adjustment'), "Quantity". 306 returns, of 68 different products; 200 adjustments, of 75.
 *   "Territories" — 30 rows. "TerritoryID", "TerritoryDescription" (a city).
 *   "EmployeeTerritories" — 45 rows, one per employee and territory they cover. "EmployeeID",
 *     "TerritoryID".
 *   "Orders" — 10,000 rows. "OrderID", "ShipRegion" (NULL on 7,423 of them).
 *   "PriceChanges" — 255 rows. "PriceChangeID", "ProductID", "ChangedDate" (a DATE),
 *     "OldPrice", "NewPrice".
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class SetOperationsKoans extends NorthwindCoKoanBase {

    // 1) UNION ALL: ONE PHONE LIST. The people who report to Maya Bauer, and the shippers, in one
    //    list: a name, a phone number and what they are. The first SELECT is written; fill in the
    //    second SELECT's columns, from "Shippers" s, so its rows line up under the first.
    //    (Eight rows: four employees, then the four shippers. The kind of a shipper is 'Shipper'.)
    def "UNION ALL: one phone list, Maya Bauer's team and the shippers"() {
        expect:
        shouldReturn([["Anna Eriksen", "+44 281 2388", "Employee"], ["Anna Jansen", "+44 340 3463", "Employee"],
                      ["Hugo Vargas", "+44 304 7429", "Employee"], ["Maya Lindqvist", "+44 101 3360", "Employee"],
                      ["Federal Shipping", "+1 206 555 0199", "Shipper"], ["Northern Freight Lines", "+46 8 505 000", "Shipper"],
                      ["Speedy Express", "+44 20 7946 0101", "Shipper"], ["United Package", "+49 30 901820", "Shipper"]], '''
            SELECT e."FirstName" || ' ' || e."LastName" AS "Name", e."HomePhone" AS "Phone", 'Employee' AS "Kind"
            FROM "Employees" e
            WHERE e."ReportsTo" = 1
            UNION ALL
            SELECT ___
            FROM "Shippers" s
            ORDER BY "Kind", "Name"
        ''')
    }

    // 2) PREDICT: UNION ALL AGAINST UNION. The product IDs of every return, stacked on the product
    //    IDs of every adjustment, counted twice: once with UNION ALL, once with UNION. The facts
    //    you need are in the schema notes above, and one more: 63 products were both returned and
    //    adjusted.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the UNION ALL give?
    //      · how many rows does the UNION give?
    def "predict: UNION ALL against UNION"() {
        given: "the same two lists, stacked two ways"
        def counts = rows('''
            SELECT (SELECT COUNT(*) FROM (SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Return'
                                          UNION ALL
                                          SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Adjustment') t),
                   (SELECT COUNT(*) FROM (SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Return'
                                          UNION
                                          SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Adjustment') t)
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
    }

    // 3) INTERSECT: IN BOTH LISTS. Which drinks have been both returned and adjusted? Two lists of
    //    product IDs, the drinks' returns and the drinks' adjustments; fill in the word that keeps
    //    the IDs that are in both.
    //    (Seven drinks, by name. Alpine Ale and Spiced Cola were never returned; Smoked Cider was
    //    never adjusted.)
    def "INTERSECT: the drinks both returned and adjusted"() {
        expect:
        shouldReturn([["Classic Tonic"], ["Golden Ale"], ["Highland Ale"], ["Highland Cider"], ["Island Ale"],
                      ["Meadow Cider"], ["Nordic Ale"]], '''
            WITH returned AS (
              SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Return'
            ), adjusted AS (
              SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Adjustment'
            )
            SELECT p."ProductName"
            FROM "Products" p
            WHERE p."CategoryID" = 1
              AND p."ProductID" IN (SELECT "ProductID" FROM returned
                                    ___
                                    SELECT "ProductID" FROM adjusted)
            ORDER BY p."ProductName"
        ''')
    }

    // 4) EXCEPT: IN THE FIRST LIST, NOT IN THE SECOND. Which products have never had an adjustment
    //    (a stock count that found the shelf did not match the books)? Every product, EXCEPT the
    //    products with an adjustment. Fill in the second list: the product IDs of the adjustments.
    //    (Five products, by name: the same five Series 2 · 25's koan found with NOT EXISTS.)
    def "EXCEPT: the products never adjusted"() {
        expect:
        shouldReturn([["Meadow Tofu"], ["Rustic Dried Pears"], ["Smoked Cider"], ["Spiced Mussels"], ["Valley Caviar"]], '''
            WITH never_adjusted AS (
              SELECT "ProductID" FROM "Products"
              EXCEPT
              ___
            )
            SELECT p."ProductName"
            FROM never_adjusted n
            JOIN "Products" p ON p."ProductID" = n."ProductID"
            ORDER BY p."ProductName"
        ''')
    }

    // 5) PREDICT: EXCEPT, BOTH WAYS ROUND. The returned products EXCEPT the adjusted ones, and the
    //    adjusted products EXCEPT the returned ones. The facts are the same as koan 2's: 68
    //    products returned, 75 adjusted, 63 both.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · returned EXCEPT adjusted: how many products?
    //      · adjusted EXCEPT returned: how many products?
    def "predict: EXCEPT, both ways round"() {
        given: "one EXCEPT, in both directions"
        def counts = rows('''
            SELECT (SELECT COUNT(*) FROM (SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Return'
                                          EXCEPT
                                          SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Adjustment') t),
                   (SELECT COUNT(*) FROM (SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Adjustment'
                                          EXCEPT
                                          SELECT "ProductID" FROM "StockMovements" WHERE "MovementType" = 'Return') t)
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
    }

    // 6) THE SAME ROWS WITH NOT EXISTS. "Every product EXCEPT the returned ones" gives 12 products.
    //    NOT EXISTS (Series 2 · 25) asks the same question one product at a time: is there NO
    //    return of THIS product? Fill in the condition that ties the inner movement to the product
    //    of the OUTER row, and you get the same 12.
    //    (EXCEPT compares whole rows, so it can only give back the columns it compared; NOT EXISTS
    //    keeps the outer row, every column of it.)
    def "the same rows with NOT EXISTS: the products never returned"() {
        expect:
        shouldReturn([["Alpine Ale"], ["Golden Sausages"], ["Meadow Pesto"], ["Nordic Couscous"], ["Riverside Marzipan"],
                      ["Rustic Hot Sauce"], ["Smoked Feta"], ["Smoked Fudge"], ["Smoked Pasta"], ["Spiced Cola"],
                      ["Spiced Ham"], ["Spiced Meatballs"]], '''
            SELECT p."ProductName"
            FROM "Products" p
            WHERE NOT EXISTS (SELECT 1 FROM "StockMovements" m
                              WHERE ___
                                AND m."MovementType" = 'Return')
            ORDER BY p."ProductName"
        ''')
    }

    // 7) CHOOSE: THE TERRITORIES NOBODY COVERS. 30 territories; the employees cover 21 of them.
    //    Three finished queries answer "which territories does no employee cover?", and only ONE
    //    of them gets it right. Read them — do not run them — and replace the ___ with the letter
    //    of the right one: 'A', 'B' or 'C'.
    //    (The right one returns nine cities.)
    def "choose: the territories nobody covers"() {
        given: "three queries; one is right"
        def queries = [
            A: '''
                SELECT t."TerritoryDescription"
                FROM "Territories" t
                WHERE t."TerritoryID" IN (SELECT "TerritoryID" FROM "EmployeeTerritories"
                                          EXCEPT
                                          SELECT "TerritoryID" FROM "Territories")
                ORDER BY t."TerritoryDescription"
            ''',
            B: '''
                SELECT t."TerritoryDescription"
                FROM "Territories" t
                WHERE t."TerritoryID" IN (SELECT "TerritoryID" FROM "Territories"
                                          EXCEPT
                                          SELECT "TerritoryID" FROM "EmployeeTerritories")
                ORDER BY t."TerritoryDescription"
            ''',
            C: '''
                SELECT t."TerritoryDescription"
                FROM "Territories" t
                WHERE t."TerritoryID" IN (SELECT "TerritoryID" FROM "Territories"
                                          INTERSECT
                                          SELECT "TerritoryID" FROM "EmployeeTerritories")
                ORDER BY t."TerritoryDescription"
            ''',
        ]
        def choice = ___
        def picked = String.valueOf(choice).trim().toUpperCase()   // 'c' counts as 'C'
        if (!(picked in queries.keySet())) {
            // two lines, so the runner prints it as it is
            throw new KoanHint("your choice is not one of the three queries.\n" +
                    "in place of the blank, write the letter of the right one, in quotes: 'A', 'B' or 'C'")
        }

        expect: "the one you chose returns the nine territories"
        shouldReturn([["Amsterdam"], ["Antwerp"], ["Brussels"], ["Geneva"], ["Gothenburg"], ["Graz"], ["London"],
                      ["Vienna"], ["Zurich"]], queries[picked])
    }

    // 8) A STACKED REPORT. 2024's stock movements: the units per movement type, and under them one
    //    line for all of them together. Two SELECTs glued with UNION ALL; the second has no type to
    //    show, so its first column must be filled with something. Fill in the value that says
    //    "no type here", as the database itself would.
    //    (Four type lines and the total, -3,550: more went out than came in. The total line sorts
    //    last.)
    def "a stacked report: 2024's stock movements, per type and in all"() {
        expect:
        shouldReturn([["Adjustment", 47], ["Receipt", 205593], ["Return", 121], ["Sale", -209311], [null, -3550]], '''
            SELECT "MovementType", SUM("Quantity") AS "Units"
            FROM "StockMovements"
            WHERE "MovementDate" >= DATE '2024-01-01' AND "MovementDate" < DATE '2025-01-01'
            GROUP BY "MovementType"
            UNION ALL
            SELECT ___, SUM("Quantity")
            FROM "StockMovements"
            WHERE "MovementDate" >= DATE '2024-01-01' AND "MovementDate" < DATE '2025-01-01'
            ORDER BY 1
        ''')
    }

    // 9) PREDICT: NULL MEETS NULL. Every employee's "Region" is NULL, and so is the "ShipRegion" of
    //    7,423 orders. Two questions: the employees' regions INTERSECT the orders' ship regions, and
    //    the employees whose region equals some order's ship region, with =.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the INTERSECT give?
    //      · how many employees does the = find?
    def "predict: NULL meets NULL"() {
        given: "the same question, asked with INTERSECT and with ="
        def counts = rows('''
            SELECT (SELECT COUNT(*) FROM (SELECT "Region" FROM "Employees"
                                          INTERSECT
                                          SELECT "ShipRegion" FROM "Orders") t),
                   (SELECT COUNT(*) FROM "Employees" e
                    WHERE EXISTS (SELECT 1 FROM "Orders" o WHERE o."ShipRegion" = e."Region"))
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
    }

    // 10) The whole thing — no scaffolding.
    //     THE QUESTION: which products had their price changed in 2024, but did not sell once in
    //     2024?
    //       · the product IDs with a price change in 2024 ("PriceChanges"), EXCEPT the product
    //         IDs with a 'Sale' in 2024 ("StockMovements"): both lists of 2024 only
    //       · then the names, from "Products", by name
    //     (Two products, both discontinued: a price nobody paid.)
    def "write the whole thing: price changed in 2024, not sold in 2024"() {
        expect:
        shouldReturn([["Alpine Sausages"], ["Nordic Couscous"]], '''
            ___
        ''')
    }
}
