# RC22 qualification

Use TESTING.md for the seven tiers. This inventory describes checks, not pass results.
For each candidate, review the Actions run for its full Git SHA and the corresponding
rc22-evidence artifact. Discard results from other commits when qualifying an APK.

| Priority | Evidence to review | Remaining qualification |
| --- | --- | --- |
| Portfolio preservation | PortfolioRecoveryTest, UpgradeTest | Compare stored holdings, trades and watchlist before and after the signed upgrade |
| Savings duplicates | PortFeaturesTest, SavingsRunTest, PortfolioRecoveryTest | Verify a stale cursor after restore advances exactly once without adding shares |
| Financial calculations | PortfolioTest, BookingsTest, RiskTest, PortFeaturesTest, MarketChartTest | Check currency conversion, fees, KESt, indicators and deferred foreign purchases |
| Backup and restore | PortfolioRecoveryTest | Test malformed data, RC21 fields, round trip and interrupted storage |
| IBKR | IbkrTest | Verify repeated reports, stale selections and distinct fills with synthetic Flex data |
| Desktop synchronization | DesktopSyncTest | Check selective application, failed safety copies, stale reviews and half-synced OneDrive ZIPs |
| Navigation | ScreensTest | Confirm selected tabs, accessibility, large fonts and approved screenshot comparisons |
| APK upgrade | ci/rc22-upgrade.sh, UpgradeTest | Inspect both API 26 and 35 results, version ordering, launch and signer equality |
| Workers | UpgradeTest, DailyReportTest, EventsFetchTest | Check unique refresh, disabled backup and IBKR jobs, permission denial and notification delivery. Enabled schedules and retry paths also need review |
| Release isolation | Android workflow, signing report | Confirm RC22 has no shared publication, inspect runtime dependencies and match the exact tested APK digest |

The upgrade baseline is rebuilt from the RC21 tag commit with a lower version code.
The emulator tests use isolated fixtures. Do not use a personal device to run the seed test.
Screenshot recording alone leaves T3 open. Missing checks or unresolved P0/P1 defects
block personal distribution. T5 belongs to the owner and T6 requires explicit approval.

## Approved visual references

The owner reviewed the 27 sample screenshots from commit
`b53edccffb8ec714c82ce035cf93803f7fe414d2` on 2026-12-11.
[Reference archive](https://github.com/therealwootwoot/TerminalWidget-Android/actions/runs/48892802389/artifacts/16579293143)
has SHA-256 `5637c2ce5d69aa798f6e120dc02386a645b62d7e8b934714dde44a3d9e5316bf`.
Compare the full set with the candidate and review changed pixels, including dynamic timestamps.
Missing reference files or an unexplained difference leaves T3 open.
The private Actions artifact contains the signed APK and provenance for verification.
Before any personal handoff, check the downloaded digest and signer against that run
and confirm all T0–T4 evidence for the same commit.

## RC22 stabilization checks

- Use an isolated profile for restore testing. Export a portfolio with cash, two watchlists, target weights and chart preferences. Change the data, restore once and reopen. A damaged list must leave the current holdings intact. The local safety copy is private to the app but unencrypted. The three financial collections commit together. Other settings still use separate preference edits, so a process interruption needs testing.
- Android system backup remains enabled. Manual JSON exports contain financial data. Protect the file and verify a usable export before any signing migration. The Flex token and backup password use a device-bound Keystore key and may need re-entry on another device.
- Exercise a target alert with notification permission denied and then granted. Check the log, quiet hours, channel settings and the notification link. A logged trigger does not guarantee delivery. Check the report widget with hidden amounts and incomplete prices.
- Compare the installed signer and version code with the candidate. A missing or invalid TW_KEYSTORE path falls back to the repository debug key. This public key provides no trustworthy publisher identity. Retain the existing package and signer for compatibility testing. Use CI's increasing version code for an upgrade. Never uninstall a live copy to bypass a downgrade or signer mismatch.
- Check foreground resume, offline indicators and widget refresh on a device. Exchange schedules are estimates and exclude half days and exceptional closures. Measure cold start, memory and battery on the same device before claiming quantitative gains.
