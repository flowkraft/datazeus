package datazeus.dbt.series3._10

import datazeus._internal.KoanBase
import spock.lang.Stepwise

/**
 * ╔══════════════════════════════════════════════════════════════════════════╗
 * ║  KOANS — Transforming Data with dbt (Analytics Engineering) · Series 3 · 10
 * ╚══════════════════════════════════════════════════════════════════════════╝
 *
 * Incremental Without UPDATE — Replacing a Partition Instead of Editing Rows
 *
 * TODO — NOT A KOAN YET. Lives under src/koans/_todo/, which maven does not compile and zeus
 * does not see, so it cannot mislead anyone into thinking the exercise exists. MOVE IT into
 * src/koans/groovy/datazeus/dbt/series3/_10/ when it is real.
 *
 *     zeus.bat koans dbt series3 _10     (Windows)
 *     ./zeus.sh koans dbt series3 _10    (macOS/Linux)
 *
 * ── READ THESE FIRST ────────────────────────────────────────────────────
 *   _internal/KoanBase.groovy       the ___ blank and the assertion helpers
 *   _internal/JvmKoanBase.groovy    process and counter helpers
 *   courses/dbt/curriculum.yaml   the track's decisions
 *
 * ── THE ENGINE FOR THIS SERIES ──────────────────────────────────────────
 *   ClickHouse, via dbt-clickhouse. Series 3 · 00 is the move; everything after it runs there.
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
 *   RERUN — run it twice and assert the SECOND run changed nothing. This is the
 *     whole point: a single run cannot tell a correct load from a duplicating one.
 *   CHOOSE — two defensible options, one right for THIS case. The blank is the
 *     decision, and the koan must make the wrong choice visibly cost something.
 *
 * ── WHY THIS EPISODE, SPECIFICALLY ──────────────────────────────────────
 * GOAL: TODO — one sentence.
 * THE BLANK TURNS ON: TODO — the specific number/value that is either right or quietly,
 * plausibly wrong. This is the only part of this file a machine could not write for you.
 */
@Stepwise
class IncrementalWithoutUpdateKoans extends KoanBase {

    // TODO: koans, one per idea in the lesson, in the lesson's order.
}
