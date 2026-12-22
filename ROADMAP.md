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

On 2026-12-22 the project owner chose the start page "Heute" as the goal of 3.0. The versions
before it are the proposed way there. Each version still needs explicit approval before it is
built. 2.1 to 2.4 do not depend on each other and can be swapped or dropped.

| Version | Scope |
| --- | --- |
| 2.0 | Release of 1.5 to 1.9 after the owner's phone test and a cloud sync test with sample data. Fixes only, no new features |
| 2.1 | Goal plan with a date, check of a new holding, holding period, optimizer feeding the rebalancing |
| 2.2 | Trade journal of the PC (read-only), trade review, behaviour check, position size from risk and stop |
| 2.3 | Price archive on the phone, backtest, signal watch, larger screener, ideas with reasons |
| 2.4 | Bots of the PC, read-only: events with reasons, comparison with the S&P 500, notifications after a sync |
| 3.0 | "Heute": one prioritised list of what the depot needs and why, done and snooze, weekly review, widget. The previous start page stays available |

Not part of this plan: orders on the phone, controlling bots or their emergency stop from the
phone, an AI assistant, news, the Play Store and a tablet layout.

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
