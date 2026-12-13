# Quality gates

- Use JDK 21 for `bash test.sh` (Java 8 bytecode). The Gradle JUnit suite also invokes both domain suites.
- Run `python3 tools/build_questbook.py` for the offline quest catalog. Verify actual BetterQuesting import and translations separately.
- Use Gradle 9.3.1 on JDK 25 with GTNHGradle 2.0.20. There is no wrapper. Allow toolchain provisioning and provide writable Gradle and Maven caches. In a read-only home, set `GRADLE_USER_HOME` and point the JVM's `user.home` at a writable scratch directory for the Eclipse formatter.
- Run `gradle --no-daemon spotlessCheck build` on a clean checkout. To correct violations locally use `gradle --no-daemon spotlessApply`, inspect the diff and commit it. CI checks committed sources directly.
- Keep the development server isolated under `run/` with a new world, a loopback bind and a separate port. Never commit its settings, EULA, logs or saves. Back up existing worlds before any migration test.

Release gates include actual client and dedicated startup, ownership and multiplayer checks, GT covers, power and cable behavior, GUI permissions, unload/restart and migration, survival recipes, NEI, BQ, GTNL coexistence and profiling. Record untested cases explicitly.

## Development client and dedicated server

Both launch tasks run `prepareLegacyMappings` first. It copies the same `packaged.srg`, `fields.csv` and `methods.csv` used by RetroFuturaGradle into ignored `run/conf` for CoFHCore and CodeChickenLib. If different files already exist, inspect and back up the directory or symlink before retrying. The standalone MCP stable 12 CSVs can break NEI's GuiContainer transformer because the Forge build retains `Slot.func_111238_b`. Missing mappings can trigger a Swing prompt on a headless server.

Run `gradle --console=plain runClient` on a graphical display. Check the registration line for ID 29300, tier 2 and side CLIENT, reach the main menu and quit cleanly. For software rendering on a virtual display, pass `-Dorg.lwjgl.opengl.Display.allowSoftwareOpenGL=true` to the game JVM. Menu startup alone does not verify a world or multiplayer.

Use a fresh `run/server/` and handle the Minecraft EULA in that directory only if you agree to it. Run `gradle --console=plain runServer`. For a missing `server.properties`, Gradle sets the bind to `127.0.0.1:25578` with online mode enabled. Existing files are preserved, so check them before launching and select a free port. Verify the effective bind address in the log, the registration line for ID 29300, tier 2 and side SERVER, then check the server reaches `Done` and accepts `stop`. Inspect logs for load errors. A development server does not cover the full pack or optional GTNL.

## Controller, Monitoring Cover, cable and Configuration Tool smoke test

Prepare a separate disposable `run/gtie-smoke/` directory and handle EULA acceptance there. Use these values in its `server.properties`, changing the port if occupied.

```properties
server-ip=127.0.0.1
server-port=25578
online-mode=true
level-name=gtie-smoke
level-type=FLAT
view-distance=3
enable-rcon=false
enable-query=false
```

Run `gradle --console=plain runServer -PgtieSmoke`. The test mod places an MK I in loaded air above spawn, injects EU through the GT interface and checks real server ticks. It also places two cable blocks above the controller through the Forge item API. It removes all three blocks, writes a success marker and requests shutdown. Expect `GTIE PASS: monitoring cover`, `GTIE PASS: data cable` and `GTIE PASS: controller smoke`, followed by `BUILD SUCCESSFUL`. A failed test can leave a block behind. Use a new test world for retries. Only the opt-in task adds test classes to the launch classpath. No EULA, server settings or test mod ship in the JAR.

The cover fixture sends sneaking clicks through Forge's server interaction manager. It places a sensor on the north input face of the controller before injecting EU, checks active/idle and stored EU against the expected tick sequence and denies readings when ownership changes. Single-run mode also uses an MV macerator 48 blocks east of spawn. It checks two distinct faces, duplicate and unauthorized placement, item counts, the cover's I/O permissions, malformed and future data, identity after replacement, an unloaded target and one item returned per GT detach. The timing line reports elapsed nanoseconds for successful controller readings only. It does not measure server TPS or multiple networks.

Cable checks use the internal controller operation and two Forge fake players. They exercise ownership, dimension, reciprocal faces, a duplicated UUID, bad or future NBT, a gap, removal and explicit rejoin. A lookup 16,384 blocks away must reject the target, leave its chunk unloaded and preserve the loaded chunk count. These checks cover the internal binding path, including during save and restore.

In single-run mode also expect `GTIE PASS: server polling` and `GTIE PASS: tool authorization`. A separate fixture uses two Forge fake players and `ItemInWorldManager.activateBlockOrUseItem`, including the Forge event bus and held stack copies. It checks selection, diagnostics, cooldown, edit and range denial, protected interactions, explicit split/rejoin and replacement of the controller. The fixture prepares two non-spawn chunks in the disposable world. It requests a normal unload of the far cable chunk and checks that a binding attempt leaves that chunk absent. Hodgepodge 2.7.216 may protect newly generated terrain for 600 ticks. Waits vary by world. One run took 547 additional ticks. The fixture allows up to 640 additional ticks for the actual Forge unload event and requires a matching load event on restoration. Only the test fixture explicitly reloads the chunk to verify identity and rebind. Do not use a production world. Real networked players and third-party claims require further tests.

The polling fixture links an MK I to an MV macerator through two cables crossing a chunk boundary. The west edge of the top face selects the covered side hidden by the cable. The owner binds through the Configuration Tool. Check that the network reports the actual macerator capacity and EU, refuses the second player and drops old values on disconnect or power loss. The test changes the owner, replaces the sensor, unloads and reloads the cable and machine chunk and removes the host. Neither the reloaded cover nor a replacement machine may inherit live access. The final controller replacement must invalidate the old tool selection.

`bash test.sh` also exercises a shared queue of 97 simulated networks with 194 sensors, duplicate and missed submissions, a stopped server and a sensor that throws. Check that the 64-slot global cap, two-slot network cap and age boundary at 100/101 ticks hold. This stress test covers domain behavior only.

`NetworkSavedDataTest` uses Minecraft NBT and a temporary save directory. It checks cold decode, rejected duplicate UUIDs and positions, unsupported schemas, wrong field and list types, and a truncated file. Minecraft logs the expected bad input during these negative tests. The damaged file must remain byte-identical after `MapStorage.saveAllData`. The single-run fixture also copies only the root identity into another MK I. It must refuse input and configuration without disturbing the original. Check that the far cable and cover remain declared but offline during chunk unload, and that root removal releases its reservations.

For a real stop and restart, use two successive launches in the same test directory with the same mod version.

```sh
gradle --console=plain runServer -PgtieSmoke=save
gradle --console=plain runServer -PgtieSmoke=restore
```

The first process leaves the machine disabled with 8176 EU and records the controller, cover and both cable UUIDs for comparison. The second checks the controller and cover UUIDs, owner, disabled state and untouched balance after a cold start. Before the first tick it must find exactly the controller and both bound cables in the registry, all offline. The cover on the controller in this fixture is installed but unbound. It enables the machine for one tick, expects 8160 EU and verifies both cable IDs. Only the controller may then be marked loaded. The two declared cable IDs must match their actual positions, start disconnected and rebind to the same owner before cleanup. Neither mode binds to the normal dev world.
