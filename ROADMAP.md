# TerminalWidget Android — Roadmap 1.0

Approved by project owner on 2026-12-11. RC22 development authorized; every subsequent phase requires explicit approval.

## Product direction
- Standalone native Kotlin/Compose financial terminal with optional PC integration.
- Personal use only; modern premium fintech design, selectable German and English.
- Manual import/export, automatic cloud-folder synchronization and optional API synchronization.
- Audit, fix and integrate PR #1; preserve existing functionality and financial records.
- Keep development artifacts separate from normal GitHub releases.
- No trading-bot integration now. Keep architectural extension points for later; no trading controls or execution.
- Android repository remains independent of desktop and trading-bot repositories.

## Balanced priorities
Guideline allocation: features 30%, stability/security 25%, UI/UX 20%, architecture/performance 15%, tests/documentation 10%. Safety and data integrity take precedence over quotas.

## Phases
| Milestone | Scope | Acceptance gate |
| --- | --- | --- |
| RC22 | Audit PR #1; savings-plan idempotency and financial integrity; risk and KESt verification; calendar, notes and targets; backup/restore safety; CI and release isolation; mandatory application tests | Existing features preserved, tests pass, financial integrity validated |
| RC23 | Data quality and system health monitors; quote/FX freshness; rate limits, retries, offline and worker reliability; notification diagnostics; encrypted backups; signing migration plan | Failures and stale data clearly indicated |
| RC24 | Premium fintech design system, dashboard, navigation, cards, charts, typography, themes, accessibility and interaction audit | Consistent layouts and verified interactions |
| RC25 | German/English localization, regional formatting, dashboard, density, theme, notification and settings customization | Both languages cover screens, notifications and errors |
| RC26 | Manual JSON/ZIP, cloud and API synchronization; selective sync, conflicts, deduplication, history, device identity, rollback | No unintended overwrites or data loss; API requires compatible desktop/backend |
| RC27 | Room migration, transactional records, feature-specific ViewModels, cache/startup/network/memory/battery improvements, provider abstraction and cleanup | Migration safety and measured performance |
| RC28 | Widgets, customization, shortcuts, notification actions, tablet/landscape, biometrics and Android integration | Native functionality verified on supported devices |
| RC29 | Functional, financial, UI, screenshot, dependency, upgrade, backup, offline and physical device qualification | No unresolved critical/high defects |
| 1.1.0 stable | Secure signing, tested migration, release documentation, stable branch and maintenance | Owner device testing and explicit approval |

Future 1.2+ possibilities: portfolio intelligence, screening/research, historical analytics/replay, financial planning. Not authorized implementation scope.

## 1.5 scope

Requested by the project owner on 2026-12-22: extended asset and options analytics, wider
desktop data on the phone, a shared engine contract for PowerShell, Android and C#, and
offline support, security and diagnostics. Not part of 1.5: order execution, a simulator that
runs on the phone, and editing more than one depot. See docs/ecosystem.md.

## 1.6 scope

Agreed with the project owner on 2026-12-22: quick access through app shortcuts and
notification buttons, and editing several depots on the phone including cloud sync. Not part
of 1.6: an English version and a database instead of preferences.

## 1.7 scope

A database instead of preferences, with a verified move of the existing data. See
docs/database.md. Not part of 1.7: an English version.

## 1.8 scope

Agreed with the project owner on 2026-12-22: English next to German, notification settings per
kind with a delivery check, manual backups as ZIP and encrypted, sync history and device name,
a light colour scheme and a search over everything. The shared cloud document has a closed
schema, so history and device name stay on the phone.

## 1.9 scope

Agreed with the project owner on 2026-12-22: feature-specific view models, measured start, memory
and battery use, an accessibility check, upgrade test and screenshot comparison in CI, historical
replay, financial planning, crisis test, portfolio check and savings-plan time travel.

The replay shows the own depot on past days and trades nothing. Battery use is measured as the
number and duration of background jobs, because Android does not tell an app its own share.

## 2.0 to 3.0 plan

Direction by the project owner on 2026-12-22: keep the app light and fun. All existing functions
stay. The contents below are proposed, and each version needs explicit approval before it is
built. The owner's phone test of 1.9 comes first.

2.0 was requested on 2026-12-22 together with the findings of that test: deletions named in the
sync preview, previews that survive unrelated uploads, a free view on the positions, cash in the
depot currency and plainer alert texts. 2.5 was approved on 2026-12-22, together with three new
figures for Puls (comet, robot, rocket). Building 3.0 was
approved on 2026-12-22; its release still needs the owner's approval. The daily price guess, new
big features and a calendar in the app were declined.

| Version | Proposed scope |
| --- | --- |
| 2.0 Fast, beautiful, with Puls | Last known figures at once on start, animations, more colour designs to choose from, a mascot and haptics that can both be switched off |
| 2.5 One glance | A start page with depot and watchlist together and one line on what matters today, funny texts, one control for how playful the app is, a chosen tone for bad days. The present overview stays available |
| 2.6 Puls for each ticker | Seven ticker moods, tap-only chart sayings, a static mascot in watchlist rows and an optional three-page Sunday story about the portfolio and watchlist. The rocket replaces the line. |
| 3.0 Tidy and lively | New designs, settings with search, a denser watchlist, the portfolio in four groups, chart tools behind one button, alerts drawn in the chart, easier booking, the trend as a sentence, a heatmap by share, one trick per figure for Puls, a greeting that can be switched off |

Notifications stay limited to important things.

## RC22 development status

The development branch `development/rc22-stabilization` incorporates PR #2 and the
two commits from PR #3 through `ef8db0f`. The latter adds exchange calendars,
rule-based chart hints, own-target alerts and two Glance widgets. Qualification
still follows TESTING.md and RC22-COVERAGE.md. Main and stable publication require
owner approval. Continuous live trading stays disabled.

### Supabase preparation

RC22 has a local `PortfolioRepository` backed by the existing Store. Its snapshot
contains transactions, positions and savings plans. The backup writer consumes
that snapshot. The core `PortfolioSync` interface has no transport, credentials,
scheduler or production writes. Existing user-directed desktop flows remain separate.

For the approved RC26 scope, first agree on stable record IDs, schemas, per-user
access controls, deletion markers and a migration plan with the backend. Retain the
last accepted revision, compare both sides against it and show changes for review.
Send an operation ID and expected revision with each write. Reject stale writes
and re-review conflicts. A missing remote must never erase a local portfolio.
Before enabling writes, require a verified rollback copy, transactional local
application, offline retry and duplicate replay tests. Expand coverage to other
data types only after defining their merge rules. Keep tokens, cached quotes and
device permissions out of sync.
