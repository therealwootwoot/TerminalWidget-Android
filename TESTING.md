# Android testing policy — approved 2026-12-11

Every candidate is tied to an exact commit and APK. A tier passes only with actual evidence; missing, skipped or failed tests do not count as passes.

| Tier | Required evidence |
| --- | --- |
| T0 | Compilation, Android lint, dependency/security review, signing and release isolation |
| T1 | Core unit tests: portfolio, FX, risk, KESt, indicators, savings |
| T2 | Integration tests: persistence, backups, IBKR imports, sync, deduplication, failure recovery |
| T3 | UI navigation and interactions, accessibility, approved screenshot regression comparisons |
| T4 | Emulator installation and upgrade from RC21, data survival, launch, permissions, workers and notifications; minimum API 26 and API 35 |
| T5 | Owner physical-device testing |
| T6 | Final qualification, regression review, documentation and explicit owner approval |

## Priority coverage
- Existing portfolio data preservation; savings-plan duplicate prevention; financial calculation accuracy.
- Backup and restoration; IBKR import integrity; desktop synchronization.
- Application navigation and interactions; APK upgrade compatibility; background worker reliability; release channel isolation.

## Release policy
Internal development APK: T0–T2. Automated QA and personal test APK: T0–T4. Stable: T0–T6. No P0/P1 defects may remain; P2 must be resolved before stable, P3/P4 documented. Development branches produce test artifacts. See README.md for automatic publication after CI. Do not change signing identity without migration validation.

## Evidence gaps
Existing core and Compose tests are useful but recording screenshots is not visual regression comparison. Emulator smoke checks are not complete upgrade/data/worker tests. Dependency and security review requires actual evidence. Do not label an APK personal-test-ready until all gaps are resolved and the exact candidate has passed the full gates. Maintain a coverage report for the ten priorities. No production data or live broker credentials in CI.

## Notification
Notify owner only when T0–T4 are verified and a downloadable personal test APK is available; include commit, test evidence, known limitations and T5 checklist. No notification on failures or pending results. No merge or RC23 without owner approval.

## Automatic checks since 1.9.0

- `upgrade` (pull requests): the latest release is filled with data and updated to the new APK on API 26 and 35 (`ci/upgrade.sh`). Data must be complete. Cold start and memory are measured for both versions; a clear step backwards fails.
- `screens` (pull requests): every screen of `ScreensTest` is rendered for the target branch and the change (`ci/compare_screens.py`). Differences are reported with pictures and have to be looked at by a person; a missing or empty screen fails.
- `AccessTest`: names for the screen reader, touch targets of 48 dp, labels at font scale 1.3 and a contrast of 4.5:1 in every colour scheme.
