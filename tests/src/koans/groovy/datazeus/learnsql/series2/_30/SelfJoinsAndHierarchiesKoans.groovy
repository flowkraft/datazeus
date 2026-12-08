package datazeus.learnsql.series2._30

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 30   Self-JOINs & Hierarchies         ║
 * ║                                          One Table, Two Roles             ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _30  (Windows)   ./zeus.sh koans learnsql series2 _30  (macOS/Linux)
 *
 * KOANS 2, 6 AND 8 ARE PREDICTIONS: the queries are written for you, and each `___` is your
 * answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     SELECT … FROM some_table a                    <- the table in one role
 *     JOIN some_table b ON b.key = a.points_to      <- the same table, in the other role
 *
 *     JOIN some_table b ON b.shared = a.shared      <- pairs that share a value
 *     WHERE a.id < b.id                             <- each pair once, never a row with itself
 *
 *   1. A SELF-JOIN IS ONE TABLE UNDER TWO NAMES, one for each role. Without the two names the
 *      database cannot tell the copies apart.
 *   2. A LEFT JOIN KEEPS THE ROW WITH NO PARTNER: the employee with no manager, the product with
 *      nothing cheaper. On that row, the other copy's columns are NULL.
 *   3. FOR PAIRS, THE SMALLER ID FIRST: `<` drops the row paired with itself AND the same pair
 *      the other way round. `<>` drops only the first, so every pair still comes back twice.
 *   4. ONE SELF-JOIN REACHES ONE LEVEL. Each step further is one more copy of the table.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS: suppliers and customers paired up,
 * drinks compared inside their category, each price change chained to the ones before it, and
 * one koan back on the employees, with a question the lesson did not ask.
 *
 * ELEVEN KOANS, EASIEST FIRST:
 *   1    self-join: suppliers in the same country
 *   2    predict: one city's customers, joined to themselves
 *   3    each pair once: customers in the same city
 *   4    two roles: employees hired before their own manager
 *   5    LEFT JOIN: each drink, and how many drinks are cheaper
 *   6    predict: COUNT(*) or COUNT of a column, over all ten drinks
 *   7    each price change, beside the one before it
 *   8    predict: the changes with no change before them
 *   9    one more level: each price change, two changes back
 *  10    price rises bigger than the rise before
 *  11    write the whole thing: the countries with the most customer pairs
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Suppliers" — 20 rows, one per supplier. "SupplierID", "CompanyName", "Country".
 *   "Customers" — 120 rows, one per customer. "CustomerID" (text), "CompanyName", "City",
 *     "Country". Every customer has a city; no two countries share a city name here.
 *   "Products" — 80 rows, one per product. "ProductID", "ProductName", "CategoryID"
 *     (1 = Beverages: ten drinks, no two at the same price), "UnitPrice".
 *   "PriceChanges" — 255 rows, one per change of a product's price. "PriceChangeID",
 *     "ProductID", "ChangedDate", "OldPrice", "NewPrice". Every one of the 80 products has
 *     changed price at least once, and each change starts from the price the change before it
 *     set: its "OldPrice" is the "NewPrice" of the product's change before.
 *   "Employees" — 29 rows. "EmployeeID", "FirstName", "LastName", "HireDate", and
 *     "ReportsTo": the "EmployeeID" of the employee's manager (NULL for the chief executive).
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class SelfJoinsAndHierarchiesKoans extends NorthwindCoKoanBase {

    // 1) SELF-JOIN. Which suppliers are in the same country as another supplier? The table is
    //    joined to itself: `a` is one supplier, `b` the other. The WHERE keeps each pair once.
    //    Fill in the ON: what the two suppliers must share.
    //    (Eight pairs: three in Italy, three in Switzerland, one in Norway, one in the USA.)
    def "self-join: suppliers in the same country"() {
        expect:
        shouldReturn([["Alpine Kitchens", "Delta Mills", "Italy"], ["Alpine Kitchens", "Dune Orchards", "Italy"],
                      ["Dune Orchards", "Delta Mills", "Italy"], ["Valley Farms", "Nordic Fisheries", "Norway"],
                      ["Bramble Producers", "Kestrel Producers", "Switzerland"], ["Quayside Kitchens", "Bramble Producers", "Switzerland"],
                      ["Quayside Kitchens", "Kestrel Producers", "Switzerland"], ["Juniper Orchards", "Saffron Farms", "USA"]], '''
            SELECT a."CompanyName" AS "Supplier", b."CompanyName" AS "Same country as", a."Country"
            FROM "Suppliers" a
            JOIN "Suppliers" b ON ___
            WHERE a."SupplierID" < b."SupplierID"
            ORDER BY a."Country", a."CompanyName", b."CompanyName"
        ''')
    }

    // 2) PREDICT: ONE CITY'S CUSTOMERS, JOINED TO THEMSELVES. Geneva has five customers. The
    //    customers are joined to themselves on the city, three ways.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many rows with no other condition?
    //      · how many with `<>`: a different customer?
    //      · how many with `<`: the smaller customer ID first?
    def "predict: one city's customers, joined to themselves"() {
        given: "the same join, three ways"
        def plain = firstCell('''
            SELECT COUNT(*) FROM "Customers" a
            JOIN "Customers" b ON b."City" = a."City"
            WHERE a."City" = 'Geneva'
        ''')
        def different = firstCell('''
            SELECT COUNT(*) FROM "Customers" a
            JOIN "Customers" b ON b."City" = a."City"
            WHERE a."City" = 'Geneva' AND a."CustomerID" <> b."CustomerID"
        ''')
        def once = firstCell('''
            SELECT COUNT(*) FROM "Customers" a
            JOIN "Customers" b ON b."City" = a."City"
            WHERE a."City" = 'Geneva' AND a."CustomerID" < b."CustomerID"
        ''')

        expect:
        plain == ___
        different == ___
        once == ___
    }

    // 3) EACH PAIR ONCE. Which customers in Madrid share their city with another customer?
    //    Fill in the condition that keeps each pair ONCE: no customer paired with itself, and not
    //    the same two customers the other way round.
    //    (Four customers in Madrid: six pairs.)
    def "each pair once: customers in the same city"() {
        expect:
        shouldReturn([["Alpine Kitchen", "Juniper Pantry"], ["Alpine Kitchen", "Olive Foods"],
                      ["Alpine Kitchen", "Zenith Supermarket"], ["Juniper Pantry", "Olive Foods"],
                      ["Juniper Pantry", "Zenith Supermarket"], ["Olive Foods", "Zenith Supermarket"]], '''
            SELECT a."CompanyName" AS "Customer", b."CompanyName" AS "Same city as"
            FROM "Customers" a
            JOIN "Customers" b ON b."City" = a."City"
            WHERE a."City" = 'Madrid'
              AND ___
            ORDER BY a."CompanyName", b."CompanyName"
        ''')
    }

    // 4) TWO ROLES. Which employees were hired before their own manager? `e` is the employee,
    //    `m` the manager. Fill in the ON that makes `m` the manager OF `e` — the right way
    //    round: the other way, `m` is somebody `e` manages.
    //    (Five employees, earliest hire first.)
    def "two roles: employees hired before their own manager"() {
        expect:
        shouldReturn([["Hugo Vargas", "Maya Bauer"], ["Umberto Jansen", "Anna Jansen"], ["Vera Olsen", "Anna Eriksen"],
                      ["Omar Keller", "Vera Torres"], ["Anna Nakamura", "Klara Ivanova"]], '''
            SELECT e."FirstName" || ' ' || e."LastName" AS "Employee",
                   m."FirstName" || ' ' || m."LastName" AS "Manager"
            FROM "Employees" e
            JOIN "Employees" m ON ___
            WHERE e."HireDate" < m."HireDate"
            ORDER BY e."HireDate"
        ''')
    }

    // 5) LEFT JOIN. Beside each drink (category 1), how many drinks are cheaper than it? `p` is
    //    the drink, `c` a cheaper one. The LEFT JOIN keeps the cheapest drink, which has none.
    //    Fill in the ON: which rows of `c` count as a drink cheaper than `p`?
    //    (Ten drinks, from 0 cheaper to 9.)
    def "LEFT JOIN: each drink, and how many drinks are cheaper"() {
        expect:
        shouldReturn([["Highland Cider", 0], ["Nordic Ale", 1], ["Golden Ale", 2], ["Meadow Cider", 3],
                      ["Smoked Cider", 4], ["Spiced Cola", 5], ["Classic Tonic", 6], ["Highland Ale", 7],
                      ["Island Ale", 8], ["Alpine Ale", 9]], '''
            SELECT p."ProductName", COUNT(c."ProductID") AS "Cheaper"
            FROM "Products" p
            LEFT JOIN "Products" c ON ___
            WHERE p."CategoryID" = 1
            GROUP BY p."ProductID", p."ProductName"
            ORDER BY "Cheaper", p."ProductName"
        ''')
    }

    // 6) PREDICT: COUNT(*) OR COUNT OF A COLUMN. Koan 5's join, on all ten drinks at once and with
    //    no GROUP BY: every row it returns, counted two ways.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · what does COUNT(*) give?
    //      · what does COUNT(c."ProductID") give?
    def "predict: COUNT(*) or COUNT of a column, over all ten drinks"() {
        given: "koan 5's join, counted both ways, with no GROUP BY"
        def counts = rows('''
            SELECT COUNT(*), COUNT(c."ProductID")
            FROM "Products" p
            LEFT JOIN "Products" c ON c."CategoryID" = p."CategoryID" AND c."UnitPrice" < p."UnitPrice"
            WHERE p."CategoryID" = 1
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
    }

    // 7) EACH PRICE CHANGE, BESIDE THE ONE BEFORE IT. Meadow Cider's price has changed five times.
    //    `pc` is a change, `prev` the change before it: the change of the SAME product whose
    //    "NewPrice" is this change's "OldPrice". Fill in the ON, both parts. The LEFT JOIN keeps
    //    the first change, which has none before it.
    //    (Five rows; the first has NULL before it. Leave out the product, and a price another
    //    product also once set comes back as a second "change before". DuckDB prints the prices
    //    with four decimals, 9.5300; CloudBeaver shows them as 9.53.)
    def "each price change, beside the one before it"() {
        expect:
        shouldReturn([[9.5300, 9.9200, null], [9.9200, 10.6400, 9.5300], [10.6400, 11.3300, 9.9200],
                      [11.3300, 11.8300, 10.6400], [11.8300, 12.6800, 11.3300]], '''
            SELECT pc."OldPrice", pc."NewPrice", prev."OldPrice" AS "PriceBefore"
            FROM "PriceChanges" pc
            JOIN "Products" p ON p."ProductID" = pc."ProductID"
            LEFT JOIN "PriceChanges" prev ON ___
            WHERE p."ProductName" = 'Meadow Cider'
            ORDER BY pc."ChangedDate"
        ''')
    }

    // 8) PREDICT: THE CHANGES WITH NO CHANGE BEFORE THEM. Koan 7's join, on the whole table: all
    //    255 price changes, of 80 products. Every product has changed price at least once.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · under the LEFT JOIN, how many changes have NO change before them?
    //      · how many rows does a plain JOIN return?
    def "predict: the changes with no change before them"() {
        given: "koan 7's join, on every product"
        def first = firstCell('''
            SELECT COUNT(*) FROM "PriceChanges" pc
            LEFT JOIN "PriceChanges" prev ON prev."ProductID" = pc."ProductID"
                                         AND prev."NewPrice" = pc."OldPrice"
            WHERE prev."PriceChangeID" IS NULL
        ''')
        def joined = firstCell('''
            SELECT COUNT(*) FROM "PriceChanges" pc
            JOIN "PriceChanges" prev ON prev."ProductID" = pc."ProductID"
                                    AND prev."NewPrice" = pc."OldPrice"
        ''')

        expect:
        first == ___
        joined == ___
    }

    // 9) ONE MORE LEVEL, ONE MORE COPY. Koan 7 put each of Meadow Cider's price changes beside the
    //    one before it. Reach one level further: `prev2` is the change before `prev`. Fill in the ON
    //    of the third copy.
    //    (Five rows; the two earliest have no change that far back.)
    def "one more level: each price change, two changes back"() {
        expect:
        shouldReturn([[9.5300, 9.9200, null, null], [9.9200, 10.6400, 9.5300, null], [10.6400, 11.3300, 9.9200, 9.5300],
                      [11.3300, 11.8300, 10.6400, 9.9200], [11.8300, 12.6800, 11.3300, 10.6400]], '''
            SELECT pc."OldPrice", pc."NewPrice", prev."OldPrice" AS "PriceBefore", prev2."OldPrice" AS "PriceTwoBefore"
            FROM "PriceChanges" pc
            JOIN "Products" p ON p."ProductID" = pc."ProductID"
            LEFT JOIN "PriceChanges" prev ON prev."ProductID" = pc."ProductID"
                                         AND prev."NewPrice" = pc."OldPrice"
            LEFT JOIN "PriceChanges" prev2 ON ___
            WHERE p."ProductName" = 'Meadow Cider'
            ORDER BY pc."ChangedDate"
        ''')
    }

    // 10) BIGGER THAN THE RISE BEFORE. Which drinks' price rises were bigger than the product's
    //    rise before? A rise is "NewPrice" - "OldPrice" (a cut is a negative rise). The join is
    //    koan 7's; fill in the WHERE: this change's rise is bigger than the change before's.
    //    (Eleven changes, oldest first: drink, rise, the rise before.)
    def "price rises bigger than the rise before"() {
        expect:
        shouldReturn([["Classic Tonic", 0.7300, 0.6800], ["Island Ale", 2.0300, 1.0800], ["Alpine Ale", 2.5600, 1.5300],
                      ["Meadow Cider", 0.7200, 0.3900], ["Nordic Ale", 0.5400, 0.5200], ["Highland Ale", 2.4100, -1.1000],
                      ["Golden Ale", 0.7700, 0.5400], ["Classic Tonic", 1.3700, 0.7300], ["Nordic Ale", 0.6400, 0.5100],
                      ["Meadow Cider", 0.8500, 0.5000], ["Alpine Ale", 2.3400, 1.6700]], '''
            SELECT p."ProductName",
                   pc."NewPrice" - pc."OldPrice" AS "Rise",
                   prev."NewPrice" - prev."OldPrice" AS "RiseBefore"
            FROM "PriceChanges" pc
            JOIN "PriceChanges" prev ON prev."ProductID" = pc."ProductID"
                                    AND prev."NewPrice" = pc."OldPrice"
            JOIN "Products" p ON p."ProductID" = pc."ProductID"
            WHERE p."CategoryID" = 1
              AND ___
            ORDER BY pc."ChangedDate"
        ''')
    }

    // 11) The whole thing — no scaffolding.
    //     THE QUESTION: which countries have the most pairs of customers?
    //       · one row per country: its "Country", and the number of pairs of customers in it, as "Pairs"
    //       · each pair counted ONCE
    //       · only the countries with more than 20 pairs
    //       · the most first, then by country
    //     (Five countries. Germany and Spain have nine customers each.)
    def "write the whole thing: the countries with the most customer pairs"() {
        expect:
        shouldReturn([["Germany", 36], ["Spain", 36], ["France", 28], ["Sweden", 28], ["Switzerland", 21]], '''
            ___
        ''')
    }
}
