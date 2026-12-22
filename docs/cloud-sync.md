# Unified Cloud Synchronization

Android 1.3.0 targets the [PowerShell contract at 8892d36](https://github.com/therealwootwoot/TerminalWidget/tree/8892d36adb182a5f1e8e27b34422e7d3ae6bf09c). Use a synthetic account on an isolated project for qualification. No production migration is part of the Android build.

## Transport and access

The desktop migration `supabase/migrations/202612140001_widget.sql` owns the schema. Verify that RLS is enabled, authenticated SELECT is scoped by `owner_id = auth.uid()`, anonymous access and direct writes are revoked, and only authenticated users can call `widget_append`. Use a separate Auth user per shared collection. Disable public registration. Android never requests admin access, creates tables or seeds an empty account.

`Supabase.kt` accepts HTTPS project hosts with a 20-character reference and a publishable or legacy anon key. It uses the password grant and rotates refresh tokens through `/auth/v1/token`. The user ID must match on refresh. The password stays transient. The session is encrypted with Android Keystore and stored in the app's no-backup directory. Local sign-out deletes the session and leaves the checkpoint and offline data on the device. Changing project, user or depot resets the checkpoint and requires a new comparison.

`RevisionStore` reads the latest revision and checksum from `widget_revisions`, then retrieves the payload by revision. SHA-256 covers the exact UTF-8 document. The only write is `POST /rest/v1/rpc/widget_append` with integer `expected` and string `document`. The database serializes writers per account. A conflict requires another read. After an ambiguous response the next cycle compares against the head before appending. The mobile app never acquires the paper trading lease.

## Connection and account recovery

The connection test requests only Auth settings. Login separately verifies the account and reads the revision. Diagnostics use fixed messages selected by route, status and known error codes. Raw error bodies are never displayed or persisted.

For in-app password recovery, configure the Supabase Reset Password email template to show `{{ .Token }}` on your test project. The app requests a recovery email, verifies its single-use code with type `recovery`, and uses the returned bearer token only to change the password via Auth. Neither the code nor this session is saved. Sign in again on Android and update the PC login. Projects using the standard link template need a trusted configured reset page. Never paste recovery links or session tokens into the app.

**Alle Cloud-Daten behalten** selects download for every difference, including suggested uploads. Review the removal counts before applying. This selection neither writes a revision nor enables automatic sync. Existing automatic sync stays paused during review and resumes after successful approval unless disabled.

## Shared snapshot

Schema 43 uses a closed settings list and a complete file map. Values are inner JSON strings or null. The limit is 16 MiB. Android requires the PowerShell field and path sets, checks the checksum, and validates supported records before local writes. It preserves untouched file strings and carries forward desktop-only properties on matching records, including MarketPrice and Push. Server history remains append-only.

| Area | Representation |
| --- | --- |
| Main depot and further depots | Root or `depots/<id>/` files for portfolio, transactions, cash and savings plans |
| Watchlists | `settings.Watchlist` and `settings.WatchGroups` with Name and Symbols |
| Goals | `settings.OwnTargets` and `settings.TargetWeights[depot]` |
| Shared records | `alerts.json`, `drawings.json`, `notes.json` |
| Shown read-only | Overview of every depot and both simulator accounts (`DesktopView`), kept for offline use in the no-backup directory until sign-out |
| Preserved on server | Alert history, snapshots, simulation files, rules and research settings |
| Device only | Android-specific alert conditions, local alert history, credentials, permissions, widget preferences, quotes and UI state |

The depot chosen at sign-in is the main depot on the phone. Changing it requires sign-out, sign-in and review. It carries everything that exists once per account. Since 1.6 every further depot has its own ledger and its own checkpoint for account and target weights (`DepotSync`):

- A depot of the PC that the phone does not know is added after the first approved comparison. Nothing local is replaced.
- A depot created on the phone is written with its contents in one revision, together with its `settings.Depots` entry.
- Each depot is compared and approved separately. The first one that needs a decision ends the cycle, the others follow after the approval.
- Names and removal of synced depots are decided on the PC. A depot removed there stays on the phone as a local one and is not created again.
- An unreadable depot is reported and skipped. Network errors end the cycle and are retried.

IDs must be unique within their dataset. Malformed or unsupported inputs can stop an entire cycle. For example, a combined alarm with two different currencies cannot be represented faithfully on Android. Review the original on the PC. Never remove a file merely to make validation pass.

## Offline and recovery contract

Every shared Store edit writes a pending marker with the value in the same preference edit. The latest local values are the durable queue payload. Multiple edits to a dataset coalesce. A checkpoint stores the remote revision, checksum and per-dataset hashes. Each cycle compares the full local projection even if a pending flag is absent. WorkManager requires connectivity and uses exponential backoff for transient failures. After five retries the next periodic run can try again. A manual preview always reads the server before approval.

Changes to independent datasets can travel both directions in one revision. Concurrent edits to one dataset, removed record IDs and first-link differences require a side-by-side decision. Selecting a side replaces the whole dataset. There is no record-level union of conflicting ledgers. Alerts are the one exception since 1.5: with a common alert list from the last sync, hit state and trailing highs of both devices merge per alert. Removed alerts and rules edited differently on both sides still need a decision. Missing IDs represent deletion in a complete snapshot. The client never issues SQL DELETE. Repeated IDs fail validation.

An approval is tied to the exact local projection, the last common revision and the remote content of the compared datasets. Since 2.0 a newer revision that changes only other data keeps it valid, because the PC uploads often; the write still names the revision it is based on. A preview says when entries were deleted on one side since the last sync. A changed preview, failed recovery copy or concurrent edit stops local replacement. The last verified recovery copy is private plaintext in `noBackupFilesDir/before-cloud.json`. Keep separate exports for longer retention. Data and acknowledgement share one local commit. The server and phone cannot commit atomically together. If the server succeeds first, the next cycle compares both states again. Keep folder imports and cloud reviews separate when changing the same data.

Future C# clients can implement `RevisionStore` and `LocalReplica` against the same snapshot and compare-and-append contract. Trading consumers must remain separate from synchronization. No credentials, execution channel, simulator ownership or live trading controls are exposed here.

## Fixture validation

`core/src/test/resources/widget43.json` was produced with the desktop's `New-CloudSnapshot` from synthetic files. `CloudSyncTest` checks the desktop checksum, round trips, concurrent changes, damaged inputs, deletion review and ambiguous writes. `CloudReplicaTest` covers the Android queue, account binding, recovery and local alarms. Before real-account use, verify password and refresh grants, cross-account RLS isolation, concurrent clients and background scheduling on an isolated Supabase deployment. Project administrators can read snapshot content. Keep sensitive credentials out of notes and free text.
