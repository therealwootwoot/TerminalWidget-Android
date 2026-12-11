# RC22 qualification

Use TESTING.md for the seven tiers. This inventory describes checks, not pass results.
For each candidate, review the Actions run for its full Git SHA and the corresponding
rc22-evidence artifact. Discard results from other commits when qualifying an APK.

| Priority | Evidence to review | Remaining qualification |
| --- | --- | --- |
| Portfolio preservation | PortfolioRecoveryTest, UpgradeTest | Compare stored holdings, trades and watchlist before and after the signed upgrade |
| Savings duplicates | PortFeaturesTest, PortfolioRecoveryTest | Verify a stale cursor after restore advances exactly once without adding shares |
| Financial calculations | PortfolioTest, BookingsTest, RiskTest, PortFeaturesTest, MarketChartTest | Check currency conversion, fees, KESt, indicators and deferred foreign purchases |
| Backup and restore | PortfolioRecoveryTest | Test malformed data, RC21 fields, round trip and interrupted storage |
| IBKR | IbkrTest | Verify repeated reports, stale selections and distinct fills with synthetic Flex data |
| Desktop synchronization | DesktopSyncTest | Check selective application, failed safety copies and stale reviews |
| Navigation | ScreensTest | Confirm selected tabs, accessibility, large fonts and approved screenshot comparisons |
| APK upgrade | ci/rc22-upgrade.sh, UpgradeTest | Inspect both API 26 and 35 results, version ordering, launch and signer equality |
| Workers | UpgradeTest | Check unique refresh, disabled backup and IBKR jobs, permission denial and notification delivery. Enabled schedules and retry paths also need review |
| Release isolation | Android workflow, signing report | Confirm RC22 has no shared publication, inspect runtime dependencies and match the exact tested APK digest |

The upgrade baseline is rebuilt from the RC21 tag commit with a lower version code.
The emulator tests use isolated fixtures. Do not use a personal device to run the seed test.
Screenshot recording alone leaves T3 open. Missing checks or unresolved P0/P1 defects
block personal distribution. T5 belongs to the owner and T6 requires explicit approval.
