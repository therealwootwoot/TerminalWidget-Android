# Database

Since 1.7 the app data lives in `databases/terminalwidget.db` (SQLite, WAL). `Database` implements `SharedPreferences`, so `Store`, `CloudReplica`, `DepotSync` and `Backup` keep their rule: one editor is one atomic change. Display settings, widget layouts and filter templates stay in their own preference files.

| Table | Content |
| --- | --- |
| `entry(key, type, value)` | One row per value. `b`, `i`, `l`, `f` hold the value itself. `s`, `[` and `{` hold the number of rows in `part`. |
| `part(key, pos, body)` | The text in pieces. `[` and `{` have one row per list element or object member, `s` is plain text. |

`Pieces` in `:core` cuts and joins without changing a character, because the cloud checkpoints are hashes of the content. A row has at most 200,000 characters, since Android cannot read rows above 2 MB. A missing row counts as damage, never as a shorter list.

Reads come from memory. `apply()` writes in the background, `commit()` waits and reports failure. A failed write stays queued and is repeated with the next one. Leaving the app waits for open writes.

## Move from 1.6

1. Without `db.moved` in the old preferences, everything is written into the new database in one transaction.
2. The database is read back and compared with the source.
3. Only then `db.moved` is set. From here on the old preferences are never read again, except when both the database and its copy are lost.

Any error before step 3 deletes the new database, and the process keeps using the old preferences. The next start tries again. The old file is kept in 1.7.

## Damage

`no_backup/datenbank-kopie.json` is refreshed about once a day after `PRAGMA quick_check`. Damage found while the app runs is repaired from memory without loss. Damage found at the start restores the copy, so changes since then are missing unless the cloud has them. The damaged file is kept as `terminalwidget.db.defekt`. A database that cannot be opened for another reason stops the start instead of showing old data.
