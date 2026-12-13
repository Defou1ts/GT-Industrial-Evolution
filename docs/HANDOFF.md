# Codex handoff — 2026-12-13

Work in `codex/gtie-mv` ([draft PR #12](https://github.com/Defou1ts/GT-Industrial-Evolution/pull/12)) from `feature/prealpha-4` (c638e96, draft PR #11). Read AGENTS.md, GDD 1.0 and Development Roadmap 1.0 first. Keep one writer on the task branch. The prior scheduled developer was paused. Continue here until reviewed, never push to main. No playable release.

## Verified baseline
- DEV-001b persisted upstream Spotless and removed the CI rewrite. Clean 3cae6ea passed all three push and PR workflows, including Forge [push](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49106955340) after a Maven Central 429 retry and [PR](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49106959373). Verify newer SHAs separately. Use JDK 25, Gradle 9.3.1, GTNHGradle 2.0.20, writable Gradle and Maven caches and JDK 21 for `bash test.sh`.
- NET-002a/b registered GT MTE 29300 at tier 2. One 128 V packet per tick, 8192 EU, 16 EU per enabled server tick. GT owns EU and owner. The network root UUID is in gtieController v1. Dedicated tests exercised depletion, recovery, owner mismatch, malformed data, capacity, restart and removal via the GT tile API. Physical EU cable input remains unverified.
- Development classpath only. Earlier logs contain FML scanner, optional download and GT recipe errors (including GT-ERR-01 for IC2 rubber). No full pack, GTNL or survival verification.

## Development runtime
- Client reached the main menu with 65 mods, tier 2 CLIENT registration and a clean exit on Xvfb with software OpenGL. No sound. Standalone stable 12 CSVs broke NEI's transformer. Both launches now stage RFG's actual Forge tables. Verified three byte-identical files in fresh `run/conf` and a passing dedicated single-run smoke with those files. See docs/qa.md.
- The initial dev server bound to all interfaces. It was stopped and subsequent tests used 127.0.0.1:25578. New dev settings default to loopback. Confirmed a fresh directory creates local properties and stops without EULA acceptance. Check any existing properties before launch. No player join, client world or multiplayer test.

## NET-003a
- Clean 10cc027 passed all six checks including Forge [push](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49113876055) and [PR](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49113881586). The non-ticking cable keeps node UUID, owner and ports in gtieCable v1. Malformed and future data stay inert. Old passive blocks are not claimed automatically. Save, restore, split/rejoin, duplicate ID, wrong dimension and unloaded-target tests passed.
- Each loaded controller owns a transient graph. Cable links require explicit rebind after restart or chunk reload. UUID and position checks currently cover one graph. Durable membership, cross-controller uniqueness and migration belong to DATA-001.

## NET-003b
- The server remembers the selected MK I per player. Right-click to select a controller or bind a cable, sneak-right-click to unbind a cable or diagnose a GT machine. See docs/forge-integration.md for Forge event ordering, protection checks, selection lifetime and the four-tick cooldown. No custom packets or trusted item NBT.
- The domain must receive `beginTopologyTick` once per server tick. An MK I shares 32 conductor expansions among edits and queries. Dirty components return no readings before completion. A 256-cable line took nine ticks. A JDK 21 sample of 2000 rebuilds after 1000 warmups measured 5.3 microseconds median and 7.0 microseconds p95 per traversal step (one tick allowance). This excludes world access and is not a TPS measurement.
- JDK 21 `bash test.sh` passed 66 network and 13 ledger checks. Quest generation passed 62 quests and 186 localized entries. Smoke instructions and limitations are in docs/qa.md.
- Gradle build passed Spotless, Checkstyle and five JUnit tests. The dedicated single run passed tool checks through the server interaction manager using two Forge fake players, including edit and Forge denials, range, split/rejoin, unloading, UUID recovery and stale selection after controller replacement. Hodgepodge deferred chunk unload by 547 additional ticks. Keep concrete Load and Unload listeners in this late-registered fixture.
- Separate dedicated save and restore processes passed again. Controller and cable UUIDs survived, links needed explicit rebind, and 8176 EU dropped to 8160 EU after one enabled tick.
- The reobfuscated JAR targets Java 8 and contains all 21 tool messages. No test classes or launch settings were packaged. Real multiplayer, third-party claims and Survival remain unverified.

## Next
- NET-004a ([#4](https://github.com/Defou1ts/GT-Industrial-Evolution/issues/4)). Register the LV Monitoring Cover, enforce one cover per host face and read GT telemetry only for the owner. In GT5-Unofficial 5.09.54.265 start with `gregtech.api.covers.CoverRegistry.registerCover(ItemStack, ITexture, CoverFactory)` and `CoverFactory.buildCover(CoverContext)`. Check the pinned placement and removal paths in a dedicated test. Leave global scheduling and stale samples to NET-004b.
