-- The books balance: every ledger entry's debits equal its credits, and every entry has lines (the count that fail).
SELECT COUNT(*) FROM (SELECT l."EntryID" FROM {bench}."LedgerLines" l GROUP BY l."EntryID" HAVING SUM(l."Debit") <> SUM(l."Credit")) x;
SELECT COUNT(*) FROM {bench}."LedgerEntries" e WHERE NOT EXISTS (SELECT 1 FROM {bench}."LedgerLines" l WHERE l."EntryID" = e."EntryID");
