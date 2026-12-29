package datazeus.dbt.series2._42

import datazeus._internal.KoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  KOANS — Transforming Data with dbt (Analytics Engineering) · Series 2 · 42
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Refactoring a Query Pile — One 200-Line SELECT Into a Layered Model Set
 *
 * TODO — NOT A KOAN YET. Lives under src/koans/_todo/, which maven does not compile and zeus
 * does not see, so it cannot mislead anyone into thinking the exercise exists. MOVE IT into
 * src/koans/groovy/datazeus/dbt/series2/_42/ when it is real.
 *
 *     zeus.bat koans dbt series2 _42     (Windows)
 *     ./zeus.sh koans dbt series2 _42    (macOS/Linux)
 *
 * ── READ THESE FIRST ────────────────────────────────────────────────────
 *   _internal/KoanBase.groovy       the ___ blank and the assertion helpers
 *   _internal/JvmKoanBase.groovy    process and counter helpers
 *   courses/dbt/curriculum.yaml   the track's decisions
 *
 * ── THE ENGINE FOR THIS SERIES ──────────────────────────────────────────
 *   DuckDB, via dbt-duckdb. No server and no credentials — the file is the database.
 *
 * ── THE RULES ───────────────────────────────────────────────────────────
 *  1. THE BLANK IS A DATA DECISION, NEVER A SYNTAX FACT. If a blank can be answered by
 *     reading the docs instead of the data, it is the wrong blank.
 *  2. NEVER ASSERT WALL-CLOCK TIME. Every performance lesson has a countable proxy that is
 *     also the lesson. If you think you need a stopwatch, you need a counter.
 *  3. ONE MECHANISM, only the assertion target changes.
 *  4. Use the SAME Northwind numbers every other track uses wherever the topic allows it.
 *
 * ── WHAT THIS EPISODE'S RUNGS OBLIGE YOU TO WRITE ───────────────────────
 *   EQUIVALENT — two queries/models must return the SAME result set. Assert the
 *     ROWS, never the text of the SQL — that is what makes it gradeable at all.
 *   AUTHOR — no scaffolding. They write the whole thing, graded on the result.
 *
 * ── WHY THIS EPISODE, SPECIFICALLY ──────────────────────────────────────
 * GOAL: TODO — one sentence.
 * THE BLANK TURNS ON: TODO — the specific number/value that is either right or quietly,
 * plausibly wrong. This is the only part of this file a machine could not write for you.
 */
@Stepwise
class RefactoringAQueryPileKoans extends KoanBase {

    // TODO: koans, one per idea in the lesson, in the lesson's order.
}
