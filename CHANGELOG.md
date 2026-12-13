# Changelog
## 0.1.0-prealpha.4 (experimental branch)
- GTNH Gradle and separate Forge CI; runner uses Java 25 for GTNHGradle 2.0.20.
- Forge registration of three prototype items and a passive cable.
- Owner-scoped read-only GregTech diagnostic tool.
- EN/RU/DE item and diagnostic localization.
- Lossless import of all 62 original quest drafts; generator and separate questbook CI.
- Domain tests continue independently; JUnit adapter executes both existing suites in Gradle.
- DEV-001b applied GTNH Spotless to the committed sources and replaced automatic CI formatting with a strict check before packaging.
- Add a domain-only controller EU debit and power-state transition model with regression assertions; GT energy adapter and persistent buffer remain pending.
- NET-002a registers Industrial Controller MK I as a GregTech MV machine at ID 29300 with EN/RU/DE names. No survival recipe yet.
- Runtime game integration and BQ import remain unfinished.

## 0.1.0-prealpha.3
- Industrial network and milestone ledger, domain tests, design and CI.
