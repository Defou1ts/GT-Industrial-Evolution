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
- Clean 8d30f2c passed all six checks including Forge [push](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49124689956) and [PR](https://github.com/Defou1ts/GT-Industrial-Evolution/actions/runs/49124694432). Dedicated tool tests use Forge fake players. Hodgepodge can defer chunk unload for 600 ticks. Keep concrete Load and Unload listeners in the late-registered fixture.

## NET-004a
- `gtie:monitoring_cover` uses the pinned GT cover registry and placement path. Sneak-right-click an owned machine. GT chooses a free face and consumes the item. The server assigns a per-face UUID. GT saves the v1 sensor data in its cover list. Bad and future payloads stay inert. No autonomous polling, copy/paste or client telemetry.
- `GtTelemetryAdapter(world, owner)` implements `IndustrialNetwork.TelemetryPort`. Resolve the sensor via `sensorAt(pos, side)`. Each read validates the loaded machine, owner, cover face and UUID. The prototype hand diagnostic still supports bare machines. See docs/forge-integration.md and docs/qa.md.
- Dedicated single run passed placement, independent faces, duplicate and foreign denial, item counts, invalid data, replacement, unloaded target and readings on a GT MV macerator and the MK I. Separate save and restore JVMs preserved the installed cover UUID, controller and both cable IDs. The controller restarted disabled at 8176 EU and resumed at 8160 EU.
- One dedicated run measured a median of 12.3 microseconds and p95 of 45.8 microseconds across 86 successful adapter reads on the loaded controller. This is a local sample and excludes scheduling, multiple networks and TPS.
- JDK 21 passed 66 network and 13 ledger assertions. Quest generation passed 62 quests and 186 localized entries. JDK 25 Gradle passed Spotless, Checkstyle, seven JUnit tests and reobfuscation. Java 8 bytecode, all three names and no test classes or settings verified in the JAR. No real players or third-party claims tested.

## Next
- NET-004b ([#4](https://github.com/Defou1ts/GT-Industrial-Evolution/issues/4)). Start with explicit sensor binding on a loaded owner-controlled path. The domain currently indexes a single node per position. Account for distinct sensor faces on one host without allowing a sensor to bridge networks. Invalidate on detach, owner change, unload and replacement. Then wire bounded round-robin polling, stale and exception states and global fairness. Keep durable membership and migrations in DATA-001. No Survival recipes, runtime BQ, terminal or playable release yet.
