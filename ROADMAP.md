# TerminalWidget Android — Roadmap 1.0

Approved by project owner on 2026-12-11. RC22 development authorized; every subsequent phase requires explicit approval.

## Product direction
- Standalone native Kotlin/Compose financial terminal with optional PC integration.
- Personal use only; modern premium fintech design, selectable German and English.
- Manual import/export, automatic cloud-folder synchronization and optional API synchronization.
- Audit, fix and integrate PR #1; preserve existing functionality and financial records.
- Separate frequent development APKs, milestone previews and approved stable releases.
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

## Workflow and release policy
Approve scope; audit existing code; implement on separate branch; validate CI and regressions; provide test APK and known limitations; owner tests and approves completion before merge and next phase. Development artifacts must not overwrite shared preview/stable releases. Record version, commit, changelog, test results and limitations. Do not change signing identity without a tested backup/migration path. No modifications to other repositories without separate approval.

## RC22 status
Work branch: development/rc22-stabilization, based on PR #1 head 363b7236265b12e8f162e5a274b8790f6f531e70. Main remains unchanged until review and approval. The existing PR remains open until the integrated changes are validated and an approved merge strategy is chosen.
