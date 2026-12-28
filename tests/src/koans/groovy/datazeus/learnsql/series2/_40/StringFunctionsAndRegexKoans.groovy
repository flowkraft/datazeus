package datazeus.learnsql.series2._40

import datazeus._internal.NorthwindCoKoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  SQL KOANS — Learn SQL · Series 2 · 40   String Functions                ║
 * ║                                          LIKE, Clean Text & STRING_AGG    ║
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Most koans here blank the one piece of the SQL that is the lesson: you WRITE THE
 * QUERY. Replace the `___`, then run
 *
 *     zeus.bat koans learnsql series2 _40  (Windows)   ./zeus.sh koans learnsql series2 _40  (macOS/Linux)
 *
 * KOANS 2, 6 AND 11 ARE PREDICTIONS: the queries are written for you, and each `___` is
 * your answer. Write them in BEFORE you run anything: until you have, the result stays hidden.
 *
 * ── THE SHAPE ───────────────────────────────────────────────────────────────
 *
 *     WHERE column LIKE 'abc%'                       <- % any run of characters, _ exactly one
 *     WHERE column LIKE '%!_%' ESCAPE '!'            <- the character after ! means itself
 *     WHERE lower(trim(column)) = 'abc'              <- compare the cleaned value
 *     regexp_replace(column, 'pattern', '', 'g')     <- take out every match of the pattern
 *     CONCAT_WS(', ', piece, piece, …)               <- skips a NULL; || turns the whole label NULL
 *     CAST(split_part(column, ' ', 1) AS INTEGER)    <- the first word, as a number
 *     STRING_AGG(column, ', ' ORDER BY column)       <- many rows of text into one line
 *
 *   1. LIKE MATCHES THE WHOLE VALUE. 'Tam%' means "starts with Tam"; without a % at the
 *      end, the pattern has to cover every character. `%` is any run of characters (none
 *      too), `_` is exactly one.
 *   2. TO MATCH A REAL _ OR %, ESCAPE IT. ESCAPE names the character that switches the
 *      next one back to itself. (The lesson uses a backslash. Here it is `!`: a backslash
 *      inside these Groovy strings would need typing twice.)
 *   3. CLEAN BOTH SIDES THE SAME WAY BEFORE YOU COMPARE OR COUNT. 'Tampere', 'Tampere '
 *      and 'TAMPERE' are three values to the database until lower() and trim() make them
 *      one. LIKE is case-sensitive too: search lower(…) for a lower-case word.
 *   4. TEXT SORTS LETTER BY LETTER. '9' comes after '10' because '9' comes after '1'. To
 *      sort or compare numbers kept as text, CAST them first.
 *
 * ── THESE ARE NOT THE LESSON'S QUERIES ──────────────────────────────────────
 *
 * The same ideas, in the same order, on DIFFERENT QUESTIONS. The lesson sorts out the
 * customers' phones, cities, names and addresses, the delivery notes that say "leave", and
 * groups the products by pack size. Here you look for the sales staff and courtesy titles,
 * a discount code with an underscore in it, the shippers' phones, the orders' ship cities,
 * the sweet categories, the names in the call-ahead notes, the suppliers' labels, the team
 * leaders' areas, the biggest and smallest pack size, and each region's territories.
 *
 * THIRTEEN KOANS, EASIEST FIRST:
 *   1    LIKE: the sales staff
 *   2    predict: one character with _
 *   3    ESCAPE: an underscore that means an underscore
 *   4    regexp_replace: the shippers' phones as digits
 *   5    lower and trim: the orders shipped to Seville
 *   6    predict: how many cities Spain ships to
 *   7    case-insensitive search: the sweet categories
 *   8    replace: one space in the call-ahead names
 *   9    CONCAT_WS: supplier labels with an empty Region
 *  10    split_part: the team leaders' areas
 *  11    predict: numbers kept as text
 *  12    STRING_AGG: each region's territories on one line
 *  13    write the whole thing: the Nordic ship cities, cleaned
 *
 * These run on DuckDB, on schema northwind_co_s, and every one returns the SAME answer on the
 * PostgreSQL in CloudBeaver once `SET search_path TO northwind_co_s;` has been run. KEEP THE
 * DOUBLE QUOTES on every column name, spelled as the schema spells them: DuckDB forgives a
 * wrong capital letter and PostgreSQL does not.
 *
 * ── RELEVANT SCHEMA (Northwind Company) ─────────────────────────────────────
 *
 *   "Employees" — 29 rows. "EmployeeID", "FirstName", "LastName", "Title" (two of them hold a
 *     comma: 'Team Leader, Picking' and 'Team Leader, Goods In'), "TitleOfCourtesy" ('Dr.' once,
 *     'Mr.' 13 times, 'Ms.' 15 times).
 *   "Shippers" — 4 rows. "ShipperID", "CompanyName", "Phone" (written like '+44 20 7946 0101').
 *   "Orders" — "ShipCity", "ShipCountry", "DeliveryNotes". The ship cities were typed by hand:
 *     some carry a space at the end, some are in small letters or capitals. The countries are
 *     clean. Some delivery notes read 'Please call ahead: <name>, <phone>.'
 *   "Categories" — 8 rows. "CategoryName", "Description".
 *   "Suppliers" — 20 rows. "SupplierID", "Address", "City", "Region" (NULL for all 20),
 *     "Country".
 *   "Products" — 80 rows. "QuantityPerUnit", text such as '24 - 250 g pkgs.' or '5 kg pkg.'.
 *   "Territories" — 30 rows. "TerritoryDescription", "RegionID".
 *   "Region" — 4 rows. "RegionID", "RegionDescription".
 */
@Stepwise // walk the koans in order — once one fails, the rest wait (the path to enlightenment)
class StringFunctionsAndRegexKoans extends NorthwindCoKoanBase {

    // 1) LIKE. How many employees have a title that STARTS with "Sales"? Fill in the pattern,
    //    quotes and all. The interim sales managers do not count: their title starts with
    //    "Interim".
    //    (Eleven: nine sales representatives and two sales managers.)
    def "LIKE: the sales staff"() {
        expect:
        shouldReturn 11, '''
            SELECT COUNT(*) AS "Employees"
            FROM "Employees"
            WHERE "Title" LIKE ___
        '''
    }

    // 2) PREDICT: ONE CHARACTER WITH _. The employees' courtesy titles are 'Dr.' (once), 'Mr.'
    //    (13 times) and 'Ms.' (15 times). Three patterns, each counted.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many match 'M_.'?
    //      · how many match '_r.'?
    //      · how many match 'M_' (no full stop)?
    def "predict: one character with _"() {
        given: "three patterns, counted"
        def counts = rows('''
            SELECT SUM(CASE WHEN "TitleOfCourtesy" LIKE 'M_.' THEN 1 ELSE 0 END),
                   SUM(CASE WHEN "TitleOfCourtesy" LIKE '_r.' THEN 1 ELSE 0 END),
                   SUM(CASE WHEN "TitleOfCourtesy" LIKE 'M_' THEN 1 ELSE 0 END)
            FROM "Employees"
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
        counts[2] == ___
    }

    // 3) ESCAPE. Four discount codes, typed into the query with VALUES. Find the one that is
    //    written with a real underscore, '10_off'. A plain '10_off' pattern finds all four: its
    //    _ stands for any one character. Fill in the pattern so the _ means an underscore; the
    //    ESCAPE '!' is there already.
    //    (One row. The quotes are part of what you type.)
    def "ESCAPE: an underscore that means an underscore"() {
        expect:
        shouldReturn([["10_off"]], '''
            WITH codes("Code") AS (
              VALUES ('10_off'), ('10-off'), ('10 off'), ('100off')
            )
            SELECT "Code"
            FROM codes
            WHERE "Code" LIKE ___ ESCAPE '!'
        ''')
    }

    // 4) REGEXP_REPLACE: KEEP ONLY THE DIGITS. The four shippers' phones, with the +, the
    //    spaces and everything else that is not a digit taken out. Fill in the pattern: in
    //    square brackets go the characters to match, and a ^ first means "anything BUT these".
    //    The 'g' replaces every match, not only the first.
    //    (Speedy Express: '+44 20 7946 0101' becomes '442079460101'.)
    def "regexp_replace: the shippers' phones as digits"() {
        expect:
        shouldReturn([["Speedy Express", "442079460101"], ["United Package", "4930901820"],
                      ["Federal Shipping", "12065550199"], ["Northern Freight Lines", "468505000"]], '''
            SELECT "CompanyName", regexp_replace("Phone", ___, '', 'g') AS "Digits"
            FROM "Shippers"
            ORDER BY "ShipperID"
        ''')
    }

    // 5) LOWER AND TRIM. How many orders were shipped to Seville? `"ShipCity" = 'Seville'`
    //    finds 4. The rest were typed 'Seville ' (with a space at the end) or 'seville'. Fill in
    //    the left side so every way of writing it matches 'seville'.
    //    (161 orders.)
    def "lower and trim: the orders shipped to Seville"() {
        expect:
        shouldReturn 161, '''
            SELECT COUNT(*) AS "Orders"
            FROM "Orders"
            WHERE ___ = 'seville'
        '''
    }

    // 6) PREDICT: HOW MANY CITIES SPAIN SHIPS TO. The Spanish orders' "ShipCity" is written five
    //    ways: 'Barcelona', 'Madrid', 'Seville', 'Seville ' (a space at the end) and 'seville'.
    //    Three counts of the different values, each cleaned another way.
    //    BEFORE you run anything, replace each ___ with your answer:
    //      · how many different values after lower() alone?
    //      · how many after trim() alone?
    //      · how many after lower(trim())?
    def "predict: how many cities Spain ships to"() {
        given: "the same cities, cleaned three ways"
        def counts = rows('''
            SELECT COUNT(DISTINCT lower("ShipCity")),
                   COUNT(DISTINCT trim("ShipCity")),
                   COUNT(DISTINCT lower(trim("ShipCity")))
            FROM "Orders"
            WHERE "ShipCountry" = 'Spain'
        ''')[0]

        expect:
        counts[0] == ___
        counts[1] == ___
        counts[2] == ___
    }

    // 7) CASE-INSENSITIVE SEARCH. Which categories mention "sweet" in their "Description",
    //    however it is written? LIKE is case-sensitive: '%sweet%' finds one category, and the
    //    other one writes the word "Sweet". Write the whole condition.
    //    (Two categories. ILIKE passes too, on both engines, but it is not standard SQL;
    //    lower() works on every database.)
    def "case-insensitive search: the sweet categories"() {
        expect:
        shouldReturn([["Condiments"], ["Confections"]], '''
            SELECT "CategoryName"
            FROM "Categories"
            WHERE ___
            ORDER BY "CategoryName"
        ''')
    }

    // 8) REPLACE: ONE SPACE IN THE NAMES. The WITH step cuts the name out of each call-ahead
    //    note ('Please call ahead: Anna Rossi, +49-6409179.' gives 'Anna Rossi'; split_part is
    //    koan 10's function). One name was typed with TWO spaces between first and last name.
    //    Fill in "Name", with one space where it has two, so both spellings count as one name.
    //    The query then lists the five names with the most notes. (Fourth: Paula Rossi, 3 notes.)
    def "replace: one space in the call-ahead names"() {
        expect:
        shouldReturn([["David Dubois", 6], ["Anna Rossi", 5], ["Tessa Young", 5], ["Paula Rossi", 3], ["Tessa Costa", 3]], '''
            WITH named AS (
              SELECT split_part(split_part("DeliveryNotes", ': ', 2), ',', 1) AS "Name"
              FROM "Orders"
              WHERE "DeliveryNotes" LIKE 'Please call ahead:%'
            )
            SELECT ___ AS "Name", COUNT(*) AS "Notes"
            FROM named
            GROUP BY 1
            ORDER BY 2 DESC, 1
            LIMIT 5
        ''')
    }

    // 9) CONCAT_WS. A label for each supplier: "Address", "City", "Region" and "Country", with
    //    ', ' between them. No supplier has a "Region": it is NULL, and joined with ||, one NULL
    //    turns the whole label NULL. Write the label so the NULL is simply left out.
    //    (The first four suppliers. Juniper Orchards: '93 Mill Lane, Seattle, USA'.)
    def "CONCAT_WS: supplier labels with an empty Region"() {
        expect:
        shouldReturn([[1, "93 Mill Lane, Seattle, USA"], [2, "170 Harbour Road, Geneva, Switzerland"],
                      [3, "200 Market Street, Zurich, Switzerland"], [4, "22 High Street, Lisbon, Portugal"]], '''
            SELECT "SupplierID", ___ AS "Label"
            FROM "Suppliers"
            ORDER BY "SupplierID"
            LIMIT 4
        ''')
    }

    // 10) SPLIT_PART. Two employees are team leaders, and their "Title" says of what after a
    //     comma: 'Team Leader, Picking'. Write the "Area": the part AFTER the comma, without
    //     the space that follows the comma.
    //     (Sofia Zeller leads Picking.)
    def "split_part: the team leaders' areas"() {
        expect:
        shouldReturn([["Sofia", "Zeller", "Picking"], ["Omar", "Keller", "Goods In"]], '''
            SELECT "FirstName", "LastName", ___ AS "Area"
            FROM "Employees"
            WHERE "Title" LIKE 'Team Leader,%'
            ORDER BY "EmployeeID"
        ''')
    }

    // 11) PREDICT: NUMBERS KEPT AS TEXT. The first word of each product's "QuantityPerUnit" is
    //     its pack size: 10, 12, 20, 24, 36, 48 or 5. The biggest and the smallest, picked two
    //     ways: by MAX and MIN on the TEXT, and by MAX and MIN on the number. (The text winner
    //     is cast to a number only after it has been picked, so every answer is a plain number.)
    //     BEFORE you run anything, replace each ___ with your answer:
    //       · the biggest, picked on the text
    //       · the biggest, picked on the number
    //       · the smallest, picked on the text
    //       · the smallest, picked on the number
    def "predict: numbers kept as text"() {
        given: "the pack sizes, picked as text and as numbers"
        def sizes = rows('''
            SELECT CAST(MAX(split_part("QuantityPerUnit", ' ', 1)) AS INTEGER),
                   MAX(CAST(split_part("QuantityPerUnit", ' ', 1) AS INTEGER)),
                   CAST(MIN(split_part("QuantityPerUnit", ' ', 1)) AS INTEGER),
                   MIN(CAST(split_part("QuantityPerUnit", ' ', 1) AS INTEGER))
            FROM "Products"
        ''')[0]

        expect:
        sizes[0] == ___
        sizes[1] == ___
        sizes[2] == ___
        sizes[3] == ___
    }

    // 12) STRING_AGG. Each sales region's territories, on one line, in alphabetical order, with
    //     ', ' between them. Write the aggregate: the territory names, the ', ' and the order.
    //     (Without an ORDER BY inside it, the names come in whatever order the engine reads
    //     them.)
    def "STRING_AGG: each region's territories on one line"() {
        expect:
        shouldReturn([["Eastern", "Amsterdam, Antwerp, Cologne, Gothenburg, Graz, Lyon, Marseille, Paris"],
                      ["Northern", "Aarhus, Bristol, Brussels, Copenhagen, Hamburg, Manchester, Rome, Stockholm"],
                      ["Southern", "Bergen, Geneva, London, Milan, Munich, Rotterdam, Vienna"],
                      ["Western", "Barcelona, Berlin, Madrid, Oslo, Seville, Turin, Zurich"]], '''
            SELECT r."RegionDescription", ___ AS "Territories"
            FROM "Territories" t
            JOIN "Region" r ON r."RegionID" = t."RegionID"
            GROUP BY r."RegionDescription"
            ORDER BY r."RegionDescription"
        ''')
    }

    // 13) The whole thing — no scaffolding.
    //     THE QUESTION: which cities do the orders ship to in Denmark, Finland, Norway and Sweden?
    //       · one row per "ShipCountry", with its cities on one line as "Cities"
    //       · each city once, cleaned: no spaces at the ends, in small letters
    //       · the cities in alphabetical order, with ', ' between them; the countries too
    //     (Four rows, Denmark's 'aarhus, copenhagen' first. Written as typed, Finland alone has
    //     five spellings of its two cities.)
    def "write the whole thing: the Nordic ship cities, cleaned"() {
        expect:
        shouldReturn([["Denmark", "aarhus, copenhagen"], ["Finland", "helsinki, tampere"],
                      ["Norway", "bergen, oslo"], ["Sweden", "gothenburg, stockholm"]], '''
            ___
        ''')
    }
}
