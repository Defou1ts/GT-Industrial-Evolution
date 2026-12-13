# Codex handoff — 2026-12-13

Work in `codex/gtie-mv` ([draft PR #12](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/12)) from `feature/prealpha-4` (c638e96, draft PR #11). Read AGENTS.md, GDD 1.0 and Development Roadmap 1.0 first. Keep one writer on the task branch. The prior scheduled developer was paused. Continue here until reviewed, never push to main. No playable release.

## DEV-001b
- Baseline Forge [push](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49104052420) and [PR](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49104056205) passed after CI rewrote the sources. Do not apply this status to later commits.
- Applied upstream Spotless to six Java files. Standalone `gradle --no-daemon spotlessCheck` passed. JDK 21 `bash test.sh` passed 35 network and 13 ledger assertions. Quest generator passed 62 drafts in EN/RU/DE. BQ runtime is pending.
- JDK 25, Gradle 9.3.1, GTNHGradle 2.0.20. A read-only home caused `:spotlessJava` to report a null initializer. The Eclipse formatter needs writable Maven storage. See docs/qa.md and docs/forge-integration.md.
- Clean d7ef111 passed all 9 tasks with `gradle --no-daemon spotlessCheck --rerun-tasks`. Removed CI autoformat and patch upload. `gradle --no-daemon spotlessCheck build` passed with Checkstyle, both JUnit tests and reobfJar. Check push and PR separately for new changes.

## NET-002a
- Registered the MV controller at GT ID 29300. `gradle spotlessCheck build` passed four JUnit tests, including reserved IDs and locale keys. Dedicated `gradle runServer` logged `Registered gtie.industrial_controller.mk1 at GT MTE ID 29300 (tier 2, SERVER)`, loaded 65 mods, reached Done and stopped cleanly. See docs/qa.md for the CoFH mapping fix.
- Development classpath only. FML scanning, optional downloads and GT recipe errors (including GT-ERR-01 for IC2 rubber) remain in its log. Verify the effective bind in the log before testing. Full pack, GTNL and survival verification are pending.

## NET-002b
- Real GregTech MV input, 1 A, 8192 EU, cost 16 EU per enabled server tick. GT persists the only EU store and owner. The root UUID uses the v1 gtieController compound. A loaded network is ephemeral. See docs/forge-integration.md for packet headroom, failure behavior and save format.
- JDK 21 `bash test.sh` passed 37 network and 13 ledger assertions. `python3 tools/build_questbook.py` passed 62 quests and 186 localized entries. Dedicated test commands and the isolated world setup are in docs/qa.md. The single-run smoke passed placement, EU input, loss/recovery, disable, owner change, NBT and removal. The save phase reached the 8192 EU boundary using actual GT packet injection and stopped cleanly.
- `gradle --no-daemon spotlessCheck build` passed including Checkstyle, 4 JUnit tests and reobfJar. Verified Java 8 controller bytecode, all 3 locales and no test mod in the runtime JAR. Dedicated `runServer -PgtieSmoke=save` and `=restore` passed on loopback in separate JVMs. UUID, owner and disabled 8176 EU survived restart. One enabled tick left 8160 EU, then the test removed the controller. These tests inject through the GT tile API. Physical power-cable input remains unverified.
- Clean 02ab18d passed `gradle --no-daemon clean spotlessCheck build` and all three Actions workflows for both push and PR. Forge [push](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49106151832) and [PR](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49106195312). Check newer SHAs separately.

## Development runtime
- Client reached the main menu with 65 mods, tier 2 CLIENT registration and a clean exit on Xvfb with software OpenGL. No sound. Standalone stable 12 CSVs broke NEI's transformer. Both launches now stage RFG's actual Forge tables. Verified three byte-identical files in fresh `run/conf` and a passing dedicated single-run smoke with those files. See docs/qa.md.
- The initial dev server bound to all interfaces. It was stopped and subsequent tests used 127.0.0.1:25578. New dev settings default to loopback. Confirmed a fresh directory creates local properties and stops without EULA acceptance. Check any existing properties before launch. No player join, client world or multiplayer test.

## Next
- Next NET-003a per Roadmap. Replace the passive cable with a UUID-bearing tile. Check reciprocal faces, dimension, owner, duplicate ID/position and split/rejoin without loading chunks. Global registry and migrations remain DATA-001. No cover, GUI, survival recipes or runtime BQ yet. Do not claim a playable build.
