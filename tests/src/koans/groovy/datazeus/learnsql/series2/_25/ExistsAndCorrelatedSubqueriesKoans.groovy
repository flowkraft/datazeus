package datazeus.learnsql.series2._25

import datazeus._internal.KoanHint
import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 25   EXISTS & Correlated Subqueries   ║
 * ║                                          Questions About Each Row,        ║
 * ║                                          and the NOT IN Trap              ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _25  (Windows)   ./zeus.sh koans learnsql series2 _25  (macOS/Linux)
 *
 * KOANS 2 AND 5 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * KOAN 6 IS A CHOICE: three finished queries ask the same question, and only one of them
 * answers it. Read them, and write the letter of the one that does — 'A', 'B' or 'C'.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     SELECT … FROM "Suppliers" s
 *     WHERE EXISTS (SELECT 1 FROM "Products" p
 *                   WHERE p."SupplierID" = s."SupplierID"   <- reads the OUTER row: correlated
 *                     AND …)                                <- is there at least one?
 *
 *     WHERE NOT EXISTS (…)                    <- is there none?
 *
 *   1. EXISTS ASKS ABOUT EACH ROW: is there at least one match? It returns each outer row once,
 *      however many matches it has, and what it SELECTs does not matter. A JOIN returns a row
 *      per match.
 *   2. A CORRELATED SUBQUERY READS THE OUTER ROW, so it cannot run on its own. Forget the
 *      line that ties it to the outer row and it asks one question about the whole table.
 *   3. FOR "NONE", NOT EXISTS. NOT IN returns NOTHING AT ALL when its list holds a NULL.
 *   4. Inside EXISTS, HAVING with no GROUP BY tests a total for each outer row: the inner
 *      query's rows are one group already.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS. The lesson asks about the
 * customers, their orders and the employees. Here you ask about the suppliers, their products
 * and the warehouse's stock movements.
 *
 * TEN KOANS, EASIEST FIRST:
 *   1    EXISTS: the suppliers with a discontinued product
 *   2    predict: a join repeats the product, EXISTS does not
 *   3    correlated: receipts more than twice their own product's average
 *   4    NOT EXISTS: the products never returned
 *   5    predict: NOT IN, against a list that holds NULLs
 *   6    choose: the products never adjusted
 *   7    HAVING with no GROUP BY: products returned more than 25 units in all
 *   8    a correlated subquery in SELECT: each discontinued product, and its returns
 *   9    EXISTS and NOT EXISTS: products sold in 2024's first half, not its second
 *  10    write the whole thing: suppliers, and their products never returned
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Suppliers" — 20 rows, one per supplier. "SupplierID", "CompanyName", "Country".
 *   "Products" — 80 rows, one per product. "ProductID", "ProductName", "SupplierID",
 *     "CategoryID", "UnitPrice", "Discontinued" (true or false). 6 products are
 *     discontinued; every product has a supplier.
 *   "StockMovements" — 29264 rows, one per movement of stock in or out of the warehouse,
 *     2020 to 2024. "MovementID", "ProductID", "MovementDate", "MovementType" ('Receipt': a
 *     delivery in, 'Sale', 'Return' or 'Adjustment'), "Quantity", and "OrderID": the order a
 *     sale or a return belongs to. A receipt or an adjustment belongs to no order: its "OrderID"
 *     is NULL. Every movement is of exactly one product.
 *   "Orders" — 10000 rows, one per order. "OrderID", "Status".
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class ExistsAndCorrelatedSubqueriesKoans extends NorthwindCoKoanBase {

    // 1) EXISTS. Which suppliers have at least one discontinued product? The query asks EXISTS
    //    about each supplier; fill in the condition that ties the inner product to the supplier
    //    of the OUTER row.
    //    (Six suppliers, by name. Each has exactly one discontinued product.)
    def "EXISTS: the suppliers with a discontinued product"() {
        expect:
        shouldReturn([["Baltic Producers"], ["Bramble Producers"], ["Dune Orchards"],
                      ["Kestrel Farms"], ["Meadow Dairy"], ["Olive Producers"]], '''
            SELECT s."CompanyName"
            FROM "Suppliers" s
            WHERE EXISTS (SELECT 1 FROM "Products" p
                          WHERE ___
                            AND p."Discontinued")
            ORDER BY s."CompanyName"
        ''')
    }

    // 2) PREDICT: A JOIN REPEATS THE PRODUCT. Which products have been returned at least once?
    //    The EXISTS version below finds 68 products. The facts you need: the warehouse has 306
    //    'Return' movements, and every movement is of exactly one product.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows does the JOIN version return?
    //      · how many DISTINCT products are in those rows?
    def "predict: a join repeats the product, EXISTS does not"() {
        given: "the EXISTS version: one row per product with a return"
        def products = firstCell('''
            SELECT COUNT(*) FROM "Products" p
            WHERE EXISTS (SELECT 1 FROM "StockMovements" m
                          WHERE m."ProductID" = p."ProductID"
                            AND m."MovementType" = 'Return')
        ''')
        def joined = rows('''
            SELECT COUNT(*), COUNT(DISTINCT p."ProductID")
            FROM "Products" p
            JOIN "StockMovements" m ON m."ProductID" = p."ProductID"
            WHERE m."MovementType" = 'Return'
        ''')[0]

        expect:
        products == 68
        joined[0] == ___
        joined[1] == ___
    }

    // 3) CORRELATED: RECEIPTS MORE THAN TWICE THEIR OWN PRODUCT'S AVERAGE. An unusually large
    //    delivery is worth a second look, and "large" depends on the product. The inner query
    //    averages the receipts of some product; fill in the condition that makes it the product
    //    of the receipt OUTSIDE. Without it, the inner query runs alone and averages all 4222
    //    receipts of every product: 613 receipts are more than twice that.
    def "correlated: receipts more than twice their own product's average"() {
        expect:
        shouldReturn(487, '''
            SELECT COUNT(*) AS "Receipts"
            FROM "StockMovements" r
            WHERE r."MovementType" = 'Receipt'
              AND r."Quantity" > 2 * (SELECT AVG(q."Quantity")
                                      FROM "StockMovements" q
                                      WHERE q."MovementType" = 'Receipt'
                                        AND ___)
        ''')
    }

    // 4) NOT EXISTS. Which products have never been returned? Fill in the WHERE: a product
    //    belongs in the answer when there is no 'Return' movement of it.
    //    (Twelve products, by name.)
    def "NOT EXISTS: the products never returned"() {
        expect:
        shouldReturn([["Alpine Ale"], ["Golden Sausages"], ["Meadow Pesto"], ["Nordic Couscous"],
                      ["Riverside Marzipan"], ["Rustic Hot Sauce"], ["Smoked Feta"], ["Smoked Fudge"],
                      ["Smoked Pasta"], ["Spiced Cola"], ["Spiced Ham"], ["Spiced Meatballs"]], '''
            SELECT p."ProductName"
            FROM "Products" p
            WHERE ___
            ORDER BY p."ProductName"
        ''')
    }

    // 5) PREDICT: NOT IN, AGAINST A LIST THAT HOLDS NULLS. Which orders moved no stock? The
    //    NOT EXISTS version below finds 280: 175 cancelled orders and 105 still open. The
    //    NOT IN version asks the same with the list of every movement's "OrderID" — and 4422
    //    of those movements are receipts and adjustments, whose "OrderID" is NULL. The IN
    //    version asks the opposite with the same list: which of the 10000 orders DID move stock?
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many orders does the NOT IN version return?
    //      · how many orders does the IN version return?
    def "predict: NOT IN, against a list that holds NULLs"() {
        given: "the same list, with NOT EXISTS, NOT IN and IN"
        def notExists = firstCell('''
            SELECT COUNT(*) FROM "Orders" o
            WHERE NOT EXISTS (SELECT 1 FROM "StockMovements" m
                              WHERE m."OrderID" = o."OrderID")
        ''')
        def notIn = firstCell('''
            SELECT COUNT(*) FROM "Orders" o
            WHERE o."OrderID" NOT IN (SELECT m."OrderID" FROM "StockMovements" m)
        ''')
        def inList = firstCell('''
            SELECT COUNT(*) FROM "Orders" o
            WHERE o."OrderID" IN (SELECT m."OrderID" FROM "StockMovements" m)
        ''')

        expect:
        notExists == 280
        notIn == ___
        inList == ___
    }

    // 6) CHOOSE: THE PRODUCTS NEVER ADJUSTED. An 'Adjustment' is a stock count that found the
    //    shelf did not match the books. Three finished queries answer "which products have never
    //    had one?", and only ONE of them gets it right. Read them — do not run them — and
    //    replace the ___ with the letter of the right one: 'A', 'B' or 'C'.
    //    (The right one returns five products.)
    def "choose: the products never adjusted"() {
        given: "three queries; one is right"
        def queries = [
            A: '''
                SELECT p."ProductName"
                FROM "Products" p
                WHERE NOT EXISTS (SELECT 1 FROM "StockMovements" m
                                  WHERE m."MovementType" = 'Adjustment')
                ORDER BY p."ProductName"
            ''',
            B: '''
                SELECT p."ProductName"
                FROM "Products" p
                LEFT JOIN "StockMovements" m ON m."ProductID" = p."ProductID"
                WHERE m."MovementType" <> 'Adjustment'
                ORDER BY p."ProductName"
            ''',
            C: '''
                SELECT p."ProductName"
                FROM "Products" p
                WHERE NOT EXISTS (SELECT 1 FROM "StockMovements" m
                                  WHERE m."ProductID" = p."ProductID"
                                    AND m."MovementType" = 'Adjustment')
                ORDER BY p."ProductName"
            ''',
        ]
        def choice = ___
        def picked = String.valueOf(choice).trim().toUpperCase()   // 'c' counts as 'C'
        if (!(picked in queries.keySet())) {
            // two lines, so the runner prints it as it is
            throw new KoanHint("your choice is not one of the three queries.\n" +
                    "in place of the blank, write the letter of the right one, in quotes: 'A', 'B' or 'C'")
        }

        expect: "the one you chose returns the five products"
        shouldReturn([["Meadow Tofu"], ["Rustic Dried Pears"], ["Smoked Cider"], ["Spiced Mussels"],
                      ["Valley Caviar"]], queries[picked])
    }

    // 7) HAVING WITH NO GROUP BY. Which products have been returned more than 25 units in all?
    //    No single return is over 25 units, so a WHERE on "Quantity" finds none: the test is on
    //    the TOTAL of each product's returns. Fill in the line that keeps a product only when its
    //    returns add up to more than 25. The inner query reads one product's returns at a time,
    //    so they are one group already.
    //    (Four products, by name.)
    def "HAVING with no GROUP BY: products returned more than 25 units in all"() {
        expect:
        shouldReturn([["Alpine Duck Confit"], ["Island Gingerbread"], ["Island Sausages"], ["Meadow Cider"]], '''
            SELECT p."ProductName"
            FROM "Products" p
            WHERE EXISTS (SELECT 1 FROM "StockMovements" m
                          WHERE m."ProductID" = p."ProductID"
                            AND m."MovementType" = 'Return'
                          ___)
            ORDER BY p."ProductName"
        ''')
    }

    // 8) A CORRELATED SUBQUERY IN SELECT. Beside each discontinued product, the number of times
    //    it was returned. Fill in the column: a subquery that counts the 'Return' movements of
    //    the product on the outer row, named "Returns". A product never returned shows 0.
    //    (Six rows: name, returns.)
    def "a correlated subquery in SELECT: each discontinued product, and its returns"() {
        expect:
        shouldReturn([["Alpine Sausages", 2], ["Classic Feta", 2], ["Nordic Couscous", 0],
                      ["Royal Raisins", 1], ["Smoked Mustard", 2], ["Spiced Cola", 0]], '''
            SELECT p."ProductName",
                   ___
            FROM "Products" p
            WHERE p."Discontinued"
            ORDER BY p."ProductName"
        ''')
    }

    // 9) EXISTS AND NOT EXISTS: SOLD, THEN NOT. Which products sold in the first half of 2024,
    //    and then not once in the second half? The EXISTS half is written: a 'Sale' of the product
    //    before 2024-07-01. Fill in the other half: no 'Sale' of the same product on or after
    //    2024-07-01. Both subqueries ask about the product on the outer row.
    //    (Three products, by name. Then look up their "Discontinued".)
    def "EXISTS and NOT EXISTS: products sold in 2024's first half, not its second"() {
        expect:
        shouldReturn([["Classic Feta"], ["Royal Raisins"], ["Smoked Mustard"]], '''
            SELECT p."ProductName"
            FROM "Products" p
            WHERE EXISTS (SELECT 1 FROM "StockMovements" s
                          WHERE s."ProductID" = p."ProductID"
                            AND s."MovementType" = 'Sale'
                            AND s."MovementDate" >= DATE '2024-01-01'
                            AND s."MovementDate" <  DATE '2024-07-01')
              AND ___
            ORDER BY p."ProductName"
        ''')
    }

    // 10) The whole thing — no scaffolding.
    //     THE QUESTION: which suppliers have products that were never returned, and how many?
    //       · one row per supplier: its "CompanyName", and the number of its products that have
    //         no 'Return' movement, as "Products"
    //       · only the suppliers that have at least one such product
    //       · the most first, then by name
    //     (Ten suppliers; two of them have two such products. Koan 4 found the twelve products.)
    def "write the whole thing: suppliers, and their products never returned"() {
        expect:
        shouldReturn([["Bramble Producers", 2], ["Olive Producers", 2], ["Baltic Mills", 1], ["Baltic Orchards", 1],
                      ["Delta Mills", 1], ["Elm Fisheries", 1], ["Harbor Brewery", 1], ["Juniper Orchards", 1],
                      ["Nordic Fisheries", 1], ["Quayside Kitchens", 1]], '''
            ___
        ''')
    }
}
