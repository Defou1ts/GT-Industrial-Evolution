# Quality gates

- Use JDK 21 for `bash test.sh` (Java 8 bytecode). The Gradle JUnit suite also invokes both domain suites.
- Run `python3 -m unittest discover -s tools` and `python3 tools/build_questbook.py` for the offline quest catalog. Verify actual BetterQuesting import and translations separately.
- Use Gradle 9.3.1 on JDK 25 with GTNHGradle 2.0.20. There is no wrapper. Allow toolchain provisioning and provide writable Gradle and Maven caches. In a read-only home, set `GRADLE_USER_HOME` and point the JVM's `user.home` at a writable scratch directory for the Eclipse formatter.
- Run `gradle --no-daemon spotlessCheck build` on a clean checkout. To correct violations locally use `gradle --no-daemon spotlessApply`, inspect the diff and commit it. CI checks committed sources directly.
- For `patchedMinecraft`, Forge Maven provides the three legacy Scala JARs listed in `repositories.gradle`. The old mirror supplied empty dependency lists. Keep artifact-only resolution scoped to those exact versions. If changing repositories, compare the JAR bytes and dependency lists before testing the launcher build.
- Keep the development server isolated under `run/` with a new world, a loopback bind and a separate port. Never commit its settings, EULA, logs or saves. Back up existing worlds before any migration test.

Release gates include actual client and dedicated startup, ownership and multiplayer checks, GT covers, power and cable behavior, GUI permissions, unload/restart and migration, survival recipes, NEI, BQ, GTNL coexistence and profiling. Record untested cases explicitly.

## GTNH 2.9.0 with GTNL

For QA-001b use the [GTNL compatibility table](https://github.com/GTNotLeisure/GT-Not-Leisure/blob/0.2.8/README.md) for this specific pack. It lists [GTNL 0.2.7](https://github.com/GTNotLeisure/GT-Not-Leisure/releases/tag/0.2.7) for 2.9.0 and marks that combination end of life. The [0.2.7 build](https://github.com/GTNotLeisure/GT-Not-Leisure/blob/0.2.7/dependencies.gradle) matches GT5 5.09.54.265, GTNHLib 0.11.54 and BetterQuesting 3.8.92-GTNH. It references GTNLLib 1.1.6 and BetterQuestingAPI 1.1.3. Record the actual companion versions on both sides and preserve pack quests.

On 17 December the release asset `sciencenotleisure-0.2.7.jar` matched SHA-256 `17e7f8b28f4de9f460cd0845fdbad3b57ff820b66b6de36c928107c43f0c97ce`. The [machine ID list](https://github.com/GTNotLeisure/GT-Not-Leisure/blob/0.2.7/src/main/java/com/science/gtnl/utils/enums/GTNLMachineID.java) contains no 29300. Verify the actual registry at startup on an isolated full client and dedicated server. Check one owner's login, reconnect, BQ sync, TPS and inventory against a backup of that test world before and after updating.

For a clean server check, stage the [official 2.9.0 Java 17–26 archive](https://downloads.gtnewhorizons.com/ServerPacks/GT_New_Horizons_2.9.0_Server_Java_17-26.zip) in an isolated directory. Use the reobfuscated GTIE JAR, GTNL 0.2.7, [GTNLLib 1.1.6](https://github.com/GTNotLeisure/GTNLLib/releases/tag/1.1.6) and [BetterQuestingAPI 1.1.3](https://github.com/GTNotLeisure/BetterQuestingAPI/releases/tag/1.1.3). Verify release digests. The archive ships with an empty bind address. Set loopback and verify the port before starting. Launch the pack's Java command once without the auto-restart loop. Check the actual bind, loaded mods, MK I registration, world save and shutdown. An empty server cannot establish login, BQ sync or performance with a player.

On 18 December the [official 2.9.0 Java 17–26 client archive](https://downloads.gtnewhorizons.com/Multi_mc_downloads/GT_New_Horizons_2.9.0_Java_17-26.zip) passed CRC checks with SHA-256 `6d0ebe7e6be18fb74b4fc920916cc5710e142a3f885072d324da05244d398b16`. All 215 shared JARs matched the dedicated pack by hash. Allow space for 899,495,677 unpacked bytes plus launcher libraries, saves and backups. Add the same GTIE build and three companion mods listed above to the client. Archive checks leave client startup and authenticated login unverified.

### Dedicated assembler checks

In a disposable full pack world, stage one independent batch of each [kit](#network-kit) recipe in seven GT assemblers. Supply each from its own matching 1×1 battery buffer. Use charged cells, with no direct machine EU. Read item IDs from that world's FML map. GT5 5.09.54.265 reserves five slots before the inputs. Its LV assembler has six inputs and output 11, MV has nine inputs and output 14. Use selector slot 4 for settings 11 and 12.

Check the running rate and duration for each batch and inspect the stopped copy after completion. Expect two transceivers, eight cables, one cover, one tool, one processor, one MK I and one terminal, with both selectors intact. Check the tier boundary by running the same three MV input sets in powered LV assemblers alongside a working LV batch. All three must retain every input and produce nothing. This measures recipe processing with staged supplies. Verify NEI, sourcing, player crafting and BQ credit separately.

### Keeping the MV chapter after startup

GTNH 2.9.0 ships GTNewHorizonsCoreMod 2.9.99. Its `DreamCoreMod` treats either `config/modpack-update` or an absent or different `savedVersion` in `config/DreamCoreMod.properties` as an update. During server startup `MainRegistry` can then run `/bq_admin default load` **after** BetterQuesting logs the world counts. BQ can also reload defaults on its own. Either path can erase the new line.

1. Initialize a separate test instance with an empty disposable world. Allow the pack to finish updating. Verify the default reload, world save and clean shutdown. The official archive can leave the update marker present even then. On this stopped test instance only, archive the processed marker outside the instance after confirming the update completed. Keep the original configs and default database. Never suppress a pending update.
2. Run [QUEST-001c](questbook.md#quest-001c) against that instance and a separate stopped backup. A remaining marker must block preparation. Expect CoreMod's saved version 2.9.99, displayed pack version 2.9.0 and BQ's default reload on startup set to false. Changing the instance afterwards invalidates this check.
3. Boot the prepared copy in the same instance. Check BQ's counts, absence of subsequent default reload, save and stop. Compare the saved database by UUID and line order, all default file hashes and the original backup. For the stock 4,007 quests in 49 lines, expect 4,019 in 50 with fifteen new links and no new rewards. Test progress, remote synchronization and owner reconnect separately.

For an offline progress check, start with a prepared disposable copy with no players. Stage only the verified test progress file from a stopped [Survival quest run](#cold-restart-of-a-survival-quest-world). At server start a separate local test mod checks all twelve quest and task states through `QuestDatabase.INSTANCE` and requests a normal write via `SaveLoadHandler.INSTANCE.addDirtyPlayers` for the test UUID. Compare by quest UUID after shutdown and again after a cold restart of a backed-up copy. Require ten unchanged completions including timestamps and claim flags, diagnosis and expansion still open, and no completed pack quests or tasks. The network fixture and test progress can have different owners. This checks BQ storage only. Login, personal network access and sync need an authenticated client.

## Development client and dedicated server

Both launch tasks run `prepareLegacyMappings` first. It copies the same `packaged.srg`, `fields.csv` and `methods.csv` used by RetroFuturaGradle into ignored `run/conf` for CoFHCore and CodeChickenLib. If different files already exist, inspect and back up the directory or symlink before retrying. The standalone MCP stable 12 CSVs can break NEI's GuiContainer transformer because the Forge build retains `Slot.func_111238_b`. Missing mappings can trigger a Swing prompt on a headless server.

Run `gradle --console=plain runClient` on a graphical display. Check the registration line for ID 29300, tier 2 and side CLIENT, reach the main menu and quit cleanly. For software rendering on a virtual display, pass `-Dorg.lwjgl.opengl.Display.allowSoftwareOpenGL=true` to the game JVM. Menu startup alone does not verify a world or multiplayer.

Use a fresh `run/server/` and handle the Minecraft EULA in that directory only if you agree to it. Run `gradle --console=plain runServer`. For a missing `server.properties`, Gradle sets the bind to `127.0.0.1:25578` with online mode enabled. Existing files are preserved, so check them before launching and select a free port. Verify the effective bind address in the log, the registration line for ID 29300, tier 2 and side SERVER, then check the server reaches `Done` and accepts `stop`. Inspect logs for load errors. A development server does not cover the full pack or optional GTNL.

## Survival client placement

Use a separate display and a fresh `run/gtie-survival-client` directory. Preserve any prior run by moving the whole directory aside while stopped. Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient`. On Linux with Xvfb and Mesa, the following command keeps the client on a private display.

```sh
LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s '-screen 0 1280x800x24 -nolisten tcp' \
    gradle --no-daemon --console=plain runClient -PgtieSurvivalClient
```

1. Let the automatic client run without input. It creates a flat single-player Survival world called `gtie-survival`. The integrated server supplies a platform, a bare south-facing MV Macerator and five stacks in empty hotbar slots 5–9 (one Monitoring Cover, one MK I, eight cables, one terminal and a Configuration Tool). The controller starts empty.
2. The client uses the hotbar keys, aims at each block and presses Use. In the basic profile, place the MK I, cable and terminal. Open the unbound terminal empty-handed. Use the unselected tool first on that terminal, then on the new cable. Require `GTIE PASS: localized terminal lookup` through the unbound cable. Require `GTIE PASS: localized new cable lookup` with the MK I coordinates. Check the [cover lookup](#locate-a-controller-from-an-unbound-cover) before choosing the controller. Select the MK I and require `GTIE PASS: localized MK I options` with the east cable and 256/32/4 free slots. Then try to bind the terminal before the cable. Check `ClientChatReceivedEvent` for the setup message and `GTIE PASS: localized unbound cable` with the placed cable's exact coordinates. Neither click may open a window or reserve a slot. The fixture now places a temporary Data Cable over the player's cable and a macerator with a downward cover above it. Click the bottom edge of its north face with the tool. Require `GTIE PASS: localized cover order` listing the player's cable first and the upper cable second. Click the upper cable and require `GTIE PASS: localized first cable` with only the lower address. Both attempts leave 256/32/4 free, zero EU and the original inventory. The fixture replaces the upper machine with a temporary terminal. Use the tool there and require `GTIE PASS: localized terminal order` with both addresses in order. Bind the lower cable, upper cable and temporary terminal separately. Require `GTIE PASS: manual terminal order` with the original node IDs, 254 cable slots and three terminal slots left. Removing the temporary branch restores 255 and four. Inspect the lower cable before retrying the original terminal. Require `GTIE PASS: localized extension` with WEST connected to the MK I and EAST available for a terminal. The same terminal must still be unbound with all four slots free and the MK I at 0 EU. Bind it explicitly. Require `GTIE PASS: localized setup and path hints`. Open the terminal empty-handed. The terminal must connect through the cable. Check the empty page. In this profile the integrated server now unbinds its only cable while the window is open. Require the automatic close and exactly one localized split message. Probe the terminal with the selected tool. Verify the localized cable coordinates and the unchanged binding, then reconnect the same cable with Use.
3. The client holds Sneak and presses Use on the northern edge of the machine's top face. Require exactly one installed cover on NORTH, facing the cable. In the basic profile the fixture reserves all 32 slots with offline declarations. Keep Sneak held and use the Configuration Tool on the top center. Require one `GTIE PASS: localized hidden cover` listing NORTH beside the idle reading of 0 / 8192 EU. The same cover must remain unbound and every reservation intact. Release Sneak and inspect the cable. Expect WEST and EAST links without a sensor option. Use the tool on the northern edge of the machine to attempt binding. Check one localized refusal, no binding, zero MK I energy and unchanged reservations. Use the [sensor slot recovery](#recover-a-sensor-slot) steps to free one slot. Probe the same cable and require `GTIE PASS: localized cover option` for SOUTH. Verify that the last slot remains free. Check the [other MK I](#switch-between-owned-controllers) before binding. Retry the same cover and require `GTIE PASS: localized 32-sensor refusal`. Remove the remaining test declarations after verifying the last slot was taken. Check the original sensor UUID, the matching owner on all four nodes and a connected sensor without a reading. Both inventories must retain seven cables, the tool and no spare cover.
4. In the basic profile, use the tool on the cable. Require one `GTIE PASS: localized cable junction` from client chat. For [NET-003k](forge-integration.md#net-003k), require the localized neighbor type on each side. The reply must list SOUTH (cover), WEST (MK I), EAST (terminal) and point WEST to the MK I while it has zero EU. Open the terminal empty-handed again. Require `GTIE PASS: private terminal closure`, the [controller switch checks](#switch-between-owned-controllers) and two authorized read-only openings with distinct nonces. The second window must show one row at the machine coordinates with the north face, localized `NO_POWER` and a blank energy cell. Both EU fields on the wire must be `-1`.
5. Keep the second window open. The server supplies 128 EU to the idle macerator and places an empty MV battery buffer west of the MK I. Only after the client confirms the blank cell does the server insert a lithium cell with 2814 EU. Require five direct MV packets and 40 paid ticks. The same container and nonce must show at least two separate `IDLE` updates with `128 / 8192`, then `NO_POWER` with both EU fields hidden again.
6. In the basic profile close the window and select the Configuration Tool. The server supplies one more 128 EU packet to the MK I and checks all eight paid ticks. Use the tool on the northern edge of the macerator. Require `GTIE PASS: localized MK I reading` with IDLE, 128 / 8192 EU and the north face. After the last paid tick probe again. Require `GTIE PASS: localized cover after depletion` with a shortfall of 16 EU and no machine reading. Both inspections must leave the macerator at 128 EU.
7. After Save and Quit the client returns to the main menu and exits. Require `GTIE PASS: Survival client`, `survival-client.passed`, the saved level and registry, and a successful build. In the stopped save compare both player inventories, the four network identities and the registry. The machine's `gt.covers` entry must have side 2 and the same UUID as the SENSOR node with face mask 4. Expect 128 EU in the macerator, 0 in the MK I and 2122 in the buffer with one spent cell.

For [GUI-001w and GUI-001x](forge-integration.md#gui-001w-and-gui-001x), check the basic Survival profile in EN/RU/DE. The empty terminal must show 255/32/3 free slots. The fixture adds one unloaded sensor declaration during a search with no matches. Right-clicking the header must open the correct address with no EU, then right-clicking reset must restore the search. Releasing the reservation removes the shortcut. Require `GTIE PASS: MK I 32 -> 31 -> 32` and 31 free sensors after binding the actual cover. The interruption profile must clear the tooltip and block the shortcut on timeout.

GUI-001e checks the controller separately from sensor rows. The empty network must show a low MK I with 0 EU. During the powered run compare the header and hover details to the same authorized page. Check the exact charge, 8192 EU capacity and 16 EU/t demand. A pending filter or a five-second interruption must hide both. A confirmed search with zero matches still shows the controller.

The first 128 EU packet can arrive after the controller has ticked. In the two-page fixture, align that packet with the next page. Require `GTIE PASS: READY 128 EU` before the first paid tick. The sensor still has NO_POWER with blank EU and the tooltip asks the player to wait for a sample. No further READY page is allowed. Once power runs out, require LOW_POWER and an empty MK I.

For each language, create a fresh test directory with only an `options.txt` containing one line such as `lang:ru_RU`. Repeat for `en_US` and `de_DE`. Compare the logged locale and status strings with the corresponding language file. The test reads live widget text, including the empty page and face label.

### Connecting through a device

In the dedicated tool smoke, keep the ordinary cable-first route checks. Release the terminal and its last cable. Preview the pair, deny the cable input face and confirm. Check both identities remain free. Restore access, preview again and confirm. Require a live page. Repeat through the WEST Monitoring Cover, hold sneak for another use and check the same sensor still reports fresh EU.

On a backed-up copy of the [crafted MK I world](#from-mv-components-to-a-powered-mk-i), make a second MV hull and use the spare transceiver in the cable recipe. Run two transceiver batches, one processor, eight Data Cables, one cover with selector 11 and one terminal. Expect another 60,000 EU of Assembler work. Check both selectors, the saved tool and the remaining transceiver. Wait for personal retrieval credit before placing the outputs.

Place one Data Cable next to the controller, the terminal beyond it and a covered MV Macerator beside the cable. Confirm the pair from the terminal, then bind the cover. Expect seven cables left and no connection credit until power. Open the terminal, supply the MK I through the actual copper line, drain the source and reapply power. For staged Macerator power, wait until [GT5 enables the input](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/api/metatileentity/BaseMetaTileEntity.java#L423-L445) after tick 20. Follow a quartz recipe from 4,096 EU through activity to four dust and 960 EU. Check ten personal completions, including connection and telemetry. On a cold copy compare the registry, cover, ordinary blocks, inventories, machine balances and completion times. Reapply power to see the retained reading.

### Restoring the original cable

On dedicated, expect `GTIE PASS: cable restored through bound terminal and cover`. Check that the original terminal and sensor declarations survive both routes, revoked cable access, an independently restored path and repeated confirmation. The preview must leave the EU balance and split unchanged. Then cut the input to the junction. Confirm on the isolated junction and require both paths to return with one cable slot used and the same junction UUID.

On a backed-up copy of the [ten-completion world](#connecting-through-a-device), use three of the remaining seven Data Cables above the MK I, original cable and terminal to keep the terminal online. Power the MK I through copper. Check 960 EU in the Macerator row. Close the terminal, unbind the original cable and reopen the terminal. Check DISCONNECTED, the correct break position and blank EU. Close it and [repair through the EAST cover](forge-integration.md#restoring-a-cable-through-a-bound-device). Expect ten completions until a fresh poll, then eleven with the original cover, terminal, cable and dust. Verify four spare cables. Restart another copy, compare all seven node IDs and completion times, and check the reading after power returns.

### Connecting a terminal through two enclosed cables

On isolated dedicated, expect `GTIE PASS: both hidden cables joined via terminal and cover, revoked and shortened routes cancelled`. Deny one upstream face after preview, then independently bind the first cable in another attempt. Neither confirmation may add members. Check both endpoint types, slot counts, repeated use, loaded chunks, tool stack, EU and a fresh reading.

On a backed-up Survival copy with eight reporting machines, 23 members and three spare cables, mine the terminal and collect it. Place two cables in series from a live branch and put the recovered terminal at the far end. Enclose every exposed cable face. With the MK I unpowered, select it and inspect the terminal. Require both positions in network order and 22 members until confirmation. Sneak-use the terminal twice. Expect 25 members, one spare cable and no duplicate terminal. Open the terminal, check blank readings and restore power through copper. Require all eight readings. Restart a copy without rebinding and repeat the power check. Compare registry IDs against actual tiles, the 22 unchanged members, covers, tool, inventories, EU and all twelve personal quest times with the backup. Record supplied materials and charge separately.

### Recovering individual sensor slots at a wall

On a disposable dedicated save, fill all 32 sensor slots including NORTH and SOUTH at a single stone block. Try to bind another cover. The tool should identify the wall and a former face. [Preview NORTH](forge-integration.md#repairing-an-offline-link) from the top. Confirm on the south edge, deny edits on one side and replace the old declaration with the same ID in separate attempts. None may free either slot. Confirm NORTH correctly. Require `GTIE PASS: full wall, NORTH freed, SOUTH retained, wrong edge, denial and reused UUID cancelled`. Read the saved registry, verify SOUTH still has its UUID and check the stone, loaded chunk count, live connections and both EU balances.

### Moving a cover from a filled site

In the same dedicated save run, move the Macerator's DOWN declaration to the stone site in the test registry and fill the sensor limit. Preview the [move on the Macerator](forge-integration.md#repairing-an-offline-link). Clearing the stone or recoloring a replacement wool block between clicks must leave the sensor offline under the original ID. Confirm with the wool unchanged. Require `GTIE PASS: moved DOWN from wall at 32 sensors, block and metadata changes cancelled, 8176 EU`. Check the disk registry for a single matching cover at the new position and a fresh reading after restart.

For integrated Survival, use a disposable copy of the 25-member save. Simulate an outdated registry with one unbound installed NORTH cover, a missing NORTH reservation at a wall and a relocated SOUTH cover still listed at that same wall. Fill the 24 remaining sensor slots with temporary offline entries. Reject a wrong edge, release NORTH and bind the waiting Macerator cover. Remove only the temporary entries. Check that SOUTH still points to the wall on disk. Restart a copy, fill the same limit and confirm the transfer on the installed SOUTH cover. Verify that no slot opens during the move. After removing test entries, compare all 25 IDs, bindings, sensor faces, inventories, EU, wall blocks and BQ timestamps with the original. This simulates an interrupted save on a copy.

### Freeing a slot behind a solid wall

On an isolated dedicated save run, require `GTIE PASS: solid wall retained, cable and terminal slots freed, changed block, metadata, chest, denial, face and recreated slot cancelled`. Verify that each rejected confirmation leaves the reservation intact, including a new declaration with the same UUID. Check 8,176 EU, loaded chunks, connected cable and terminal throughout. After each successful confirmation, read the registry from disk and verify the old slot is gone and the stone remains. Restore a backed-up copy in another JVM and check that the five original members rejoin and the Macerator reports a fresh reading.

On a disposable copy of the 25-member Survival save, simulate two outdated declarations at existing stone blocks, one cable and one terminal. [Inspect and confirm](forge-integration.md#repairing-an-offline-link) each one with the Configuration Tool. Require 27 → 26 → 25 entries and the corresponding slot counts. Compare the original IDs, wall blocks, EU, inventories and BQ completion times after a cold restart. Record synthetic input separately from actual interrupted writes.

### Repairing a concealed junction from the connected side

On isolated dedicated, require `GTIE PASS: live edge restored two cables then one, protected branch, shortened route and missed edge cancelled`. After preview, deny access to the downstream junction, bind the first cable independently or confirm at the center. Each attempt must leave the feed and downstream declarations intact and add no bindings. Repeat successful confirmations. Check slots, tool stack, EU, loaded chunks and fresh telemetry.

On a backed-up copy of the [repaired 25-member Survival world](#restoring-two-enclosed-cables), unbind two overhead cables above the junction and the Macerator. Leave all six neighbors of the junction in place. Verify that the terminal refuses access across the break. Use the [west edge of the connected cable](forge-integration.md#repairing-from-a-connected-cable) above the controller line. Expect 23 members at preview, both coordinates in order, then 25 members on confirmation. Repeat sneak-use and check that the terminal opens with blank EU until powered. Supply charged test cells through the buffer and copper cable. Restart a copy, reapply power and compare the eight readings, all member IDs, sensor faces, inventories, charge and twelve completion times with the backup.

### Restoring two enclosed cables

On isolated dedicated, require `GTIE PASS: both cables restored from bound terminal and cover, revoked face, shorter route and missed edge cancelled` and `GTIE PASS: two cables restored from bound junction, original terminal and sensor`. Check that failed confirmations add no links and preserve the disconnected device and any independent binding. Repeated confirmation must keep the repaired links.

Back up the [25-member Survival world](#connecting-a-terminal-through-two-enclosed-cables). On a copy, mine the two roof stones, unbind both cables with the tool and seal the roof with the recovered cobblestone. Open the disconnected terminal. Select the MK I, inspect the same terminal and check both positions in network order. Require 23 members until confirmation and the original 25 after a single sneak-use. Hold use and check again. Verify blank readings without power, then all eight readings after supplying EU through copper. Restart another copy and reapply power without rebinding. Compare IDs, owners, covers, inventories, machine EU and all twelve completion times with the backup. Reconcile battery discharge, buffer, wire losses and MK I consumption. Expect two uses of the pickaxe, one spare cable and no spare roof materials.

### Reconnecting a replacement in a reserved cable slot

On dedicated, require `GTIE PASS: reserved cable replaced via terminal, cover and junction`. Verify each route with a different cable UUID on the original site. Revoke edit access to the input or recreate the slot with the same old UUID between inspection and confirmation. Neither attempt may remove the declaration. Verify a successful retry, a held click, unchanged neighbors and free slots, no forced chunk loads and a fresh reading only after polling.

Use a verified stopped copy of the [eight-machine network](#replacing-a-missing-cover-with-a-spare). Replace a cable at a junction shared by two machines and enclose it on all six faces. Keep a working terminal upstream. After shutdown make another copy and stage only the pre-replacement registry in it to simulate an interrupted save. Check that precisely one physical cable has a different ID from the registry.

Use the original MK I and [repair through a bound cover](forge-integration.md#restoring-a-cable-through-a-bound-device). Verify the position in the prompt before confirming. Compare every machine with the terminal before and after repair, then exhaust the supply. Restart a separate copy, restore power over copper and check the new cable ID against the chunk. Require the other 22 declarations, all eight cover IDs, inventories, spare count and twelve completion times to match. Keep the source backups intact.

### Expanding at a cable junction

On dedicated, require `GTIE PASS: junction bound two installed covers`. Check that a center probe still works and a stray sneak-use on an edge leaves the cable linked. Deny access to one machine, then restore it between preview and confirmation. Test the reverse, a missed edge and a replaced cover. Each change must leave both slots free. A matching confirmation spends exactly two sensor slots, keeps the same branch, loads no chunks and charges no extra EU. Repeat use must preserve both readings. Removing one host frees only its own slot.

Start from a stopped copy of the [repaired network](#restoring-the-original-cable) with eleven personal completions. Use four LV transceiver batches, one cable batch and seven cover batches with selector 11. Expect 39,600 EU spent in the Assembler. Use the saved transceiver and keep one spare. Install seven covers across the four existing Assemblers and three additional Macerators. Extend the working line with nine cables, leaving three in inventory.

Use the [cable edges](forge-integration.md#connecting-covers-from-a-cable) to confirm three pairs. With the original Macerator there should be seven reporting hosts. Supply the MK I through the copper line and preview the last cover. Check that expansion stays open until the eighth machine reports. Compare all eight face positions and EU values in the terminal with the actual machines. Exhaust the source and require blank EU on all rows.

Restart a separate verified copy. Check for 23 unique nodes, eight installed covers, all twelve personal completions with unchanged times, the saved tool, spares, selectors and four dust. Restore power and read all eight machines without rebinding. Record any staged ingredients, machines, power or automated interactions separately from owner play.

### Replacing a missing cover with a spare

On dedicated, require `GTIE PASS: spare restored missing cover`. Use a second Macerator beside a working cable. Keep the old sensor slot reserved while its physical cover is absent. Aim at the wrong edge, deny cable access and recreate the reservation with the same UUID between preview and confirmation. In each case require two untouched spares, an empty face and the original slot. A correct attempt leaves one spare, changes only the missing sensor ID and shows no reading until a fresh poll. Check the other machine, terminal, EU and loaded chunk count throughout.

For a saved-world check, back up the stopped [eight-machine network](#expanding-at-a-cable-junction). On an isolated copy simulate an interrupted save by removing only the NORTH cover from one MV Macerator while keeping its registry entry. Check that seven hosts report and the missing row has blank EU. Craft a spare with the saved transceiver, an LV sensor and two steel plates at selector 11. Expect 3,600 EU spent in the LV Assembler. [Fit and reconnect it](forge-integration.md#repairing-an-offline-link). Verify the eighth reading against the physical machine and interrupt power.

Restart a second copy after shutdown. Restore power through copper and compare the eight readings. Check both saves against the backup for 22 unchanged nodes, one replacement UUID on the original face, seven unchanged covers, all twelve personal completion times and no spare or transceiver left over. Verify the source hashes after the run. Record scripted actions and supplied inputs separately from authenticated owner progression.

### Switch between owned controllers

Run basic Survival in RU, EN and DE. Expect 65 server confirmations per client.

For [NET-003ae](forge-integration.md#net-003ae-and-net-003af), try the loose cable after the terminal disconnects. Fill the selected second MK I and require `GTIE PASS: localized cable limit repair` with 256 and the original MK I address. Check that all 256 reservations remain and the original terminal stays disconnected until manual repair. On dedicated require `GTIE PASS: cable limit`. Test a plain extension and denial at either join, then select the original MK I and bind the replacement. Verify a fresh reading from the same sensor.

For [NET-003ac and NET-004p](forge-integration.md#net-003ac-and-net-004p), place the second MK I after the initial terminal lookup. Select it after the first cover lookup. Probe the hidden DOWN cover and then the terminal. Require `GTIE PASS: localized cover bridge` and `GTIE PASS: localized terminal bridge` with the original MK I and cable positions in that order. Check 256/32/4 free slots, zero EU, no binding and no window.

On loopback dedicated, use one loose cable for a terminal and the WEST cover. Check selected-network priority, two competing controllers and denial on the feed side. Neither endpoint may switch the tool or reserve a slot. Probe the second network's own cable to verify selection. Select the original controller, bind the cable and both endpoints manually, then require `GTIE PASS: cover bridge` with a fresh EU reading and `GTIE PASS: terminal bridge` after opening a live window.

For [NET-003ad and NET-004q](forge-integration.md#net-003ad-and-net-004q), repeat both client probes after filling the selected MK I with offline declarations. Require `GTIE PASS: localized sensor alternative` and `GTIE PASS: localized fifth terminal` with the limit, other controller and loose cable in each language. Verify all 36 reservations before clearing the fixture.

On dedicated, use four connected terminals on the full MK I and reserve 32 sensor slots. Suppress the alternative for two competing terminal feeds and denied cable faces. Confirm the tool still selects the full network through its own cable. Switch explicitly, bind the WEST cover and the fifth terminal and check current EU in a live window. Require `GTIE PASS: full sensor network` and `GTIE PASS: fifth terminal` with all four original terminals still connected.

For [NET-003aa and NET-003ab](forge-integration.md#net-003aa-and-net-003ab), continue after repairing the vertical branch.

1. Select the second MK I and probe the unbound terminal. Require `GTIE PASS: localized terminal feed` with the original MK I position. All four slots must remain available. Select that controller, bind the original terminal and open its empty window.
2. After the fixture cuts the cable, inspect the terminal and select the second MK I again. Probe the loose cable and require `GTIE PASS: localized repair feed`. The window must stay closed and the cable free. Reselect the original controller and reconnect the same cable. Check the terminal binding, fresh window nonce and live EU in the remaining Survival steps.
3. On loopback dedicated require `GTIE PASS: terminal controller unique` and `GTIE PASS: repair controller hidden`. Two live terminal routes, each denied contact and a protected far end during repair must hide the controller. Verify the second selection through its own cable and read the current IDLE sample in a fresh terminal window after repair.

Continue with the cover and existing links.

1. With one sensor slot free, select the temporary second MK I. Use the tool on the top edge beside the unbound NORTH cover. Require `GTIE PASS: localized cover feed` at the original MK I, 31 unchanged offline reservations and no automatic binding. Select the original MK I and bind the same cover.
2. After the cable and terminal slot checks, select the second MK I again. Require three `GTIE PASS: localized other controller` replies with the first controller position, one each for the cover, cable and terminal. Check that the second MK I stays empty. Reselect the first MK I before opening the terminal and checking the powered reading.
3. On loopback dedicated require `GTIE PASS: other MK I` and `GTIE PASS: live cover feed`. Verify that a disconnected branch and denied controller edits hide the MK I. Use the second network's own cable to confirm the selection. Deny only the cable face meeting the unbound cover, then allow it. Verify the same cover and a current IDLE reading after manual binding.

### Install a cover from an occupied face

For [NET-004ai](forge-integration.md#net-004a), run the [Survival quest line](#live-survival-quest-line). Only the `quests` profile starts the MV Macerator with a supplied, unbound top cover. Sneak-use the player's single cover on the north edge of that top face. Require the same top UUID, a distinct NORTH UUID against the cable, four bare sides and no sensor binding until the tool click. Require `GTIE PASS: occupied UP edge to NORTH` and the live recipe reading. Restart a copy and compare both cover identities, the single sensor binding and personal quest progress.

On isolated dedicated with `-PgtieSmoke=quests`, require `GTIE PASS: covered NORTH to UP and SOUTH`. The upper edge and a corner each cost one item. Each removal returns one item exactly once. A duplicate click, another owner or an edit denial on either face must cost nothing. Include a bare edge aimed at a protected target.

### Find the first Monitoring Cover face

For NET-004ag and NET-004ah start with an empty tool selection. Put a loose Data Cable between a powered line and the north face of an MV Macerator. Sneak-right-click the center of the machine with the Configuration Tool. Expect the MK I address, cable address and NORTH in order. Select the controller, bind the cable and install one cover. Unbind the cable, clear the selection and inspect the machine again. Expect the hidden NORTH cover, controller and cable. After rebinding the cable, repeat with an empty selection. Only the cable step should disappear.

For both loose cable cases, deny access to the feed or controller, fill cable or sensor slots and try two running controllers. Each must suppress the route. A second unpowered controller must leave the working route visible. Check unchanged EU, tool, chunk count and bindings. Click the loose cable to confirm the tool still needs a selection. Finish by binding the cover manually and compare the live EU and capacity with the machine. Look for `GTIE PASS: fresh bare and installed cover lookup` on the dev dedicated server. A fresh simulated owner session covers selection loss only. Verify authenticated reconnect separately.

For NET-004ae put a loose cable against the north face of the bare MV Macerator one block short of the line. Check two loose contacts, denied placement, a single cable slot and a full sensor list. With one clear route expect the placement address, the loose cable address and NORTH in that order. Place the first cable and inspect after each bind. Verify that completed steps disappear and the cover consumes one item. Require `GTIE PASS: first cover via loose cable` with current EU and capacity.

Start NET-004ac with one empty block between the machine and its feed. Deny the feed, the gap and the cover face in turn and test a stone obstruction. Expect only the local diagnostic until the route is clear. Require the placement address followed by NORTH and `GTIE PASS: first cover gap` after placing one loose cable through Forge. Continue with the same machine and cable below.

For NET-004z and NET-004aa, use the dedicated tool fixture. Inspect a bare MV Macerator with the selected running MK I. Block access to the feed, close the cable port toward the machine and deny the NORTH face separately. Require the local reading alone. Restore access and require the loose cable address followed by NORTH. Bind the cable, then protect the MK I and the cable in turn. With access restored the message should give NORTH without the cable step.

Install one cover through the north edge of the top face. Check that the next diagnostic lists the unbound cover, then bind the cover through the same edge and require an IDLE reading. Check inventory, EU, loaded chunks and reservations across inspections. The domain suite covers a full sensor list and offline reservations on another network.

With no selection, check NET-004ab on the same bare machine. The north cable leads to the running MK I and the west cable to an unpowered one. Expect the first controller address and NORTH. Denying access to the first controller must leave just the local reading. Supply the second MK I with 128 EU and repeat with the same unselected tool. Require no address while both qualify. Protect the second controller and expect the first address again.

### Connect a new terminal across a gap

For NET-003ag, try binding the new terminal with two possible cable sites. Block one with stone and protect the other. Both attempts must return only the generic failure. Restore access. Two feeds into the same block must yield exactly one address. Place a single cable there, require the bind hint at that address, then bind the cable and terminal in order. Require `GTIE PASS: terminal gap` after the owner's server container returns the original machine's position, WEST face, IDLE state and EU values.

### Find the controller and cables before selecting an MK I

For NET-003al check the localized terminal and cover lookups in the basic Survival profile in EN/RU/DE. Require the exact MK I coordinates followed by the loose cable coordinates. Clicking the cable next must still ask for controller selection. Verify 256/32/4 free slots and finish the manual setup through a live terminal page.

For NET-003am use the dedicated tool smoke. Before selection, inspect the terminal and WEST cover at the end of a two-cable line. Require the MK I followed by the upstream cable and then the cable beside the endpoints. Denied joins, a closed port, a foreign cable, competing branches, a reserved identity or only one available cable slot must suppress all addresses. Check `GTIE PASS: empty selection, MK I and two cables in order`. In the domain test bind both in order and check the remaining steps after each bind. Keep the one-cable and direct route checks.

### Locate a controller from an unbound cover

For [NET-004m](forge-integration.md#net-004m), the basic Survival fixture places a temporary macerator over the player's unbound cable after the first cable lookup. Aim at the bottom edge of the north face. Require `GTIE PASS: localized cover lookup` with the MK I position. Check 256/32/4 free slots, no binding or GUI and zero EU. Remove the temporary host after the second cover lookup. On dedicated, check the WEST cover through the unbound far cable. Denying EAST must hide the address. Require `GTIE PASS: WEST cover located MK I`.

### Recover a sensor slot

Exercise [NET-004l](forge-integration.md#net-004l) in the basic Survival client and dedicated tool smoke.

1. After the ordinary 32-slot refusal, the Survival fixture replaces one offline reservation with a temporary WEST cover and cuts its feed. Retry the original NORTH cover. Require `GTIE PASS: localized isolated sensor` with the exact temporary host position and WEST in RU/EN/DE. The original sensor must still be unbound.
2. Sneak-right-click the western edge of the temporary machine's north face. Verify one free slot, the same installed cover UUID and all 31 offline reservations intact. Remove the temporary test host. Release Sneak and bind the original cover after checking the cable prompt.
3. On dedicated, keep WEST live and isolate NORTH on the same macerator. With 30 offline sensors, try to bind EAST. An offline reciprocal cable and denied NORTH edit access must each hide the address. Check that the hint changes no sample, EU, tool stack or loaded chunk count. Unlink NORTH, bind EAST and require `GTIE PASS: isolated NORTH cover` with all three covers retained and fresh WEST and EAST readings.

### Recover a cable or terminal slot

Exercise [NET-003x and NET-003y](forge-integration.md#net-003x-and-net-003y) with the dedicated tool smoke and basic [Survival placement](#survival-client-placement) profile. The fixture binds a block above a temporary bridge, removes that bridge, puts the new target in its place and fills the remaining capacity with offline reservations.

1. On dedicated, verify that an offline reciprocal neighbor and a protected face each leave the refusal free of coordinates. Then require the isolated block's position. The probe must preserve the tool, EU, cached reading, bindings and loaded chunk count.
2. On each RU/EN/DE client, require `GTIE PASS: localized isolated cable` and `GTIE PASS: localized isolated terminal`. Sneak-right-click the upper block, retry the lower one and confirm the original target UUID.
3. Require `GTIE PASS: isolated CABLE manual release and retry` and the corresponding TERMINAL marker in both environments. Free slots must go from 0 to 1 to 0. Check all offline declarations, the live terminal's sensor reading and the stopped client's saved inventories.

### Connect a terminal and cover through a loose cable

For NET-004af also inspect the running MK I after disconnecting the WEST cover below. Check the missing machine and 0/8. Protecting either cable site must suppress both steps. With access restored expect placement and binding, then two binds, then one bind. After recovery require 1/8 without a fault and `GTIE PASS: MK I two-cable repair`.

In the dedicated tool smoke test, a new terminal and the WEST Monitoring Cover of an MV Macerator touch the same unbound cable. Inspect both with the running MK I selected. Two possible sites, a protected site or only one free cable slot must hide the placement address. With one usable site and two slots, verify the empty position first and the existing cable second. Place one cable, check that the advice changes to binding, bind from the controller outward and then bind both devices. Require `GTIE PASS: terminal and WEST cover located upstream gap` and a fresh IDLE page with the machine's EU and capacity.

Unbind the cable beside the devices and remove the other before the next traversal. With access denied, expect only the split report. Restore access, inspect each device and follow the two addresses. No disconnected reading may retain EU. Check that only one address remains after the first bind. The second must restore the original terminal and sensor with fresh EU. Require `GTIE PASS: endpoint repair across loose cable`.

### Repair from either side of an isolated cable branch

For [NET-003ah and NET-003ai](forge-integration.md#net-003ah-and-net-003ai), inspect the loose end of a line with two possible sites. Check that an existing loose cable beats an empty alternative. With one site left, a single free slot, denied access, a closed port or a reserved face must suppress the placement hint. Place one cable at the suggested address, bind both cables in order and connect the terminal. Require `GTIE PASS: loose cable gap` with the WEST reading.

Remove two links before traversal settles. Protect the gap, restore access and probe the same isolated cable again. Expect the placement address, then a bind instruction after placement. Bind only the replacement. Require `GTIE PASS: bound branch gap` with the original cable and terminal bindings and a fresh terminal page. Compare EU, inventory and loaded chunk counts across probes.

For [NET-003af](forge-integration.md#net-003ae-and-net-003af), inspect the connected cable before binding either replacement. Require `GTIE PASS: upstream cable shows` on dedicated. Protect the far join and check that only the ordinary extension remains. On RU/EN/DE clients select the original MK I and require `GTIE PASS: localized upstream pair` with EAST and the upper cable position. Verify zero EU and no sample until the repair. Bind both in order, then verify the original terminal and cover, a fresh IDLE sample and 48 EU remaining from 128 EU after five paid ticks.

For [NET-003v and NET-003w](forge-integration.md#net-003v-and-net-003w), use the dedicated tool smoke and the basic [Survival placement](#survival-client-placement) profile.

1. Require `GTIE PASS: isolated cable branch` on dedicated. The fixture cuts a bypass twice and replaces both cables. Check the isolated junction for the two positions in binding order and then the remaining position. A denied face hides the route and the protected terminal. Check that a hidden far join gives no repair marker from the live side. Binding just the two replacements must restore the original cable, terminal session access and a fresh IDLE sample from the same sensor.
2. On the integrated client, bind the lower replacement and inspect it. Require `GTIE PASS: localized cable repair option` with UP marked for repair and the separate EAST terminal offered normally. After the later window closure, select the MK I again. Require `GTIE PASS: localized MK I repair option` with EAST marked for repair and 256/32/3 free. Check RU/EN/DE. Probing must leave each split intact until the player binds the cable.

### Repair from a linked terminal or cover

The basic [Survival placement](#survival-client-placement) profile exercises [NET-003u and NET-004k](forge-integration.md#net-003u-and-net-004k) before removing the temporary branch. A second MV Macerator faces the upper cable with a west cover. The fixture binds the cover and replaces both cables with new UUIDs. The player's seven spares and Configuration Tool stay in place.

1. Probe the upper terminal and the west edge of the temporary machine. Require `GTIE PASS: localized terminal repair` and `GTIE PASS: localized cover repair`, lower position first. The cover message must include WEST. Both endpoints stay bound with 256/31/3 free and no reading.
2. Bind only the lower cable. Probe the terminal again and require `GTIE PASS: localized remaining cable` with just the upper coordinates. Bind that cable. After a single 128 EU test packet, check for the original terminal binding and sensor UUID, 254/31/3 free and an IDLE sample after five 16 EU ticks. Require `GTIE PASS: repaired both endpoints`. The fixture removes the temporary branch before the normal extension check.
3. On the [dedicated smoke](#controller-monitoring-cover-cable-and-configuration-tool-smoke-test), require `GTIE PASS: terminal and cover repair`. A denied join, pending cable, competing paths or a foreign reservation must suppress both addresses. Confirm that each probe preserves the loaded chunk count, free slots, EU and disconnected state. The same endpoints must reconnect without a sample while the MK I is empty.

### Finding the seven network recipes

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=nei` in a fresh [isolated client](#survival-client-placement) for each language. The Survival fixture searches the NEI item panel for `%gtie`, checks the LV and MV filters and opens the Assembler screen for every result. Require four LV and three MV outputs, one recipe per item, correct input and output amounts, non-consumed selectors 11 and 12, EU/t and durations from the [recipe table](forge-integration.md#content-001a). Require seven `GTIE PASS: NEI recipe` records and both `survival-nei.passed` and `survival-client.passed`. The subsequent placement check uses supplied stacks. Full-pack sourcing and tier progression remain separate checks.

### Running the macerator in the open terminal

Keep the short idle run as a control. In a fresh directory run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=recipe` on the same type of display. This repeats steps 1–4 and extends the powered phase without BetterQuesting.

1. After the blank reading the integrated server finishes charging the machine to 4096 EU and inserts a 6432 EU lithium cell into the controller's buffer. Require at least two `IDLE` updates at `4096 / 8192`.
2. On the controller's 24th paid tick the test supplies one quartz block to the macerator. Require consumption, 196 processing ticks at 16 EU/t and exactly four Nether Quartz dusts. During processing require at least two distinct `ACTIVE` pages with decreasing EU. Check the same window and nonce throughout.
3. Require at least two new `IDLE` pages at `960 / 8192`, then `NO_POWER` and a blank EU cell. Only the MK I runs out of energy. Expect 32 MV packets and 256 paid ticks.
4. Repeat the shutdown and identity checks in step 6. Require both `survival-client.passed` and `survival-recipe.passed`. Check the stopped macerator for four dusts, cleared progress and 960 EU, the empty MK I and the buffer for 2176 EU and one spent cell.

### Interrupting the macerator's EU supply

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=stall` in a fresh Survival client directory without BQ. At 960 EU, check ordinary idle with an empty input. Insert one quartz block and check Low EU with 64 EU missing from 1,024. Disable work and check the warning clears. Top up to 1,280 EU and re-enable work. The fixture injects another 4,096 EU during GT's retry countdown. Require the same window to show active, paused with the live buffer, active again, idle at 960 / 8192, then a blank reading on MK I power loss. In the MK I tooltip check that a 320 EU window with incoming packets is followed by one with no input and 320 EU spent. Check the pause tooltip and hand diagnostic. Expect 80 paid ticks before the interruption, another 196 at 16 EU/t and just four dusts. The MK I must pay for 456 ticks from 57 packets. Require both client and recipe markers.

On a fresh isolated loopback server use the same prerequisites as `quests` and run `gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-stall`. Before starting, require at least two decoded low-charge pages at 896 EU, no task credit and a 128 EU deficit on both the bound cover and direct tool readings. After the recipe starts and stalls, leave the macerator unpowered for twelve ticks after the countdown ends. Check the bound cover and direct tool readings, decoded pages at zero progress and the detached BQ task. Require no early credit, a second active interval and one completion after output. This uses a fake owner and test energy. It does not exercise a logged-in client or prove Survival sourcing.

For the [full server pack](#gtnh-290-with-gtnl), use a clean disposable flat world. Load the packaged GTIE mod and a separate local test mod made by reobfuscating the compiled Forge smoke classes with the same mappings. Pass `-Dgtie.smoke=`, `-Dgtie.questStall=true` and `-Dgtie.questStaging=<absolute directory of the twelve generated fragments>` to the server JVM. Check the same seven assembler batches and twelve detached tasks, the controller marker, normal shutdown and unchanged pack quest files. Keep the test mod out of distribution.

### Filtering a running machine

Keep the unfiltered recipe as a control. In another fresh directory run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=filter`. Repeat with `en_US`, `ru_RU` and `de_DE`.

1. After two `ACTIVE` updates the client cycles the state button in both directions and selects `IDLE` in one tick. Require the updating message and blank coordinates, status and EU in all 16 rows immediately.
2. Expect two distinct replies with sequence 1, zero matches and no rows. Check the localized filter message against the language file. The empty-network message would be incorrect here.
3. Reset with the `x` button. While waiting, all rows must stay blank. Require sequence 2 and one `ACTIVE` row with lower EU before the output arrives. The same window and nonce must survive both edits. The unfiltered sequence starts at 0.
4. In the same window, focus the coordinate field and type the machine's X Y Z with an extra trailing digit. Check that each accepted key hides the old result before the next client update. Expect two distinct empty pages at sequence 3 and the localized no-match message.
5. Backspace must hide that message immediately. Press Enter and select `ACTIVE` in the same tick. Sequence 4 must return the original sensor with lower EU. Compare the logged coordinates with the saved SENSOR position. Reset with `x`. Require an empty field and backing value, all states and an `ACTIVE` reading at sequence 5 before processing ends.
6. Require the same output, shutdown and saved balances as the recipe run, plus `survival-filter.passed`. The test uses the live ModularUI2 focus, key and button handlers with LWJGL 2. Mouse targeting, visual layout and LWJGL3ify text events still need separate checks.

### Searching across two pages

For [GUI-001s](forge-integration.md#gui-001s--locating-the-controller) check the MK I header on the empty network, then verify the same address with machines connected. Expect the actual controller block one block west of the first cable. On a disposable clipboard with `-Dgtie.smokeClipboard=true`, require `GTIE PASS: copied MK I` and the localized confirmation. The right button leaves the clipboard alone. A queued page turn, a pending search and the five-second interruption must remove the address and reject a click before the next tooltip draw. Repeat across EN/RU/DE.

For [GUI-001t](forge-integration.md#gui-001t--local-directions), the test player stands two blocks north of the first cable at the same height. Expect one block west and two south for the controller. In the repair profile the broken cable must show only two south. Verify absolute clipboard values, hide the hint while filtering and clear it after repair.

For [GUI-001v](forge-integration.md#gui-001u-and-gui-001v), hover over the first machine's coordinates on each unfiltered page. Expect three blocks south on page one. On page two expect one east, three south and one up. Both must identify the north cover in full. Check that a page turn clears the hint and that power loss removes directions and the cover side even while copying remains available. The stale profile must show no position tooltip on expired samples.

GUI-001f uses the position widget’s right-click handler. A click on a blank or pending row must be ignored even when clipboard checks are off.

GUI-001d and CONTENT-001c use the same run. The pages fixture uses flat seed 8 for negative X and Z on both pages. Check the eight localized instruction lines on the two actual item stacks before placement. On an isolated display with a disposable clipboard only, pass `-Dgtie.smokeClipboard=true` to the game JVM (for instance via `JAVA_TOOL_OPTIONS`). This opts into overwriting that display's clipboard. Require two `GTIE PASS: copied` lines with different signed triples matching the first saved host on each page. The test invokes the rendered cell's press handler and reads back the clipboard through Minecraft. Check that the translated prompt becomes confirmation and that a pending page change, empty cell and new search leave a sentinel untouched. Mouse targeting and visual layout require separate checks.

GUI-001c checks the first energy cell’s ModularUI2 tooltip on the live panel. Expect 0 / 8192 EU on page one, 128 / 8192 EU on page two and the corresponding localized charge. The tooltip must clear during a search and on power loss. For visual QA hover over a live row in each language, then hold the pointer still as readings change. Check a zero-capacity machine for the localized no-storage message. The automated check builds the widget tooltip directly and does not inspect pixels.

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=pages` on the same private display in a fresh directory for each of `en_US`, `ru_RU` and `de_DE`. Retain the single-machine idle, recipe and filter runs as controls.

1. Repeat steps 1–4 of [Survival client placement](#survival-client-placement). Once the owner sees the unpowered machine, the integrated server adds 16 cables and 16 north-covered MV Macerators one level higher, extending east. These extra items and the finite GT input packets are supplied by the test.
2. Before power arrives, right-click All states and open page two of No reading. Require 17 matches, a last row with NO_POWER and blank EU.
   - For [GUI-001ad](forge-integration.md#gui-001ad-and-gui-001ae) enable `-Dgtie.smokeClipboard=true` only on a private display. Check the 16 EU shortfall, MK I location, offset from the player and left-click copy. Withhold updates for five seconds and require a blank cell and an ignored copy. Restore the feed, disable the MK I and verify the enable prompt and copy. Enable it again. Each transition must reject the old prompt before the tooltip is rebuilt.
   - Supply the MK I. The first 128 EU must cancel the pending copy and show the READY waiting hint. As polling resumes, the same query must shrink to one partial page and then zero rows. Check the localized no-match message and blank cells.
   - Right-click three times from No reading for [Nearest first](forge-integration.md#gui-001u-and-gui-001v). The upper machine one block east of the original machine was bound last. Expect it to move from page two to row two, tied with the first machine. Check the order of all 17 hosts. Press `>` for the farthest machine, 15 blocks east of the original.
   - For [GUI-001q and GUI-001r](forge-integration.md#gui-001q-and-gui-001r), left-click Nearest first to select Lowest charge. This also brings the last bound machine next to the original machine. Both have 0 EU. All other machines have 128 EU. All capacities are 8192 EU.
   - Left-click to select Empty buffer. Verify two matches and both localized filter hints. Reset and select NORTH. On page two right-click the live 0 EU value (GUI-001ab). Expect both empty machines across all faces, with no repeat action. Right-click `x` and verify NORTH on page two without displaying the intermediate page. Repeat the shortcut, inject one 128 EU packet into the last machine on the server and require just the original machine in the results.
   - Reset and press `>` for the last host alone. Check the second-page footer, its 128 EU and 45 empty cells. Record its X coordinate and press `<`.
3. From page one type that X and press Enter. While waiting, all 48 cells must be blank. Require one result. Right-click its 128 EU value (GUI-001ac). Require a blank search field and 17 matches in Lowest charge with the empty machine first. A positive reading in this view must ignore repeat clicks. Right-click `x`, verify the X field and wait for the original result. Right-click its position. Check the signed triple in the search field, a blank panel while waiting and one matching IDLE host after confirmation.
   - For NET-002d/e, supply 72 packets of 128 EU followed by 1, 31 and 128 EU on consecutive ticks. At 8064 EU the MK I accepts one amp. At 8065 it advertises zero. Verify the full terminal tooltip against each decoded balance, including the remaining whole ticks. Require the space warning to appear above 8064 EU and clear as the buffer drains. A pending filter or interrupted feed must clear all MK I details.
4. After 586 paid ticks the MK I must stop. Check the same address with NO_POWER and blank energy, then reset with `x`. Check the six footers (wire sequences 13–15 and 18–20) and 16 NO_POWER rows out of 17 with blank energy. Return to page two and right-click the last machine. Right-click `x` to restore the previous search. Require `GTIE PASS: restored page two`. The client must never draw the intermediate page at sequence 23. Sequence 24 must show just the last host on page two.
5. For GUI-001z right-click the NO_POWER status on page two. Require a localized prompt in EN/RU/DE, blank rows while waiting, all 17 sensors in the state filter at sequence 25 and no recursive click. For GUI-001aa follow the first position and verify one machine. Right-click `x` twice, waiting for each result. Require the 17 state matches at sequence 27 and the original page two at sequence 29. Sequence 28 stays hidden. Require `GTIE PASS: page two -> NO_POWER -> machine -> NO_POWER -> page two`.
6. Select Empty buffer again and require zero matches at sequence 30. For GUI-001ae right-click the MK I header to list all 17 NO_POWER sensors at sequence 31. Right-click `x` and require the previous empty filter at sequence 32 with no further return point.
7. After shutdown require `survival-pages.passed`, `survival-client.passed`, the saved level and registry. Match all 36 node UUIDs to their tiles or covers. Check the owner's inventory, 17 NORTH covers, the unique logged X on the last bound upper machine and unchanged machine balances.

### Interrupting terminal updates

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=interrupt` on a private display with a fresh directory for each of `en_US`, `ru_RU` and `de_DE`. Keep the [uninterrupted recipe](#running-the-macerator-in-the-open-terminal) as a control.

1. After two ACTIVE readings the integrated server captures due pages locally for the open owner session. Each captured page must still show ACTIVE. Consecutive balances must decrease by 64 EU every four ticks. Keep the client clock, server ticks, sampling and recipe running.
2. After five seconds without an update the client must hide all 48 cells and show `...` in the footer. Compare the logged warning with `gtie.terminal.interrupted` in the selected language. Right-clicking the previously visible ACTIVE status or charge must have no effect. Both tooltips must be empty. Reject an empty network, no matches or a pending query.
3. After at least three client ticks with the warning and over 5000 ms since the last visible update, let ModularUI2 deliver the next due page. Require the same read-only window and nonce, ACTIVE, a lower balance than the last withheld page and no warning. Check the normal recipe output, power loss and saved balances. Require `survival-interrupt.passed` plus both recipe and client markers.
4. This isolates a gap in terminal updates. Use the [stale sample run](#delaying-sensor-polling) for delayed polling. Test real network interruptions with a dedicated client separately.

### Delaying sensor polling

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=stale` on a private display in a fresh directory for each of `en_US`, `ru_RU` and `de_DE`. Keep the recipe and interruption modes as controls.

1. The integrated server retains the sample from the 44th paid tick of the quartz run. It skips polling for the next 116 ticks while the machine consumes 16 EU/t and the terminal continues sending pages.
2. At age 100 require ACTIVE and the original cached balance. At 101 require STALE, no reading and the original sample timestamp. On the first resumed poll, 117 ticks after the saved reading, check the new timestamp and the actual GT balance.
3. In the same read-only window expect repeated ACTIVE pages followed by at least two distinct STALE pages. Check the position, face and translated `gtie.terminal.stale` label. For GUI-001h require increasing server ages above 100 spaced by multiples of four ticks, plus the localized stale advice. The last page can reach 117 if sent before the resumed poll at tick END. Both decoded energy fields must be -1. The energy cell and its tooltip must be empty. The first fresh update must restore ordinary ACTIVE help. Right-clicks on the stale position or the previous EU reading must be ignored. A connection warning or loss of the row fails the run. Require ACTIVE again with the lower balance before the recipe finishes.
4. Check the ordinary recipe output, power loss and [saved balances](#running-the-macerator-in-the-open-terminal). Require `survival-stale.passed` plus the recipe and client markers.

### Live Survival quest line

Use the [isolated Survival client](#survival-client-placement) with a fresh directory and default BQ settings. Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=quests` once each for `en_US`, `ru_RU` and `de_DE`. This opt-in recipe variant adds BetterQuesting 3.8.92-GTNH and test-only translations. Keep the [detached snapshot reader](#client-check-of-the-three-solo-saves) and the ordinary `recipe` mode without BQ as controls.

1. The integrated server must see empty quest and line registries and edit mode off. The first rendered chapter must show the transceiver and its four immediate successors, with no quest or task complete. Require 12 matching IDs, 15 links, 26 translations, five localized event labels and no rewards.
2. The server adds two Data Transceivers and two Control Processors to empty slots alongside the five supplied equipment stacks. In `quests` it calls the GTIE login handler directly before inventory sync. Require only the first task detected, both transceivers intact and the quest itself still pending. This checks the handler in isolation. The separate [first-pair test](#spending-the-first-pair-after-adding-the-mv-chapter) exercises an actual integrated login. The server requests BQ inventory checks every 20 ticks while the prerequisites unlock. Require all seven retrievals before placement, no item consumption and no early event.
3. Repeat all ten interactions and the [quartz run](#running-the-macerator-in-the-open-terminal). BQ must credit the owner with power, connection and telemetry. On the second rendered screen require all twelve quest buttons and exactly ten completions. Diagnosis is available and expansion is locked.
4. After Save and Quit, reload the stopped database and the local owner's progress in detached registries. Require the same ten completed quests and tasks, positive timestamps and no claims or foreign credit. Require `GTIE PASS: BQ Survival`, `survival-quests.passed` and both ordinary recipe markers. The final inventory retains the two extra stacks.
5. Test a malformed profile only on a copy of the [seven stopped snapshots](#client-check-of-the-three-solo-saves). Add a second entry for the same player in a completed task's `completeUsers` list. The detached reader must reject the duplicate even if BQ would discard it.

As a negative control, repeat the command without moving the directory. Gradle must refuse before launching Minecraft. Check that the stopped save is unchanged. All Survival client modes exclude upstream resource acquisition, external authentication and a second player. The [crafted kit](#survival-assembler-kit) replaces the supplied GTIE items with GT Assembler outputs. Keep the separate [dedicated restart](#restarting-a-deployed-kit) and multiplayer checks.

### Survival Assembler kit

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit` on the [private display](#survival-client-placement) in fresh EN/RU/DE directories. Keep the supplied-item `quests` mode as a control. This opt-in integrated test uses the [network kit](#network-kit) recipes with the local Survival player as the owner of all seven Assemblers. The fixture supplies the machines, upstream materials, selectors, power and test site. It moves stacks through inventory APIs. Manual machine operation, upstream progression and full-pack tier gates require separate tests.

1. Start with the same five visible buttons and empty progress as the [live quest line](#live-survival-quest-line). Leave hotbar slots 4–8 and inventory slots 9–10 empty (zero-based). Require zero task and quest credit while the first two machines work, even when one output is ready.
2. Produce eight Data Transceivers and three Control Processors in four LV and three MV batches. Extract both actual stacks into slots 9 and 10 together. In `kit`, leave the stacks untouched and let BQ process the inventory change without fixture rescan requests. The processor task must first register on the server tick that completes the transceiver quest. Wait for the client to receive both stacks and for BQ to grant exactly the two corresponding retrievals. Both stacks must remain intact. Record both timestamps.
3. Transfer seven transceivers and all three processors out of the owner's inventory into the five remaining jobs. Require one spare transceiver and no processors. Check every batch, 22,800 LV EU and 144,000 MV EU spent in total. Deliver the cover, MK I, eight cables, terminal and tool from the output slots to the hotbar. The seven Assemblers must be empty except for zero-count selectors 11 and 12.
4. For the five outputs collected together, require the MK I and terminal tasks to register exactly when their respective prerequisites complete. Require seven non-consuming retrievals before placement. Use the ordinary ten client interactions, run the quartz recipe and stop on power loss. Require ten saved owner completions with the first seven timestamps intact, seven cables, one tool and the spare transceiver. Require seven `GTIE PASS: assembler` lines, `GTIE PASS: BQ Survival kit`, the client and recipe markers and `survival-kit.passed` containing the seven residual EU balances.
5. Run the [cold restart](#cold-restart-of-a-survival-quest-world) on a copy. On a separate disposable copy change one balance in the kit marker. The restart must fail without a success marker. Also check rejection of a missing or empty balance record and selection of the wrong profile.

### Starting with copper and steel ingots

1. In a fresh Survival copy with the MV chapter, use two LV Wiremills and one LV Bending Machine with selector 1. Turn three copper ingots into six single wires (1,200 EU), one of those wires into four fine wires (1,600 EU) and three steel ingots into three plates (4,032 EU).
2. Use three LV Assemblers. Make the pair with the four fine wires, one steel plate and a Basic Electronic Circuit. Drop the output for pickup and spend both transceivers in that tick. Use four single wires and two rubber plates for the cable batch, then the remaining steel plates and an LV Sensor with selector 11 for the cover.
3. Check for eight cables, one cover, one spare wire, no transceivers and 15,832 EU spent across all six machines. Restart a verified copy and compare inventories, selectors, six energy balances and personal completion times keyed by quest ID. Record any supplied ingredients, machines, scripted transfers and injected power separately from gathered materials.

### Making the LV Sensor for the first cover

Repeat the [ingot run](#starting-with-copper-and-steel-ingots) with seven steel ingots and two LV circuits in total. Bend seven plates for 9,408 EU. Reserve three plates and one circuit for GTIE. Use four plates (P), a Certus Quartz gem (Q), a Brass rod (S) and the second circuit (C) for the LV Sensor.

- In the dev client make both circuits with the [GT5 workbench recipe](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/loaders/postload/CraftingRecipeLoader.java#L1935-L1941). For each one place a steel casing between two resistors, a coated basic circuit board between two vacuum tubes and three single Red Alloy cables in the bottom row. Check that omitting the casing yields nothing. Spend one result on the pair and the other on the sensor.
- For the sensor use the GT workbench pattern `P Q`, `PS `, `CPP`. Omit C first and check for no output. Add C, take exactly one sensor and require an empty grid. Spend it on the cover. Expect 21,208 EU across six machines.
- In GTNH 2.9.0 check the [pack Assembler recipe](https://github.com/GTNewHorizons/NewHorizonsCoreMod/blob/9f108160f88f7d6ba7e20d830eeee760d7198144/src/main/java/com/dreammaster/gthandler/recipes/AssemblerRecipes.java#L3764-L3771) with the same ingredients in a seventh LV machine. Check the empty machine, load the inputs at zero EU and verify that the 256 EU warning clears at the threshold. Allow a recipe recheck. Require one sensor for 600 EU and 21,808 EU overall. Install the resulting cover once.

Both routes should leave eight cables, one spare wire and no unused sensor or transceiver. Record which route ran, the player type, any scripted transfers and all supplied materials and EU.

### From MV components to a powered MK I

1. Use an isolated Survival copy. Check the [GT5 MV Sensor](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/common/items/MetaGeneratedItem01.java#L4905-L4910) on the workbench with the LV pattern above. Use four Aluminium plates, a Flawless Emerald, an Electrum rod and an MV circuit. Check the [MV hull](https://github.com/GTNewHorizons/GT5-Unofficial/blob/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech/loaders/load/MTERecipeLoader.java#L2513-L2518) with an Aluminium plate between two Cast Iron plates, then an MV casing between two single insulated Copper cables. Omit the emerald and casing first. Each complete grid must yield one component and leave no ingredients.
2. Run the [GTIE recipes](forge-integration.md#content-001a) in four Assemblers. Make four transceivers (6,000 EU), two processors (48,000 EU), one tool with selector 12 (4,800 EU) and one MK I using both workbench outputs (48,000 EU). Verify 106,800 EU spent, one spare transceiver, one tool, no spare controller components and the selector intact. Wait for personal BQ credit on each prerequisite before spending it.
3. Place the crafted controller once. Require owner access, zero EU and no power credit. Connect one metre of insulated Copper to an MV 1x1 battery buffer and insert a 2,814 EU lithium cell. Check 39 paid ticks, 6 EU retained in the MK I and 2,122 EU in the buffer. On a cold copy compare all six balances, inventories, controller identity, registry and five BQ times by quest ID. The meter must start without history and settle at 0 received and 0 spent.
4. Record supplied components, the external power setup, test EU for the Assemblers, scripted workbench, transfers and placement separately from real gathering and logged-in Survival play. For a relocated dev client preserve the sibling `conf` directory with the three checked legacy mappings. CoFH opens a file chooser if it cannot find them.

### Spending the first pair after adding the MV chapter

1. In an isolated dev Survival world with BetterQuesting and no MV chapter, make exactly two transceivers in a GT LV Assembler. Leave both in the player's main inventory. Stop and back up the world. Append the chapter to a copy and verify that only the quest database changed.
2. Reopen with the same profile. Check personal task credit while the new quest is still absent from the saved active list. On the first server tick with the player present, transfer one transceiver into the cable recipe and the other into the cover recipe. Waiting until tick 30 can hide a missed login check. Save and quit before the first passive quest completion.
3. On a fresh copy require a completed retrieval task, a pending quest, an empty player slot and one transceiver per Assembler before supplying EU. Finish both recipes. Require eight cables, one cover, no spare transceiver and selector 11 intact. Check the three recipe costs of 3,000, 2,400 and 3,600 EU.
4. After a cold restart on another copy, compare the stacks, all three EU balances and all three personal completion times. Mark supplied inputs, power and scripted transfers separately from authenticated Survival progression.

### Spending parts on the pickup tick

1. Use the same isolated setup with the chapter already installed. Save with both transceivers still in the LV Assembler output and no retrieval credit. Keep the stopped source and compare its hashes before and after each copy.
2. Wait for the client to enter the world. Drop the two items from that output separately at the player. Check the inventory after actual pickup. One item must leave the task incomplete. On receipt of the second, move both to the cable and cover inputs by the end of that server tick. Check personal task credit before the transfer and save before supplying power.
3. Reopen a copy. Require both inputs, an empty source, no loose or carried transceivers and the same credit. Finish and collect the products. Compare the three recipe costs, outputs, selector and exactly three personal completion timestamps across another cold start as above.
4. The supplied-item `-PgtieSurvivalClient=repair` control also exercises a delayed collision and immediate pickup before any scheduled check. Require `GTIE PASS: pickup registers the pair before the next inventory check` and the existing repair checks. This control uses a scripted collision and supplied equipment.

### Collecting the kit from a chest

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-storage` in a fresh isolated client. This variant of the [Survival kit](#survival-assembler-kit) stages the real Assembler outputs in a vanilla chest and scripts server-side container clicks. It supplies the same upstream inputs and EU. Automatic export, manual clicks and authenticated dedicated play require separate checks.

1. Leave eight transceivers and three processors in the open chest for 20 ticks with zero credit. Transfer them to inventory. Require both stacks on the client, the first task within 12 ticks and two personal completions before closing the chest. Preserve all eleven items for routing.
2. Repeat with the five finished outputs. Require no new credit in storage, then seven personal completions before closing. Verify each exact stack transfer, empty cursor and empty chest. Deploy the kit and check ten saved completions, the spare transceiver and seven EU balances in `survival-kit-storage.passed`.
3. [Cold restart](#cold-restart-of-a-survival-quest-world) a backed-up copy with `-PgtieQuestProfile=kit-storage`. Compare the network, inventories, timestamps and balances to the stopped source.

### LV Assembler output through the Survival client

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-window` on a [private display](#survival-client-placement) in fresh EN/RU/DE worlds. Keep [kit](#survival-assembler-kit) as the inventory API control.

1. Let both component jobs finish without quest credit. The LV Assembler must contain eight transceivers after four batches costing 12,000 EU. Verify that the network site is out of range. The fixture moves the owner to a platform two blocks north of the Assembler.
2. Select the empty MK I hotbar slot, leaving any starter book untouched. Press Use and wait for the actual Assembler window to render. Check its owner, position, window ID and output permissions.
3. Left-click the output. The server must see all eight transceivers on the cursor, an empty machine output and no transceivers in the inventory. Hold for 20 ticks across a scheduled BQ check. Neither task nor quest may complete.
4. Left-click inventory slot 9. Keep the Assembler open until the personal retrieval task registers, allowing up to twelve server ticks without a fixture inventory scan. Require an empty cursor, unchanged machine EU and all eight items retained. Close the window, wait for BQ to complete the quest, then return to the network site and collect the processors. The fixture still supplies upstream inputs and transfers the other stacks.
5. Finish the usual kit placement and power test. Require `GTIE PASS: LV Assembler window`, `survival-kit-window.passed`, the client and recipe markers and ten saved completions. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language. Check that the original LV timestamp, spare transceiver and seven EU balances persist. Reject a plain `kit` restart of this source.

### Collect both component stacks through Assembler windows

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-parts-ui` on a [private display](#survival-client-placement) in fresh EN/RU/DE worlds. Retain `kit-window` for LV-only pickup and `kit` for scripted collection.

1. Follow the [LV window test](#lv-assembler-output-through-the-survival-client) through its first retrieval. Require eight transceivers in slot 9, an empty cursor and a closed window. The MV Assembler must have finished three processor batches at 120 EU/t for 600 ticks, spending 72,000 EU.
2. The fixture moves the owner from the LV platform to a second platform two blocks north of the MV Assembler. Open that machine with Use. Require a different window ID and resolve its output from the live MV machine. Keep the original transceiver stack, empty LV output, first unclaimed timestamp, starter slot and both EU balances intact throughout pickup.
3. Left-click the MV output. All three processors must stay on the cursor for 20 ticks without quest or task credit. Left-click slot 10 and close after the server confirms delivery. Require `GTIE PASS: MV Assembler window` and two owner retrievals. Only after the client has seen both stacks may the fixture route seven transceivers and three processors to the five remaining jobs.
4. Finish the kit and check ten owner completions. Compare the seven balances in `survival-kit-parts-ui.passed` against the controls. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language and verify both original timestamps, the spare transceiver and the empty processor slot. Reject `kit` and `kit-window` as restart profiles for this source.
5. On a separate disposable copy only, increase the fifth balance in `survival-kit-parts-ui.passed` from 6976 to 6977 EU. Leave the saved world intact. The cold restart must report `changed Assembler balances or replacement UUID` and leave no `quest-restart.passed`.

### Collect crafted Data Cables in the hotbar

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-cable-ui` on a [private display](#survival-client-placement) with a fresh EN/RU/DE world per run. Keep `kit-parts-ui`, `kit-window` and `kit` as controls.

1. Collect [both component stacks](#collect-both-component-stacks-through-assembler-windows) and let all five equipment jobs finish. The LV cable Assembler must produce eight Data Cables from four copper wires, two rubber plates and one transceiver in 80 ticks at 30 EU/t. Check that one spare transceiver remains and all three processors were used.
2. Use the cable Assembler from the north platform. Require a third distinct rendered window and empty outputs in both preceding machines. Hold all eight cables on the cursor for 20 server ticks. BQ must retain both component timestamps and grant no other task or quest.
3. Click hotbar slot 6 (zero-based). Require the eight cables in that slot only, an empty cursor, 704 EU remaining in the cable Assembler and exactly three unclaimed retrievals after closing the window. Check for `GTIE PASS: CABLE Assembler window`. The fixture now transfers the other four outputs, leaving slot 6 untouched.
4. Place one cable during normal network assembly and run the quartz test. Check seven cables, the tool and one spare transceiver in the saved inventory. Compare `survival-kit-cable-ui.passed` with the seven balances from the controls. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language and require the same ten timestamps. Reject the two-window profile for this save and vice versa.
5. On a separate disposable copy, change only the second entry in `survival-kit-cable-ui.passed` from 704 to 705 EU. Require the restart to fail with `changed Assembler balances or replacement UUID` and no success marker.

### Collect the Monitoring Cover and Configuration Tool

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-lv-ui` on a [private display](#survival-client-placement) in fresh EN/RU/DE worlds. Keep `kit-cable-ui` as the three-window control.

1. Follow [cable pickup](#collect-crafted-data-cables-in-the-hotbar) through the third retrieval. Return to the network site between nearby LV machines. Require each previous window to be closed and its machine out of reach before moving to the next platform. Leave the selected MK I slot empty for Use.
2. Open the cover Assembler and move its single Monitoring Cover to hotbar index 4. Require selector 11, 3600 EU spent and 784 EU left. Repeat with the tool Assembler and hotbar index 8. Require selector 12, 4800 EU spent and 864 EU left. Both integrated circuits must keep their zero count. Check five distinct rendered windows in total.
3. Hold each output on the cursor for 20 server ticks across a BQ scan. Require no premature task or quest credit, unchanged earlier timestamps, eight cables, one spare transceiver and no duplicate stacks. Keep the cover during tool pickup. Require `GTIE PASS: COVER Assembler window` and `GTIE PASS: TOOL Assembler window` with four and five unclaimed retrievals respectively.
4. Deliver only the two remaining MV outputs. Require seven retrievals before placement, one installed cover and the original tool after binding. Run the quartz test and check ten completions. Compare the balances in `survival-kit-lv-ui.passed` with the control. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language. Verify all timestamps, selectors, seven remaining cables and both saved inventory records.
5. Reject a `kit-cable-ui` restart of this source and the reverse combination. On a separate disposable copy change only the fourth balance in `survival-kit-lv-ui.passed` from 864 to 865 EU. The restart must report `changed Assembler balances or replacement UUID` and leave no success marker.

### Collect all seven Assembler outputs through windows

For every pickup check the [personal task](questbook.md#picking-up-parts-with-the-assembler-open) before closing its window. Expect seven `personal task before closing the Assembler` lines. Retain the 20-tick negative cursor checks, the final quest counts and the cold restart checks.

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-all-ui` in fresh EN/RU/DE worlds on a [private display](#survival-client-placement). Keep `kit-lv-ui` as the five-window control. The fixture supplies machines, upstream ingredients, power and movement and routes the two intermediate stacks into the equipment jobs.

1. Follow [LV equipment pickup](#collect-the-monitoring-cover-and-configuration-tool) through the fifth retrieval. Leave the MK I and terminal in their MV Assemblers. Require hotbar indices 5 and 7 to be empty and all five earlier credits unchanged.
2. Open the sixth window with empty hand at index 5. Collect one MK I (GT machine metadata 29300) into that slot. Require 48,000 EU spent, 5376 EU left and exactly six retrievals. Close the window and leave reach.
3. Select index 7 for Use. Keep the controller at index 5 and the starter manual untouched. Open the seventh window and collect one terminal into index 7. Require 24,000 EU spent and 3776 EU left. Each MV pickup must wait 20 server ticks on the cursor across a BQ scan without credit. Check `GTIE PASS: CONTROLLER Assembler window` and `GTIE PASS: TERMINAL Assembler window`.
4. Require seven distinct windows and seven unclaimed retrievals before placement, with no scripted output delivery. Deploy the kit, check telemetry, run the quartz test and wait for safe stop. Compare `survival-kit-all-ui.passed` with the control. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language. Check ten original timestamps, the owner, four nodes, the installed cover, tool, seven cables, spare transceiver and all seven Assembler balances.
5. Reject a `kit-lv-ui` restart of this source and the reverse combination. On another disposable copy change only the last entry in `survival-kit-all-ui.passed` from 3776 to 3777 EU. Require `changed Assembler balances or replacement UUID` and no restart success marker.

### Load one transceiver through the cable Assembler window

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-cable-input` on a [private display](#survival-client-placement) in fresh EN/RU/DE worlds. Keep [kit-all-ui](#collect-all-seven-assembler-outputs-through-windows) as the control. Machines, movement, power, upstream supplies and the other four equipment jobs' input transfers remain scripted.

1. After the two component pickups require eight transceivers in player slot 9, three processors in slot 10 and exactly two unclaimed owner completions. Open the empty LV cable Assembler with Use. Resolve its third recipe input and the player's slot 9 in the rendered window.
2. Left-click slot 9 to lift all eight. Right-click the machine input to place one, then left-click the original player slot to return seven. Wait for the server after each click. Require an empty cursor, the original three processors, unchanged starter item, zero EU and no cable credit. Look for `GTIE PASS: cable input window`.
3. Close the window and leave reach. Check the single input through precharge. Add four copper wires and two rubber plates without drawing another transceiver. The other jobs consume six transceivers and all three processors, leaving one spare. Require eight cables at 30 EU/t for 80 ticks and 704 EU left.
4. Reopen the same machine in a new window. Collect the cables and the four remaining outputs. Require eight distinct windows, seven retrievals in order, the original component timestamps and the same seven EU balances as the control. Deploy the kit, run the quartz test and verify ten completions after a [cold restart](#cold-restart-of-a-survival-quest-world) in another language.
5. Reject a restart with `kit-all-ui` and the reverse combination. On a disposable copy only, change the second balance in `survival-kit-cable-input.passed` from 704 to 705 EU. Require `changed Assembler balances or replacement UUID` and no restart success marker.
6. To check detection of a double withdrawal, compile a temporary copy of `RecipeSmoke` for one isolated test run. Let `Job.tick` supply the occupied input a second time by omitting the `windowInput` skip. After the successful input click, require `GTIE Survival: intermediate balance` before cable output and no client success marker. Restore and verify the original test classes before continuing.

### Load transceivers through three LV Assembler windows

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-lv-input` on a [private display](#survival-client-placement) in fresh EN/RU/DE worlds. Keep [kit-cable-input](#load-one-transceiver-through-the-cable-assembler-window) as the single-input control.

1. Collect both component stacks. Open the cable, cover and tool Assemblers in that order. In each window lift the stack from player slot 9, right-click one transceiver into the machine and return the rest to slot 9. Close the window and leave reach before the next visit.

   | Job | GT inventory index | Returned to player | Selector at pickup | EU left |
   |---|---:|---:|---:|---:|
   | Cable | 7 | 7 | none | 704 |
   | Cover | 6 | 6 | 11 | 784 |
   | Tool | 7 | 5 | 12 | 864 |

2. During these visits require zero EU and no progress. Each loaded machine must still contain only its transceiver. Keep three processors, the starter item and the two original unclaimed completions. Check all three inputs through precharge. At tick 41 the fixture adds the remaining ingredients and selectors, skipping each occupied slot. The two MV jobs consume four transceivers and all three processors, leaving one spare.
3. Reopen the same three machines for output, then collect the MK I and terminal. Require ten distinct windows, seven retrievals before placement and the same energy cost as the control. Movement, power, upstream supplies and MV input transfers remain scripted.
4. Deploy the network and run the quartz test. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language. Verify both inventories, selectors, seven EU balances, four network members and ten original completion timestamps. Reject either direction of a profile mismatch with `kit-cable-input`.
5. On a disposable copy change only the tool balance from 864 to 865 in `survival-kit-lv-input.passed`. Require a balance failure and no restart marker. Separately repeat the double withdrawal test above for the tool only. Require all three input visits to finish and the intermediate balance check to fail before any equipment pickup.

### Load two transceivers through the controller Assembler window

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-controller-input` on a [private display](#survival-client-placement) in fresh EN/RU/DE worlds. Keep [kit-lv-input](#load-transceivers-through-three-lv-assembler-windows) as the control.

1. After the three LV input visits, open the empty MV Assembler for the MK I. Lift all five transceivers from player slot 9. Right-click GT inventory index 7. Require one transceiver in the machine, four on the cursor and none in slot 9. Wait for the server to confirm this split before the second right click.
2. Check two in the same input and three on the cursor. Return the three to slot 9 and close the window. Require an empty cursor, three processors, the original starter item and exactly two unchanged owner credits. The three LV machines must still hold one transceiver each. All four machines must be idle and unpowered during loading.
3. Verify the four stacks through precharge. At tick 41 the fixture supplies the remaining ingredients without drawing the five loaded parts again. Movement, power, upstream materials, processor transfers and terminal inputs remain scripted. Require one spare transceiver and no processors. Check 120 EU/t for 400 ticks on the controller job. Reopen the same machine for the MK I with 5376 EU left.
4. Require eleven distinct windows and seven retrievals before placement. Run the quartz test. Compare `survival-kit-controller-input.passed` with the control. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language and verify the owner, both inventories, four nodes, ten original timestamps and seven energy balances.
5. Reject mismatched profiles in both directions with `kit-lv-input`. On a disposable copy change only the controller Assembler balance from 5376 to 5377 EU. Require a balance failure without a restart marker.
6. In a temporary test build change only the second insertion to a left click. Require the first split to pass, followed by a slot 7 failure before the input visit completes. Check that no success marker was written. Restore the original test classes before continuing.

### Load the terminal pair and verify all five Assemblers

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-terminal-input` on a [private display](#survival-client-placement) in fresh EN/RU/DE worlds. Keep [kit-controller-input](#load-two-transceivers-through-the-controller-assembler-window) as the control.

1. After the controller input visit, open the MV Assembler for the terminal. Lift the three remaining transceivers from player index 9. Right-click GT index 7 twice. Wait for the server to confirm one in the machine and two on the cursor, then two in the machine and one on the cursor. Return the spare to index 9 and close the window.
2. Check the three processors, both original unclaimed quest timestamps and the empty cursor. The cable, cover, tool, controller and terminal Assemblers must hold only 1, 1, 1, 2 and 2 transceivers respectively. Through tick 41 check all five stacks before the fixture adds any other ingredient. Movement, power, upstream supplies and processor transfers remain scripted.
3. Require a terminal at 120 EU/t for 200 ticks and 3776 EU left in its Assembler. Reopen that same machine for the last pickup. Check twelve distinct windows, seven retrievals, one spare and no processors before placement. Deploy the kit and run the quartz test.
4. Compare `survival-kit-terminal-input.passed` with the control. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language. Check the owner, both inventories, four nodes, ten original completion timestamps and seven energy balances. Reject mismatched profiles in both directions with `kit-controller-input`. On a disposable copy change only the terminal Assembler balance to 3777 EU. Require a balance failure without a restart marker.
5. In a temporary test build remove one transceiver from the terminal input at the start of `craftEquipment` on tick 41. Log entry to the cable job's ingredient supply block. Require a slot 7 failure before that log line and no success marker. Restore the original test classes before continuing.

### Load all three processors through the MV windows

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-processor-input` on a [private display](#survival-client-placement) with fresh EN/RU/DE worlds. Use [kit-terminal-input](#load-the-terminal-pair-and-verify-all-five-assemblers) as the control. Keep the same seven output visits and five input visits.

1. In controller window 6, return the three unused transceivers to player index 9. Pick up all three processors from player index 10. Right-click GT index 6 twice. Check one processor in the machine and two on the cursor, then two in the machine and one on the cursor. Return that last processor to index 10. Keep both transceivers at GT index 7.
2. In terminal window 7, return the spare transceiver to index 9. Lift the last processor from index 10 and right-click GT index 6 once. Require an empty cursor and empty player index 10 before closing. Both MV machines must still hold their transceiver pairs.
3. Through tick 41 verify all seven input stacks in the five equipment machines, the spare and the two original unclaimed retrieval timestamps. Only then supply the other ingredients. Movement, upstream materials and power remain scripted. Check all seven pickups, 22,800 LV EU and 144,000 MV EU spent, deployment, quartz processing and safe stop.
4. Compare `survival-kit-processor-input.passed` with the control. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language. Match both inventories, owner, four nodes, ten completion timestamps and seven balances. Reject mismatched profiles in both directions with `kit-terminal-input`. Change the processor Assembler balance from 6976 to 6977 EU on a disposable copy and require rejection without a restart marker.
5. In a temporary test build remove the processor from the terminal Assembler at the start of `craftEquipment` on tick 41. Log entry to the cable job’s ingredient supply block. Require failure at slot 6 before that log line, with no client success marker. Restore the original test classes.

### Safe equipment removal

1. Back up a stopped Survival world containing an owned MK I, terminal, cable and sensor. In a disposable control copy, use the player's server-side `tryHarvestBlock` with an empty hand on each of the three GTIE blocks. Require three refusals, zero drops and the original live tiles. Compare saved member IDs, positions, inventory and personal quest timestamps with the backup.
2. Restart a copy of that result. Verify all four members rejoin. Use a suitable pickaxe on the cable and terminal, then a GT wrench on the controller. If any links or charge remain, repeat on the same MK I in the opposite stance within 200 ticks. Require one drop per block, each endpoint released once and no registry entry after controller removal. Count both player inventory and ground items after shutdown.
3. In a separate copy, try an empty hand and a wooden shovel on the owner's covered macerator. Require the same machine, EU, cover ID and sensor reservation, no tool wear and no drops. A bare GT macerator must still pass the break event. Restart the protected copy and use a steel GT wrench. If charged, attempt removal crouched first and repeat standing within 200 ticks. Expect one machine carrying the original cover, no loose cover and no remaining sensor reservation.
4. The [repair profile](#survival-cable-diagnosis) tests four scripted empty-hand attempts on the powered network before the deliberate cable fault. Require localized messages for two pickaxe failures, the MK I and the covered machine. It also repeats valid steel wrench attempts without changing stance. Require unchanged tool, controller and machine EU, original membership and a usable terminal. Continue through the normal fault, repair and save checks.

#### Removing equipment during a registry fault

1. Use separate disposable copies of a backed-up Survival world. Truncate the registry in one stopped copy. Stage zero EU on the MK I and verify that no links are readable. Attempt removal with a steel wrench, then change stance and try again. Repeat on an owned monitored machine. Check the cable and terminal with a valid pickaxe. Require [server refusal](forge-integration.md#removal-during-save-failures) with no tool wear, drops or changes to the damaged bytes.
2. Try a sneaking GT crowbar on the Monitoring Cover and through the corresponding edge of an empty face. Simulate client prediction by detaching the cover on the client only. Verify that GT restores the cover to that side and the server retains the same UUID, energy and contents.
3. Restore from the complete backup. Trigger a write failure after a terminal edit. Verify that a previous warning cannot confirm removal during the failure. Restore the normal destination, save again and require a fresh warning when attempting to dismantle the MK I. Compare bindings, inventories, EU and BQ timestamps.
4. Start another copy of the recovered save. Remove the cover with a crowbar and the MK I with a deliberate stance change. Require an empty registry, one cover and one MK I across inventory and ground drops.

#### Protecting unfinished work

On an isolated Survival copy, try removing a linked MK I at zero EU. Change stance only after 201 ticks and require another refusal. Power it via [one metre of insulated copper](#physical-mv-power). Two standing attempts with the correct wrench must preserve both the machine and the energy balance. Break and reconnect the supply, checking the missing reading and its return.

With a Monitoring Cover on the MV Macerator, check the wrench warning while idle and charged, then change stance after starting a quartz recipe. The old charge warning must not confirm the new recipe warning. Let power run out. Try removing it at zero EU during negative progress. Save the stalled batch and restart a copy. Check all four UUIDs, the retained output and BQ timestamps. Confirm that the old warning cannot authorize a break. Restore power and require exactly four dust from the consumed block. Collect the dust. Confirm removal with a crouched attempt followed by a standing one, then use the opposite order on the MK I. Count the drops and check the registry after shutdown.

### Survival cable diagnosis

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=repair` on the [private display](#survival-client-placement) in a fresh client directory for each of EN/RU/DE. Follow the [quest setup](#live-survival-quest-line). Place the terminal directly north of the MK I. The single cable east of the controller now serves only the north-covered Macerator. Select the controller from above.

1. Supply a finite 9648 EU lithium cell. Complete the quartz recipe, show two post-recipe IDLE updates and wait for ten owner completions. Record the timestamps. The server removes the sensor cable without a drop to simulate a fault. The terminal must stay connected and the machine must stay loaded.
2. Require two distinct unfiltered DISCONNECTED responses for that same sensor. For GUI-001g and GUI-001m check the localized status, the removed cable's exact X Y Z and the copy prompt. Only on a disposable display with `-Dgtie.smokeClipboard=true`, require `GTIE PASS: copied host`. The position and status widgets must copy different triples matching the host and break. Right-click on the status, a filter change between hover and left-click and a click after repair must leave the clipboard untouched. Require blank energy and its empty tooltip with both decoded EU values at -1. For [GUI-001o and GUI-001p](forge-integration.md#gui-001o-and-gui-001p) right-click the status. Require the localized cable filter with the exact cable address, no face restriction and blank EU. During the pending update both row actions must be blocked. Right-click `x` and require `GTIE PASS: focused the broken cable` after the original unfiltered selection returns in the same window. Close the window. Use the player's hotbar and Use key to place a spare cable on the same block, bind it with the selected Configuration Tool and reopen the terminal empty-handed.
3. Require a new cable UUID. Before polling, the diagnosis task must still be incomplete, including after binding. Only the first fresh paid reading may complete the task. Verify a different window and nonce, ordinary IDLE help without the old coordinates and two new IDLE updates at 960 / 8192 EU. Expect 13 server-confirmed interactions, six cables left, 57 MV packets, 456 paid ticks, 2094 EU in the buffer, an empty MK I and a final blank NO_POWER row.
4. Require 11 completed quests and tasks among 12 rendered buttons. Expansion must be unlocked and incomplete. After Save and Quit compare all eleven unclaimed timestamps, including the original ten. The saved registry must match the four repaired members and exclude the old cable. Require `GTIE PASS: BQ repair`, `survival-repair.passed` and both recipe and client markers.
5. Preserve the stopped folder. Reuse and a lone repair marker must block a fresh run. The [ten-completion reader](#cold-restart-of-a-survival-quest-world) must refuse a repair fixture. Keep the ordinary `quests` mode as its input.

### Repair with an assembled kit

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-repair` in a fresh [isolated client](#survival-client-placement) for each of EN/RU/DE. Keep `kit` and `repair` as separate controls. This profile combines the [seven Assemblers](#survival-assembler-kit) with the terminal position and power supply from [cable diagnosis](#survival-cable-diagnosis). The fixture still supplies upstream inputs and moves stacks through inventory APIs.

1. Require the same twelve batches and EU costs as `kit`. Check that the seven retrieval timestamps survive placement and the quartz run. Record all ten owner completions before removing the live cable.
2. Follow the split, placement, binding and reopening checks above. Use the remaining stack of seven cables and the crafted tool. The owner must finish with six cables, the tool and one transceiver. Require `GTIE PASS: BQ kit repair`, eleven saved completions, the client and recipe markers and `survival-kit-repair.passed`. This test record contains the seven EU balances on the first line and the replacement UUID on the second.
3. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language. Match the new cable east of the MK I to the recorded UUID, owner and network. Verify all eleven timestamps, the inventory and the seven balances. On a separate disposable copy change just one hexadecimal digit of the recorded UUID. The restart must reject it without writing a success marker. Selecting the plain `repair` or `kit` profile must fail before launch.

### Survival network expansion

For NET-004w use the dedicated WEST fixture. Leave the cable against the cover bound and unlink the one beside the MK I. Check that the controller identifies the upstream cable. Deny access to each position separately and require the action to disappear. On the BQ server also break the upstream block, check placement in air, then binding of its replacement. Verify that inspection alone cannot arm recovery and that a fresh reading clears the hint.

For NET-004x leave the seventh branch cable loose through a controller power cycle. After power returns require 7/8, no recorded cut and the correct bind action. Denying access to the feed or removing the loose block must suppress the action. Restore the link, check 8/8 and verify just one owner completion.

For NET-004y unlink branch cable six after completion. With 6/8 reporting, repeat the MK I diagnostic on the same player every four ticks. Expect hosts six, seven, six, all pointing to cable six. A fresh session starts at six. Protect host seven for one request and expect six again. Restore access, expect seven, then bind cable six and require 8/8 with no stale hint. Check EU and loaded chunks on every use.

For NET-004u and NET-004v check the MK I at 7/8 with a split machine on the dedicated quest server. Require its coordinates, DOWN face, disconnected state and loose cable address. Hide the host after an owner change and clear the fault on recovery. Both dedicated profiles must hide protected and unloaded machines, suppress the hint when WEST still reports through a NORTH outage and identify STALE at 101 ticks without renewing the sample.

On the integrated client require two localized repair messages in order during the cable diagnosis. The first must direct placement and binding at the empty gap. The second must identify the existing replacement for binding. Require the original NORTH face and machine coordinates in each. Check that these simulated tool clicks do not grant the diagnosis task and that the first fresh reading clears the advice.

For NET-004s the integrated server forwards two actual tool replies from a simulated owner interaction while the terminal stays open. Require localized 7/8 then 8/8 in client chat. In the dedicated quest run check 8/8 with the prerequisite locked, 7/8 after owner replacement or a cable split and 0/8 when disabled. The diagnostic must never grant credit. Both dedicated profiles check sample ages 100 and 101, real chunk unload, denial and unchanged controller EU.

For NET-004t inspect the disconnected NORTH cover in the dedicated two-break scenario. Require the original repair address and no alternate while both links are down. After restoring WEST, deny access to WEST and check that its name and state are absent. Restore access and require WEST and IDLE through the chat codec with no copied EU.

Use `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=expand` in fresh EN/RU/DE directories on the [private display](#survival-client-placement). Keep `repair` as an independent control. Repeat the [cable diagnosis](#survival-cable-diagnosis) through the two recovered IDLE responses. Record the eleven unclaimed timestamps before expanding. Leave the repaired window open.

1. The integrated server supplies seven additional MV Macerators on a second level. Run seven cables east above the repaired cable and two around the west end. Check loaded air before placement. After GT initialization connect six north faces and a second cover on the west face of the first new host. Inject one 128 V packet per new machine, including the last one only when it joins.
2. Wait for two different unfiltered updates showing eight readings on seven positions. Require no expansion task or quest. Bind the last north face and check that the old samples are gone. Recount distinct positions from the paid polls. Require the task exactly when the eighth machine reports. Leave passive completion to BQ.
3. Check two updates with nine sensors on eight machines in the same terminal. Verify each row's coordinates, localized face, state and energy. Expect 960 EU on the original machine and 128 EU on each new machine. Require blank EU while waiting and on two NO_POWER updates after the same 456 paid ticks.
4. In the `expand` profile, combine No reading with the exact address of the first upper machine. Select WEST and then NORTH. Each response must contain just the selected cover with blank EU. Reset must restore nine rows in the same window. Require `GTIE PASS: WEST and NORTH isolated`. For GUI-001n use the position widget of the west cover. Right-click to show both faces at that address, right-click the west row again to isolate it, then right-click to recover both. Check the localized prompt, a blocked repeat while awaiting each response and blank EU throughout. Reset and require `GTIE PASS: position focus 9 -> 2 -> WEST -> 2 -> 9`. The test calls the actual widget handler. Mouse targeting and visual layout remain separate checks.
5. In `expand`, right-click All states five times. For GUI-001y require the localized 2+ covers label and help, both unpowered rows on the same upper machine with blank EU, then only WEST after filtering by face. Check 23 free slots throughout and nine rows after reset. Require `GTIE PASS: shared covers 9 -> 2 -> WEST -> 9`.
6. Check twelve completed tasks and quests on the rendered line. Preserve the previous eleven timestamps, the four repaired nodes and the additional nine cables and eight sensors. Require `GTIE PASS: BQ expansion`, `survival-expand.passed` and the recipe and client markers. Preserve the stopped directory for a cold restart. The branch uses GT placement and controller binding APIs. This test cannot establish unaided crafting or placement of the extension by the player.

### Expand a repaired Assembler kit

Run `gradle --no-daemon --console=plain runClient -PgtieSurvivalClient=kit-expand` in fresh EN/RU/DE [isolated clients](#survival-client-placement). Keep `kit-repair` and `expand` as independent controls.

1. Follow [repair with an assembled kit](#repair-with-an-assembled-kit) through the first eleven completions. Before adding the branch, check the seven Assemblers, the tool, six remaining cables and one transceiver. Record the entire player inventory.
2. Run [Survival network expansion](#survival-network-expansion) in that same session. The fixture supplies the upper level, including seven machines, nine cables, eight covers and their GT inputs. Verify the eleven unclaimed timestamps while the eighth host is still pending. The second cover on the first upper machine must give no credit.
3. After the first eight fresh machine readings and safe stop, require twelve completions with all prior timestamps intact. Check the original inventory, empty Assembler outputs, selectors and EU balances again. Require `GTIE PASS: BQ kit expansion`, `survival-kit-expand.passed` with the seven balances and replacement UUID, and the recipe and client markers.
4. [Restart a copy](#cold-restart-of-a-survival-quest-world) in another language. Compare all 21 nodes, including the repaired cable and nine supplied cables. Reject `expand` and `kit-repair` as restart profiles for this fixture. On a separate disposable copy, change one bit of `gtieCable.nodeLeast` on an upper cable only. Leave the registry unchanged. A restart must fail without a success marker.

### Cold restart of a Survival quest world

Stop the [quest client](#live-survival-quest-line) and set `fixture` to the absolute path of its preserved **client directory** with all three success markers. Use the same local profile. The client reads the GTIE language files. This mode copies the world and, for kit profiles, the assembly record. It does not stage or import quests. Use a fresh `run/gtie-quest-restart` directory, optionally with a regular `options.txt` containing e.g. `lang:de_DE`. Change languages between runs to check navigation with existing progress.

```sh
LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s '-screen 0 1280x800x24 -nolisten tcp' \
    gradle --no-daemon --console=plain runClient "-PgtieQuestRestart=$fixture"
python3 tools/check_quest_telemetry.py --restart \
    "$fixture/saves/gtie-survival" run/gtie-quest-restart/saves/gtie-survival
```

Choose the same profile for both commands. The default remains strict. Reject missing, conflicting or mismatched success markers before copying.

| Stopped client | Additional Gradle option | Additional checker option | Owner credits | Members / sensors | Expansion |
|---|---|---|---|---|---|
| `quests` | none | none | 10 | 4 / 1 | locked |
| `kit` | `-PgtieQuestProfile=kit` | none | 10 | 4 / 1 | locked |
| `kit-window` | `-PgtieQuestProfile=kit-window` | none | 10 | 4 / 1 | locked |
| `kit-parts-ui` | `-PgtieQuestProfile=kit-parts-ui` | none | 10 | 4 / 1 | locked |
| `kit-cable-ui` | `-PgtieQuestProfile=kit-cable-ui` | none | 10 | 4 / 1 | locked |
| `kit-lv-ui` | `-PgtieQuestProfile=kit-lv-ui` | none | 10 | 4 / 1 | locked |
| `kit-all-ui` | `-PgtieQuestProfile=kit-all-ui` | none | 10 | 4 / 1 | locked |
| `kit-cable-input` | `-PgtieQuestProfile=kit-cable-input` | none | 10 | 4 / 1 | locked |
| `kit-lv-input` | `-PgtieQuestProfile=kit-lv-input` | none | 10 | 4 / 1 | locked |
| `kit-controller-input` | `-PgtieQuestProfile=kit-controller-input` | none | 10 | 4 / 1 | locked |
| `kit-terminal-input` | `-PgtieQuestProfile=kit-terminal-input` | none | 10 | 4 / 1 | locked |
| `kit-processor-input` | `-PgtieQuestProfile=kit-processor-input` | none | 10 | 4 / 1 | locked |
| `repair` | `-PgtieQuestProfile=repair` | `--repair` | 11 | 4 / 1 | unlocked |
| `kit-repair` | `-PgtieQuestProfile=kit-repair` | `--repair` | 11 | 4 / 1 | unlocked |
| `expand` | `-PgtieQuestProfile=expand` | `--expand` | 12 | 21 / 9 | completed |
| `kit-expand` | `-PgtieQuestProfile=kit-expand` | `--expand` | 12 | 21 / 9 | completed |

1. Record source file hashes before launch. Require an empty live quest registry before opening the copy. Compare the owner, inventory and all positive, unclaimed completion timestamps before login, during play and after Save and Quit.
2. Require fresh inventory scans at ticks 1 and 205. At tick 270 all expected nodes must have rejoined with their original IDs. Compare the physical cable at every declared position with its saved UUID, owner and live connection. Expect one cable before expansion and ten afterwards. The owner's MK I must be inactive at 0 EU. Verify the installed covers and distinct owned machines. Expect 960 EU on the original Macerator and 128 EU on each additional one. The buffer must retain 2176 EU for `quests` and `kit` or 2094 EU after repair. For kit profiles also verify the seven Assembler owners, empty slots, selectors, residual EU and deployed inventory. The offline BQ checker alone cannot distinguish supplied equipment from crafted stacks. Each sensor must show `NO_POWER` without a reading. Check the unlocks against the profile.
3. Check the rendered line for twelve buttons and the expected number of completions. Require `GTIE PASS: BQ cold restart`, `quest-restart.passed` and the offline comparison of quest definitions and progress by UUID. Compare source hashes and the two `data/gtie_networks.dat` files.
4. A repeat run must refuse to overwrite the destination. Also try a recipe fixture without BQ, a linked source and a conflicting smoke mode. Check that source hashes still match. Move any previous destination aside while stopped. Test timestamp tampering only on another disposable copy.

This checks a reward-free chapter with supplied items on the integrated server. It cannot establish payout safety or remote login behavior.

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

For GUI-001w and GUI-001x require `GTIE PASS: terminal matches tool 254/31/3 with one unloaded sensor` after a real chunk unload. The same terminal must later match the controller at 254/31/3 before unlinking a cable and 255/31/3 after the cut under a filter. Reject a visitor and a revoked owner without sending another page.

For GUI-001s require `GTIE PASS: branch terminal located MK I`. The dedicated container must send the placed controller's position to its owner without increasing the loaded chunk count. No payload may reach a visitor, a revoked owner or a window after the controller unloads.

For [terminal recovery](forge-integration.md#gui-001k-and-net-003f--connecting-a-terminal), require `GTIE PASS: terminal setup, rejoin, private split and repair, cable retry`. Try the far cable before its neighbor. Check that all 256 cable slots remain available and that the same cable binds later. Use a second terminal behind the near cable. Disconnect the cable and require a repair hint only for the owner. A visitor or an owner who loses edit permission gets the generic denial. Check unchanged chunk count, zero message arguments and no window on failure. Rebind the cable and reopen without rebinding the terminal. Verify the wait hint on unload and setup after controller removal. The domain suite also checks both full limits, conflicting reservations and incomplete traversal.

For [NET-003l and NET-003m](forge-integration.md#net-003l-and-net-003m), require `GTIE PASS: early terminal, both protections`. Check the unique cable position, then no address when either face is protected, there are two candidates, a port is closed, ownership differs, or another network reserves the UUID or position. Require `GTIE PASS: extension SOUTH terminal and EAST cable` after the first cable binds. Check both options through the chat serializer, hide each in turn by denying a face and hide the terminal when four offline reservations fill the limit. Neither inspection should bind a block, change EU or load a chunk. With the northern bypass intact the western cable must be offered for rebinding. A split branch must offer no extension even beside the unbound cable. Repeat the existing probe on the chunk boundary while the other chunk is absent.

Require `GTIE PASS: single private closure` for [link loss during use](forge-integration.md#gui-001l-and-net-003g--recovering-an-open-terminal). Test the container check first on cable removal and the sender first on controller unload. Each must revoke the session and deliver one private hint with no arguments. No pages may follow. Check silence for a retired window, visitor, removal, revoked edit rights and distance failure. Repair must leave the old window invalid. Domain checks cover an upstream break without power, two cuts, a bypass, unload and a position claimed by another network.

On the ordinary dedicated smoke, require `GTIE PASS: west cable hint`. The owner tries binding an installed cover before its two cables. For [NET-003p and NET-004j](forge-integration.md#net-003p-and-net-004j) require `GTIE PASS: ordered cable and cover hints`. Check both positions in order from the MK I on the cover and only the first position on the far cable. A protected join or a single remaining slot leaves the cover with only its west face location. Require generic cable advice for a closed input, a foreign owner, a second viable route, one slot or an offline UUID reservation. Verify unchanged bindings, inventory, EU, loaded chunk count and available slots on each attempt. The sensor stays unbound and another player gets a denial without arguments. Have a second simulated network reserve this exact cover UUID and face. Require `GTIE PASS: foreign cover reservation` with no message arguments, no EU debit and unchanged declarations. Release the test reservation, bind the two cables outwards from the selected MK I and retry the same cover. Require a fresh reading after power arrives.

Alongside the tool checks, single-run mode also requires seven `GTIE PASS: assembler` lines before the success marker. `RecipeSmoke` uses literal ore names, GT items and GTIE stacks. It supplies a concrete Basic Electronic Circuit for the transceiver and two Good Integrated Circuits for the processor. It queries the recipe map with full batches, each ingredient short in turn, and at one tier below the required voltage. It expects exactly one match for the full batch and none for the negative cases. Four LV and three MV single-block assemblers run in parallel above spawn at Y=144. The fixture supplies inputs and packets through the GT tile API. It verifies actual output quantities, timing, EU/t, injected minus remaining EU, empty inputs and unchanged selectors. It removes the test machines. Keep the assembler checks concurrent with the chunk unload wait. WorldServer stops ticking tiles after 1200 ticks without players or persistent chunks. Save, restore and migration modes omit these jobs.

For the client check, open each [network output](forge-integration.md#content-001a) in NEI in a disposable Survival world. Verify the Assembler page, ingredients, selector, output count, EU/t and duration. Use the actual GT machine item with metadata 29300 for the controller. In the full pack, also source each ingredient through normal progression, craft the whole network without commands and repeat with GTNL. The isolated tests supply items and do not establish that progression.

For the full-pack Survival check, make the same [network kit](#network-kit) from normally obtained components. Use LV machines for the LV recipes and MV machines for the MV recipes. Account separately for the cost of upstream components, cable losses and controller operation. Verify that one transceiver remains before placing and binding the network.

The cover fixture sends sneaking clicks through Forge's server interaction manager. It places a sensor on the north input face of the controller before injecting EU, checks active/idle and stored EU against the expected tick sequence and denies readings when ownership changes. Single-run mode also uses an MV macerator 48 blocks east of spawn. It checks two distinct faces, duplicate and unauthorized placement, item counts, the cover's I/O permissions, malformed and future data, identity after replacement, an unloaded target and one item returned per GT detach. The timing line reports elapsed nanoseconds for successful controller readings only. It does not measure server TPS or multiple networks.

Cable checks use the internal controller operation and two Forge fake players. They exercise ownership, dimension, reciprocal faces, a duplicated UUID, bad or future NBT, a gap, removal and explicit rejoin. A lookup 16,384 blocks away must reject the target, leave its chunk unloaded and preserve the loaded chunk count. These checks cover the internal binding path, including during save and restore.

In single-run mode also expect `GTIE PASS: server polling` and `GTIE PASS: tool authorization`. A separate fixture uses two Forge fake players and `ItemInWorldManager.activateBlockOrUseItem`, including the Forge event bus and held stack copies. It checks selection, diagnostics, cooldown, edit and range denial, protected interactions, explicit split/rejoin and replacement of the controller. The fixture straddles the eastern edge of the spawn area in the disposable world. The terminal stays in the last chunk whose center is within 128 blocks of spawn. The macerator is in the next chunk. The fixture requests a normal unload of the far cable chunk and checks that a binding attempt leaves that chunk absent. Hodgepodge 2.7.216 may protect newly generated terrain for 600 ticks. Waits vary by world. One run took 547 additional ticks. The fixture allows up to 640 additional ticks for the actual Forge unload event and requires a matching load event on restoration. Only the test fixture explicitly reloads the chunk to verify identity and automatic rejoin. The fake player does not keep the machine chunk loaded across autosaves. From the rejoin at fixture step 53, both test profiles hold the already loaded chunk with a Forge ticket through the controller switches, ownership checks and any BQ sequence. Verify that the original cable remains live at step 65. Release the ticket before requesting the real unload at step 79. After the load event and cold identity checks the repair fixture takes a separate ticket to prevent eviction during autosaves. The fixture clears the far blocks and releases the ticket before starting the replacement controller. Do not use a production world. Real networked players and third-party claims require further tests.

For NET-002c check the server’s `GTIE PASS: read-only` results on the covered MK I. At 15 EU expect low power, at 16 ready, after the paid tick running at 0, then disabled at 128. Changing the owner must yield denial without EU. Restoring ownership and power must report 112 EU. Every click must leave the charge and work flags unchanged. A bare macerator retains the ordinary idle diagnostic.

For NET-002d/e check the tool reply after Minecraft chat serialization. The same sequence must report reserves of 0, 1, 0 and 8 ticks. At 8064 EU expect 504 ticks and no space warning. At 8192 EU expect 512 ticks and a shortfall of 128 EU. After cold restore at 8176 EU require 511 ticks, a locked input hint and a shortfall of 112 EU. Denied and unverified controllers must expose no hints. Recheck charge, work flags and the input lock after inspection.

For [NET-004i](forge-integration.md#net-004i), verify exact stored and maximum EU on the idle cover at age 97, the original snapshot at 100 and no reading at 101. Also check denial after an ownership change, lack of power and a split. In quest mode require `GTIE PASS: active cover sample` during the quartz recipe. Inspecting either state must leave the sample and both EU balances unchanged.

For [NET-003o](forge-integration.md#net-003o), require `GTIE PASS: EAST cover offered`. Probe the second cable with a west-facing cover on the machine to its east. Confirm the chat codec preserves the option. Hide it when the west face is denied, the host changes owner or an offline declaration reserves the sensor. Verify no change to EU, chunk count, sensor identity or binding.

For [NET-003s and NET-003t](forge-integration.md#net-003s-and-net-003t), require `GTIE PASS: ordered terminal hints and unselected lookup`. Before selection, a fresh owner gets the MK I address through one unbound cable. Denial, competing cables, closed ports, a foreign owner or an offline identity reservation hide it. After selection, check both addresses from the MK I outwards. A protected first join, closed input, foreign first cable, competing route, one free slot or reserved first cable must leave only the local cable address. Check EU, slot counts, unbound nodes and loaded chunks.

For [NET-003q and NET-003r](forge-integration.md#net-003q-and-net-003r), require `GTIE PASS: new cable lookup and MK I options`. Repeat the lookup in one fresh owner session. Check direct and cable-fed paths, two contacts to one MK I, two distinct controllers, denied faces and the last free cable slot. Confirm the east cable option is hidden when the port is blocked or the cable cannot bind. Check unchanged slots, charge, stack and chunk count.

For [NET-003n](forge-integration.md#net-003n), require `GTIE PASS: fresh owner located MK I`. Use another Forge fake player object with the same owner profile and no previous selection. The same coordinates must appear separately at the cable, terminal and cover. Hide them for a visitor, a protected controller or a split. Check the repair restores the hint without selecting the controller. This simulates a fresh tool session only. Keep real login and reconnect in the dedicated server plan.

For NET-004c require `GTIE PASS: owner cover probe`. A repeated click on the covered edge reports idle, then no power when disabled. A visitor receives no state. After disconnecting an upstream cable, inspect the bound cover and require a broken path. Reconnecting the cable must restore the same sensor without a rebind or an extra poll.

For [NET-004h](forge-integration.md#net-004h) require `GTIE PASS: unbound EAST only`. With WEST and NORTH linked, the local center diagnostic must list only the unbound EAST cover. Protect EAST and expect no face names. A visitor must not receive the owner's reading or directions. Check the same live snapshot, loaded chunk count, EU balance and sensor count. An earlier diagnostic on WEST with a conflicting offline reservation must also hide the face.

For [NET-004g](forge-integration.md#net-004g) require `GTIE PASS: linked WEST and NORTH`. Bind a second cover on NORTH and leave EAST unbound. Inspect WEST and round-trip the owner's chat message through the Minecraft serializer. Expect WEST and NORTH only. Denying NORTH must hide it, denying WEST or using a visitor must disclose no faces. Detach NORTH and verify only WEST remains. Compare the original sample, charge, sensor count and loaded chunks before and after each probe.

For NET-004d require `GTIE PASS: cover age`. The fixture defers this network’s polls before the chunk unload. Age 100 still gives IDLE. At 101 the owner gets only the age, a visitor gets no details, and the click leaves EU and the sample time unchanged. Require a fresh sample at 102 and an ordinary IDLE response on the next tool check.

For NET-003e require `GTIE PASS: sensor located removed upstream cable`. Unbind the cable near the MK I and inspect the still-bound cover beyond the second cable. Only the owner should get the first cable’s X Y Z. Reconnect and verify the original sensor reports IDLE. The domain tests cover bypass and unload without a repair hint.

For NET-004e require `GTIE PASS: cover detected 1 EU shortfall`. The first 15 EU cannot run the MK I. A probe at the cover must report 1 EU missing. Another 113 EU brings the total supply to 128 EU. After a live reading, disable the MK I with charge remaining. Repeat the probe and require only the instruction to enable it. At both stops verify visitor denial, binding identity and unchanged charge.

For NET-003d require three `GTIE PASS: MK I free slots` lines. Check 256/32/4 on first selection, 254/32/4 after cover removal and 254/31/3 with the far cable and sensor unloaded. Verify no chunk load during the query and no counts in the visitor’s denial.

For GUI-001q/r require `GTIE PASS: private empty NORTH`. Filter the empty macerator by exact position and NORTH face. Switch to Lowest charge for both covers. For GUI-001u select Nearest first and require `GTIE PASS: private nearest` with WEST still before NORTH. Reject a visitor and an early query. Require unchanged controller and machine EU and loaded chunk count. Disconnect both branches, replay Nearest first and verify zero matches without a new acknowledgement. Switch to Lowest charge and verify that both disconnected readings stay hidden.

For GUI-001o require `GTIE PASS: two cable breaks` and `GTIE PASS: private WEST break query`. On one host isolate the NORTH and WEST covers by disconnecting different cables in separate completed traversals. Select the WEST break. Reject a visitor, an early query and a replay. Only WEST should match, with no EU or chunk count change. Repair WEST and require zero matches at its cable address. Clearing the address in Cable break must still find NORTH. Revoking access must close the next window before acknowledging a break query.

For GUI-001y reject a visitor, then require the owner’s 2+ covers query to return WEST with live telemetry and NORTH with a cable break and no EU. Narrow to WEST, manually unlink NORTH and confirm the same query becomes empty with WEST still connected. Require `GTIE PASS: shared covers WEST live`. For NET-004r verify the MK I selection through the chat codec. Expect one host and one extra slot before unlinking, no shared-slot hint afterwards, then 31 hosts and one extra slot at capacity with 30 unloaded sensors.

For [NET-003i and NET-003j](forge-integration.md#net-003i-and-net-003j) require `GTIE PASS: cable junction NORTH WEST EAST` and `GTIE PASS: cable unload, hidden ports`. Check the serialized chat components. For NET-003k verify the neighbor types in the decoded chat. The far cable must report data cables to the north and west and a monitoring cover to the east. The near cable must identify the controller to the west. Deny EAST on both cables and require only NORTH with no route. Deny NORTH alone and require WEST and EAST with the route WEST. Cut and restore the direct path and require WEST → NORTH → WEST. On chunk unload the near cable must see only the MK I, or no visible connections if WEST is protected. After rejoin, replace the eastern machine with one without a cover and connect the branch terminal to the south of the far cable. Cutting the direct path must leave only SOUTH alongside the original repair location. Removing the branch after repair must leave only WEST. Preserve the sample, loaded chunk count and EU during inspection.

For NET-003c and NET-003h require `GTIE PASS: owner probe` and `GTIE PASS: downstream cable located upstream break`. Inspect the far cable with the selected tool, unbind the near cable and inspect the far one again. The owner should see the path change from intact to split and back after reconnecting the near cable. Require the near cable's exact coordinates on the split without an EU debit or a chunk load. Check the same far binding and UUID, no status or coordinates for a visitor and an intact path on the rejoined terminal.

Expect `GTIE PASS: terminal container` in single-run mode. ModularUI2 skips fake players in `GuiManager.open`, so the test constructs the actual server container directly. It checks no inventory slots, denied wire openings and foreign access, live macerator EU, power loss, duplicate updates, exact eight-block range, edit permission loss, terminal unload/rejoin and controller removal. With `-PgtieSmoke=quests` also require `GTIE PASS: terminal break location` for the missing cable two blocks upstream from the sensor. The domain suite covers 0, 17 and 32 rows, stale values, the four-terminal cap, request replay, malformed fields and payload bounds.

For a client test, bind an owned terminal beside the MK I or a cable. Right-click with an empty hand, compare the coordinates, covered face and EU with the host, check empty and offline rows, navigate forward and back across 17 sensors, disable the MK I and move beyond eight blocks. Verify other players cannot obtain telemetry. Repeat with claims and the full pack. Dedicated fake players alone cannot verify the network transport, client rendering or multiplayer behavior.

For GUI-001b, expect `GTIE PASS: coordinate and state query after four ticks` from the single-run server. A query combining actual machine coordinates and NO_POWER must be rejected in the same tick and the next three ticks, then acknowledged once on the fourth tick as power drops. For GUI-001i/j require `GTIE PASS: private WEST break query` when a combined address, face and missing-reading query locates an upstream break. Check denial for another viewer and permanent closure after the owner loses edit permission. The domain runner also checks all 256 selector values, negative coordinates, filtering before pagination, state changes, malformed requests, coalesced edits and interrupted updates.

In an isolated client, find a position from page two by typing its X coordinate. Cycle the state filter in both directions, check a matching and a nonmatching state, then reset. Hover over status text in EN/RU/DE. With [polling deferred past 100 ticks](#delaying-sensor-polling) and updates still flowing, expect STALE and no EU. Separately [interrupt terminal updates](#interrupting-terminal-updates) for over five seconds. Expect the connection warning with no old rows, then a fresh page on recovery. Test against a dedicated multiplayer server separately.

The polling fixture links an MK I to an MV macerator through two cables crossing a chunk boundary. The west edge of the top face selects the covered side hidden by the cable. The owner binds through the Configuration Tool. Check that the network reports the actual macerator capacity and EU, refuses the second player and drops old values on disconnect or power loss. The test changes the owner, replaces the sensor, unloads and reloads the cable and machine chunk and removes the host. The test keeps the chunk absent across a retry, then changes the returning cable ports and the GT host owner. Both must stay offline until corrected. Expect fresh polling without a tool click after the exact identities return. A replacement machine needs a new explicit binding. The final fixture calls the controller unload callback before breaking the block and verifies reservation release and invalidation of the old tool selection.

`bash test.sh` also exercises a shared queue of 97 simulated networks with 194 sensors, duplicate and missed submissions, a stopped server and a sensor that throws. Check that the 64-slot global cap, two-slot network cap and age boundary at 100/101 ticks hold. This stress test covers domain behavior only.

`NetworkSavedDataTest` uses Minecraft NBT and a temporary save directory. It checks cold decode, rejected duplicate UUIDs and positions, unsupported schemas, wrong field and list types, and a truncated file. Minecraft logs the expected bad input during these negative tests. The damaged file must remain byte-identical after `MapStorage.saveAllData`. The single-run fixture also copies only the root identity into another MK I. It must refuse input and configuration without disturbing the original. Check that the far cable and cover remain declared but offline during chunk unload, and that root removal releases its reservations.

For a real stop and restart, use two successive launches in the same test directory with the same mod version. After `save`, archive the stopped world and UUID files and run `restore` on a disposable copy.

```sh
gradle --console=plain runServer -PgtieSmoke=save
gradle --console=plain runServer -PgtieSmoke=restore
```

Plain `save` also simulates stale offline UUIDs at the first cable, terminal and macerator cover. It reads the mismatched declarations back from disk before exercising [owner recovery](forge-integration.md#repairing-an-offline-link) through Forge with a fake player. Require `GTIE PASS: owner confirmed stale cable and terminal, five declarations, 8176 EU` and `GTIE PASS: owner recovered DOWN cover`. The first use must leave each reservation intact. A stray confirmation on the repaired cable must keep it connected. A stray confirmation on the north cover must leave both faces unchanged. Confirm on the lower edge to reconnect the bottom cover. After shutdown check all five declarations and the cold rejoin below. The restore fixture removes the test network at the end. Its final file must contain an empty v1 list.

In the same run, verify that a saved terminal at the cable site and a saved cable at the terminal site are both read back before repair. A confirmation on the wrong block must leave both declarations intact. Recover the cable first (253 cable and four terminal slots free), then the terminal. Require `GTIE PASS: offline terminal to cable and cable to terminal, 254/3 free, 8176 EU`. The next registry read must retain the two installed UUIDs and neither obsolete one. Check that the macerator rejoins through the repaired cable on `restore`.

Require `GTIE PASS: missing links, terminal slots 0/1/0, cable and DOWN only, 8176 EU`. The fake owner tries to bind another placed terminal at capacity. The tool locates a saved link at a loaded air block. Check refusal for an unloaded site, a foreign actor, a missed click on a live terminal and a site filled after preview. Confirm the release, read the registry back from disk and connect the new terminal. Repeat at the gap for a cable and the bottom cover of a missing host. Its north cover must remain reserved. The fixture removes its test links before the five-node restart check.

On the intact macerator check that a full MK I identifies a vacant cover face without changing membership. Save the stale NORTH declaration, keep DOWN connected and use the top face's north edge. Check cancellation on a missed click, denied edit, ownership change, newly installed cover and replaced declaration with the same UUID. Require `GTIE PASS: bare NORTH released, live DOWN retained, 30 to 31 free sensors, 8176 EU`. Verify five declarations on disk and a new macerator reading after restart.

Next, read back an offline cable reservation at the macerator. Inspect DOWN via the lower edge. Confirming on NORTH or losing edit access to NORTH must keep the old reservation and both installed covers. Confirm on DOWN with access restored. Require `GTIE PASS: offline cable to macerator DOWN, NORTH preserved, 254/31 free, 8176 EU`. The registry must contain the five live identities and exclude the former cable. Check the new sample on restart. Domain tests cover both previous device types and a sensor limit reached between clicks.

Leave the cable and terminal in place and save one obsolete Monitoring Cover for each site. Check the tool names NORTH at the cable and EAST at the terminal. Deny NORTH between the two clicks and require cancellation with both reservations intact. Restore access and confirm both separately. Require `GTIE PASS: former NORTH to cable and EAST to terminal, 29/30/31 free sensors, 8176 EU`. Read back five identities without the obsolete covers. Domain tests exercise every orientation, an additional reservation from the same or another network and a cover that returns before confirmation.

On a second MV Macerator with 128 test EU and no covers, simulate an old terminal occupying the last slot. The tool should locate the machine. Replace it between clicks, deny NORTH, change its owner and add a WEST cover in separate attempts. Each must cancel. Confirm again on the unchanged bare host, bind the waiting terminal, then check the old cable case. Require `GTIE PASS: bare machine retained 128 EU, terminal slots 0/1/0, cable released, five links`. Verify both obsolete links are absent from disk and the original five members rejoin on restart.

Simulate a move by saving the macerator's DOWN cover at its former coordinates in the registry while the installed cover retains its ID. Preview the move with the Configuration Tool. Occupy the old site between clicks, then deny one edit face in a separate attempt. Each cancellation must preserve the original offline entry. Confirm from the lower edge of the new host with both sites accessible. Require `GTIE PASS: moved macerator, same DOWN UUID, 31 free sensors, 8176 EU`. Check the registry on disk, then the new reading after restart. Domain checks also cover a changed feed, a competing reservation and a full network.

For a separate integrated Survival check, start from a stopped copy of the repaired network. Record the installed cover ID, connections and 11 BQ timestamps. [Remove the macerator](#safe-equipment-removal) with a steel wrench, finishing the break while standing. Collect the drop and place that stack with the same face against the MK I. Verify the old slot was released and the macerator starts empty. Simulate a stale save by restoring only the old sensor declaration in the copy. Require a localized preview and confirmation, then check the actual machine reading after a paid tick and again after restart. Compare both saves for a single cover and machine, the same sensor UUID, no loose copies and unchanged quest timestamps.

The first process leaves the machine disabled with 8176 EU and records the IDs of the MK I, its unbound input cover, both cables, the terminal and the bound monitoring cover on the MV macerator. The second must find exactly five declared members offline before the first tick. Check that the disabled controller accepts no EU, the old reading is absent and the owner and all six IDs survive. Before enabling, inspect the MK I with the tool. Require disabled and 8176 EU with the declaration still offline and input locked. On the first enabled tick expect 8160 EU, a connected path and an owner-only macerator reading from the current tick without using the tool.

The plain `save` run also backs up the five declarations, removes the old MK I normally, restores just the test registry and places a fresh MK I. Require zero inherited EU, locked input before the first tick, cancellation on a neighboring terminal and denial after an owner change. After confirmation, all five nodes must rejoin. The fixture supplies 64 MV packets and checks 8176 EU and a fresh macerator reading. It reinstalls the separate diagnostic cover and records its new UUID. Require `GTIE PASS: replacement MK I`. Cold `restore` must match the original network UUID and verify the installed devices again.

In the same dedicated run require `GTIE PASS: moved DOWN from owned machine at capacity`. At 32 sensors, replace the machine at the old site, revoke access, change ownership, occupy DOWN and introduce a second copy of the UUID on each host in turn. Each interrupted confirmation must preserve the offline slot. Confirm with DOWN vacant and a different cover on WEST. Check the original UUID at the new position on disk, WEST still installed, zero free sensor slots and the same 128 and 8176 EU.

#### Keeping a carried cover when a new block occupies its site

In the dedicated `save` run, check both `GTIE PASS: moved DOWN then bound CABLE separately` and the corresponding `TERMINAL` record. After the preview, change the waiting block's UUID, change its owner, copy a live cable UUID, replace its tile with the same saved identity or deny NORTH access. Each attempt must cancel without touching the slot. On a fresh confirmation check the original DOWN identity at its new host, 31 free sensor slots and no automatic binding. Connect the block separately and require six saved nodes and 8,176 EU in the MK I.

On a backed-up Survival copy, put an unbound Industrial Terminal at the old site and confirm the EAST transfer at the moved Macerator. Require four free terminal slots until the explicit connection, then three. Power the MK I through copper. Check readings and power loss, then restart and compare both identities, EU, item stacks and BQ times.

With all 32 sensor slots occupied, place an unbound Data Cable between the MK I and the bare Macerator's NORTH cover. Stage that cover's sole offline link at the cable. Preview the joint transfer through the top edge. Confirm on a different edge, replace the reservation with the same ID, deny NORTH access, replace the cable tile with the same NBT and exhaust the cable slots in separate attempts. Check the cover and cable stay unbound and the offline reservation survives. Confirm a fresh preview. Require `GTIE PASS: moved NORTH via new cable, 32 sensors, 253 free cables, 8176 EU` with both identities in the saved registry. Remove only the fixture devices before the normal controller replacement test.

On an integrated Survival copy, stage an EAST cover facing a new cable on its former site. Use the Configuration Tool through the east edge of NORTH. Check the localized coordinates and side, then confirm. Supply one test packet through the MV buffer and copper. Require live readings from both Macerators followed by power loss. Restart a copy and compare the registry, installed cover and cable IDs, inventory, loose items, EU and BQ timestamps. Supply power again and check both machines report without rebinding.

#### Starting a separate MK I

In the dedicated `save` run, `StaleLinkSmoke` stages a missing cable under a second MK I. Require zero input before the first tick and while blocked. With the original controller selected, test a missed confirmation on its live terminal, another face, denied NORTH access, changed ownership and a declaration changed to a terminal with the same UUID. None may free the slot. Confirm the fresh terminal preview. Require a saved one-node network with the new MK I's own UUID, five unchanged original nodes and one accepted 128 EU test packet after startup. Check for `GTIE PASS: separate MK I` and the subsequent replacement controller result.

For a former sensor, require `GTIE PASS: MK I freed NORTH`. Preview from above. Try the opposite edge, denied access, a newly installed NORTH cover, a second reservation and a replaced declaration with the same ID. Each attempt must leave the controller locked. Confirm the north edge and check that SOUTH stays installed, the old network still contains five nodes and the new UUID takes power only after registration.

For multiple missing covers, use offline DOWN and NORTH with SOUTH still installed. Preview NORTH through the top edge. Try confirming DOWN, rebinding DOWN with the same UUID between clicks, revoking edit rights and installing a NORTH cover. Each attempt must leave both links intact. Require `GTIE PASS: released NORTH only` on a fresh confirmation and read the saved registry before continuing. DOWN must still block a second network and EU input. Release DOWN separately and require `GTIE PASS: final DOWN released` with the original SOUTH cover and one accepted 128 EU packet.

On an integrated Survival copy, stage offline EAST and SOUTH with NORTH installed. Attach a charged MV buffer through copper. Select the original controller and release EAST using the edge of SOUTH. Stop with SOUTH still reserved, then cold-start a copy. Verify that the MK I stays locked, select the original controller again and confirm SOUTH. Compare the new UUID and installed cover across both saves. Check the original networks, inventory, quest timestamps, drops and energy balance.

On a separate copy of a stopped Survival world, use a staged offline cable reservation and [physical MV power](#physical-mv-power). Keep the new MK I connected for at least 60 ticks. Require zero EU and no power event while blocked. Select the original MK I, inspect the blocked one and confirm on the same face using the client. Require the localized cable coordinates and separate network warning. Check five packets, 39 paid ticks, 6 EU remaining and 2122 EU at the source. Cold-start a copy and compare tile and registry UUIDs, inventories, drops, energy and BQ completion times. Record staged equipment and dev client results separately from owner login and Survival crafting.

Repeat the physical power check with an offline EAST sensor instead of a cable reservation. Leave a SOUTH cover on the MK I. Confirm EAST through the east edge of NORTH with the copper cable still connected. Verify both the separate controller and the SOUTH cover identity after restart.

For a carried cover that blocks a new controller require `GTIE PASS: moved DOWN and started separate MK I`. Disable the waiting MK I, change its UUID, deny edits, add a second reservation and occupy DOWN between separate preview and confirmation attempts. Check zero input and no transfer. On a clean retry the original network must keep its five members including the reconnected cover. Check the independent one-node MK I on disk and one accepted 128 EU packet after startup.

In the [Survival client](#survival-client-placement) compare two backed-up copies with an EAST cover still on a moved MV Macerator and a staged offline reservation. At the old site use an owned second Macerator, then a blocked MK I on the other copy. Check both localized previews and confirm through the NORTH edge facing EAST. The first controller must take fresh readings from the new host under power and report no power when the supply runs out. After restart compare cover and controller IDs, sensor slots, EU, inventories, loose items and quest times. Account separately for any supplied test packets.

For two carried covers, require `GTIE PASS: moved NORTH, DOWN still reserved` before the final DOWN transfer. Replacing the pending DOWN declaration with the same UUID after the NORTH preview must invalidate confirmation. After a fresh preview, move NORTH and read the save back. Check both slots, the pending DOWN reservation, the unrelated SOUTH cover, zero input and no registered second controller. Remove only the extra test machine and its new link before finishing the original DOWN check.

On a stopped Survival copy, stage two offline links under one new MK I with EAST and UP installed on two reachable MV Macerators. Confirm EAST and save while UP still blocks startup. Restart on a copy, verify that the new controller still rejects EU and select the original controller again. Confirm UP. Check that both sensor UUIDs now resolve only at their new positions. Power the original MK I through copper and check both readings through power loss. Test the independent MK I separately. Restart again and compare IDs, EU, inventory, drops and BQ times with the backups.

#### Survival placement with an unreadable registry

For packed machines, compare a bare MV Macerator with a drop returned by GT's `getDrops()` with an EAST Monitoring Cover. On an unreadable copy the bare machine must place. For the packed one expect one warning, unchanged stack and cover data on both sides, no server tile, no loose items and unchanged damaged bytes. On a clean copy check one debit per machine, the same installed cover UUID and persistence after a cold restart.

Use two verified copies of a stopped Survival save. Truncate only the first copy's registry to eight bytes. On each client, right-click stone supports with named stacks of two Data Cables, Industrial Terminals, MK I controllers and ordinary GT MV battery buffers. Use the actual client item controller and check [placement protection](forge-integration.md#placing-equipment-in-survival) after the server replies.

- In the damaged copy require three localized warnings. Check that both sides show the three original named stacks and empty target positions without tiles or drops. The battery buffer must still place once. Check the damaged bytes after shutdown.
- In the restored copy require one debit per placement and matching owned tiles. Fail the next registry write, place another MK I and verify zero input until the retry succeeds. Check the new root identities against the chunks and compare all previous links, machine inventories, energy and quest timestamps.

#### First MV packet after a failed save

Use a verified copy of a stopped Survival world with a working MK I, cable, terminal and monitored machine. Record all node identities, inventory, energy and quest times. Unlink and rebind the terminal. Refuse publication as in the network save check below. Keep the original registry intact.

1. Place another MK I on a free site for that owner. Before it ticks, require zero input amps and zero acceptance of a 128 V packet. Connect the [one-metre copper line](#physical-mv-power) and supply the 2814 EU cell. Check the [waiting state](forge-integration.md#first-startup-after-a-failed-save) with the Configuration Tool. Disable and enable the new controller while the failure persists.
2. Wait at least 60 ticks. Require 2772 EU in the source, zero in the MK I, no UUID, network or power event for the new tile and unchanged links on the original network. Restore the write target and save. Leave the circuit untouched.
3. Count 130 EU spent per packet and 126 EU received. Require one owner power event per paid tick. Fail another save after two paid ticks. The registered controller must finish five packets and 39 paid ticks with 6 EU left and 2122 EU in the buffer. Retry and save both networks.
4. Restart a copy. Compare both network declarations with the actual tiles and check inventories, covers, drops, energy and quest times. During a new failure verify that an unloaded, declared controller accepts no input until it rejoins with the same UUID. Restore writes before shutdown. Keep scripted component placement separate from Survival crafting evidence.

#### Configuration Tool recovery after a failed save

Use independent, verified copies of a stopped Survival world. Keep the test player on solid ground and preserve the original registry. Use the refused-write setup below only inside a disposable copy.

1. Select the MK I, unlink the last cable to the terminal and inspect the disconnected terminal to preview a repair. Start a charged controller removal warning. Trigger a failed save and a successful retry without intervening clicks. Within 200 ticks, try both confirmations. Require neither a repair nor an unlink, and a fresh removal warning. Reselect the MK I, preview again and confirm the repair.
2. Unlink the terminal and fail another save. Try selecting the controller, binding and unbinding the terminal, unlinking a cable and a sensor and installing a spare cover. Check the [edit restrictions](forge-integration.md#configuration-tool-during-save-failures), including a repeated click within four ticks. Check the local machine and controller readings. Retry the save, reselect, rebind and restart. Compare all node identities, owner, inventories, EU and quest times.
3. In that restarted copy, stage a missing sensor with its reservation intact. Preview a spare refit before failing a save. Try the spare during the failure and immediately after retry. Require no installation or debit until a new preview. Then require one debit, one new sensor identity in the same slot and unchanged neighbors.
4. Separately truncate a copy of the registry. Repeat the blocked actions and local diagnostic. Check the damaged bytes, stored tile identities, inventories and energy after shutdown. Leave the backup untouched.

**[Network save warnings](forge-integration.md#network-save-warnings).** Use a disposable copy of a stopped Survival world with a bound terminal. Preserve the original registry. After load, have the fixture substitute a symlink to the previous file inside the copy so GTIE refuses to publish. Verify that a failed edit for a different owner sends no message. Select the MK I and sneak-right-click the terminal with the Configuration Tool. Save twice. Require one localized warning with no paths or exception text, no confirmation and an unchanged previous file. The login handler should repeat the warning for this owner while the edit remains pending. Exercise a real reconnect separately on dedicated.

Restore the regular file and save again. Require one confirmation and no further messages on a clean save or login. Restart a copy and check that only the terminal binding was removed. Rebind it and compare all IDs, owner, machine contents, EU, inventory and BQ completion times with the original. Treat the deliberately triggered server errors separately from unexpected errors.

For interrupted writes use a separate process on a copy of a populated registry. Keep an independent hash of the stopped backup. Interrupt a dirty save after gzip output starts and before the atomic move. Require a byte-identical published file and all prior nodes offline on cold decode. In another copy force a short write, check that the change remains pending, remove the fault and save again. Verify that only the intended edit survives restart. Never perform these fault tests on a live world.

For the reobfuscated JAR on [GTNH with GTNL](#gtnh-290-with-gtnl), use a separate disposable copy after [pack initialization](#keeping-the-mv-chapter-after-startup). On this test fixture only, stage the five smoke declarations at spawn, preserving relative positions and IDs. The controller and sensor stay offline. Use console test blocks for the cables and terminal. Removing a terminal with the wrong owner must leave the registry byte-identical. Place its matching counterpart and both cables. Remove just the far cable, save and stop. Back up and restart a verified copy. Remove the matching terminal and save again. Compare the exact remaining records (5 → 4 → 3), chunk tiles, quest database, defaults and original hashes after each stop. This checks permission matching on removal and persistence through Forge. It cannot demonstrate a player login, natural crafting or a working GT power route.

For a separate migration check, while stopped, make a disposable copy of the smoke world immediately after `save` and keep the fixture UUID files. Run `restore` on the original test fixture first. In the disposable copy only, move `data/gtie_networks.dat` aside, retain the v1 tiles and use that copy as the isolated smoke world. Run `gradle --console=plain runServer -PgtieSmoke=migrate`. The task refuses a present registry. Cold inspection must return unavailable without creating a root. On enable it must create only the matching root, leave existing nodes unclaimed, reject a foreign binding, accept the owner's explicit path and deliver a fresh reading. This simulates pre-registry v1 data. Never remove a registry from a real world. Crash recovery and migration from actual historic pack saves require separate backed-up tests.

The domain suite also checks sensor-first recovery, missing and cancelled submissions, failures, retry timing and independent limits with 17 networks and 272 offline cables.

## D00 S1 local stock

The dedicated save fixture includes StockSmoke. Require the marker `GTIE PASS: stock 48/40/4, refresh, exact NBT, conservation and revoked access`. The fake player checks a real vanilla chest, two stacks of steel plates, copper wire and LV circuits. Extra copper plates and renamed steel plates must not count. Reject stale and out-of-range edits, a fourth row, changed samples, forged openings, permission loss, a blocked lid, replacement and an unknown schema. Compare the chest before and after review.

Separately, in an isolated Survival copy, [set the three targets](forge-integration.md#d00-experimental-local-stock) to 128, 64 and 16 against 80, 24 and 12. Confirm all three gaps in the same window. Add 16 matching plates while the window stays open and verify 96 held and 32 missing. Withdraw the 16, restart on a copy of the stopped world and reopen without entering targets. Compare original player data, chest, samples, network IDs and BetterQuesting times. Distinguish fixture supplies from a real Survival craft. Do not count a local review as an accepted order.

## D00 S2 ME planning

In the isolated dedicated save run with AE2, require both the S1 marker above and `GTIE PASS: ME drive 80/24/12 to 88/24/12, access and power revoked, detached CPU 32/40/4`. The fixture supplies test energy, one drive and a 1k cell. It reads the real item monitor twice, adds eight plates, checks the next packet, revokes edit access and disconnects power. Separate tests deny each AE2 permission via the security interface. The detached AE2 cluster has 16 of 24 plates remaining. Count it once, exclude external and renamed outputs, and require 32 missing plates or 36 at six per batch. A suspended job or competing yields must not produce a guessed quantity.

In a Survival copy with the three saved goals, keep the original chest beside an independent ME Drive. Open [ME planning](forge-integration.md#d00-experimental-me-planning) using the tool. Check the drive coordinates, stock, pattern and CPU states. Change the ME inventory without touching the chest, verify live rounding, then remove power. The window must close. Compare the stopped copy with its backup. These staged supplies and CPU states do not establish a submitted or delivered order.

## D00 S3 ME orders

On an isolated dedicated save with AE2, require the S1 and S2 checks above and `GTIE PASS: ME orders 42/40, two IDs, stale plan, denial, replay and unresolved receipt`. The test installs two 1k CPUs and two processing patterns on a separate drive. It stages stock, materials and power. No processing machine is attached. Verify that revoked edit access and six extra plates invalidate separate previews before submission. Confirm 42 plates and 40 wires together, leave the circuit without a pattern, reject the same revision again and reopen. Expect two distinct standalone IDs, 86/24/12 held and 42/40/0 incoming. A synthetic interrupted intent on the third row must block submission.

In a backed-up client copy, check [the ME controls](forge-integration.md#d00-experimental-me-orders), confirm once, close the client and reopen a copy with an outstanding job. Compare the receipt to the saved CPU, amounts, goals, nearby chest, inventory, network and quest records. Test partial delivery against physical counts and require a fresh review after any withdrawal. A staged input or energy source does not qualify as S4. Keep the authorized, repeated Survival order and its manual baseline separate.

## D00 B1 apiary collection

With Forestry 4.11.40 installed, use the existing dedicated `save` smoke in an isolated world. Require `GTIE PASS: MV apiary cover assembled for 24000 EU, 59+5 combs once for 128 EU, full and denied paused, princess, drone and frame retained`. The MV Assembler receives staged ingredients and EU. Check the lower tier refusal, the unconsumed selector and the single output. Install that cover with the GT placer on a one-slot MV buffer powered by a test battery. The service call uses a fake owner on the server thread.

The [test line](forge-integration.md#d00-experimental-apiary-collection) must retain five combs with the owner record missing, edit rights revoked or room for only four. Free one more space and check the exact stack and energy delta over two calls. Keep a native princess in the breeding slot, a drone among the products and a frame in its own slot. Compare the installed owner, hive, chest and running ME jobs on a stopped backup and its cold copy. In a profile without Forestry check startup and the base network separately. Automated fixture calls do not prove owner login, live poll timing or a natural bee cycle.

## D00 B2 apiary restart

In the same isolated dedicated save run, require both `GTIE PASS: B2` lines from `ApiaryCycleSmoke`. The second line of equipment uses a test cover, seeded Forestry items, a flower and a precharged buffer. A fake owner uses the real Configuration Tool edge interaction. Refuse mixed lines, an unrelated drone, a last princess without a spare, a short reserve of two and revoked edits. Force the GT debit to fail after slot movement. Check all four original slots and EU. Confirm that stop and NBT reload leave collection only.

Compare an open native container with a princess, two matching drones and an unrelated drone against the same restored snapshot with repeat armed. Take the princess, insert her, right-click the two matching drones and insert one. Compare all slots, the empty cursor and the separate 128 EU service cost. Exclude equipment, sample setup and the enable action. This scripted comparison measures one ordinary click sequence, with no claim about the fastest shortcut or a human session.

Run Forestry's own server update loop on the test housing until two successive generations have completed. Check the queen after 100 updates, the generation tags, remaining drones, untouched samples and the charge for each pair and each actual product stack. Product yield can vary. After shutdown compare offspring, EU, holder and chest in the stopped backup and cold copy. Advancing the test tile within a tick leaves normal owner polling, elapsed play time and connected TPS unmeasured.

## Network kit

Use the [isolated server settings](#controller-monitoring-cover-cable-and-configuration-tool-smoke-test) and check the loopback port before each launch. Keep the independent single-run checks above. The kit modes run without BetterQuesting.

1. Start with no world at `run/gtie-smoke/gtie-smoke`. Run `gradle --console=plain runServer -PgtieSmoke=kit`. The fixture places four LV and three MV Assemblers at Y=144 above spawn. It supplies non-GTIE ingredients, selector settings and native voltage packets through GT's tile API. No player mines the materials or wires the machines.
2. The first two machines run four transceiver and three processor batches concurrently. The remaining five receive only the intermediates extracted from the first two machines. Each working tick must debit the specified EU and every batch must increase its output at the expected tick. Require seven `GTIE PASS: assembler` lines, `GTIE PASS: network kit`, `GTIE PASS: controller smoke kit` and a successful shutdown. The two stages must finish before the empty world's 1200-tick pause.
3. Preserve the stopped world with its `gtie-kit.passed` record of the seven remaining EU balances. Run `gradle --console=plain runServer -PgtieSmoke=kit-verify` on a disposable copy. On ticks 1 and 25 the test checks the saved machines without placing blocks, filling slots or injecting packets. Require `GTIE PASS: restored kit` and a successful shutdown. Move the world aside before other smoke modes.

| Tier | Batches | Energy spent |
| --- | --- | ---: |
| LV | 4 transceiver, 1 cable, 1 cover, 1 tool | 22,800 EU |
| MV | 3 processor, 1 controller, 1 terminal | 144,000 EU |

Expect eight Data Cables, one Monitoring Cover, one Configuration Tool, one MK I controller (GT metadata 29300), one terminal and one spare transceiver. The processor output and all consumable inputs must be empty. Selector slots retain 11 and 12 with count zero. Check all remaining slots for unexpected items.

For negative controls, try `kit` on an existing world and `kit-verify` on an unmarked test world. Both must fail before launch. On a separate copy of a successful kit, reduce only the cable output from eight to seven. Verification must fail on the cable slot without creating a new `controller.passed`. Never modify a real save for this test.

## Deploying a crafted kit

Preserve the stopped [network kit](#network-kit). Put a disposable copy with its `gtie-kit.passed` in the isolated server's world directory. Check the loopback port and run `gradle --console=plain runServer -PgtieSmoke=kit-deploy`. This consumes five Assembler outputs. Start from a new copy for every attempt, including after a failure.

1. Require both inventory and EU checks before extraction. The owner places the MK I, one cable and the terminal on supplied supports. The Monitoring Cover goes on the south face of the MV Assembler that made the terminal. The spare transceiver stays in its LV Assembler.
2. A second Forge fake player must fail to select the MK I with the crafted tool. The owner uses the same tool to select the controller and bind the cable, sensor and terminal. Both players use Survival interaction managers. Only the owner may read the server container.
3. Start without power. Supply a lithium cell with 2814 EU to an adjacent MV battery buffer. Expect a fresh idle reading, no values after unbinding the cable and fresh values after rebinding it. Five 128 EU packets buy 40 active ticks. Require five subsequent ticks without readings, 0 EU in the MK I, 2122 EU in the buffer and an empty cell. The owner retains seven cables and the tool. The visitor retains nothing.

Require `GTIE PASS: restored kit`, `GTIE PASS: deployed crafted kit`, `GTIE PASS: controller smoke kit-deploy` and successful shutdown. Gradle then renames the balance record to `gtie-kit-deployed.passed`. A second deployment on this world must fail before launch. On a separate copy with only seven cables in the output, expect failure before extraction. Move stopped worlds aside before other tests.

The fixture transfers stacks directly into the owner's inventory and supplies the supports, buffer and cell. It exercises Forge interactions and the server side of ModularUI2. Test resource acquisition, inventory transfers through a GUI and connected players separately.

## Restarting a deployed kit

Preserve the stopped [deployment](#deploying-a-crafted-kit) and put a disposable copy in the isolated server's world directory. Check the loopback port and run `gradle --console=plain runServer -PgtieSmoke=kit-restart`. The copy must include `gtie-kit-deployed.passed` and its own `data/gtie_networks.dat`. Never replace a missing registry or marker to make this test run.

1. Before the first tick, match the controller, cable, terminal and south cover to four offline declarations with the original owner. The MK I must be empty and refuse input. No terminal session or cached reading may survive. Verify all seven Assembler inventories and EU balances.
2. Without using a tool or binding API, require all four members to rejoin by tick 25. Open one owner container and keep it open. The single sensor row must have no values while the MK I has no power. A visitor must be unable to open a session or read the sensor.
3. At tick 29 the fixture transfers the spent cell to the owner's inventory and inserts one lithium cell with 134 EU. The existing MV buffer starts at 2122 EU, gains 132 EU and spends 130 EU to deliver a single 128 V packet. Require eight 16 EU debits and a current Assembler reading on each active tick. The terminal must deliver two live pages at four-tick intervals, then hide the values again. Require five stopped ticks, two spent cells, 2124 EU in the buffer and unchanged Assembler slots and EU.

Require `GTIE PASS: cold kit`, `GTIE PASS: restarted kit`, `GTIE PASS: controller smoke kit-restart` and successful shutdown. Gradle moves the balance record to `gtie-kit-restarted.passed`. Compare the stopped world's registry and tile UUIDs with the source. Move the test world aside after each attempt. The battery swap uses GT inventory methods. This checks server behavior with Forge fake players and a server container. Real client transfers and multiplayer remain separate checks.

For negative controls, try a kit awaiting deployment and a previously restarted copy. Gradle must reject both before launching Minecraft. On another disposable copy only, change one bit of the sensor's saved registry UUID while retaining the original cover. The fixture must report the mismatch before the first tick without marking success. This checks the fixture's identity comparison. It does not exercise crash recovery.

## Physical MV power

Check the [isolated server settings](#controller-monitoring-cover-cable-and-configuration-tool-smoke-test) and the free loopback port. Run `gradle --console=plain runServer -PgtieSmoke=power` with no world at `run/gtie-smoke/gtie-smoke`. The fixture supplies the GT components and a charged cell. It leaves the circuit in the stopped test world. Move that world aside before any other run. Reusing an existing world must fail before Minecraft starts.

1. The MV 1x1 battery buffer faces the MK I across a one-block gap. In 21 discharges the lithium cell spends 2814 EU and the buffer accumulates 2772 EU. The MK I must remain empty with no reading from the MV macerator directly above it.
2. Place a single 1x insulated copper cable in the gap. Verify the [GT5 losses](forge-integration.md#net-002b) and each 16 EU debit against the two live stores on every tick. Remove the cable after three packets. The 378 EU delivered must buy 23 active ticks and leave 10 EU. Require five consecutive stopped ticks with `NO_POWER` and no reading.
3. Replace the cable. Require fresh, current-tick macerator readings on recovery. Two more packets buy another 16 active ticks. At the second stop the buffer must retain 2122 EU, the MK I 6 EU and the sensor no reading.

Check the [MK I meter](forge-integration.md#measuring-mk-i-power) on this line. After the third delivery and third paid tick expect 378 EU received and 48 EU spent. With copper removed, observe 0 EU received and 320 EU spent over a full window while the controller still runs. Require 252 EU received after reconnection. The owner's tool must match the controller and leave both balances intact. The `power` profile checks the meter in server code. Check the tool separately in a Survival session.

A second line uses another cell charged to 2814 EU and one metre of copper. Connect both ends through GT before either machine ticks and leave the line intact. It must finish at 2122 EU in the buffer and 6 EU in the MK I without a restart. Writing connection bits with `setblock` can leave a new line idle until reload. Use real GT placement and connection calls to test startup.

Expect `GTIE PASS: wired before first tick`, `GTIE PASS: physical MV power`, `GTIE PASS: controller smoke power`, shutdown and a successful build. The timing line samples Minecraft's `tickTimeArray` from the first discharge through the second stop. It includes world processing and excludes the Forge end-of-tick callbacks. Use it to describe the test run only. Profile sustained player load separately. Keep the ordinary direct-input smoke for packet rejection, capacity and ownership checks.

## BetterQuesting tasks

Use the isolated loopback setup above. Start with no world directory at `run/gtie-smoke/gtie-smoke`. Preserve any previous fixture separately while the server is stopped. Run `gradle --no-daemon --console=plain runServer -PgtieSmoke=quests`. This regenerates the catalog, adds the pinned BQ dev JAR to the test server and runs the single-run checks. The `quests`, `quest-save`, `quest-merge`, `quest-party`, `quest-invite` and `quest-receipt` modes need Python on the server launch path. Normal smoke and production launches do not require BQ.

Expect twelve `GTIE PASS: BQ` lines covering the [seven mapped stacks and five network events](questbook.md#quest-001a), seven Assembler passes, the controller success marker and a clean shutdown. `QuestSmoke` uses BQ's JSON to NBT conversion, task registry and an independent `QuestDatabase`. It checks icons, counts, prerequisite references and non-consuming detection using a Forge fake player. A different GT machine and short stacks must fail.

`GTIE PASS: BQ network.power` requires a real server tick and the owner's completed controller retrieval. The fixture redirects the power listener to the detached database and calls BQ's update on detected prerequisites after the first debit. That first debit and manual Detect must leave the task incomplete. Reject a second UUID with the same prerequisite and a global quest. Check repeated paid ticks and reset the test task before checking an empty buffer, 15 EU, a disabled controller and a foreign tile owner. Verify the exact 16 EU debit, completion after recovery, the task NBT round trip and BQ quest update.

`GTIE PASS: BQ network.connect` follows the two-cable macerator in `ToolSmoke`. Only the two fake players' prerequisites are seeded in the detached database. Each missing prerequisite must block credit. Check manual detection and foreign credit, then require a live reading. Reset the task before testing a split, changed owner, explicit unbind, cover replacement, disabled MK I and host replacement. Reset it again after the actual unload event and wait with the chunk absent. Verify that altered ports and a foreign owner prevent rejoin. Repeated valid observations must leave a single owner in the task's NBT.

`GTIE PASS: BQ network.telemetry` uses the same owner's connection and a seeded terminal prerequisite. The fixture constructs a real ModularUI server container for a fake player and captures encoded pages locally. Run one quartz block through the covered MV macerator with 128 V packets. Verify four Nether Quartz dusts, consumed inputs and net EU. Observe ACTIVE with the stored EU and capacity, filter the row out and restore it during processing. The first subsequent IDLE page after output must trigger one owner event. A repeated page must add none. Reject manual Detect, another UUID and either missing prerequisite. This fixture does not exercise a client connection.

`GTIE PASS: BQ network.diagnose` follows that recipe in the same network. Unbind a cable, hide the split with the IDLE filter and reconnect. No event may fire. Then remove the actual block, send a verified DISCONNECTED row with blank EU to the owner and close the test window. Place a cable with a new UUID and bind it with the configuration tool. Check DISCONNECTED before binding, WAITING immediately after and a fresh IDLE reading before completion. Deny manual, foreign and missing-prerequisite claims, restore the original telemetry progress from BQ NBT and check one owner event.

`GTIE PASS: BQ network.expand` extends the repaired branch with seven MV macerators. Check that the terminal shows eight sensors on seven machines without credit. Attach the ninth cover on the eighth machine. Require fresh telemetry and completed diagnosis. Change one host owner between samples to check that cached readings alone cannot qualify. Reset the task, disconnect the eighth host and restore the branch with the controller disabled. Only the powered recovery may complete the task again. Check a single owner in task NBT. Detach the eight temporary covers before removing the branch and verify that the original sensor remains. Direct block removal skips the GT `getDrops` hook.

Check that the saved quest database, lines and player progress are empty and run ordinary smoke without BQ. Live unlocks, quest screens, provenance, teams and rewards need separate tests.

For a separate development client check, use the [prepared chapter](questbook.md#quest-001c) from an otherwise empty BQ database. Load the twelve quests and the network line into separate quest and line databases. Require the same twelve IDs in both. After each EN/RU/DE resource reload, require both UUID keys to resolve and compare `QuestTranslation.translateQuestName` and `translateQuestDescription` with the original catalog. Verify all fifteen prerequisite links and resolve all five event tasks' `getUnlocalisedName()` with `QuestTranslation.translate` in all three languages. Resolve the two line keys with `QuestTranslation.translateQuestLineName` and `translateQuestLineDescription` and compare them with the title and tier in `chapters.tsv`. Do not copy the staging directory over any world's defaults.

## Live BetterQuesting restart

Use the same isolated server settings. Start with no world folder, back up any previous fixture while stopped and keep the same working directory and mod version for all three runs. Copy each snapshot only after a successful shutdown.

```sh
set -e
snapshots=$(mktemp -d)
world=run/gtie-smoke/gtie-smoke
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-save
cp -R "$world" "$snapshots/saved"
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-restore
cp -R "$world" "$snapshots/restored"
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-verify
python3 tools/check_quest_telemetry.py "$snapshots/saved" "$snapshots/restored" "$world"
```

1. The first command requires a new world and empty live BQ registries. Check one line with twelve quests, fifteen prerequisite links and edit mode off. The fake owner uses Detect with non-consuming inventory stacks. An early controller and a debit before the controller retrieval must fail. Six retrievals and the next paid tick should unlock connection. BQ must save seven completions for one UUID. Keep the disabled controller, cables, terminal, macerator and the fixture identity files for the second launch.
2. Restore requires the successful save marker inside the test world and the BQ database and progress directory. It does not run the generator. Require seven task and quest completions before enabling the controller. A fresh cable sample must complete connection. Telemetry must remain locked until the terminal retrieval and remain locked for another UUID. Expect the automatic cold rejoin marker and a clean shutdown.
3. During restore, require the same physical macerator and its DOWN sensor in the owner's server terminal. The fake stranger at the same distance must be denied. Process one quartz block into four Nether Quartz dusts using 128 V packets through the GT API. Check net EU and duration at recipe completion and the MK I debit on each tick. Hide the ACTIVE row, restore it during processing and wait for IDLE after output. Only the owner earns telemetry. A repeated page must preserve the completion time. The terminal timing measures local send and decode including the server observation, excluding network transport and client rendering.
4. `quest-verify` reloads the saved BQ registries without importing or running the recipe again. Require ten owner tasks and completions. Diagnosis should be unlocked and incomplete. Expansion stays locked. The read-only script compares settings, definitions, line membership and player records by UUID. Only connection, terminal and telemetry may change on restore. Verification must preserve all progress including timestamps.
5. On stopped copies, try `quest-verify` before the successful restore and `quest-restore` again after it. Both must fail before Minecraft launches and preserve the world byte for byte. A repeated save or restore without a matching save marker must also fail.

`QuestWorldSmoke` uses the registered listeners. It registers a quest cache for the Forge fake player and invokes BQ's `IQuest.update` after checking unlock, submission and task completion, following the passive check in `EventHandler.onLivingUpdate`. This does not exercise real login, client synchronization, the automatic check interval or a party. Use fresh worlds for independent tests. Never run these modes on a production save.

### Live cable diagnosis

Use two copies of the same successful `quest-save` to compare telemetry alone with telemetry followed by a repair. After the three launches above, keep the same fixture UUID files in the working directory. Move the stopped control aside and restore the seven-completion snapshot into the empty location.

```sh
mv "$world" "$snapshots/control"
cp -R "$snapshots/saved" "$world"
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-repair
cp -R "$world" "$snapshots/repaired"
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-repair-verify
python3 tools/check_quest_telemetry.py --repair "$snapshots/saved" "$snapshots/repaired" "$world"
```

1. Require the ten telemetry completions first. Manual Detect must leave diagnosis incomplete. The owner selects the powered MK I with the Configuration Tool, unbinds the first vertical cable and filters the terminal to IDLE. The disconnected row must be hidden. Rebinding and polling must leave diagnosis incomplete.
2. Remove the connected cable block. Check that only the owner can open the terminal and see the original macerator's DOWN face as DISCONNECTED with no EU values. Close the window. The replacement cable must have a new UUID and stay disconnected until explicitly bound. WAITING must give no credit. Require a fresh IDLE reading from the original sensor before the owner's task completes. Subsequent polls must preserve its timestamp.
3. Require eleven owner tasks and completions after restart. Expansion must be unlocked for the owner alone and incomplete. The offline check requires the seven original records unchanged, exactly four new completions and no changes on verification. The control still requires ten. Applying the other branch's verifier or repeating a restore on either finished copy must fail before boot. Compare each stopped copy byte for byte after a rejected launch.

### Live eight-machine expansion

Continue after the repair check above. Preserve the stopped repair world and reuse the original seven-completion save with its matching identity files. Use the same isolated loopback settings. Check the port before each launch. Keep the ten- and eleven-completion controls for comparison.

```sh
test ! -e "$snapshots/repair-control"
test ! -e "$snapshots/expanded"
mv "$world" "$snapshots/repair-control"
cp -R "$snapshots/saved" "$world"
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-expand
cp -R "$world" "$snapshots/expanded"
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-expand-verify
python3 tools/check_quest_telemetry.py --expand "$snapshots/saved" "$snapshots/expanded" "$world"
```

1. Require the same telemetry and repair evidence first. Keep the replacement cable above the controller. The new branch runs north from the MK I. Each of the seven new MV macerators sits one block above its cable. All placements require loaded air blocks. The first new machine also uses its south face next to the replacement cable.
2. Manual Detect must give no expansion credit. Connect six new hosts and the extra face. Require eight readings from seven positions including the original machine. Bind the last cover and check that binding alone earns nothing. The registered listener must credit only the owner once eight distinct hosts report. Check nine readings, eight positions, the original diagnosis time and a stable expansion time. Remove only the added branch and allow the original sensor to poll again before the normal teardown.
3. Require twelve owner tasks and completions on verification. The offline check allows exactly five new completions from the original seven, all unclaimed. On stopped copies, check that the telemetry and repair verifiers reject the expansion result, and that the expansion verifier rejects either control and any mixed markers before startup. Confirm the files are unchanged after rejection.

The file check validates saved evidence only. Run the dedicated scenario for physical machine counts and the live listener. CI uses synthetic progress files and does not launch Minecraft.

### Client check of the three solo saves

After the expansion verifier stops, keep its world as the seventh snapshot in the directory used above. Preserve the other six. Run on a graphical display or with Xvfb and software OpenGL.

```sh
test ! -e "$snapshots/verified"
cp -R "$world" "$snapshots/verified"
gradle --no-daemon --console=plain runClient -PgtieQuestClient="$snapshots"
```

This opt-in test uses `run/gtie-quest-client`. The test loads translations from GTIE itself. The Python suite compares them to the generated `bq-lang` files. Require three `GTIE PASS: BQ client` lines, a fresh `quest-client.passed` file and clean shutdown. The test switches to EN, RU and DE at the main menu and checks the 26 quest and line strings, five event labels and 15 prerequisite links through BQ.

For each language the test reads the chapter from `verified` and loads the owner's progress from `saved`, `restored`, `control`, `repaired`, `repair-control`, `expanded` and `verified` in that order. Reloading `saved` and `verified` again must give 7 and 12 completions in the same detached registry. Check the owner's exact task and quest IDs and absence of credit for the test stranger. On a separate copy replace the expansion row in `verified` with a duplicate of the connection row. Expect failure even though there are still twelve entries. Compare the stopped snapshots before and after the run.

This tests local BQ deserialization and translations. See the [live Survival quest line](#live-survival-quest-line) for the integrated client. Dedicated login and remote synchronization need separate checks.

## Populated BetterQuesting world

This separate test uses synthetic Standard Expansion quests and two Forge fake players. Use the same loopback setup. Preserve previous fixtures while the server is stopped. Start with neither `gtie-smoke` nor `quest-seed` inside the smoke directory. Do not supply an external save.

```sh
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-seed
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-merge
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-reload
python3 tools/check_quest_merge.py
```

1. Seed creates a new, empty test world, adds Orchard before Woodshop and saves two players. The owner has two apples and one of four sticks credited. The other player has one of two apples credited. After clean shutdown Gradle marks the world and moves it to the unused sibling `quest-seed`.
2. Merge requires a marked seed and an absent destination. It copies the stopped world without following links. Only the copy is launched. Four detached conflict cases must leave their targets unchanged. Expect two original quests and lines on load, followed by one appended network line, seven network completions and an unchanged retry.
3. Reload requires the merge marker. It must load fourteen quests in three lines without the generator, verify both original players and unlock telemetry after connection and terminal retrieval. The ordinary `quest-restore` mode must refuse this copy. Repeating `quest-merge` with the destination present must also fail before startup.
4. Run the read-only comparison after shutdown. It indexes saved records by UUID and checks the original definitions, line order, settings, player records and nine network completions for the owner only. Preserve both fixtures before repeating the test.

For a separate development client check, read the stopped copy's `betterquesting/QuestDatabase.json` with BQ's `NBTConverter` into detached quest and line registries at the main menu. After each EN/RU/DE reload verify fourteen quests, the Orchard, Woodshop and Eyes of Industry order, the network translations, five event labels and fifteen prerequisite links.

This covers a populated development save. Test historical GTNH pack backups, real logins, parties and rewards separately. BQ's `ParticipantInfo` skips party sharing for Forge fake players.

## BetterQuesting party ownership

Use the isolated loopback setup above with no connected players and no world directory. Preserve previous test worlds while the server is stopped. These modes use their own save marker. Do not run them on pack saves.

```sh
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-party
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-party-restore
python3 tools/check_quest_party.py
```

1. The machine owner is a BQ member. The other player leads the party. The normal Forge placement fixture supplies the machine owner's UUID. Two synthetic `EntityPlayerMP` instances with distinct profiles participate in BQ. The fixture adds them to the empty server player list only during synchronous retrieval checks and removes them in a `finally` block.
2. The builder runs Detect against six stacks held by the leader. Require both players to complete each retrieval without consuming the items. After the next paid tick only the builder has the power task and quest. Detect and passing the leader UUID to the listener must both fail to earn credit. The fixture invokes BQ's party sync directly after removing both profiles from the active list. By the save boundary both players must have the power quest with the same timestamp. Only the builder may have the task and controller access.
3. Restore loads the marked world, parties and progress without staging. Both players qualify for the connection quest. The first fresh cabled reading credits only the builder. Verify the stopped save with the Python command above. Expect eight completed quests for the builder and seven for the leader, including the shared power quest. Run this check before another party sync.
4. A repeated `quest-party` or a normal `quest-restore` against a party world must fail before boot. Compare the stopped save against a backup after these negative checks.

For a separate client check, load the saved chapter and party into detached registries at the main menu. Use `QuestDatabase.readProgressFromNBT` with merge disabled on the builder, leader and builder files in that order. After each switch ensure no task or quest remains credited to the previous profile. Expect eight completed quests and eight tasks for the builder, seven completed quests and six tasks for the leader. Repeat after each language reload.

This exercises [BQ party semantics](questbook.md#party-progress) with the live database and synthetic server players. It omits network login, the automatic quest update interval, client packets, invitations, membership changes and reward delivery.

## BetterQuesting invitations

Use a fresh disposable loopback world and no connected players. Back up previous fixtures while stopped. Keep the default development reward settings. This test uses BQ's server methods directly with synthetic profiles. The separate test quest offers one paper for detecting an apple. No GTIE quest has a reward.

```sh
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-invite
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-invite-restore
python3 tools/check_quest_party.py
```

1. The controller owner completes seven network quests. Verify one paper after a valid claim, repeated requests and a forced-choice request. The solo guest has a completed transceiver task and one of eight cables. Revoking an invite must preserve both. Accept a new invite, reject its replay and verify that BQ resets the guest's task progress.
2. BQ syncs on a worker. The test polls for the copied claim flags before removing the guest through `IParty.kickUser`, the membership operation used for leaving. Check claims outside the party and rejoin with a new invitation. At the normal save boundary both players have eight completed quests. Only the owner has machine access and personal task credit.
3. Before the first powered poll after restart, verify roles, task ownership, timestamps and rejection of repeated claims with empty inventories. After a fresh connection and terminal retrieval expect ten owner completions and eight guest completions. The verifier also rejects missing or ambiguous world markers. Both `quest-party-restore` and a second `quest-invite` must reject this world before boot.
4. For a separate [claim reset check](questbook.md#invitation-claims), use another disposable world. Give only the solo guest the synthetic completion and claim, with the leader's network quests as sync evidence. Check the guest's completion record, claim flag and item count after accepting. After leaving, repeat the detection and inspect `canClaim` without requesting a second payout. Reopened eligibility blocks one-time reward acceptance.

These checks omit connected clients, invitation packets and real player inventory persistence. Never run them on a pack save.

## BetterQuesting player receipts

Use a fresh disposable loopback world with no connections, default inventory rules and reward sync disabled. These modes register a [test-only paper reward](questbook.md#player-receipt-experiment). After the first command stops, back up the whole world, including the journal files. Use separate copies of that backup for normal restore and rollback. Older fixtures lack the pre-claim snapshot and need a new test world.

```sh
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-receipt
# Back up the stopped world here.
gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-receipt-restore
```

1. The guest detects an apple. A full inventory must block the first claim without reserving the reward. After clearing the test stacks, allow one paper. The builder has seven network completions and no paper quest completion.
2. Accept the invitation. Check that BQ erased the guest's claim while the paper remained. After sync, leave and detect again. Require BQ basic eligibility and reject ordinary, forced-choice and direct reward retries. On a control with the same UUID but empty player data, the profile check alone must allow a retry and the journal must veto it.
3. Write and read the guest through Minecraft's player file handler. Repeat the checks on restart, then clone the guest with an empty inventory through the respawn path. The clone must keep the receipt and receive zero paper. The builder can independently earn and save one paper. The test profiles participate in synchronous detection without a network login.
4. On stopped copies, check that a missing guest file, the wrong restore mode or repeating the first command prevents boot. Restore the original copy before the valid run. Never use pack saves.

### Interrupted delivery and rollback

The save run also interrupts two synthetic claims through the BQ reward callback. One stops after reservation and keeps its earlier player file. The other stops after inventory insertion and saves the resulting player file. Both must remain unclaimed in BQ and reject retries before and after restart. Check the stopped files against these expectations.

| Test profile | Paper count after normal restore | Journal state |
|---|---:|---|
| GTIEBefore | 0 | PENDING |
| GTIEAfter | 1 | PENDING |
| GTIEReceipt | 1 | ISSUED |
| GTIEBuilder | 1 | ISSUED |

For a player-only rollback, use a separate stopped copy of the first save at `run/gtie-smoke/gtie-smoke`. Move its `playerdata/00000000-0000-0004-0000-000000000004.dat` aside and copy the world's `gtie-guest-before.dat` to that filename. Leave BQ, the journal and other profiles intact. Run `gradle --no-daemon --console=plain runServer -PgtieSmoke=quest-receipt-rollback`. Only GTIEReceipt changes to zero paper. Its journal must still read ISSUED. The normal restore must reject the rolled-back copy and rollback mode must reject the untouched copy before launch.

## Network sprites and translations

`AssetTest` reads packaged resources on the test classpath. It checks ten distinct 16×16 sprites, cutouts for items and overlays, solid faces for cable and terminal, strict UTF-8, duplicate or empty entries, matching EN/RU/DE key sets and the argument counts used by the diagnostic tool and terminal. `ControllerRegistrationTest` checks the required keys independently, including generated state and face keys.

In a disposable client world, put all seven outputs on the hotbar. Inspect the terminal sides and vents, the data cable, a Monitoring Cover installed on a GT host and two MK I fronts with and without power. Switch EN → RU → DE through full resource reloads. Inspect both atlases for missing sprites, compare the seven display names to each language file and look up every output in NEI. Check the GT machine item at metadata 29300. Repeat the dedicated single run to catch client-only class loading. A clean build alone does not exercise rendering.

## D00 A1 local survey

On the isolated GTNH 2.9.0 dedicated save probe with GTNL and Forestry require `GTIE PASS: A1 active assembler, owner, revoked, unloaded, forged open, unchanged EU and progress`. At tick 144 the existing MV service cover recipe must still be running. Check the private result for a different UUID or revoked edit rights. Check the unknown result for an absent chunk and verify it stays absent. A page returned by a client must never authorize an opening. Require the original 24,000 EU and one finished cover checks too.

On a backed-up development copy, use the [A1 controls](forge-integration.md#d00-experimental-local-survey) across a running MV Bender, its power line and a separate GTIE network. Verify the active marker and counts in the visible layers. Rotate the view, hide the Bender's layer and restore it. Confirm exactly one plate arrives from one ingot during the open window. Check the original inventory, network identities, quests and existing stock targets against the stopped backup. Treat seeded ingredients and stored EU as a fixture. Repeat with normally obtained items on an authorized full-pack session for owner acceptance.

![A1 in the Russian development client. One green MV Bender, one idle GT tile and five GTIE positions.](images/a1-survey.png)

*The first survey build at 45°. The green marker identifies the active Bender. The client used a test ingot and stored power.*

## D00 A2 platform draft

Keep a hashed backup before opening the current save. Test a region with three layers or more. In [Platform](forge-integration.md#d00-experimental-platform-draft), move the footprint over an existing machine and into an access path. Check occupied floors and low clearance. Raise it until the upper clearance layer leaves the survey and check unknown coverage. Move to two empty cells with two clear blocks above each, explicitly save, then shut down. Reopen an independent copy and rescan. Require the same corner, dimensions and fresh quote. Check actual air at both positions, unrelated player data, running equipment output, charge, original network IDs, BQ records and ME ledger against the backup.

The dedicated `restore` probe must report `GTIE PASS: A2 personal draft, revoked, stale, changed floor, cold MK I unchanged`. It tests the save guard with a fake owner and the existing disabled controller before normal recovery. Keep malformed, future-version, stale-slot and shifted-survey unit checks. Only a separate full-pack session with the authorized owner can qualify personal play.

![A2 after a cold reload in the Russian development client. Two cyan cells need two cobblestone blocks.](images/a2-platform.png)

*After restarting the dev client, the saved 2 × 1 outline appears over empty space. The refreshed model shows the idle line. Nothing was placed.*

## D00 E1 MV line meter

20 December 2026 · [64fd225](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/64fd2259b62ce5536af01ca8d429c0ce7481179c) · [Configuration Tool controls and measurement boundary](forge-integration.md#d00-experimental-mv-line-meter). JDK 21 passed 1,344 domain and 13 milestone assertions. Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, build and 45 tests. The production and dev JARs contained all three locales and excluded the game probes. The tested source and dependency manifest covered 124 files.

**Full dedicated, 11:09–11:12 UTC.** GTNH 2.9.0 with GTNL 0.2.7 and GT5 5.09.54.265. Run the existing save fixture with LineMeterSmoke. The first isolated run returned unknown on a valid junction. The saved cable mask was 61, including a downward connection to air. A2 also had that bit. The corrected probe accepts an accessible open end only while it stays empty. The repeat used a fresh disposable world with a fake owner, seeded materials, charge and steam.

Connect one 4× insulated copper MV cable to an MV steam turbine, 1-slot MV battery buffer, Bending Machine and Wiremill. Both machines use selector 1. The player activates the tool through Forge. Across 20 complete server ticks, 4,800 L of steam produced 1,800 EU. Bending at 96 EU/t and wire drawing at 32 EU/t cost 2,560 EU. Each of 29 delivered packets debited 130 EU and supplied 126 EU. Loss was 116 EU. The buffer supplied 2,600 EU, internal reserves grew by 1,724 EU and the measured deficit was 876 EU. One steel ingot produced one plate and one copper wire produced four fine wires. The next three probes lost a branch, lost edit permission and found the open end filled. All returned unknown. Only the first probe gave totals.

The combined save run also passed stock, AE2, Forestry, survey and recovery checks. Registry v1 matched five unique node IDs and 8,176 EU in the chunks. All 7,806 default BQ files matched. The server stopped normally and its backup matched 504 file hashes.

**RU Forge dev client, integrated Survival.** Restore an isolated 74-file A2 backup with the existing Bender, single copper cable, MV battery buffer and ME drive. Give the saved test line one steel ingot. The scripted player stands on the buffer and looks at the cable with the Configuration Tool selected. Hold sneak and press use, then release sneak. Repeat from the same view after delivery. No confirmation, tool consumption or new ME job. The earlier client split a four-digit deficit across lines. The revised display puts the deficit on its own line.

At 11:07–11:09 UTC the RU client received 0 EU generated and 1,920 EU spent in 20 paid ticks, covered entirely by the Bender's internal reserve. Cable throughput and buffer output were both zero during this window. Idle showed zero deficit. The entire 28-tick recipe used 2,688 EU. ME steel plates went from 130 to 131. Both successful clients used independent copies. The first launch before world load had waited for CoFH's MCP chooser. Supplying the Gradle mappings in the isolated parent directory resolved it. The original backup and the stopped final copy both passed their respective 74-file hash checks. All 21 inventory stacks, 34 nodes, 12 quest records, three stock targets and platform geometry matched. Identical manual baseline unmeasured. These probes do not cover authenticated owner entry, sourcing materials or TPS with an owner connected.

The final dedicated test verified the numeric arguments of all three translated messages against the same physical fixture after the display change. 59 pass markers, no fatal errors. The final server log had 44 pack errors and the dev log had 918, none attributed to GTIE, GTNL or BQ. The known dev AE2 CSV export exception and failed profile service lookup persisted. The isolated full client and dedicated installs matched on all 219 shared JARs. An authorized full-client connection remains untested.

## D00 P1 bending patterns

20 December 2026 · [2871aa4](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/2871aa4670a667578f24dc477b6ebe3bad352afb) · [Controls and supported recipes](forge-integration.md#d00-experimental-bending-patterns). No change to GTIE world data, GT recipes or the order journal.

- **Build.** JDK 21 passed 1,344 assertions and 13 milestone checks. Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, 47 JUnit tests, reobfuscation and inspection of the normal and dev JARs. The separate smoke fixture was excluded. The 132 source and dependency hashes matched the tested tree.
- **Full GTNH 2.9.0 dedicated with GTNL 0.2.7, GT5 5.09.54.265 and AE2 rv3-beta-1095-GTNH, 11:53–11:56 UTC.** The first test caught trailing bytes accepted by the preview reader. After tightening the reader and adding a regression case, a fresh disposable flat world passed all 60 markers and stopped. All 7,806 default quest files and the 487-file stopped backup were checked. The five saved nodes matched the live tiles and the controller retained 8,176 EU. The log had 44 pack errors, none traced to GTIE, GTNL or BQ.
- **Server exercise.** A fake owner used a directed full interface and an MV Bender with circuit 1. The stock and ME power were supplied by the test. Steel, copper and steel gave two eligible rows and one duplicate. Steel cost 96 EU/t × 28 ticks. AE2 decoded and advertised both processing patterns, each exactly one ingot to one plate. One of three physical blanks remained. No machine EU, input samples or crafting orders were used. The test covered missing stock, changed sample, revoked edit, permission predicates, stale revision, forged opening, occupied slot, replay and duplicate before grid refresh. A test inventory threw before and after a destination write. Only the uncommitted row recovered its blank.
- **Russian Forge dev client, integrated Survival, 11:56–11:59 UTC.** Reopened a verified 74-file E1 copy with the same owner and 12 completed quest records. An external script placed a separate drive with test power, a Bender and a full interface, configured its stock and supplied three blanks in ME and three test ingots on the hotbar. AE2 stocked the interface itself. Client sneak and use opened the preview. Closing it left three blanks and no patterns. On reopening, the visible rows showed steel (2,688 EU), copper (2,976 EU) and a duplicate steel output. One scripted press of the actual confirmation widget returned 2/2 through the server. Two patterns and one blank remained. After verifying all samples the script restored the original hotbar.
- **Cold restart, 11:59–12:02 UTC.** A new JVM opened an independent copy of the stopped client world. The same samples gave three duplicate outputs and no ready row. Neither native pattern nor the last blank changed. Disk comparison preserved both encoded tags, the Bender inventory, 21 player stacks, six networks with 34 distinct nodes, the platform draft, three targets, five chest stacks and 12 quest completions. No nearby dropped items. The new 74-file backup restored and matched its hashes. Each dev log contained 918 errors, none attributed to GTIE, BQ or GTNL. The IC2 rubber entry and AE2 CSV export exception recurred.
- **Scope.** Initial setup includes the machine, selector, directed interface, stock configuration and samples. After stocking, sneak, use and one confirmation installed the two eligible rows. The cancellation and cold reopen were separate probes. Equivalent manual pattern setup and repeat order comparisons are unmeasured. P1 placed no orders. These were scripted checks with supplied resources. They do not establish Survival crafting provenance or authenticated GTNH client login.

## D00 F1 local fluid batches

20 December 2026 · [9ae7076](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/9ae70761dd1c19c240fbc1ae7719921929c318e9) · [Setup and controls](forge-integration.md#d00-experimental-fluid-batches). Local dispensing only. Existing GT recipes, inventories and save formats remain authoritative. No AE2 fluid provider, order submission or ongoing automation.

- **Build.** JDK 21 passed 1,344 assertions and 13 milestone checks. Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, 50 JUnit tests, reobfuscation and both JAR inspections. The 138 source and dependency hashes matched. The unit cases include 8 × 250 mB at 1,500 mB, zero by default and six only with explicit partial selection.
- **Full dedicated GTNH 2.9.0 + GTNL 0.2.7, 12:43–12:47 UTC.** Run the save smoke fixture with a fake owner. Use an LV Super Tank I, MV Chemical Bath and single chest in a column. Place 16 coal dust in slot one and 1,250 mB water in the tank. At 125 mB per operation a normal confirmation must leave both quantities unchanged. Check malformed packets, stale and forged windows, missing consent, changed contents, revoked access, a different owner, occupied output and replay. Top up by 750 mB, refuse the old quote, then review again. A full confirmation moved 2,000 mB and 16 items before applying test charge. A second stack at 1,250 mB with explicit partial selection transferred ten and left six in the chest. Native GT5 5.09.54.265 produced 16 + 10 hydrated coal dust for 1,536 + 960 EU. No concurrent ME charge.
- **Dedicated checks.** The server passed 61 markers and shut down. Its stopped backup contained 489 files. Five matching registry and tile identities and 8,176 EU remained. All 7,806 default BQ files matched. The log had 44 pack errors, none attributed to GTIE, GTNL or BQ.
- **RU dev Survival, 12:47–12:52 UTC.** On an isolated copy of the P1 world, script the real tool and ModularUI2 controls. With 1,250 mB the window showed 10/16 and a 750 mB shortage. Selecting partial and closing it moved nothing. Reopening required fresh permission. After confirmation, stop without powering the bath. On disk and again after a cold start, the bath held ten dust and 1,250 mB at zero EU. The chest held six. Test charge produced ten hydrated coal dust for 960 EU. Move the products to slot two, add ten input dust and 2,000 mB, then confirm a full lot. The bath produced 16 more for 1,536 EU. The save held 26 outputs, zero water and no dropped stacks.
- **Restoration.** All 74 files matched on restore. The two client saves retained 34 nodes across six networks, 12 quest records, 21 player stacks, three stock targets, the A2 plan, both P1 patterns and the blank. The two dev logs had 917 and 918 errors, including the known IC2 rubber issue. The AE2 CSV exporter also threw an exception. No fatal entries or errors attributed to GTIE, BQ or GTNL.
- **Actions.** With the column already prepared, tool in hand and tank targeted, full submission took a right-click and one confirmation. Partial submission also required enabling the exception. Setup, refilling and machine time are separate. Equivalent before/after manual actions remain unmeasured. Both fixtures used test materials and charge. Owner login, normal sourcing and a repeat ME order remain open.

## D00 M1a shared HV buffer

20 December 2026 · [0c37f62](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/0c37f624715f277e155066b6923d3a040f1ee59f) · [Setup and controls](forge-integration.md#d00-experimental-hv-fabrication-pair). This is a local D00 experiment. The real GT machines serve as the two production modules. No new MTE, save schema, remote access or processing multiplier.

- **Build.** JDK 21 passed 1,344 assertions and 13 milestone checks. JDK 25 with Gradle 9.3.1 passed Spotless, Checkstyle, 52 JUnit tests, reobfuscation and the production and dev JAR inspections. Unit checks include whole-cycle limits, stack overflow and truncated or empty previews.
- **Dedicated GTNH 2.9.0, GTNL 0.2.7, 13:45–13:48 UTC.** In the save smoke fixture a fake owner sets selector 1 on two HV Benders and two HV Wiremills. Supply two steel ingots and two 1× copper wires per pair. Feed one pair through the chest, the other directly. Give the same test charge to all four. Count server ticks from loading, including startup. Require simultaneous processing on both lanes, intact selectors and equal real item stacks, elapsed ticks and EU per machine. Results on GT5 5.09.54.265 follow.

| Process | Physical output per pair | Direct EU | Shared EU | Direct ticks | Shared ticks |
| --- | --- | ---: | ---: | ---: | ---: |
| F01 | 2 steel plates | 10,752 | 10,752 | 29 | 29 |
| F02 | 8 fine copper wires | 12,800 | 12,800 | 101 | 101 |

- **Conservation and access.** A foreign owner, revoked edits, stale selector, changed feed, forged opening, trailing packet bytes, full destination and replay all failed closed. Blocking the second return preserved the first output in its machine. After clearing the blockage, one confirmation moved ten real products back and four new inputs forward. No projected product was credited. This adapter refuses recipes with byproducts. The experiment compares two direct machine access points with one shared chest and uses zero external item pipes on either manually loaded rig.
- **RU dev Survival, 13:52–13:58 UTC.** The first isolated client stopped in CoFH's MCP directory chooser before world load. Copy the three mappings from the validated Gradle task into the sibling configuration directory of the isolated client. Verify the untouched 74-file source, then launch on a fresh copy. A scripted right-click and cancel left both inputs intact. Confirming once loaded four items into unpowered machines. The closed save and cold restart held two items per machine, both selectors at 1, zero EU and an empty chest. Test charge produced the two real outputs. On the repeat, one review collected ten finished goods and loaded four new inputs. A later collection merged the second batch into slots 3 and 4. The final chest contained four plates and sixteen wires, with no drops. The copied world retained the 34 network nodes in six networks, 12 completed quests, 21 inventory stacks, three targets, the A2 draft, the two P1 patterns and one blank, and the 26 F1 outputs.
- **Repeat comparison, 13:55–14:05 UTC.** Two scripted RU client trials used the same 74-file cold save. Power both machines for the first lot. Leave the first two plates and eight wires in their outputs. Stage another two steel ingots and two single copper wires in the chest and restore the same test charge in both trials. Start at the world view facing the chest, pickaxe selected and hotbar positions 4 and 9 free. End with windows closed, previous goods in slots 3 and 4 and the new inputs accepted. Count individual GUI actions, excluding setup, aim, machine wait and separate collection of the new output.
  - Direct access took **16** actions. Open the chest, the Bender, the Wiremill and the chest again. Each visit takes one right-click, two hotbar swaps and one close. No confirmation dialog. In an initial excluded trial, waiting between slot swaps let a new plate join the previous batch. The test timed out expecting two plates. Three were in the chest and one in the Bender. The matched comparison took the output on the next client tick after insertion.
  - Shared access took **3** actions. Select the tool, right-click the chest and confirm once. The panel closes automatically. Each trial ended with the same player inventory and physical total of four plates and sixteen wires after processing, with 23,552 EU paid per lot. These counts cover one local exchange. There is no measured repeat ME order.
- **Restoration and limits.** Matched all 490 server backup files and all 74 client backup files on restore. The server passed 62 markers and preserved 7,806 default BQ files. It logged 44 pack errors. Each successful dev client run logged 918 errors including the existing IC2 rubber issue. The dev AE2 CSV exporter also threw an exception. There were no fatal entries or errors attributed to GTIE, GTNL or BQ in these runs. Test materials and charge do not establish legal Survival sourcing, owner login, reconnect or TPS on dedicated.

## D00 M1b separate HV ports

20 December 2026 · [240795e](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/240795eca5dfb36bf7b10f0c46b6a8af78eece37) · [Construction and controls](forge-integration.md#d00-experimental-hv-section). Local D02 experiment for #15. No new machine IDs or saved fields.

**Full GTNH 2.9.0 dedicated with GTNL 0.2.7, 14:55–14:59 UTC.** The first run stopped at a routing assertion. The hopper had delivered copper wire and steel in that order. Both assignments were legal on selector 1. The new preview offers both, with a separate confirmation. A subsequent run passed M1b but stopped on Forestry `NO_SKY`. Several fixtures shared the column above the hive when spawn coincided with the middle of the chunk. Give the apiary its own sky column. The complete run then passed, including both native bee generations and the straight M1a exchange.

- The `SectionSmoke` fake owner supplied two steel ingots and two 1× copper wires. Two independent HV machines had one hopper and one HV buffer with collector **each**. The same two machine types in a square had **one** hopper feeding the shared chest and **one** buffer draining to one collector. This compares four external item connections to two for these specific builds. Power connections are unchanged. Other GT layouts can have different connection counts.
- The server verified both encoded assignments, rejected missing and duplicate slot data, and rejected an outlet ownership change, disabled auto-output, two products competing for the last slot and a changed input. One approval succeeded. Replay failed. Both lanes ran concurrently. At 160 ticks after test charging, both layouts had delivered two steel plates and eight fine copper wires and emptied the machines. The Benders spent 10,752 EU each and the Wiremills spent 12,800 EU each.
- The loopback server stopped normally. Its v1 registry matched all five node IDs and 8,176 EU on disk. The 7,806 default quest files matched their pre-run hashes.

**RU Forge dev client, integrated Survival.** Use a copy of the populated M1a save, test inputs and test power. The inlet contained copper wire first. The window showed four small copper springs and four steel wires. Swapping inputs showed two plates and eight fine wires with the corresponding per-cycle rates and durations. Cancelling preserved the stacks. One confirmation loaded the two unpowered machines. A second send from the window was rejected. A separate finite-load check staged 20 copper wires, loaded 16 for 64 projected outputs and retained four in the source. The two unpowered rigs retained those exact loads and selectors on disk and after a cold restart.

Both runs below start from the same closed save with all 74 file hashes equal. Finish the first lot on test power, let the hopper deliver another two copper wires and two steel ingots, and reset both machines to 32,768 EU. Start in world view holding the pickaxe. End with both inputs submitted, no held stack on the cursor and the window closed. Wait for delivery separately. These are scripted input counts. Setup, power, aiming, machine time and collection by GT are outside the count.

| Repeat path | Deliberate inputs | Confirmations included |
| --- | ---: | ---: |
| Native windows | 4 for the chest (open, two hotbar transfers, close), then 3 per machine (open, transfer, close) = 10 | 0 |
| GTIE | Select tool, open inlet, swap assignments, confirm = 4 | 1 |

The RU integrated runs lasted from 14:59 to 15:07 UTC. Both saved collectors contained four plates and sixteen fine copper wires from two batches. The repeated costs were identical. No drops or residual loads in the measured machines. The other square kept its 2/16 loads and four spare wires. The upgrade preserved 34 nodes, six networks, twelve quest completions, all 21 inventory stacks, the three stock goals, A2 geometry, P1 patterns, F1 products and M1a outputs. Verified restores covered 500 dedicated files and 74 client files. All 219 shared JARs matched the staged full client.

The server log had 63 GTIE pass markers and 44 errors from other mods. Each dev client log had 918 errors including the known IC2 rubber issue. No GTIE, BetterQuesting or GTNL error or fatal entries were found in the successful runs. This evidence covers scripted stock and EU, fake ownership on dedicated and integrated client interaction. No authorized dedicated owner, normal resource acquisition, AE2 repeat measurement, full plant implementation or general release qualification.

## D00 M1c and M1d HV batches

20 December 2026 · [Setup](forge-integration.md#selecting-hv-batches) · D02 experiment under #15. The two lots below use native HV machines and selector 1. For the measured default assignment, insert materials in the order shown. Wait until the hopper stops before opening the chest.

| Task | Starting chest | Cycles, bend / wire | In collector after one lot | Remainder | Measured EU, bend / wire |
| --- | --- | --- | --- | --- | --- |
| [M1c](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/1deda0c611dcd4d28ec422b1da333596709a3aa7) | 9 steel ingots, 6 single copper wires | 3 / 2 | 3 steel plates, 8 fine copper wires | 6 ingots, 4 wires | 16,128 / 12,800 |
| [M1d](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/e0c721f9864173c376dc732a5bed036d622bb044) | Two lots of 5 steel ingots merged in one slot | 3 / 2 | 3 steel plates, 4 single steel wires | 5 ingots | 16,128 / 3,200 |

**Full GTNH 2.9.0 dedicated + GTNL 0.2.7.** Fake owners on disposable loopback worlds with test stock and EU. M1c passed at 15:40 UTC, both passed at 15:47. SectionSmoke checked real GT recipes, automatic transfer and the quantities above. A nearly full HV buffer limited the offer to the three and two cycles that would fit. Zero, oversized and stale requests, loss of access and replay could not transfer additional items. The shared slot rejected 6 + 5 from ten, refused one ingot for two recipes and accepted 3 + 2 exactly once. The combined debit left five after the machines idled. A second approval is required to refill. No new saved fields.

**Russian integrated dev Survival.** On an isolated copy from M1b, the driver selected the tool, used the normal chest interaction, exercised both assignments, typed zero, attempted an invalid confirmation and cancelled. Nothing moved. Opening again, entering 3 and 2, and confirming loaded the exact quantities on each square. A second press was rejected. Both sets of native inputs, both selectors on each square, and all spare material persisted with zero charge. On cold restart the driver supplied 32,768 test EU per machine and checked the first deliveries. A screenshot exposed a dark rectangle obscuring the numeric field and buttons. [31d7f3a](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/31d7f3a1cf62d2cf559e3b963f7a4b47b56fc72e) leaves the control strip clear. Comparing the packaged classes found changes only in FabricationView, its editor and the build tag.

**Repeat comparison.** Use two byte-identical copies of the unpowered save. Finish the first lot on both as above, then reset each test charge to 32,768 EU. Begin in the world holding the pickaxe, with the tool in hotbar position 5, positions 4 and 9 empty and both automatic outputs active. Count direct GUI actions and key commands through accepting both loads. Omit aiming, machine time and automatic screen closure. No AE2 patterns or jobs are involved.

| Repeat | Native GT | With GTIE | Confirmations, native / GTIE |
| --- | --- | --- | --- |
| M1c, 6 ingots and 4 copper wires | Open chest, halve and deposit both stacks separately, close (6). Open, load and close Bender, open and load Wiremill (5). **11** | Select tool, open chest, halve each lane, approve. **5** | 0 / 1 |
| M1d, 5 ingots | Open chest, split off 3, deposit, move remaining 2 by hotbar key, close (5). Same five machine actions. **10** | Select tool, open chest, halve Wiremill, maximize Bender, approve. **5** | 0 / 1 |

Closing the final GT window adds one action to return to the world, for 12 and 11 respectively. GTIE closes on acceptance. The collector and energy checks run after both machines finish. These counts describe the tested control sequences. They do not measure elapsed time or the separate S4 repeat order.

**Observed through 16:00 UTC.** The revised RU screen showed both controls and both fields. Across the two lots each route delivered six plates and sixteen fine copper wires on M1c, with 3 ingots and 2 copper wires left. M1d delivered six plates and eight steel wires with the source empty. Both paths paid the same per-lot amounts in the table, left no additional drops and matched after save. The earlier 34 nodes in six networks, 12 BetterQuesting completions, all 21 inventory stacks, three stock goals, A2 plan, P1 patterns and previous F1 and M1 results survived. Hash-verified restores covered 494 and 513 dedicated files and 74 client files. The staged 246-JAR client matched all 219 shared JARs after the display fix.

The combined dedicated log had 65 GTIE pass markers and 44 errors from other mods. Each dev client run logged 918 errors including the known IC2 rubber issue. No error records attributed to GTIE, BetterQuesting or GTNL and no fatal entries were found. This tests the integrated client and a scripted dedicated fixture separately. Full-pack owner login, normal progression and the release gates remain open.

## D00 M1e independent HV loads

20 December 2026 · [9c67899](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/9c67899fe9c2bb93aaab2d6945053a42922e4a04) · [Setup](forge-integration.md#loading-one-machine) · D02 experiment under #15. Both machines use their native GT maps with selector 1. Only the clicked machine gets a load. Opening the inlet still offers a joint order.

**GTNH 2.9.0 dedicated with GTNL 0.2.7, 16:40–16:44 UTC.** SingleMachineSmoke used a fake owner, test items and test charge on a disposable loopback world. The hopper delivered six steel ingots followed by four single copper wires. The Wiremill offered both sources. Selecting the second and approving two cycles worked with room for exactly eight fine wires in one slot. The fixture removed the temporary capacity limit after approval. While drawing was in progress, the Bender accepted three cycles. The Wiremill's input, progress and EU were identical immediately before and after the Bender load. Actual GT output through the buffer was three plates and eight fine wires for 16,128 and 12,800 EU. Three ingots and two wires stayed in the inlet. No second load followed.

The fixture rejected a changed owner on the other machine, changed input, reduced free capacity, wrong host, extra cycle count, invalid machine index, wrong window revision and replay. Both direct choices round-tripped. The earlier straight, square, separate-stack and shared-stack cases passed on the same server.

**RU integrated dev Survival.** On a restored M1d copy, the scripted client right-clicked the two machine types in separate squares. Closing the first preview left all items in place. Typing two cycles, selecting the second stack where needed and approving loaded two into each selected input. A second press was rejected. Each partner held three items at zero EU. The saved world contained exactly these loads with no output or charges.

**Repeat comparison.** Use two identical copies of that unpowered save. On each copy, supply 32,768 test EU to each selected machine to finish the first lot, check the actual delivery and reset its charge to 32,768 EU. Start each repeat in the world holding the pickaxe with position 4 empty and the tool in position 5. Keep the other machine loaded and unpowered. Count commands through acceptance into the native GT input. Exclude aiming, the automatic close, the separate negative replay probe and machine wait. The native sequence opens the chest, halves the source, deposits into the hotbar, closes the chest, opens the machine and loads via the hotbar key. Returning to the world adds one more action to the native path.

| Repeat from the world | Native actions | GTIE actions | Confirmations included, native / GTIE | Actual product and EU per lot |
| --- | --- | --- | --- | --- |
| Bend two of four steel ingots | 6 | Select tool, use Bender, halve, approve (4) | 0 / 1 | 2 plates for 10,752 EU |
| Draw two of four single copper wires with two ingots in the first slot | 6 | Select tool, use Wiremill, choose copper, halve, approve (5) | 0 / 1 | 8 fine wires for 12,800 EU |

**Observed 16:44–16:54 UTC.** The 74 source file hashes matched across the two trials. Both paths delivered four plates in one square and sixteen fine wires in the other over two lots. Two of each selected input remained. The two spare ingots in the second square and three items in each partner stayed put. The disk check found identical contents and charge at the measured machines, no item drops there and no additional loads. The upgrade kept 34 nodes in six networks, 12 quest completions, 21 player stacks, three stock targets, A2 geometry, P1 patterns, F1 and prior M1 results. Separate hash-checked restores covered 502 dedicated and 74 client files.

All 219 shared JARs matched on the staged 246-JAR client and test server, including GT5 5.09.54.265. The dedicated log had 66 GTIE pass markers and 44 other errors. Each dev client logged 918 errors including the known IC2 rubber issue. No GTIE, BetterQuesting or GTNL errors or fatal entries were found. Scripted materials and power, fake ownership on dedicated and a separate integrated dev client limit this evidence. No measurement of an AE2 repeat order, normal sourcing or authorized full-pack play.

## D00 M1f adjacent HV buffers

20 December 2026 · [046b6c0](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/046b6c09643cb169ce04a6dc640d54653e4f26c4) · [Placement and operation](forge-integration.md#passing-a-batch-to-the-next-section) · D02 experiment under #15. Both buffers face down. The first has no inventory underneath. A shared horizontal face connects the first HV Chest Buffer to the second square's single inlet. There is no persistent GTIE inventory, cross-chunk transfer, automatic order or item on the tool.

**GTNH 2.9.0 dedicated with GTNL 0.2.7, 17:45–17:49 UTC.** BufferRouteSmoke used a fake owner, test inputs and EU on a disposable loopback server. A hopper fed two steel ingots and three copper ingots. Native HV machines produced two plates and six single copper wires for 10,752 and 4,800 EU. Approving two wires left exactly four and both plates in the first buffer. The receiving chest held two wires and the receiving machine stayed empty. A separately approved load produced eight fine copper wires for 12,800 EU in the second collector. No refill followed.

The test rejected a changed owner on the receiving section, altered item NBT, reduced capacity, two full input stacks, a stale window, overdraw and a replay. A matching stack of 63 limited the offer to one. A request for two failed without a partial transfer. The server checked both sections, native side extraction and the exact slots. Packet tests also rejected truncation and unquoted rows. The saved registry matched five distinct node IDs and 8,176 controller EU.

**RU integrated Survival, scripted client.** The first dev launch stopped at CoFH's MCP mapping prompt before joining the world. Restoring the verified mapping tables to the launcher's expected location resolved it. The successful runs used a reduced client with GT5 5.09.54.265 and test resources. Restored the populated M1e copy and checked all 74 files. Staged two plates and six single copper wires in the first HV buffer. Opened the transfer view with the tool, chose the second stack, typed 2 and cancelled. No stock changed. Reopening and approving once moved exactly two wires. The double-submit probe was rejected. The saved world contained four wires and two plates at source, two wires at destination and no machine load.

**Repeat comparison.** In the first manual attempt the crosshair hit the Wiremill while aiming for the chest under an unused hopper. Discarded that comparison. On two fresh copies of the post-transfer save, verified identical starting file hashes, removed the same empty hopper above the receiving chest before measurement and used the same standing position. Both started in the world holding the pickaxe with hotbar slot 4 free and tool in slot 5. The first buffer held two plates and four single wires. The second inlet held two single wires. Move two more wires into that same stack. Count each click or key command through receipt. Exclude aiming, launch setup, a deliberate replay probe and machine wait.

| Scripted path | Actions through receipt | Approvals included | Total back in world |
| --- | ---: | ---: | ---: |
| Open GT buffer, right-click to split, place in hotbar, close, open chest, shift-click into existing stack | 6 | 0 | 7 |
| Select tool, right-click buffer, choose second stack, press 1/2, approve | 5 | 1 | 5 |

Both variants left two wires and both plates at source, four wires in the inlet and the cursor and hotbar transfer slot empty. Nothing loaded for 60 ticks. After a **separate** Wiremill approval in each variant, all four wires entered the machine. Of 32,768 test EU, 7,168 remained after delivering 16 fine copper wires. Both saves agreed on the two buffers, input, collector, machine inventories, selectors and charge. No pending work or dropped items. The populated copy retained 34 distinct nodes on six networks, 12 quest completion records, 21 player stacks and all three stock targets.

**Coverage and limits.** Successful RU sessions ran from 17:53 to 18:09 UTC including restarts. Restores matched 516 server and 74 client files by hash. The dedicated log contained 67 GTIE pass markers and 44 error entries from other components. The three accepted client sessions logged 917–918 error entries each, including the known IC2 rubber issue. The AE2 CSV export thread also failed in the reduced environment as in M1e. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL in these runs. The isolated full client and server shared 219 byte-identical JARs including the tested production GTIE build. No authenticated owner session, naturally sourced materials, cable-powered production or repeat ME order was measured here.

## D00 M1g two materials in one transfer

20 December 2026 · [732a7ba](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/732a7bae5d6f52fa81b70c2275006f9487c74e8a) · [Setup and controls](forge-integration.md#sending-two-materials-together) · D00 experiment under #15. Use identical builds on both sides. The window now distinguishes an empty inlet from one with a single open position. A paired approval has a separate message ID and exactly two row indices and counts after its revision. The server resolves the slots. Both materials have to fit before it writes either. The two sections share one loaded chunk. There is no GTIE item store or world format change.

**GTNH 2.9.0 dedicated + GTNL 0.2.7, 18:36–18:40 UTC.** In the disposable loopback world, BufferRouteSmoke ran both M1f and M1g with a fake owner, supplied materials and test EU. A hopper fed two steel and three copper ingots to the first section. Real GT machines produced two steel plates and six single copper wires. The paired request transferred two plates and two wires into separate slots of the empty inlet. Four wires remained. Both machine inputs stayed empty until the next approval. The HV Bender on circuit 2 produced one double steel plate for 21,504 EU. The HV Wiremill on circuit 1 produced eight fine copper wires for 12,800 EU. The products reached the lower collector. The original single-material case still delivered eight fine wires with both plates left behind.

The server rejected a changed second source, revoked ownership, an occupied destination, two materials competing for the same free position, duplicate source and replay. A truncated pair could not become a single request. In-memory offer checks accepted 32 + 32, rejected 32 + 33, an empty second row and repeated material in separate stacks. The earlier M1f tests retained coverage for stale windows, changed NBT, overdraw and capacity. The stopped registry matched the five physical nodes and 8,176 MK I EU.

**RU integrated dev Survival.** Restored a populated M1f backup and verified all 74 file hashes. The client driver used a new pair of adjacent squares with six staged steel plates and six single copper wires in the first buffer. It right-clicked the HV buffer with the tool, added a second row and typed 2 in each field. Cancelling left all twelve items untouched. Reopening and approving moved two of each to the second inlet. Another press failed. After a clean stop, the source held four of each, the inlet two of each and the machines were empty. The previous M1f installation was unchanged on disk.

**Repeat comparison.** Separate cold launches used identical copies of that save, verified by 74 matching hashes. Both started in the world at the same position holding a pickaxe, with hotbar positions 4 and 9 empty and the tool in 5. The task was to move two of each material to the existing stacks and approve the same joint order. Count each click or key once. Exclude fixture setup, aiming, the negative double-click probe, automatic screen closure and processing time.

| Repeat path | To receipt of both stacks | Back in world | Through acceptance by both GT machines | Approvals included, transfer + load |
| --- | ---: | ---: | ---: | ---: |
| Manual transport, then joint GTIE load | 9 | 10 | 13 | 0 + 1 |
| Paired GTIE transport, then the same joint load | 6 | 6 | 9 | 1 + 1 |

The manual path opened the GT buffer, split each stack with right-click and put each half in the hotbar, closed the buffer, opened the chest and shift-clicked both halves into storage. Closing the chest was action ten. The tool path selected the tool, opened the buffer, added the second row, pressed half on each row and confirmed. The window closed automatically. Each run then used the same three commands to load the machines. The driver selected slot 5 again even when already holding the tool, right-clicked the inlet and confirmed the joint load. The totals include that extra key. The comparison covers the transfer and the same downstream GTIE order. Repeat AE2 actions remain unmeasured.

Both inlets held four plates and four wires for 60 ticks before loading. Both source buffers retained two of each. One approval per load started two bending cycles and four wire cycles. The Bender used 43,008 test EU from 32,768 initial plus 16,384 supplied during processing, leaving 6,144. The Wiremill used 25,600 from 32,768, leaving 7,168. In both saved worlds the collector held two double steel plates and 16 fine copper wires. Both inlets and output buffers were empty after processing. No pending work, cursor residue or dropped items. The 34 nodes on six networks, 12 BQ completions, 21 player stacks and three stock targets matched the original copy.

**Coverage.** RU dev sessions 18:40–18:49 UTC. Restore verification matched 478 server and 74 client files by hash. All 219 shared JARs matched between the isolated full client and server. The dedicated log had 68 GTIE pass markers and 44 other error entries. The reduced clients had 917–918 error entries each, including the known rubber issue. The AE2 CSV export thread also failed. No fatal entries or errors attributed to GTIE, BQ or GTNL. These tests used scripted resources and EU. They do not establish full-client login, owner crafting or natural power supply.

## D00 M1h two adjacent inlets

20 December 2026 · [5e020cc](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/5e020cc1594aab8ab603d4a625d828eaaf2c760e) · [Setup](forge-integration.md#splitting-one-stack-between-two-hv-sections) · D00 experiment under #15. The tool previews a single physical source stack, both addresses, quantities and expected balances. The server fixes the destinations, validates the same three sections and checks both extractions and both credits before one debit. The split request carries a window revision, one row index and two positive counts. Use matching builds. No persistent transfer, extra inventory or change of world format.

**GTNH 2.9.0 dedicated + GTNL 0.2.7, 19:39–19:42 UTC.** SplitRouteSmoke used an isolated loopback server, a fake owner, test items and injected EU. A hopper delivered three copper ingots. The first HV Wiremill on selector 1 spent 4,800 EU for six single wires. One approved split sent two west and three south, leaving one in the source. Accepting the western order left all three southern wires in the inlet. After separate approvals, the two collectors received eight and twelve fine wires for 12,800 and 19,200 EU.

Changing the source or the southern balance, revoking ownership on the southern mill, leaving room for only two of three or filling both southern slots prevented a partial delivery. The server rejected a zero share, combined overdraw, stale revision, a shorter single-line request and replay. The M1f and M1g single-inlet paths passed in the same run. Five node IDs matched their saved tiles with 8,176 EU in MK I.

**RU integrated dev Survival.** Restored a 74-file populated M1g backup by hash and staged six single copper wires in a new source buffer. The scripted client changed the two quantities from three to one. Closing left all six wires in place. On reopening, entering one for each and confirming left four in the buffer. A second press failed. The saved world had one wire in each inlet, no loads and no power. The older M1f and M1g lines retained their balances.

**Repeat comparison.** Two cold runs used copies with the same 74 file hashes. Both began in the world, holding the pickaxe at the same position, with hotbar slots 4 and 9 free, tool in 5, four wires in the source and one per inlet. Each path added two wires per inlet, then used the same two GTIE Wiremill orders for three cycles each. Count clicks and key commands once. Exclude construction, staging, aiming, automatic window closure, the negative second press and waiting.

| Transport then identical mill orders | To receipt at both inlets | Back in world | Through both accepted loads | Approvals included, transport + loads |
| --- | ---: | ---: | ---: | ---: |
| Manual | 10 | 11 | 16 | 0 + 2 |
| GTIE split | 3 | 3 | 7 | 1 + 2 |

Manual transport opened the GT buffer, halved the stack, placed two wires in slot 4, moved the remaining pair with key 9 and closed the buffer. Each chest took an open, shift-click and close. Receipt preceded the last close. The player then selected the tool. GTIE transport selected the tool first, opened the buffer and approved the default 2 + 2. Both paths waited 60 ticks with empty machines, then opened and approved each Wiremill separately. The second mill remained empty after the first approval. The nine-action difference applies to this repeat job only. A manual AE2 comparison remains unmeasured.

Each Wiremill then received 32,768 test EU. Both paths produced twelve fine wires per collector, using 19,200 EU each and leaving 13,568 per machine. No pending work, drops or cursor residue. Stopped copies retained 34 nodes in six networks, twelve BQ records, 21 inventory stacks and three stock targets. An earlier scripted attempt missed a mill when aiming exactly across a block corner. Both measured paths used the same offset on the top face. The mod and test inputs were unchanged.

**Coverage.** The three successful RU dev sessions ran between 19:42 and 19:53 UTC. Restores verified 487 server and 74 client files by hash. All 219 shared JARs matched across the 246-JAR full client and 221-JAR test server, including GT5 5.09.54.265, GTNL 0.2.7, GTNLLib 1.1.6, BetterQuesting 3.8.92-GTNH and bqapi 1.1.3. The dedicated log had 69 GTIE pass markers and 44 errors from other sources. Each successful reduced client logged 918 errors including the known IC2 rubber issue. The AE2 CSV worker also failed. No fatal entries or errors attributed to GTIE, BQ or GTNL in these completed runs. The tests used staged items and power. No owner connected.

## QA-001b owner assessment for 21 December 2026

**21 December UTC update.** [M1t](#d00-m1t-saved-load-after-transfer) reconfirmed the full dedicated start and exact staged consumption. [UX-02](#ux-02-terminal-power-view) checked an existing controller through a reduced integrated client. Neither changed the status of the owner gates below. The isolated launcher still has no authorized profile. No sign-in retry.

First assessment at the start of 21 December in the test environment (UTC+07, still 20 December UTC). **The owner's MV run remains unverified.** The isolated full server ran with GTNL. The reduced client and the full server used separate test worlds. No authenticated player joined that server. The table records earlier evidence through the M1h run at [5e020cc](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/5e020cc1594aab8ab603d4a625d828eaaf2c760e). For private acceptance the full dedicated start passed. All steps below that require the owner are unrun, including full client startup. The missing session is an environment blocker. No new MV gameplay failure was reproduced.

| Owner criterion | Evidence and remaining step |
| --- | --- |
| Full pack and startup | Full dedicated startup passed on 2.9.0 with GTNL 0.2.7, MK I at 29300, tier 2. All 219 common JARs match. The full client's launch and registry remain unverified. GTNL lists the 2.9.0 combination as end of life. |
| Login and permissions | Blocked by the missing authorized Java Edition profile in the isolated launcher. Earlier dev authentication reported `AuthenticationUnavailableException`. No retry under unchanged conditions. A fake owner passed access and denial checks. Verify the actual owner's identity and access in online mode. |
| Ingredients, recipes and crafting | Seven [Assembler recipes](#dedicated-assembler-checks) ran with supplied inputs on a prior full server (69c8999). Natural sourcing, NEI and owner crafting remain open. |
| Placement and physical power | A scripted RU dev deployment (420e0e8) fed MK I through copper with 83 packets of 126 EU from supplied power. Reproduce placement and cable startup from player resources. |
| Cable, cover and terminal | The same scripted run bound the cable through the terminal and attached the cover. Confirm all three links as the connected owner. |
| Machine readings, loss and recovery | The Macerator produced four dust and the terminal lost and recovered readings (420e0e8). The [physical interruption test](#physical-mv-power) covered cable removal and return in isolation. Repeat both on the connected owner's network. |
| BetterQuesting | Twelve dev records survived M1h. Prior server staging preserved ten timestamps among 4,019 quests and 50 lines (69c8999). Verify live progression and synchronization on the full client. |
| Reconnect and restart | Cold dev copies preserved 34 nodes across six networks. The stopped M1h server had five matching members. Live reconnect and owner restart with inventory, links, readings and quests remain open. |
| Backup and update | M1h updated a verified 74-file populated dev copy. Earlier server upgrades restored staged data (69c8999). Still need a backed-up, populated, authenticated test copy with matching pre/post balances and a verified rollback. |
| TPS and conservation | M1h checked exact items and EU with supplied inputs. No player-connected TPS sample. Measure under sustained owner load and check inventories and logs on the same run. |

**21 December update.** [M1al](#d00-m1al-repeat-with-one-input-left) on 7f7284a reconfirmed dedicated startup, tier 2 MK I registration and fake-owner checks. The reduced client measured repeat orders and staged production independently. The isolated launcher still lacks an authorized Java Edition profile. All criteria in the table retain their status. S4 requires a valid session, the complete client and a backed-up test copy with legitimately obtained materials and power. Resume login checks when the prerequisites change.

Resume with an authorized session on an isolated full pack copy. Recheck versions and free space before starting. Preserve the original world and client. Continue to defer multiple players, teams, third-party claims and historical worlds until public qualification or an earlier owner request.

## D00 M1i separate materials for two inlets

20 December 2026 UTC · [813b4dc](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/813b4dc2cfee5d2d4ceb30628b09630726f7323a) · [Setup and controls](forge-integration.md#sending-different-materials-to-two-hv-sections) · D00 experiment under #15. The two-inlet window quotes each face independently. Different products use two row indices and amounts after a revision, exactly twelve bytes on message 4. The server resolves the real slots and validates both destinations before writing any balance. A shared source uses the existing split message and one combined debit. Processing is approved separately. There are no new saved fields.

**Full GTNH 2.9.0 + GTNL 0.2.7 dedicated, 20:39–20:42 UTC.** AssignedRouteSmoke used a fake owner, a hopper with two steel and three copper ingots, and test EU. The first Bender and Wiremill spent 10,752 and 4,800 EU to make two plates and six wires. One confirmed transfer delivered two plates west and three wires south. Three wires stayed behind. Approving the western load left the southern input untouched. The west Bender on circuit 2 made one double plate for 21,504 EU. The south Wiremill on circuit 1 made twelve fine wires for 19,200 EU. Both products reached separate collectors.

The test rejected a changed second source, changed target, insufficient space, revoked ownership, replay, wrong message or revision, truncated payloads, repeated source slot, invalid index and overdraw. Two restricted inlets could each offer row zero for a different physical slot. The preview admitted 40 + 24, refused 40 + 25 and handled a single remaining item. Earlier M1f, M1g and M1h transfers passed in the same world. The stopped copy retained five matching node IDs and 8,176 MK I EU. The subsequent GUI background fix changed only BufferSplitView.class in the production JAR. All other entries matched the dedicated build byte for byte.

**Scripted RU integrated dev Survival.** Restore a verified 74-file M1h save. Stage three single copper wires in buffer slot 1 and two steel plates in slot 2 at a new installation. Switch each inlet's stack and enter one for each. Closing the preview left all five items in place. Repeating and confirming sent a plate west and a wire south. The client refused a second press. After shutdown the source contained one plate and two wires. No machine was loaded.

**Matched repeat.** Start each cold run from that same save, verified by all 74 hashes. Begin in the world with the pickaxe selected at the same position. Hotbar slots 4 and 9 are free, the tool is in slot 5. Deliver the remaining plate and two wires into their existing stacks, then approve one bending cycle and three drawing cycles through the same GTIE machine controls. Count every deliberate click and key once. Exclude one-time setup, aiming, automatic closure, the negative replay probe and waiting.

| Transport then identical loads | At receipt in both chests | Back in world | Both orders accepted | Approvals included, transfer + loads |
| --- | ---: | ---: | ---: | ---: |
| Manual | 9 | 10 | 15 | 0 + 2 |
| GTIE | 3 | 3 | 7 | 1 + 2 |

The manual path opened the GT buffer, used keys 4 and 9 to move both stacks and closed it. Each chest took open, shift-click and close. Receipt preceded the final close. Next the driver selected the tool. GTIE selected the tool first, opened the buffer and confirmed the two proposed assignments without changes. Both paths waited 60 ticks with empty machine inputs. Each machine required its own right-click and approval. The wire stayed in the inlet until the second approval. The eight saved actions apply only to this repeat transfer and processing order. A matched AE2 comparison remains unmeasured.

Both paths used 32,768 supplied EU per machine after acceptance. The west Bender spent 21,504 EU for one double steel plate. The south Wiremill spent 19,200 EU for twelve fine copper wires. The stopped saves retained 11,264 and 13,568 EU, empty inputs and output buffers, no pending work and no drops. The collectors held the exact products. The 34 nodes across six networks, 12 BQ completions, 21 inventory stacks, three stock targets and earlier M1f–M1h outputs matched.

**Coverage.** The three scripted RU runs took place between 20:44 and 20:53 UTC. Hash verification after extraction matched 483 server and 74 client files. All 219 shared JARs matched on the isolated 246-JAR client and 221-JAR test server, including GT5 5.09.54.265, GTNL 0.2.7, GTNLLib 1.1.6, BetterQuesting 3.8.92-GTNH and bqapi 1.1.3. The server log had 70 GTIE pass markers and 44 error entries. Each dev log had 918 errors including the known IC2 rubber issue. The AE2 CSV worker also failed. No fatal entries or errors attributed to GTIE, BQ or GTNL. The [owner assessment](#qa-001b-owner-assessment-for-21-december-2026) remains unchanged. No full client login or unaided Survival crafting was tested.

## D00 M1j two buffers into one inlet

20 December 2026 UTC · [85942c5](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/85942c5a3dfc10eb2750fc6ba9a0ea57181c4958) · [Setup and controls](forge-integration.md#collecting-two-materials-from-two-hv-buffers) · D00 experiment under #15. The top edge of an inlet with two single-destination sources opens a collection preview. The center still opens the processing preview. The server quotes one list per extraction face. Preview marker 254 carries both buffer addresses. Message 5 accepts exactly twelve bytes, a window revision and two pairs of row index and amount. Slot zero in each buffer is independent. Two empty-inlet quotes for slot zero resolve to chest slots zero and one. Both source debits and both credits share one rollback check. No new save fields.

**Full GTNH 2.9.0 + GTNL 0.2.7 dedicated, 21:45–21:48 UTC.** GatherRouteSmoke used a fake owner, hopper inputs and supplied EU. Bender A used two steel ingots and 10,752 EU for two plates. Wiremill B used three copper ingots and 4,800 EU for six single wires. One confirmation moved two plates and three wires into C and left three wires in B. A separate load started the receiving machines. Bender C used 21,504 EU for one double steel plate. Wiremill C used 19,200 EU for twelve fine wires. All thirteen items reached the same collector.

The test rejected a revoked second owner, a changed source balance, identical materials, a competing third material, a filled destination, wrong request type, stale revision, invalid row, overdraw and replay. Reversed stacks with 63 plates and 62 wires offered one plate and two wires. Earlier M1f–M1i paths also passed. After shutdown the five registry IDs matched the chunk data and MK I held 8,176 EU. All 7,806 default quest file hashes matched.

**RU integrated dev Survival.** Start from a verified 74-file M1i save. The driver installed the three sections and staged two steel plates in A and three single copper wires in B. Right-clicking the north edge of the lid opened the two-buffer window. Entering one of each and closing it left all five items in the buffers. Confirming the same selection after reopening delivered one of each to separate slots. A second press was rejected. On disk A retained one plate and B retained two wires. All six machines were idle.

**Matched repeat.** The two cold copies had identical SHA-256 hashes across all 74 files. Both runs started on the world screen with a pickaxe selected at the same position. Hotbar slots 4 and 9 were empty and the tool occupied slot 5. Deliver the remaining plate and two wires into the existing stacks. Then use the same processing window to submit one bending cycle and three drawing cycles. Count each deliberate click or key once. Exclude installation, aiming, automatic closure, negative replay probes and wait time.

| Transport then identical loads | At receipt | Back in world | Both loads accepted | Approvals included, transfer + load |
| --- | ---: | ---: | ---: | ---: |
| Manual | 9 | 10 | 13 | 0 + 1 |
| GTIE | 3 | 3 | 5 | 1 + 1 |

Manual transport took three actions per buffer (open, move to hotbar with key 4 or 9, close), then open C, shift-click twice and close. Receipt preceded that final close. Next the driver selected the tool. GTIE selected the tool first, opened the edge preview and approved the defaults. Both paths waited 60 ticks with empty machine inputs, then used a center right-click and a single joint load approval. The eight saved actions apply only to this repeat with matching stacks. AE2 job counts remain unmeasured.

Each receiver got 32,768 test EU after acceptance. Both runs produced one double steel plate and twelve fine copper wires for 40,704 EU. Disk inspection found 11,264 and 13,568 EU left, no pending work, no nearby drops and identical products in the collector. Six networks with 34 nodes, 12 BQ completions, 21 inventory stacks, three stock targets and earlier section results matched.

**Coverage.** Three scripted RU dev runs from 21:48 to 21:57 UTC. Extracted backups matched 496 server and 74 client files. All 219 common JARs matched between the 246-JAR isolated full client installation and the 221-JAR test server, including GT5 5.09.54.265 and GTNL 0.2.7. The server log had 71 GTIE pass markers and 44 error entries. Each dev log had 918 errors, including the known IC2 rubber issue, and a failed AE2 CSV export thread. No fatal entries or errors attributed to GTIE, BQ or GTNL. The [owner assessment](#qa-001b-owner-assessment-for-21-december-2026) still applies. Full client startup, online login, natural materials and player-connected TPS remain unverified.

## D00 M1k saved HV recipe pair

20 December 2026 UTC · [b07d126](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/b07d126a8991593ea363a761d6c5eaaddebc957b) · [Setup and controls](forge-integration.md#reusing-a-pair-of-hv-recipes) · Experiment under #15. The server keeps one bounded `gtieFabrication` v1 compound under the player's persisted Forge data. It records the owner UUID, dimension, inlet coordinates and two ports. Each lane has its selector, exact ingredient and product registry names, metadata and quantities, cycles, rate and ticks. It holds no stacks that can be withdrawn, running jobs or permissions. Missing data on an older current save means no preset. Loading the world never submits work.

The server tests both fresh assignments against the saved recipe pair. A matching hint carries only the route and two bounded counts. The window requires matching client and server builds. Save messages 3 and 4 use the same ten-byte revision and cycle payload as the two normal load messages. Saving validates the live quote and expires the window without touching the inventories. Applying edits only the preview. The ordinary load button still submits the current selection through the one-shot server checks.

**GTNH 2.9.0 + GTNL 0.2.7 dedicated, 22:37–22:41 UTC.** PresetSmoke and SectionSmoke used fake owners, staged materials and test EU. Saved a reversed 2 + 2 assignment, found it after the stacks changed order, replaced it with 3 + 2 and recalled it. A separate single-stack case kept all ten ingots on save. Truncated, trailing and stale packets failed. Wrong owner, invalid port, missing item, zero cycles, malformed rate and future version preserved the original test records. Changed selector, duration, rate, section or insufficient output space prevented reuse. Revoked edit access, stale stock and replay failed. The confirmed order delivered three plates and eight fine wires for 16,128 + 12,800 EU with six ingots and four wires left. No automatic refill. The stopped world retained five matching node IDs and 8,176 MK I EU. All 7,806 default quest file hashes matched.

**RU integrated dev Survival, first load.** The scripted client opened a verified 74-file copy of the populated M1j world. The driver installed the square and supplied six single copper wires in slot 1 and nine steel ingots in slot 2. Both selectors were set to 1. For one-time setup, select the tool, open the center of the inlet lid, swap the assignments, enter 3 and 2 cycles and save. No load approval is needed to save. The test reopened the window, applied the preset and closed it. After both save and cancellation the inlet still held all 15 items and the collector was empty.

The first explicit load took three ingots and two wires. The driver then supplied 32,768 EU to each machine. The collector received three steel plates and eight fine copper wires. The stopped save contained the v1 preset, six ingots, four wires and 16,640 + 19,968 EU. Setup, first load and negative checks were separate from repeat measurement.

**Matched repeat.** Both cold copies came from that stopped save and matched all 74 file hashes. They started on the world screen with the pickaxe selected, at the same position and with the same available preset. The manual run used the existing half-batch shortcuts and ignored the preset. Each key selection or button press counted once, ending when the integrated server accepted both loads. Aiming, waiting, automatic window closure and a separate rejected replay probe were excluded.

| Method | Actions from the world screen | Total | Load approvals included |
| --- | --- | ---: | ---: |
| Manual | Select slot 5, right-click inlet, swap, halve Bender, halve Wiremill, approve | 6 | 1 |
| Preset | Select slot 5, right-click inlet, apply 3 + 2, approve | 4 | 1 |

Each repeat spent 16,128 EU on bending and 12,800 EU on drawing with no additional power injection. Both stopped copies had **six plates and sixteen fine wires** including the first batch, three steel ingots and two single wires left in the inlet, and 512 + 7,168 EU remaining. Neither had a pending load, loose items at the section or a changed preset. All 34 node identities across six networks, 12 quest records, 21 inventory stacks and three stock targets survived. This comparison covers physical HV processing only. A matched ME order remains unmeasured.

**Coverage.** Three scripted RU dev runs from 22:41 to 22:50 UTC. Restored archives matched 504 server files and 74 client files. All 219 shared JARs matched between the isolated 246-JAR full client installation and the 221-JAR test server. The server recorded 72 GTIE pass markers and 44 error entries. Each dev log had 918 errors including the known IC2 rubber issue, and a failed AE2 CSV export thread. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. The [owner assessment](#qa-001b-owner-assessment-for-21-december-2026) still applies. Full client startup, online login, natural materials and TPS with the owner connected remain unverified.

## D00 M1l orders by finished quantity

20 December 2026 UTC · [2d503d7](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/2d503d7a75f2002a4d9da3781d777c14efece6e9) · [Setup and controls](forge-integration.md#ordering-by-finished-quantity) · Experimental work under #15. The client uses the exact product per cycle in the server quote to find the smallest whole number of cycles meeting the target. Selection still checks the two loads together against the shared stock and outlet space. Each approval sends the existing revision, assignment and cycle counts. The server rebuilds the quote before any transfer. No new packet, pending order, inventory, save field or automatic submission.

The focused JUnit test covers all positive integer yields and cycle counts up to one stack, every attainable target, one beyond the limit and malformed inputs. GT5 5.09.54.265 and ModularUI2 2.3.94 were used for this check and build.

**GTNH 2.9.0 + GTNL 0.2.7 dedicated, 23:36–23:39 UTC.** SectionSmoke ran with fake owners, supplied inputs and test EU. A target of ten fine wires quoted twelve for three single wires. With only eight spaces left, the new quote rejected ten and the server rejected the previous larger load with all 15 inputs intact. The seven-wire target matched the existing two-cycle test. The collector received eight fine wires plus three steel plates for 12,800 + 16,128 EU. The shared-stack case rejected nine plates plus three single steel wires from ten ingots. The authorized three-plate and three-wire request matched the delivered three plates and four wires. Changed stock, revoked edit permission and replay checks passed. After shutdown the registry matched five distinct node IDs in the world, MK I retained 8,176 EU and all 7,806 default quest files matched their original hashes.

**RU integrated dev Survival, first order.** A copy of the populated M1k world matched all 74 files before launch. The test kept its existing layout, prior products and 3 + 2 cycle preset. The driver added six ingots and six single wires and charged each GT machine to 32,768 EU. With nine steel ingots and eight wires available, requesting 33 fine wires exceeded the quoted maximum of 32. Neither load nor preset replacement submitted. Reapplying the preset cleared both targets. Cancelling a valid preview left all 17 inputs, 22 prior products and the full charge untouched.

The next preview showed three plates, ten requested fine copper wires, two extra and twelve actual wires. Each lane showed three cycles. After approval, three steel ingots and three single copper wires became three plates and twelve fine wires for 16,128 + 19,200 EU. A duplicate press failed. After checking the balances, the test recharged both machines to 32,768 EU before shutting down for the repeat comparison.

**Matched repeat.** Two cold copies had the same hashes for all 74 files. Both started in the world at the same position with the pickaxe selected, five wires in slot 1, six ingots in slot 2, nine plates and 28 fine wires in the collector. The scripted client used the same build, preset and recipe assignments in both runs. Each field focus, key and button counted once, from the world screen to acceptance of both loads. Aiming, machine time, automatic closure and the extra rejected replay probe were excluded.

| Mode | Common start | Wiremill entry | Finish | Total | Approvals included |
| --- | --- | --- | --- | ---: | ---: |
| Manual cycles | Select tool, right-click inlet, apply 3 + 2 | Focus cycles, Delete, 3, Enter | Approve | 8 | 1 |
| Finished quantity | Select tool, right-click inlet, apply 3 + 2 | Focus output, 1, 0, Enter | Approve | 8 | 1 |

There was no action saving in this comparison. The second path calculated the required cycles and displayed the surplus. Neither repeat received additional power. Both spent **35,328 EU** and added three plates and twelve fine wires. Each stopped world held 12 plates and 40 fine wires, three ingots and two wires left in the inlet, 16,640 and 13,568 EU, no pending load or loose items at the section. The v1 preset, 34 node identities across six networks, 12 quest records, 21 inventory stacks and three stock targets matched the M1k copy. ME repeat actions remain unmeasured.

**Coverage.** Three RU dev runs from 23:39 to 23:46 UTC. Extracted backups matched 476 server and 74 client files. All 219 common JARs matched between the isolated full client installation and test server. The server log had 73 GTIE pass markers and 44 error entries. Each dev log had 918 errors including the known IC2 rubber issue and a failed AE2 CSV export thread. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. All game processes stopped. The [21 December owner assessment](#qa-001b-owner-assessment-for-21-december-2026) still applies. The isolated launcher lacked an authorized Java Edition profile. Full client startup, login, natural sourcing and owner-connected TPS remain unverified.

## D00 M1m downstream material shortfall

21 December 2026 UTC · [c6697a9](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/c6697a9688d6d0368b90669cb4269875dbb24418) · [Setup and controls](forge-integration.md#supplying-a-downstream-output-target) · Experimental work under #15. GT5 5.09.54.265 and ModularUI2 2.3.94. The server previews the downstream machine using one physical input stack plus the transferable amount. The same selector, deterministic recipe, cycle and output capacity checks apply as in a direct load. The offer can include an optional recipe table for a single route. Use the same build on both ends. The 11-byte request for action 6 carries the revision, row, machine and minimum output. The server derives the quantity, rechecks both inventories, permissions, machine and outlet, then executes the existing reversible transfer. No new saved state, automatic order or energy debit at transfer.

**GTNH 2.9.0 + GTNL 0.2.7 dedicated, 00:47–00:51 UTC.** BufferRouteSmoke used a fake owner, supplied resources and a real upstream GT run that produced six single wires and two plates. With one wire added to the receiving chest, the target of ten fine wires required two more inputs. The offer survived serialization. A truncated offer, stale revision, missing target, extra quantity, unknown machine, covered target of four and impossible target of 29 failed. Changing either stock, splitting the input, changing the selector, revoking edits or filling the outlet prevented transfer. One approval left four wires at the source, three at the inlet and no machine load or charge change. Replay failed. The fixture restored the separate M1f starting stock before testing manual delivery. The stopped server had five matching node IDs including MK I at 8,176 EU. All 7,806 original quest files passed their hash checks.

**RU integrated dev Survival.** Restored the populated M1l backup and verified 74 source files. Reused the M1f layout and 16 fine wires in its collector. Supplied four more single wires to bring the source to six, one to the receiving chest and test power to bring Wiremill 2 to 32,768 EU. The first driver stopped at the four-item check because it assumed the Wiremill was selected. GT's ProcessingWire registers two selector-1 recipes. A single copper wire makes two small springs in the Bender or four fine wires in the Wiremill. The corrected driver used a fresh copy and explicitly switched machines. Server quotes for a target of four showed one missing input for springs and zero for fine wires. For ten the shortfalls were four and two respectively.

With Wiremill 2 selected, neither a covered target of four nor a target of 29 above the maximum of 28 submitted. Cancelling a valid ten-wire preview left both stocks, products and EU untouched. The Russian screen showed six to four in the buffer, one to three in the chest, three cycles and twelve fine wires including two extra. Approval transferred two single wires. The second press was rejected and the machine stayed idle at full test charge for over 40 ticks. A separate load approval produced twelve fine wires for 19,200 EU. After checking delivery the driver put one wire in the chest and restored the charge to 32,768 EU before making the repeat copies.

**Matched repeat.** The 74 input file hashes were identical. Each cold copy started on the same world screen with the pickaxe selected, two plates and four single wires in the source, one wire in the inlet, 28 fine wires in the collector and 32,768 EU in Wiremill 2. Both paths used the same build. The baseline used the existing manual amount control. Count every deliberate key, field focus and button until the second approval was accepted. Exclude fixture setup, aiming, automatic closure and GT processing time.

| Mode | Common start | Choose amount | Finish | Actions | Approvals included |
| --- | --- | --- | --- | ---: | ---: |
| Manual | Select tool, right-click buffer, next stack | Half | Approve transfer, right-click Wiremill, approve load | 7 | 2 |
| By output | Same | By output, select Wiremill, focus, 1, 0, Enter | Same | 12 | 2 |

The target path took **five more actions**. Half of this particular source stack already equalled the shortfall. The new path calculated the material and surplus. Both runs transferred two wires, consumed three, added twelve fine wires and spent 19,200 EU without a refill. Both stopped worlds retained two plates and two wires at source, 40 fine wires in the collector and 13,568 EU in the machine. No pending load or dropped items at the section. All 34 nodes across six networks, 12 quest records, 21 inventory stacks, three stock targets and the separate 3 + 2 preset survived. ME repeat actions remain unmeasured.

**Coverage and owner assessment, 01:03 UTC.** The three successful RU dev runs followed the driver correction. Extracted backups matched 489 dedicated and 74 integrated files. The full client installation and dedicated pack shared 219 identical JARs. The dedicated log had 74 GTIE pass markers and 44 error entries. Each successful dev log had 918 errors including the known IC2 rubber issue and a failed AE2 CSV export thread. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL in these completed runs. All game processes stopped. The [21 December assessment](#qa-001b-owner-assessment-for-21-december-2026) still applies. Only full dedicated startup is confirmed for the private pack. The missing authorized Java Edition session still blocks the owner path, including live synchronization, reconnect, a populated dedicated upgrade with rollback and connected TPS.

## D00 M1n paired downstream targets

21 December 2026 UTC · [3981a01](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/3981a018abbdcaac1989c8453e86d3071871e0d6) · [Setup and controls](forge-integration.md#supplying-two-downstream-output-targets) · Experimental work under #15 with GT5 5.09.54.265 and ModularUI2 2.3.94. Each single-machine quote now carries its best output slot and the cycle limit of its best alternative. If the two best slots coincide, one of the requested batches must fit its own alternative. Tied slots are valid alternatives. The client checks both requests against those limits. The 13-byte action 7 carries the revision, first source row, machine, first output target, second source row and second output target. The server derives both quantities, rechecks both recipes, stocks, rights and shared output space, and uses the reversible transfer path. No new saved state, energy debit at transfer or automatic order.

**Full GTNH 2.9.0 + GTNL 0.2.7 dedicated, 01:43–01:47 UTC.** BufferRouteSmoke used a fake owner, supplied materials and test EU. The first section produced two plates and six wires. With one of each in the second inlet, the server calculated one more plate and two more wires for one double plate and ten fine wires. Reverse selection survived serialization. A truncated offer, expired revision, incorrect length, extra quantity, bad indices, machine, duplicate row and invalid targets failed. Changing the second stack at either end, changing the Bender selector or revoking edits prevented the whole transfer.

One remaining empty slot could serve either product alone. It blocked the pair both in a new offer and on confirmation of an earlier quote. Adding room for eight fine wires allowed a target of eight and still blocked ten. With space restored, a single approval left one plate and four single wires at source and two plates and three wires at the inlet. Both machines remained empty at zero EU. Replay failed. The covered pair needed no transfer. Raising the fine wire target to 13 moved only one more wire. The fixture restored the independent M1g balances. After shutdown, five node IDs matched their chunks, MK I held 8,176 EU and 7,806 default quest file hashes matched.

**RU integrated dev Survival.** Restored the M1m backup by hash. The test reused the M1g layout and its collector with two double steel plates and 16 fine copper wires. Test inputs brought the source to three plates and six single wires and supplied one of each to the inlet. Test power brought each machine to 32,768 EU. An excessive second target of 29 (limit 28) blocked both rows. Closing a valid preview left both inventories, products and charges intact.

The RU screen showed the plate moving from three to two at source and one to two at the inlet. The wire moved from six to four at source and one to three at the inlet. One approval moved those quantities and the duplicate press was rejected. Both machines stayed idle for over 40 ticks. The separate inlet approval loaded five inputs. One bending cycle made a double steel plate for 21,504 EU. Three drawing cycles made twelve fine copper wires including two surplus for 19,200 EU. Before the repeat copies the driver supplied one more plate and one more wire to the inlet and recharged each machine to 32,768 EU.

**Matched repeat.** Both cold copies had identical hashes for all 74 input files. Both began at the same world screen with the pickaxe selected, two plates and four wires at source, one of each at the inlet, three double plates and 28 fine wires in the collector and 32,768 EU per machine. Both used the same build. Count field focus, each key, each click and both approvals until acceptance of the joint machine load. Exclude one-time setup, aiming, automatic closure and processing time.

| Mode | Start | Amounts | Finish | Actions | Approvals included |
| --- | --- | --- | --- | ---: | ---: |
| Existing manual transfer | Select tool, right-click buffer, add second material | Half on each row | Approve transfer, right-click inlet, approve load | 8 | 2 |
| Two output targets | Same | By output, focus, 1, Enter, focus, 1, 0, Enter | Same | 14 | 2 |

The new mode took **six more actions**. Each manual half happened to equal that row's shortfall. The target mode calculated both inputs, forecast surplus and checked the shared outlet. Each run added one double plate and twelve fine wires for **40,704 EU**. The stopped worlds held one plate and two wires at source, empty inlet and outlet, four double plates and 40 fine wires collected, no drops or pending load and 11,264 + 13,568 EU. The 34 node identities across six networks, 12 quest records, 21 inventory stacks, three stock targets and separate preset matched the M1m copy. ME actions remain unmeasured.

**Coverage and owner assessment.** Three RU dev runs from 01:47 to 01:57 UTC. Extracted archives matched 497 server and 74 client files. The isolated full client installation and server had 219 identical shared JARs. The server logged 75 GTIE pass markers and 44 errors. Each dev log had 918 errors including the known IC2 rubber issue and a failed AE2 CSV export thread. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. The game processes stopped. The [21 December assessment](#qa-001b-owner-assessment-for-21-december-2026) remains unchanged. Full dedicated startup passed. The isolated launcher still lacked an authorized session. Full client launch, owner login, natural sourcing, live geometry and quest sync, reconnect, backed-up owner upgrade with rollback and connected TPS remain unverified.

## D00 M1o shared input targets

21 December 2026 UTC · [d36a742](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/d36a7424e4bcd415c5687d63f753ed47174b9e08) · [Setup and controls](forge-integration.md#supplying-two-products-from-one-material) · #15 experiment with GT5 5.09.54.265 and ModularUI2 2.3.94. GT5 ProcessingWire supplies both selector 1 recipes. One single copper wire makes two small springs in the Bender or four fine wires in the Wiremill. The tool rounds each target up to whole cycles, adds the input costs and deducts the inlet stock once.

**Protocol and admission.** Marker 251 uses the existing outlet quote layout for an inlet with at most one occupied slot. Earlier markers still decode with sharing disabled. Action 8 carries 11 bytes for the revision, source row and two product targets in Bender/Wiremill order. The server calculates the only debit, rechecks both recipes and distinct output space, then simulates the actual shared load at the resulting stock level. Both selected lanes must match before the reversible two-inventory transfer. No automatic processing, new persistence or recipe edits.

**GTNH 2.9.0 + GTNL 0.2.7 dedicated, 02:45–02:49 UTC.** Loopback, online mode, disposable world, fake owner and supplied resources. BufferRouteSmoke used six wires from the first GT section. Targets of three springs and ten fine wires required five wires with an empty chest and three more with two held. The quote round-tripped. Old offers, expired revisions, malformed lengths, a client-supplied debit, invalid rows, zero, covered and excessive targets failed. Changed source or destination, a second inlet stack, either changed selector, revoked edits and one remaining output slot prevented the transfer. One approval left three wires at source and five in the chest. Replay failed. Both machines remained empty with zero EU. The inlet offered four springs and twelve fine wires. The fixture restored its inputs and prior single and paired tests passed. Shutdown returned zero. Five node IDs matched their chunks, MK I held 8,176 EU and 7,806 default quest file hashes matched.

**Russian integrated dev Survival, 02:49–02:58 UTC.** Restored the 74-file populated M1n backup by hash. Reused the M1f square with two steel plates and 40 collected fine wires. Test inputs brought the source to nine single wires and supplied two more in the chest. Test charge was 32,768 EU per machine. Targets 11 and 21 required twelve wires together and failed with eleven available. Targets 2 and 4 already had enough stock. Closing a valid preview preserved both inventories and charges. The valid transfer changed the wire counts from 9 to 6 and 2 to 5. Duplicate confirmation failed. Both machines remained empty for over 40 ticks. The chat message named two bending cycles and three drawing cycles. The inlet required a separate load approval. The driver supplied two wires to the empty inlet and restored the test charge before making repeat copies.

**Matched repeat.** Both copies used the same build and started with 74 identical file hashes, the world screen and pickaxe selected. Both had two plates and six single wires at source, two single wires in the inlet, four small springs and 52 fine wires collected, and 32,768 EU per machine. Count clicks, field focus, digits and Enter through acceptance of the same five inputs. Exclude one-time setup, aiming, automatic closure and processing time.

| Method | Start | Transfer amount | Finish | Actions | Approvals included |
| --- | --- | --- | --- | ---: | ---: |
| Existing manual transfer | Choose tool, right-click buffer, next stack | Half | Approve transfer, right-click inlet, Bender half, Wiremill max, approve load | 9 | 2 |
| Shared output targets | Same | Shared mode, focus, 3, Enter, focus, 1, 0, Enter | Same | 16 | 2 |

Setting two targets took **seven more actions**. Half the source happened to equal the shortfall. Shared mode computed the required input, showed the surplus and checked room for both outputs. The second screen still needed both cycle counts. The Bender used 128 EU/t for 25 ticks twice. The Wiremill used 128 EU/t for 50 ticks three times. Each run added four small copper springs and twelve fine wires for **25,600 EU**. The stopped saves held two plates and three wires at source, empty inlet and outlet, eight springs and 64 fine wires collected, no drops or pending loads and 26,368 + 13,568 EU. Both preserved 34 node identities in six networks, 12 BQ records, 21 inventory stacks, three stock targets and the earlier preset. ME actions remain unmeasured.

**Coverage.** Extracted archives matched 479 server and 74 client files. All 219 shared JARs matched between the isolated full client installation and the server. The server logged 76 GTIE pass markers and 44 errors. Each dev run logged 918 errors including the known IC2 rubber issue and a failed AE2 CSV export thread. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. All game processes stopped.

**[Owner assessment on 21 December](#qa-001b-owner-assessment-for-21-december-2026).** Full dedicated startup passed again. The isolated launcher still lacks an authorized Java Edition profile. The full client, online owner permissions, natural sourcing and crafting, physical MV power and binding, live readings and recovery, BQ sync, reconnect and restart, a backed-up owner upgrade with rollback and connected TPS remain open. The populated dev copy and fake owner cover only their respective test paths.

## D00 M1p transferred batch preview

21 December 2026 UTC · [c4e4b54](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/c4e4b548a7e8de18c2e2375a90b3208b2ae9739d) · [Setup and controls](forge-integration.md#loading-a-transferred-batch) · #15 experiment on GT5 5.09.54.265 and ModularUI2 2.3.94.

After a successful shared top-up the server records a single suggestion per player with weak references to the session, chest, machines and output buffer. The next tool action on a block consumes it. It expires after 600 ticks. The server builds a fresh offer with current rights and compares the selected input slot, stack, position, recipe data, cycles, EU and output room with the approved transfer. Changed or unavailable offers cannot apply the suggestion.

Shared preview tag 135 adds two bounded output targets to the existing row data. Both must round to a legal batch using the exact shared stock. Ordinary shared windows still use tag 132. Loading still accepts only the revision and cycle counts after a separate approval. Each load rechecks the live offer and spends real inputs once. No change to persisted presets, world data or recipes.

**Full GTNH 2.9.0 + GTNL 0.2.7 dedicated, 03:43–03:47 UTC.** Online loopback server, fake owner and supplied resources. BufferRouteSmoke checked the actual transfer of three single copper wires onto two in the inlet. Failed transfers left no suggestion. A second player object with the same profile had no suggestion. The owner received targets 3 and 10 and cycles 2 and 3 exactly once. A second opening defaulted to 1 and 1. The targets survived serialization. Missing and trailing bytes, zero or excessive targets, targets inconsistent with the transferred batch and injected goals on the load command failed. An edited one plus two cycle order still used the normal approval path.

A different inlet, moved stack, selector change, session change and revoked edit rights could not reuse the suggestion. Adding one wire after preview blocked the original load and preserved all six. The server exited normally. Five node IDs matched their chunks. MK I held 8,176 EU. All 7,806 default quest file hashes matched.

**RU integrated dev Survival.** Restored the stopped M1o archive by hash. The test used the existing M1f section with supplied stock and EU. On the first run, three wires moved onto two. The two machines remained idle. The next chest preview showed two bending cycles, three drawing cycles, targets of three small copper springs and ten fine wires and surpluses of one and two. Halving the bending cycles cleared only that target. Closing left all five wires in the chest and both charges intact. Reopening showed 1 + 1 and blank targets. Only after those checks did the driver withdraw three wires from the chest, four springs and twelve fine wires from the collector for the repeat setup.

**Matched repeat.** Both new runs started from copies with 74 identical file hashes. The recorded [M1o run](#d00-m1o-shared-input-targets) had the same initial screen, materials, selectors and EU. All three started in the world with the pickaxe selected. Buffer 1 held two steel plates and six single copper wires. Inlet 2 held two single wires. The collector held four small springs and 52 fine wires. Each downstream machine had 32,768 EU. Count tool selection, each click, field focus, each digit, Enter and approvals through acceptance of the same two loads. Exclude initial setup, aiming, automatic closure and processing time.

| Method | Start | Set amounts | After approving transfer and opening inlet | Actions including approvals | Approvals |
| --- | --- | --- | --- | ---: | ---: |
| Manual, current build | Choose tool, open buffer, next stack | Half | Bender half, Wiremill max, approve | 9 | 2 |
| M1o, prior recording | Same | Shared mode, focus, 3, Enter, focus, 1, 0, Enter | Bender half, Wiremill max, approve | 16 | 2 |
| M1p, current build | Same | Same two targets | Review and approve | 14 | 2 |

The two target-mode action traces differ only by the two manual cycle adjustments. Manual transfer was still five actions shorter in this example because half the source happened to equal the shortfall. Both stopped M1p worlds had three single wires and two plates at source, an empty inlet and outlet, eight springs and 64 fine wires in the collector, no drops or pending loads. Each run consumed 6,400 + 19,200 EU and left 26,368 + 13,568 EU. The earlier personal preset, 34 node identities across six networks, twelve quest completions, 21 inventory stacks and three stock targets survived. ME actions remain unmeasured.

**Coverage and [owner assessment](#qa-001b-owner-assessment-for-21-december-2026).** Three RU dev runs from 03:47 to 03:56 UTC, with test materials and charge. Extracted archives matched 514 server and 74 client files. The isolated full client installation and server matched on 219 common JARs. The server recorded 77 GTIE pass markers and 44 errors. Each dev log had 918 errors, including the known IC2 rubber issue and a failed AE2 CSV exporter. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. Game processes stopped. Full dedicated startup passed. Full client startup and owner entry still lack an authorized profile. Natural crafting, physical MV deployment, readings and recovery, live quest sync, reconnect, backed-up owner upgrade with rollback and connected TPS remain open.

## D00 M1q shared batch from a preset

21 December 2026 UTC · [b817d7a](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/b817d7a448412bb5cf2830f2b777e35344bfb16a) · [Setup and controls](forge-integration.md#supplying-a-shared-batch-from-a-preset) · #15 experiment on GT5 5.09.54.265 and ModularUI2 2.3.94.

**Criterion.** A saved two-cycle Bender and three-cycle Wiremill batch should find copper behind steel in the source buffer. Two wires in the receiving chest should reduce the transfer from five to three. Transfer requires approval. The inlet should offer the same two loads for a separate approval, producing four small copper springs and twelve fine copper wires.

For each eligible shared input the server combines the existing two single-machine offers. It checks the owner's v1 preset against the receiving section, machine sides, selectors, inputs, products, cycles and recipe costs. It checks the combined supply and separate output capacity. The first complete match wins. The resulting output targets are the actual yields of the saved cycles. The original rounding surplus is unknown.

Buffer preview tag 250 adds a row index and two cycle counts. Decoding reconstructs the order from that row. Approval 9 accepts only the eight-byte revision of the current window. The server uses its own selection and rechecks the saved pair against the predicted post-transfer load before moving any wire. The existing shared transfer checks and one-use inlet suggestion still apply. The ordinary manual paths remain available. No recipe or persistent format changes.

**Full GTNH 2.9.0 + GTNL 0.2.7 dedicated, 04:38–04:41 UTC.** On the isolated online-mode loopback server, BufferRouteSmoke saved and replaced a batch with a fake owner and supplied items. A full inlet prevented another debit. An insufficient source produced no preset offer. Changed inlet, owner, section, selector, edit access, outlet capacity and a valid smaller replacement all invalidated the original order. A fresh smaller quote needed only one wire. Invalid row and cycle data, truncation, wrong revision, extra bytes and replay failed. One approval moved three wires onto two, left both machines idle and offered the 4 + 12 load. Five saved node IDs matched their chunks, MK I retained 8,176 EU and all 7,806 default quest file hashes matched. The server stopped normally.

**One-time setup in RU integrated dev Survival.** Verified 74 files from the stopped M1p backup before updating a separate copy. The test driver supplied materials and EU. The normal shared transfer delivered three onto two at the existing M1f inlet. The next preview showed the original goals of three and ten rounded to two and three cycles. **Replace preset** saved these cycles instead of the prior section's personal pair. All five inputs and both 32,768 EU charges stayed in place. The driver then withdrew three wires and four springs plus twelve fine wires from the respective chests, and stopped the world for repeat tests.

**Matched repeat.** Three fresh launches of the same build used copies with all 74 starting hashes identical, including the preset. Each started in the world with the pickaxe selected. The first buffer held two steel plates and six single copper wires. Inlet 2 held two wires. The collector held four small springs and 52 fine wires. Both selectors were 1 and both machines started with 32,768 EU. The local driver used hotbar and use-item bindings, then the actual screen controls and network handlers. Count each selection, click, focus, digit and Enter from that screen through acceptance of the same 2 + 3 loads. Exclude aiming, preparation, automatic closure and processing time.

All three start with choosing the tool and opening buffer 1. All three approve a transfer of three wires, open inlet 2 and approve the two loads. These five actions are included below.

| Method | Additional input at buffer | Additional input at inlet | Actions | Included approvals |
| --- | --- | --- | ---: | ---: |
| Manual transfer with existing M1k preset | Next material, half | Apply preset | 8 | 2 |
| Existing M1p target entry | Next material, shared mode, focus, 4, Enter, focus, 1, 2, Enter | None | 14 | 2 |
| M1q | Review preset | None | 6 | 2 |

Half of this particular source stack happened to equal the shortfall. The new path saved two actions against that manual shortcut and eight against target entry. The RU preview showed the second source slot going from six to three and the first inlet slot from two to five. The load preview showed 4 + 12 with no surplus. Each run spent 6,400 + 19,200 EU and ended with two steel plates and three wires at source, empty inlet and outlet, eight springs and 64 fine wires collected, no drops or pending loads. Each stopped copy retained the same 2 + 3 preset, earlier section balances, 34 nodes across six networks, twelve BQ completions, 21 inventory stacks and three stock targets. ME actions remain unmeasured.

**Coverage and [owner assessment](#qa-001b-owner-assessment-for-21-december-2026).** Four RU dev runs from 04:41 to 04:52 UTC. Extracted backups matched 498 dedicated and 74 client files. All 219 common client and server JARs matched. The server recorded 78 GTIE pass markers and 44 errors. Each dev log had 918 errors including the known IC2 rubber issue. The AE2 CSV exporter also failed. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. All game processes stopped. Full dedicated startup passed. The isolated launcher still lacks an authorized profile. Full client startup, owner entry, natural crafting, MV placement, cable power, links, readings and recovery, live BQ sync, reconnect, populated owner update with rollback and connected TPS remain open.

## D00 M1r paired supply from a preset

21 December 2026 UTC · [978e50d](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/978e50df7ad9cb7f833b1f88fa6c6b922d4f90a5) · [Setup and controls](forge-integration.md#supplying-a-preset-with-two-different-materials) · #15 experiment on GT5 5.09.54.265 and ModularUI2 2.3.94.

**Criterion.** With a saved 1 + 3 cycle pair, find steel plates and single copper wires in one upstream buffer. Count the receiving chest's one plate and one wire. Transfer only one plate and two wires together on approval. Preserve a covered row. Wait for separate approval before producing one double steel plate and twelve fine copper wires.

The server decodes the existing v1 preset, checks its owner, location and machine sides, then scans up to 27 accessible rows against both saved recipes. Each lane must match its selector, whole input and output stacks, cycle count, EU/t and duration. The server tests the two resulting inlet stacks together against the real GT recipes and separate outlet slots before display and again at confirmation. Both source stacks must be selectable. A zero shortfall leaves that row untouched. The normal 64-item limit and rollback apply to the combined debit.

Preview tag 249 adds two source row indices and two cycle counts in Bender then Wiremill order. Both sides reconstruct the shortfalls from the quoted stacks. Preset action 9 still accepts only the current eight-byte revision. Client-supplied amounts cannot change that order. No save format, recipe or automatic processing change.

**Full GTNH 2.9.0 + GTNL 0.2.7 dedicated, 05:40–05:43 UTC.** On an isolated online-mode loopback server with a fake owner and supplied resources, BufferRouteSmoke checked empty, partially stocked, reversed and fully supplied inlets. With both inventories reversed the quoted 1 + 2 moved once. The receiving machines remained idle and offered the separate load. With three plates already held, only two wires moved and all three plates stayed in place. Removing the preset, changing a covered stack or selector, revoking access, reducing the second source or leaving one outlet slot prevented transfer. Duplicate or invalid row indices, missing or zero cycles, expired revisions, extra quantities and replay failed. M1k, M1n and M1q passed as well. Five node IDs matched their chunks after shutdown, MK I retained 8,176 EU and all 7,806 default quest file hashes matched.

**One-time setup in RU integrated dev Survival.** Verified 74 files from the M1q archive before updating a separate copy. The test driver supplied items and power at the existing M1g section. The manual target screen blocked an excessive request. Cancel left both inventories intact. Approving 1 + 2 once left two plates and three wires in the inlet. Replacing the previous personal preset at this inlet saved one bending cycle and three drawing cycles. The machines stayed idle with 32,768 EU each. The driver then withdrew one plate and two wires to prepare the repeats and stopped the world.

**Matched repeat.** The three fresh launches used the same build, including both earlier paths. All 74 starting file hashes matched, including the saved preset. Each run started in the world with the pickaxe selected, two plates and four single wires in buffer 1, one of each in inlet 2, four double plates and 40 fine wires in the collector and 32,768 EU per machine. The local driver used hotbar and use-item bindings and the actual screen controls and network handlers. Count selections, clicks, focus, each digit and Enter through acceptance of both loads. Exclude aiming, automatic closure, one-time setup and processing time.

Each run included five common actions. Choose the tool, open buffer 1, approve the transfer, open inlet 2 and approve the load. The exact input quantities made the default load match the saved cycles in all three runs.

| Path | Additional actions at the buffer | Total actions | Included approvals |
| --- | --- | ---: | ---: |
| Manual | Add second material, half plates, half wires | 8 | 2 |
| M1n targets | Add second material, by output, focus, 1, Enter, focus, 1, 2, Enter | 14 | 2 |
| M1r | Review preset | 6 | 2 |

Here half of each source stack was exactly the shortfall. The preset saved two actions against that manual shortcut and eight against target entry. The first approval left the two machines idle and both charges unchanged. After loading, the Bender used 384 EU/t for 56 ticks and the Wiremill used 128 EU/t for three cycles of 50 ticks. The collector gained one double plate and twelve fine wires. All three stopped copies held one plate and two single wires at source, an empty inlet and outlet, five double plates and 52 fine wires in the collector, and 11,264 + 13,568 EU. No drops or pending loads. The preset, prior section balances, 34 nodes in six networks, 12 BQ completions, 21 inventory stacks and three stock targets survived. ME actions remain unmeasured.

**Coverage and [owner assessment](#qa-001b-owner-assessment-for-21-december-2026).** Four RU dev runs from 05:43 to 05:53 UTC. Extracted backups matched 500 dedicated and 74 client files. All 219 common client and server JARs matched. The dedicated log had 79 GTIE pass markers and 44 errors. Dev logs had 917–918 errors, including the known IC2 rubber issue. The AE2 CSV exporter failed as before. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. Game processes stopped. Full dedicated startup passed. With no authorized profile, full client startup and owner entry remain open. Still pending are natural crafting, physical MV power and binding, readings and recovery, live quest sync, reconnect and restart, backed-up populated owner upgrade with rollback and connected TPS.

## UX-01 stock review and delivery

21 December 2026 UTC · [77aedd8](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/77aedd8d9772eab94750d8cc47a9010f7a5b8ebb) · [Using the tool](forge-integration.md#d00-experimental-local-stock)

**Criterion.** Identify the current source, see the shortage after outstanding deliveries and check which units will be ordered before spending any inputs. Keep edits and approval separate. Show how to unblock the other rows. The plain chest must still support three goals without a controller or an ME connection.

**Matched repeat.** The RU integrated development client used isolated copies of the same 74 verified save files. The driver supplied items and power. Three personal goals were already saved. A powered ME Drive had one suitable idle CPU and a six-plate processing pattern for the MV Bender on selector 1. There were no wire or circuit patterns. Starting with 128 plates, the fixture removed 12 into a separate chest and supplied 12 steel ingots. The open list showed 116/128 plates, 24/64 single copper wires and 12/16 LV circuits with zero pending.

| Version | From the open list to the same accepted job | Actions | Of which confirmations |
| --- | --- | ---: | ---: |
| [Before](images/ux01-before.png) · 58b8204 | Calculate, confirm one row | 2 | 1 |
| [Wide review](images/ux01-review.png) · 77aedd8 | Calculate, order 12 items | 2 | 1 |
| [Compact review](images/ux01-compact.png) · 77aedd8 | Calculate, order 12 items | 2 | 1 |

The driver invoked the real controls in the running game. This measures the action sequence, excluding setup, opening the screen, observation and a separate replay probe. No reduction in clicks. The new preview identifies two six-item batches, explains both exclusions and removes the edit controls from confirmation. A replay was rejected. AE2 accepted one job. [Partial delivery](images/ux01-partial.png) showed stock and remaining output adding up to 128. After twelve GT cycles the drive held 128 plates with no pending output. The ledger entry retired. Both withdrawals (16 and 12) remained separate. The battery and buffer had 2,332 EU left and the Bender stored 8,192 EU.

**Scope and safety.** The same tool opened the single chest at 80/24/12, with shortages of 48/40/4. Removing all targets exposed the [first-use instructions](images/ux01-empty.png). Saving the three samples again via hotbar selection and keyboard entry restored the same list. The server verified all samples, the named stack, chest counts and twelve BQ completions. No item slots were exposed by the window. The ME edit and detail views returned without sending another job. No change to the server transaction, packet format, receipts or world data format.

**Layout and limits.** RU at GUI scale 2, 854 × 480 and 640 × 480. Panels measured 404 × 220 and 306 × 220. The driver checked 270 text cases using the Minecraft font in RU, DE and EN with Unicode on and off. Full visual runs in DE and EN remain open. A deliberately invalidated client snapshot hid readings and blocked edits and calculation. A separate client-only layout probe exercised a long name, 64-bit counts, unknown readings and a busy CPU. The JUnit fixture separately checks the two-row 32 + 40 = 72 example. Neither fixture submits an order.

**S4 and QA-001b stay open.** Real AE2 and GT processing used staged resources in an integrated world. Repeat with owner-sourced materials and power on a backed-up full GTNH 2.9.0 + GTNL copy after authorized login becomes available. See the [owner assessment](#qa-001b-owner-assessment-for-21-december-2026).

## D00 M1s single material top-up

21 December 2026 UTC · [fe2fd8b](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/fe2fd8b05a4ba7026916e5c7e0ef7a3ba1adcd4e) · [Setup and controls](forge-integration.md#topping-up-one-material-from-a-saved-pair) · #15

**Criterion.** With a saved Bender and Wiremill pair, supply two missing wires when the receiving chest already holds all the plates and the source has none. Require one explicit transfer and a separate load. Recheck the untouched stack before spending either material.

The server matches the saved recipes against up to 27 source slots. A missing lane can use one plain stack among the first two occupied inlet slots. The stack stays outside the selectable source list with a transfer limit of zero. The offer reuses GT5's recipe, selector and outlet checks. The new preview tag 248 identifies the real source row, the covered machine, its single-machine forecast and the two cycle counts. Preset approval still sends only the eight-byte revision via action 9. Both sides require a matching build. No world or preset format change.

**Matched repeat.** Copies of the same 74-file M1r dev save held the same preset and GT machines. For each run the test driver staged four single copper wires upstream, two plates and one wire at the inlet, plus 32,768 EU per machine. The starting view was the world with the pickaxe selected. Both routes included selecting the tool, opening buffer 1, approving the transfer, opening inlet 2 and approving the same 1 + 3 cycle load. Waiting for GT processing and a rejected replay probe are outside the action count. The saved preset and plant setup are one-time prerequisites.

| RU integrated dev Survival | Extra action | Actions to accepted load | Approvals included |
| --- | --- | ---: | ---: |
| [7f1dab1 manual](images/m1s-before.png) | Halve the four wires | 6 | 2 |
| [fe2fd8b preset](images/m1s-review.png) | None | 5 | 2 |

**Dedicated validation.** The isolated GTNH 2.9.0 + GTNL 0.2.7 server ran from 08:47 to 08:51 UTC. With a fake owner and staged materials, BufferRouteSmoke exercised both missing-source directions, including a full 64-wire stack, and verified the covered stack remained physically untouched. Stale counts, duplicate stacks, a third slot, an NBT replacement, loss of edit rights, blocked outputs, malformed packets and replay failed safely. The machines remained unloaded. M1q and M1r still passed. The server stopped normally. Its 495-file backup matched after extraction. Five registry identities matched their chunks. There were 80 GTIE pass markers, no fatal entry and the same 44 error entries by source count as the M1r run. None was attributed to GTIE, GTNL or BetterQuesting.

From the open buffer, the same order took four actions before and three after. Both 854 × 480 clients used the actual tool and ModularUI controls. The 640 × 480 [compact run](images/m1s-compact.png) also switched to manual selection and back without moving stock. These additional navigation checks are outside the matched comparison. GUI scale 2, 308 × 209 panel. Both new runs passed 78 width checks each in RU, DE and EN with Unicode on and off, including long names and 64-unit counts. Only RU was visually inspected.

**Outcome.** In all three integrated runs, the transfer left two wires upstream, both machines idle and both energy balances unchanged. After separate approval the Bender spent 21,504 EU and the Wiremill spent 19,200 EU without a refill. The collector gained one double steel plate and twelve fine copper wires. All three stopped saves retained the same personal preset, 21 inventory stacks, twelve quest completions and 34 nodes across six networks. No loose items. All 74 files of the new backup matched after extraction. Each client logged 918 error entries including the known GT-ERR-01, with no fatal or GTIE, GTNL or BetterQuesting error.

**Owner acceptance.** Last integrated run ended at 08:57 UTC. These are instrumented tests with supplied stock and power. The [21 December assessment](#qa-001b-owner-assessment-for-21-december-2026) still applies. Full dedicated startup passed again. No authorized owner connected. S4 still requires a full pack run with sourced materials and power.

## D00 M1t saved load after transfer

21 December 2026 UTC · #15 · [Controls and setup](forge-integration.md#loading-a-supplied-pair)

**Criterion.** With four steel plates and one wire at the inlet, top up two wires and offer exactly one bending cycle and three drawing cycles. Keep two surplus plates. Require separate explicit load approval and reject a revoked or stale proposal.

The server remembers a successful preset delivery for one tool use within 600 ticks. The owner, hotbar slot, chest, both machines, outlet, recipe pair and saved counts must still match. The existing server-to-client preset direction byte uses bit 7 to start on the review. The client sends the existing load command. The server still validates the live offer, access and output room. There is no new saved state. Use matching builds.

**Dedicated.** [987677e](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/987677e75e4a01d4d916f9b3adfd557083c66916) ran on isolated GTNH 2.9.0 + GTNL 0.2.7, GT5 5.09.54.265, 09:45–09:49 UTC. The registered MK I was 29300, tier 2. With supplied materials and a fake owner, BufferRouteSmoke checked paired delivery and one covered ingredient, 0, 1 and 61 spare items, changed stock, revoked approval, missing rights and replay. The server stopped normally. All 500 backup files matched on extraction, including five network members and 8,176 EU at the controller. There were 81 GTIE pass markers, 44 error entries from other mods and no fatal entry. This server run predates the German width fix and the terminal view.

**Matched order.** Both 854 × 480 integrated RU Survival clients used copies of the same 74-file backup. The saved pair, selectors 2 and 1, four single copper wires upstream, four plates and one wire downstream and 32,768 EU per machine were staged. The driver started in the world with a pickaxe selected and used the real tool, chest and ModularUI handlers. Both paths selected the tool, opened buffer 1, approved two wires, opened inlet 2 and approved five inputs. Only the older client also had to reapply the saved pair. The setup, processing wait and rejected replay are outside the count.

| Version | Actions from world | From open buffer | Approvals included |
| --- | ---: | ---: | ---: |
| [a60dd5b, choose 1 + 3 again](images/m1t-before.png) | 6 | 4 | 2 |
| [afbdbfd, review 1 + 3](images/m1t-review.png) | 5 | 3 | 2 |

The transfer left two wires in buffer 1 and both machines idle with no energy change. After separate approval the inlet retained two plates. The Bender consumed 21,504 EU and the Wiremill 19,200 EU without a refill. The collector gained one double steel plate and twelve fine copper wires. The automatic test driver supplied the materials and energy.

The [compact review](images/m1t-compact.png) also opened the [editor](images/m1t-edit.png), raised the Bender count to two cycles and restored one without moving stock. These operations are outside the matched count. After stopping, all three copies retained 21 inventory stacks, the same preset, 34 members across six networks and twelve quest completions. The checked area had no loose items. All 74 files in the new dev backup matched after extraction.

## UX-02 terminal power view

21 December 2026 UTC · [afbdbfd](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/afbdbfd58b50dfb60a644dfc647b8f4dc1e78115) · #6 · [Reading the meter](forge-integration.md#measuring-mk-i-power)

**Criterion.** Starting from the eight sensors, show the number of missed MK I ticks, the next debit shortfall and a remedy together. Keep unknown data distinct from zero. Return to the same query with no inventory access.

In the reduced RU integrated client an empty-hand interaction opened the [sensor list](images/ux02-sensors.png). The [new view](images/ux02-power.png) reported 6/8,192 EU, zero reserve ticks, 0/20 paid, 20 missed, 0 EU received and spent, 10 EU missing for the next 16 EU debit. The view advised checking the MV cable and supply. Artificially aging the client feed beyond five seconds [hid the numbers](images/ux02-interrupted.png). Fresh server telemetry restored the reading. Back returned to all eight sensors. No change to charging, wire format, persistence or server access. No matched manual action comparison for this view.

The [earlier view](images/ux02-before.png) was captured on 987677e after the M1t measurement. That separate probe then stopped on a cable split. Compared with its source, two physical data cables were absent from the saved copy and the player's health had fallen from 20 to 12. The terminal revoked access. The cause of the damage was not established. The replacement runs used clean copies and temporarily selected Peaceful for the terminal check only, after HV production.

**Layout and regression.** RU Survival used GUI scale 2 at 854 × 480 and 640 × 480 on afbdbfd. NEI covered the previous page arrow and part of the return button on the smaller screen. [67ae34e](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/67ae34e2648c8ddbb2dc61110258e84c3ffc755a) moved the footer controls clear. The [compact list](images/ux02-compact.png) and [compact meter](images/ux02-compact-power.png) passed on the same starting copy at 10:10 UTC. Both game paths and the stopped save passed again. Only the footer changed after the 854 × 480 test. Each updated client run checked 150 fabrication and 162 terminal text widths with the game font, RU, DE and EN, Unicode on and off, including long labels and large numbers. The earlier German wiremill heading exceeded its budget by five pixels. No overruns remained in those checks. Only RU was visually inspected.

**Build and logs.** JDK 21 passed 1,347 domain and 13 milestone assertions. JDK 25 and Gradle 9.3.1 passed Spotless, Checkstyle, 69 JUnit tests without skips, and both production JAR inspections. The final local build included the dirty suffix while documentation was being edited. All 164 source and dependency hashes matched 67ae34e. The 71-mod dev clients logged 917–918 errors each, including the known GT-ERR-01, with no fatal entry or error attributed to GTIE, GTNL or BetterQuesting in the successful runs. The isolated game processes stopped. [Owner gates](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open.

## D00 M1u and M1v manual load reviews

21 December 2026 UTC · #15 · [Two products](forge-integration.md#supplying-two-downstream-output-targets) · [One machine](forge-integration.md#supplying-a-downstream-output-target) · [30-second comparison from six RU client captures](images/m1uv-review.mp4)

**Criteria.** After one approved transfer, offer the requested output quantities at the destination without any saved preset. M1u must leave two excess plates in the chest and show 10 fine wires rounding to 12. M1v must select copper in the second slot even when the first slot can make a different kind of wire. Both paths require another explicit approval to load.

**Matched repeats.** The integrated development client ran in Survival at 854 × 480, GUI scale 2, using isolated copies of the same 74-file backup. A test driver staged the inputs and EU, temporarily removed the existing preset on each copy and operated the actual tool and ModularUI controls. The counts end when the server accepts the same jobs. Each focus, digit, Enter, button and tool use counts once. Starting in the world adds selecting the tool instead of the pickaxe and opening buffer 1. Construction, test setup, rejected replay attempts, optional editing and the wait for finished items are outside these counts.

| Goal and version | From open buffer | From world | Approvals included |
| --- | ---: | ---: | ---: |
| M1u · [bfdddfc, reduce two bending cycles to one](images/m1u-before.png) | 13 | 15 | 2 |
| M1u · [0aa48f5 and 6c453c1, both goals retained](images/m1u-pair.png) | 12 | 14 | 2 |
| M1v · [0aa48f5, switch from steel to copper](images/m1v-before.png) | 10 | 12 | 2 |
| M1v · [6c453c1, copper selected](images/m1v-wire.png) | 9 | 11 | 2 |

**M1u.** Buffer 1 held two steel plates and four single copper wires. Inlet 2 held four plates and one wire. The downstream selectors were 2 and 1. Each machine had 32,768 EU. Add the second material, choose output mode, enter 1 and 10 (seven input actions), approve moving two wires, open the inlet and approve five inputs. Only the earlier version needed the half-batch button. The transfer left both machines idle and their charge unchanged. The collector went from 7 double plates and 76 fine wires to 8 and 88. Two plates stayed in the inlet and both upstream stacks ended at two. Actual costs were 21,504 EU and 19,200 EU. The driver verified there was still no preset.

**M1v.** On the same two post-M1u states the driver set up a separate order. It staged four single copper wires upstream, six steel ingots before one wire at the inlet, selectors 1 and 1 and 32,768 EU at the Wiremill. Choose output mode, select the Wiremill, enter 10 (four input actions), approve two wires, open the Wiremill and approve three inputs. Only the earlier version needed the other-stack button. The collector gained twelve fine wires, reaching 100. The inlet retained six steel ingots. Two single wires stayed upstream. The Wiremill spent 19,200 EU and the Bender remained at 11,264 EU.

**Protocol.** [0aa48f5](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/0aa48f5bdf2d53bddb0116389d3cc238b818bf01) added preview tags 136–138 for both machine targets in Bender/Wiremill order. [6c453c1](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/6c453c157dbdd9b3976a0de321082256cb94dbe6) added 139–140 for a single target with its physical slot. Use matching builds. Suggestions last for one tool use within 600 ticks in the same session and hotbar slot. The chest, machines, outlet and current offer must match. Approval still sends the revision and cycle counts, with the route identified by the command. The server rebuilds the available routes before loading. No save format, AE2 submission or unattended order changes.

**Editing and layout.** The RU client used GUI scale 2 at 854 × 480 and 640 × 480. The two-row panel was 308 × 213 and the single review 308 × 152. In the [compact pair](images/m1u-compact.png), editing started with goals 1 and 10 and cycles 1 and 3. Raising the first count to two and returning to one left the wire goal intact. The [single editor](images/m1v-edit.png) opened on copper with target 10 and three cycles. Switching to steel cleared the target. Switching back restored three copper cycles without an implicit load. The compact edit probes were excluded from the comparison. The 6c453c1 client passed 168 width checks per size using RU, DE and EN, with Unicode on and off, long names and large costs. Only RU was visually inspected.

**Build.** Each feature commit passed Gradle 9.3.1 on JDK 25, Spotless, Checkstyle, 70 JUnit tests with no skips, and inspections of the normal and development JARs. All 164 source and dependency hashes matched each tested revision, including bfdddfc. Domain sources, tests and workflows were unchanged. Reused the previous JDK 21 domain checks.

**Dedicated, 11:01–11:05 UTC.** Isolated GTNH 2.9.0 + GTNL 0.2.7 on 6c453c1 registered MK I at 29300, tier 2. With a fake owner and supplied inputs, BufferRouteSmoke verified 1 + 10 and the reverse 13 + 1, exact rounding, the one-machine quote, malformed packets, changed stock, revoked edits and replay. The server also passed the existing S1a, S1b, S2 and S3 checks. The run produced 83 GTIE pass markers and stopped normally. All 7,806 staged BetterQuesting configuration files were unchanged. All 508 files in the verified server backup matched on extraction. The registry matched five distinct members in the chunks and 8,176 EU at the controller.

**Saves and logs.** After each run the driver restored the original independent preset and any changed selector on that copy. All four stopped clients retained 21 player inventory stacks, the original preset, 34 nodes in six networks and twelve quest records. The checked production area had no dropped items or unfinished loads. The new development backup restored all 74 files. The dedicated log had 44 errors and each 71-mod client had 918, including the known client GT-ERR-01. No fatal entry or error attributed to GTIE, BetterQuesting or GTNL appeared. All game processes stopped. These separate tests do not qualify the [owner scenario](#qa-001b-owner-assessment-for-21-december-2026) or S4.

## D00 M1w manual order with inlet stock

21 December 2026 UTC · #15 · [Player steps](forge-integration.md#planning-with-one-ingredient-only-in-the-chest) · [RU video, 52.5 s](images/gtie-m1w.mp4)

**Criterion met on [4418f8f](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/4418f8ff76f239eab045ab5d2607dee93464fc5c).** With no saved pair and no steel in buffer 1, plan both products there. Verify the shortfall and rounding before approving any movement. Keep loading separate and leave excess steel in the chest. The video combines earlier development footage of the test rig, MK I and AE2 with the actual client captures below. It illustrates separate tests with staged items and EU.

**Setup.** Each run started from an independent copy of the same 74-file backup. The test driver cleared the existing preset for this exercise and staged four single copper wires upstream, four steel plates and one wire at the inlet, selectors 2 and 1, and 32,768 EU at each HV machine. The collector started with eight double plates and 100 fine wires. The driver used the tool and actual ModularUI controls on a Survival development client at 854 × 480, scale 2. Count from the open upstream buffer to server acceptance of the same machine loads. Starting with a pickaxe in the world adds selecting the tool and opening the buffer. Building the rig, staging, optional edits, rejected replays and production time are outside the counts.

| Route | Deliberate inputs | Open buffer | World | Approvals included |
| --- | --- | ---: | ---: | ---: |
| [fdd2c8d, known quantities](images/m1w-before.png) | Halve wire, approve transfer, open inlet, halve bending cycles, approve load | 5 | 7 | 2 |
| [4418f8f, calculate from goals](images/m1w-goals.png) | Select the mode, focus each field, type 1 and 10, press Enter in each, review, approve transfer, open inlet, approve load | 12 | 14 | 2 |

**Tradeoff.** Entering both goals costs seven more inputs here. The benefit is knowing how much raw material to move and seeing the two surplus wires before the first approval. The quick quantity route remains available. Both runs moved only two wires and left both machine charges unchanged until the second approval. Loading consumed two steel plates and three wires. The collector reached nine double plates and 112 fine wires. Two plates remained in the inlet and two wires remained upstream. The Bender spent 21,504 EU and the Wiremill 19,200 EU. No preset was created.

**UI and protocol.** At 640 × 480 the [308 × 209 review](images/m1w-transfer.png) returned to both original goals. The [load review](images/m1w-load.png) also allowed changing and restoring the cycles without starting either machine. Both clients rejected empty and replayed approvals. The optional offer prefix 247 carries one inlet stack outside the debit list. Command 10 sends only a revision, buffer row, machine and two target counts. The server rechecks the quote, access and output slots. The existing single-use receipt expires after 600 ticks. Use matching builds. No new save fields, ME submissions or automatic processing.

**Layout and build.** At each size the RU client ran 246 width probes including EN and DE with Unicode on and off. Two non-Unicode labels exceeded the 67-pixel allowance. 988ef5b shortens them to 56 pixels in DE and 62 in EN and shortens the hints for the lane switch layout. All 192 offline measurements with the vanilla and GT font tables passed after correction. Only RU was visually checked. The game runs used 4418f8f. Its Gradle 9.3.1 build on JDK 25 passed Spotless, Checkstyle, 71 JUnit tests and inspection of both JARs. After the text fix, 11 targeted tests and both JAR inspections passed. The local rebuild carried a dirty suffix from the pending documentation changes. No source changes followed 988ef5b. Domain inputs unchanged.

**Dedicated and saves, 11:50–11:54 UTC.** The isolated GTNH 2.9.0 + GTNL 0.2.7 server registered MK I at 29300, tier 2. A fake owner exercised both assignments including a full stack of 64 wires, stale and ambiguous stock, invalid packets, revoked access and duplicate approval. 84 GTIE pass markers including stock checks. All 7,806 staged quest files matched. Restored all 501 files in a new server backup and 74 in the development backup. The server retained five matching members and 8,176 EU at MK I. All three client copies retained 34 nodes across six networks, 12 quest records, the original preset and 21 inventory stacks. No drops or pending loads in the tested area. Logs still showed 44 server errors and 918 per client including GT-ERR-01 on the client. No fatal or GTIE, BetterQuesting or GTNL errors. All game processes stopped. [Owner qualification](#qa-001b-owner-assessment-for-21-december-2026) remains open.

## D00 M1x and M1y supply from two buffers

21 December 2026 UTC · #15 · [Player steps](forge-integration.md#planning-a-batch-from-two-buffers) · [RU comparison, 30 s](images/m1xy.mp4)

**Criteria.** [M1x](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/447d80208ad283b6e71d7d16a5e1bf287f872f6c) calculates the two shortages for a finished batch supplied by separate HV buffers. [M1y](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/c123cf38387cbc8891f384877c04d886e2f09f73) reuses a personal pair at the same inlet. Both passed on c123cf3 with one transfer approval and a separate loading decision. No ME job or unattended execution.

**Repeat with a preset.** The integrated Survival test used the RU development client, 854 × 480 at scale 2. Both runs started from independent copies of the same 74-file populated backup. The driver staged the same pair through the server save method, one Bender cycle at setting 2 and three Wiremill cycles at setting 1. It supplied four steel plates north, six single copper wires east, one of each at the inlet and 32,768 EU per receiving machine. The collector held one double steel plate and twelve fine wires. The existing unrelated preset was restored after each test.

Count from the open collection window to acceptance of the same loads. Starting in the world with the pickaxe adds selecting the tool and right-clicking the lid edge. The driver used the tool and ModularUI controls. Setup, staging, saving a preset, denied replays and waiting for production are excluded. The video annotates client stills.

| Version | Inputs from the same entry point | Window | World | Approvals included |
| --- | --- | ---: | ---: | ---: |
| [f4fff7a](images/m1xy-before.png) | Replace 4 with 1 and 6 with 2 using focus, Delete, digit and Enter twice. Approve transfer, open center, approve load | 11 | 13 | 2 |
| [c123cf3](images/m1y-preset.png) | Approve transfer, open center, [approve load](images/m1y-load.png) | 3 | 5 | 2 |

**Without a preset.** At 640 × 480, [1 and 10](images/m1x-goals.png) showed the rounded output of 12 fine wires before [approval](images/m1x-review.png). The empty order was disabled. Returning to edit retained both goals. The inlet showed 1 + 3 cycles. Changing and restoring the Wiremill count moved nothing. No paired action measurement for this route.

**Conservation.** All three clients transferred one plate and two wires once, leaving three plates and four wires upstream. Both machines stayed idle at full test charge before loading. Loading took two plates and three wires. The collector reached two double plates and 24 fine wires. The Bender spent 21,504 EU and the Wiremill 19,200 EU. No run created an automatic order.

**Protocol and build.** Match client and server for optional collection tags 246 (recipes) and 245 (recipes with preset). Command 11 specifies the revision and two output goals with their source rows and assignment. Command 9 carries only the revision of a server-owned preset. Recipe quotes are bounded to 27 slots per source and two machines per row. The existing proposal expires after 600 ticks. No new save fields. Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, 71 JUnit tests and inspection of both JARs. At each size the updated client passed 282 width checks for EN, DE and RU including Unicode settings, long names and large EU totals. Only RU was checked visually.

**Dedicated and saves, 12:55–12:59 UTC.** The isolated GTNH 2.9.0 + GTNL 0.2.7 dedicated server registered MK I at 29300, tier 2. With a fake owner and supplied materials, M1x passed both source orders, equal slot indices, a covered input, stale quantities, revoked source access, malformed messages and replay. M1y passed both orders, packet round trips, preset removal before transfer and before loading, and replay. 86 GTIE pass markers including stock checks. All 7,806 quest files and 164 source and dependency hashes matched. All game processes stopped.

Restored and verified 512 server files and 74 development files in separate directories. Five registry members matched their tiles and MK I retained 8,176 EU. All three clients retained 34 nodes across six networks, 12 quest records, 21 inventory stacks and the original preset. No drops or pending loads in the test area. Logs had 44 server errors and 918 per client, including the existing GT-ERR-01 on the client. No fatal or GTIE, BetterQuesting or GTNL errors. [Owner acceptance](#qa-001b-owner-assessment-for-21-december-2026) remains open.

## D00 M1z and M1aa combined supply

21 December 2026 UTC · [M1z](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/3ae150ee6120f80336efa3eb46f0bf15185d8caf) · [M1aa](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/76d1c7519f1df69aeb672ae7889edbdbf4aa8d27) · [UX-03 shared load review](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/9c9b05192c50622b31b8a9e4f01d039cdf9ae3b8) · [Normal client](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/70def809fea1a1c07cb922d6b83b590066d41894) · [Editor fix](https://github.com/Defou1ts/GT-Industrial-Evolution/commit/399fb264560446ecf377efaf1ce7ad8ca016fdf2) · [Setup](forge-integration.md#combining-two-lots-at-a-shared-hv-inlet) · [RU demo, 36 seconds of annotated client stills](images/m1z-m1aa.mp4)

**Matched repeat.** Two cold copies of the same populated development save, reduced RU Survival client at 854 × 480, GUI scale 2. The driver used the tool and ModularUI. The fixture first saved one bending cycle (selector 2) and three drawing cycles (selector 1) at C, then supplied two steel plates at C, two single copper wires in each buffer and 32,768 EU in each receiving machine. The collector started with two double plates and 24 fine wires. This setup and the production wait are outside the counts.

Start in the world at C with the tool selected. Stop at acceptance of the same five inputs by both machines. Count one use per targeted right-click and one press per approval. The driver aimed at each block. No timing or pointer distance comparison. There was no common open dialog for the two versions, so a paired count from an open dialog is unmeasured.

| Build | Actions in order | Tool held | Pickaxe held initially | Approvals included |
| --- | --- | ---: | ---: | ---: |
| 09efb75 | Open [north](images/m1z-north.png), approve two wires, open [east](images/m1z-east.png), approve one wire, open C, approve load | 6 | 7 | 3 |
| 70def80 | Open [lid edge](images/m1z-review.png), approve three wires, open center, [approve load](images/m1z-load.png) | 4 | 5 | 2 |

The old local driver's summary hard-coded two approvals. Its action events 3, 5 and 7 and the two transfer receipts followed by a load receipt establish three. The new run had a single transfer receipt and a separate load receipt. Both left one wire east and none north. No machine spent EU before the load. Both produced one double steel plate and twelve fine copper wires for 21,504 + 19,200 EU. The driver saved the pair through the game’s server logic. Saving was outside the measured interaction.

**Regression found in the compact client.** At 640 × 480, the first 70def80 run showed two bending cycles and three drawing cycles in the shared load review. On Edit the driver stopped at the cycle field assertion. The editor was applying the fresh shared quote default of one cycle to a selected order whose display targets had been stripped. The two goals survived but their cycles no longer matched. The three wires had already been transferred. No load was approved. The change in 399fb26 uses the selected cycles when editing a reviewed load and retains the defaults on fresh quotes. The normal repeat above used distinct inputs and went directly from review to approval.

**M1aa and UX-03 after the fix.** At 640 × 480 on 399fb26 with both selectors set to 1, no preset, two single copper wires in C and two per buffer, an empty order could not be submitted. [Goals of three small springs and ten fine wires](images/m1aa-filled.png) survived returning from review. The [transfer](images/m1aa-review.png) credited C once for the three missing wires. The [load review](images/m1aa-start.png) showed the five available, how the two machines would split them, zero left and the two rounded outputs. The [editor](images/m1aa-load.png) retained 2 + 3 cycles. Halving and restoring the Wiremill count spent nothing and cleared its manual output goal. Separate approval loaded the machines once. The collector gained four small copper springs and twelve fine copper wires. Consumption was 6,400 + 19,200 EU. One wire remained east. The extra edit checks were outside the action counter. No paired measurement for M1aa or for AE2 this run.

**Protocol and build.** Match client and server for tags 244 (other ingredient in C) and 243 (one shared ingredient). Approvals are limited to the matching request format, command 10 or 8 respectively, or command 9 for a server-quoted preset. The server holds both source positions and stack snapshots. The client cannot specify debits. No new save fields. The first local build caught missing locale argument expectations in AssetTest. Both 70def80 and 399fb26 passed the Gradle 9.3.1 build on JDK 25 including Spotless, Checkstyle, 72 JUnit tests without skips and both JAR inspections. RU visuals at GUI scale 2. Minecraft font checks passed 312 cases at each size including EN, DE, RU, Unicode on and off, long labels and large EU values. DE and EN visual checks remain open.

**Dedicated, 21 December UTC.** Isolated GTNH 2.9.0 with GTNL 0.2.7, GTNLLib 1.1.6 and BetterQuestingAPI 1.1.3, online mode on loopback. At 14:01 UTC the server registered MK I at ID 29300, tier 2. At 14:02 the fake-owner checks passed on 399fb26. M1z covered the two wire lots, a partial shortfall leaving the second stack untouched, reversed materials with one plate per buffer, a saved pair, stale sources and inlet, access revocation, malformed packets and replay. M1aa covered two held plus three delivered, a changed circuit selector, source and inlet changes, a saved pair, a covered order and rejection of invalid or repeated requests. The integrated clients verified production. The dedicated checks exercised the routes with supplied resources.

**Stopped saves and logs.** Server exit 0 at 14:03 UTC with 88 GTIE pass markers. All 7,806 pack quest file hashes matched. The registry and five physical nodes agreed on disk, including 8,176 EU in MK I. Restored and hash-checked 494 server files and 74 client files in separate directories. Each successful client retained 34 nodes in six networks, twelve quest records, 21 inventory stacks and its original personal preset after fixture cleanup. No drops or pending loads in the checked production area. The normal before and after inventories and EU matched exactly. The compact collector retained two double plates and reached 36 fine wires and four small springs. Final source and dependency hashes matched all 164 inputs. All game processes stopped. Errors logged on successful runs numbered 44 on the server and 918 per reduced client, including the existing client GT-ERR-01. No fatal entry or error attributed to GTIE, BetterQuesting or GTNL on those runs. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open.

## D00 M1ab mixed HV buffers

**Criterion under #15.** From [the same HV layout](forge-integration.md#combining-two-lots-at-a-shared-hv-inlet), let the owner combine two matching stacks while a different usable material remains available. Preserve ordinary transfer, require separate approval for loading and reject stale or repeated requests. Scope is experimental D02. No change to 0.1 or to saves.

**Matched repeat.** The RU Survival probes used the reduced 71-mod dev client at 854 × 480 and scale 2. They started on separate verified copies of the same 74-file populated save. The fixture supplied two single copper wires in each buffer and two extra steel plates in the second north slot. Inlet C held two steel plates. The collector started at three double plates and 36 fine wires. The fixture supplied 32,768 EU to each machine, with selectors 2 and 1. One-time setup saved one Bender and three Wiremill cycles via the server's preset method. [RU walkthrough](images/m1ab.mp4) uses client captures.

| Build | Actions to the accepted load with the unlinked tool held | Total | Including tool selection from a pickaxe | Approvals within total |
| --- | --- | ---: | ---: | ---: |
| 09fd881 | Open [north](images/m1ab-north.png), approve two, open [east](images/m1ab-east.png), approve one, open C, approve loading | 6 | 7 | 3 |
| de22b4e | Open [edge of C](images/m1ab-review.png), approve two plus one, open center of C, [approve loading](images/m1ab-load.png) | 4 | 5 | 2 |

Counted scripted right-clicks in the world and ModularUI button activations, plus hotbar selection where shown. Both runs began at the same position in world view. Aim, waits and fixture setup are excluded. There was no common open dialog for a second comparison. No paired AE2 measurement. Both runs left two plates north, one wire east and both machines idle at full test charge until loading. Each produced one double steel plate and twelve fine copper wires for 21,504 + 19,200 EU. Source and collector totals matched after shutdown.

**Manual entry.** At 640 × 480, scale 2, selectors 1 and 1, C held two wires instead of plates and the personal preset was absent. Starting from [different materials](images/m1ab-source.png), select Combine lots. An empty order could not proceed. [Goals of three small springs and ten fine copper wires](images/m1ab-filled.png) survived switching to the other mode and back, then returning from review. No transfer on edit. The [combined review](images/m1ab-combined.png) requested three more wires. [Loading](images/m1ab-start.png) retained two bending and three drawing cycles through editing. The collector gained four small copper springs and twelve fine wires for 6,400 + 19,200 EU. No paired action measurement for this case.

**Build and protocol.** de22b4e passed Gradle 9.3.1 on JDK 25 with Spotless, Checkstyle, 72 JUnit tests without skips and both JAR inspections. Use matching builds for tag 242 and command 12. The client selects a server-quoted material and returns the revision and preset or output goals. All modes share a single-use transfer. Each material uses the largest eligible stack from each buffer. Multiple partial stacks within one source are still separate. The RU clients passed 324 Minecraft font checks at each size across EN, DE and RU, Unicode on and off, long labels and large values. Visual checks in EN and DE remain open.

**Dedicated, 21 December UTC.** Isolated GTNH 2.9.0 with GTNL 0.2.7, GTNLLib 1.1.6 and BetterQuestingAPI 1.1.3 in online mode on loopback. The fake owner exercised ordinary and combined transfers, including selecting plates when both sources held plates and wire. Verified the other material stayed put. Changing a source or inlet, revoking access or clearing the preset prevented the transfer. Invalid packets and replay across modes were rejected. Production was measured separately on the integrated clients.

**Initial stopped worlds at 14:58 UTC.** 89 GTIE pass markers, including M1ab. Server exit 0. All 7,806 pack quest hashes matched. Five registered nodes matched their physical tiles including MK I at 8,176 EU. Restored and verified 484 server and 74 client files on separate copies. All three client saves preserved 34 nodes across six networks, 12 quest records, 21 inventory stacks, the three stock targets and the original preset after fixture cleanup. No drops or pending loads in the checked area. Checked source and JAR hashes. All game processes stopped. Logs still include 44 server errors and 918 errors per reduced client, including client GT-ERR-01. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. No authorized login or connected TPS measurement. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open.

**Compact correction.** In the first 640 × 480 capture on de22b4e, two NEI icons covered the left edge of Different materials. The scripted widget action still worked. 833ade4 reserves that area and leaves the label and button fully visible. Rebuilt with the same Gradle checks and 72 tests. Repeated the compact scenario on another copy at 15:02 UTC. The manual screenshots above show this revision. The client passed 324 font checks, including a 104-pixel limit for the narrower button. The local 833ade4 build carried a dirty suffix due to pending documentation. All 164 source and dependency inputs matched their commits on 09fd881, de22b4e and 833ade4. Confirmed both modes, retained goals, output, power and saved state again. No server code changed after the 89 checks. The normal repeat and dedicated evidence remain on de22b4e.

## D00 M1ac partial stacks in one buffer

**Criterion for #15.** With two wires in each of two slots in one HV Chest Buffer and two steel plates already in the receiving chest, [supply one saved pair](forge-integration.md#combining-partial-stacks-in-one-hv-buffer) in a single approved transfer. Keep one wire and unrelated items intact. There must be no load or EU debit until the separate approval at the chest.

**Matched repeat, 21 December UTC.** The automated RU Survival test used separate cold copies of the same populated 74-file backup in a reduced 71-mod integrated client, 854 × 480 at scale 2. The tool, materials and 32,768 EU per receiving machine were supplied. One-time setup included the HV sections, side extraction, selectors 2 and 1 and saving a personal pair for one bending and three drawing cycles. The northern buffer had two single copper wires in each of slots 1 and 3 and two sticks in slot 2. The eastern buffer was present but empty. Only the north supplied this order. Both versions began at the same position with the same inventory, chest stock and preset.

| From the same starting point to acceptance of both machine loads | a0eea32 | d052e1c |
| --- | ---: | ---: |
| First buffer window open | 5 | 3 |
| World with tool held | 6 | 4 |
| World with pickaxe held | 7 | 5 |
| Explicit approvals included in each count | 3 | 2 |

Count one hotbar selection where needed, each use of the tool and each approval. Exclude aiming, waiting, fixture setup and screenshots. These are scripted game inputs and ModularUI callbacks. No paired AE2 measurement.

- Before, approve [two wires](images/m1ac-first.png), reopen the same buffer, approve [one more](images/m1ac-second.png), open the inlet and approve loading.
- After, approve [both debits](images/m1ac-review.png), open the inlet and approve [loading](images/m1ac-load.png). The proposal carries both cycle counts for 600 server ticks with the tool in the same slot.
- The machines remained idle at full test charge after transfer. Both clients then produced one double steel plate and twelve fine copper wires for 21,504 + 19,200 EU. Slot 3 retained one wire and slot 2 kept both sticks.

**Manual goals.** At 640 × 480, scale 2, remove the preset, set both circuits to 1 and put two single wires in the inlet. Give the north buffer one wire in each of slots 1, 3, 4 and 5 with both sticks in slot 2. Switch from [Single stacks](images/m1ac-source.png) to Combine lots. A blank order could not proceed. [Targets of three small springs and ten fine wires](images/m1ac-filled.png) survived switching back and forth and editing the review. Cycling through all four stacks moved nothing. The [fourth stack](images/m1ac-spare.png) showed zero debit. The approved transfer moved three wires, counting the two already in the chest only once. [Load review](images/m1ac-start.png) retained two bending and three drawing cycles through editing. The collector gained four small copper springs and twelve fine copper wires for 6,400 + 19,200 EU. This variant has no paired action measurement.

**Build and interface.** d052e1c passed the Gradle 9.3.1 build on JDK 25, Spotless, Checkstyle, 73 JUnit tests without skips and both JAR inspections. Match client and server for offer tag 241 and command 12. The client returns a quoted option, revision and saved or manual request. The server derives the physical slots and quantities. No save format change. On both sizes the new RU client passed 354 Minecraft font checks each across RU, DE and EN, with Unicode on and off, long labels and large values. Visual checks in DE and EN remain open.

**Full dedicated check.** On d052e1c an isolated GTNH 2.9.0 server with GTNL 0.2.7, GTNLLib 1.1.6 and BetterQuestingAPI 1.1.3 ran on loopback in online mode. The fake owner transferred two plus one once. Revoked ownership, changes to either wire stack or the held plates, preset removal, malformed requests and replay across modes were rejected. With 26 single-wire stacks and one unrelated stack, removing the last wire stack cancelled the transfer before the first debit. A new ordinary transfer then moved exactly one and invalidated the competing combined proposal.

**Stopped worlds at 15:58 UTC.** The server exited normally after 90 GTIE pass markers. All 7,806 pack quest files matched their original hashes. Five registered nodes matched the world, including MK I at 8,176 EU. Restored and verified 485 server and 74 client files on separate copies. The three client saves retained 34 nodes on six networks, 12 quest records, 21 inventory stacks, three stock targets and the prior preset after fixture cleanup. Verified the output, remaining stock, idle machines and EU balances on disk. No drops in the checked area. Source and JAR hashes matched. All game processes stopped. Logs still contain 44 server errors and 918, 917 and 918 errors in the baseline, updated and compact clients respectively, including client GT-ERR-01. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. [RU comparison video](images/m1ac.mp4) uses annotated client screenshots. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 still need an authorized full client.

## D00 M1ad two ingredients from one buffer

**Criterion for #15.** Fill an empty HV inlet with both ingredients of one batch from four partial stacks in a single approved transfer. Recheck all source slots and the inlet before either debit. Leave spare and unrelated stock in the buffer and keep the machines idle until the player approves loading. [Survival setup](forge-integration.md#supplying-an-empty-inlet-from-two-split-ingredients).

**Matched repeat on 21 December UTC.** Compare the same order on independent cold copies of the same populated, backed-up 74-file world. Both are reduced RU Survival clients with 71 mods, 854 × 480 and GUI scale 2. Staged items and 32,768 EU per receiving machine. One-time setup covered the two connected HV sections, side extraction, selectors 2 and 1 and the personal preset at C for one bending and three drawing cycles. The north buffer held one steel plate in slots 1 and 3, two single copper wires in slots 2 and 4 and two sticks in slot 5. The east buffer was empty and did not supply the order. The inlet started empty.

| Start through acceptance of both machine loads | 738cca1 | 8b67d92 |
| --- | ---: | ---: |
| Same buffer window open | 7 | 3 |
| World with Configuration Tool held | 8 | 4 |
| World with pickaxe held | 9 | 5 |
| Approvals included above | 3 | 2 |

The driver counted hotbar selection where applicable, each tool use and each ModularUI action. Aiming, setup, screenshots and waiting are excluded. No paired measurement for manual goals or AE2.

- Before, add the second material, [transfer one plate and two wires](images/m1ad-first.png), reopen the north buffer, select the preset, [transfer the remaining plate and wire](images/m1ad-second.png), open C and approve the load.
- After, [approve both groups](images/m1ad-review.png), open C with the same tool and [approve loading](images/m1ad-load.png). The proposed load expires after 600 server ticks.
- Both clients preserved the two sticks in slot 5 and one wire in slot 4 and left the machines idle at the initial charge until the separate load. The collector went from five double steel plates and 60 fine copper wires to six and 72. The Bender spent 21,504 EU and the Wiremill 19,200 EU. No recharge during processing.

**Protocol.** 8b67d92 passed Gradle 9.3.1 on JDK 25 with Spotless, Checkstyle, 73 JUnit tests without skips and both JAR inspections. Use matching builds for nested tag 240 in a local offer and actions 7 and 9 under command 12. The server selects both groups from the original sided inventory. Saved orders send a revision and choice. Manual orders also identify the quoted rows, assignment and finished quantities. Slot debits come only from the server. The pre-existing 64-item limit, one-use transfer and separate machine load still apply. No save format change.

**Compact manual order.** On an independent 640 × 480 copy without a matching preset, switch from [single stacks](images/m1ad-source.png) to Combine lots. Blank fields blocked review. Enter [both goals](images/m1ad-filled.png), one double plate and ten fine wires. The offer rounded the second to twelve. Switching back and editing retained the goals. Wires were split 1 + 2 + 1. Paging through all three slots showed the [spare wire](images/m1ad-spare.png) and wrapped to the first. The [load review](images/m1ad-start.png) kept both quantities. Editing, halving and restoring the drawing cycles with Max did not move stock. The approved run produced the same outputs for the same EU. Both updated client sizes passed 354 font checks each for EN, DE and RU, including long names and large values. Only RU received visual review. [RU comparison video](images/m1ad.mp4) combines seven annotated client screenshots over 42 seconds.

**Dedicated, 21 December UTC.** On 8b67d92 the new replay test called preview after consuming the offer and dereferenced the expected null. The isolated server stopped with a NullPointerException in GatherRouteSmoke. Test-only fix fd5fbec keeps the alternate request before approval and checks that the spent preview disappears and both replays fail. The following results are from a clean world on fd5fbec with identical production sources. The second build included a dirty version suffix while documentation was in progress. All 15 assets and 186 of the 187 production classes matched byte for byte. Only the generated Tags class differed.

The online-mode loopback server ran GTNH 2.9.0 with GTNL 0.2.7, GTNLLib 1.1.6 and BetterQuestingAPI 1.1.3. A fake owner used wires before plates in physical order. The check exercised two split materials, a single stack paired with a split one and separate approval of processing. A change to either group, a newly occupied inlet, lost access or removal of the selected preset prevented the entire delivery. Tested the wire format, including stale revisions, invalid indices, lanes and targets, truncation, excess bytes and replay across modes. No extra debit or load. Production was measured in the separate clients.

**Stopped worlds at 17:03 UTC.** Server exit 0 with 91 GTIE pass markers. Five registered nodes matched the world including MK I at 8,176 EU. All 7,806 quest files matched their pack hashes. Restored 497 server and 74 client files to separate copies and verified every hash. The three client saves preserved 34 nodes on six networks, 12 quest records, 21 inventory stacks, three stock targets and the original preset after fixture cleanup. Verified exact buffer slots, collector stacks, charge and idle machines on disk. No local drops. Source and JAR hashes matched and all game processes stopped.

The server logged 44 errors. Baseline, updated and compact clients logged 918, 918, 918 errors respectively, including GT-ERR-01. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 still need an authorized session on a backed-up full copy with sourced materials and power.

## D00 M1ae upstream production for a saved HV pair

**Criterion for #15.** Derive both missing ingredients from the saved receiving pair, actual stock and installed recipes. Show the required ingots and whole cycles. An explicit approval may load only the upstream machines. Revalidate the quoted demand and prevent replay. [Survival setup](forge-integration.md#producing-the-missing-ingredients-of-a-saved-hv-pair).

**Matched repeat, 21 December 2026 UTC.** A scripted RU Survival player used real GT machines and ModularUI controls on separate reduced integrated clients (71 mods, GUI scale 2, 854 × 480). Both started from the same verified 74-file backup. Setup supplied items, 32,768 EU per upstream machine and a personal 1 + 3 cycle preset at C for a double steel plate and twelve fine copper wires. The two input stacks at A held two steel and four copper ingots. Buffer A held one steel plate and two unrelated sticks. C and the east buffer were empty.

| Identical start through acceptance at A | [Before](images/m1ae-before.png) · e7d25cf | [After](images/m1ae-after.png) · 21e75e2 |
| --- | ---: | ---: |
| Open inlet A window | 3 | 1 |
| World with Configuration Tool held | 4 | 2 |
| World with pickaxe held | 5 | 3 |
| Approvals included in each count | 1 | 1 |

The previous editor defaulted to 2 + 4 cycles. Press half for each machine, then [approve the adjusted load](images/m1ae-manual.png). The new review already proposes 1 + 2 cycles, with one surplus wire. Approve once. The driver counted hotbar selection where applicable, right-click and each intentional GUI action. Setup, aiming, screenshots, observation, a separate replay probe and machine wait are excluded. The comparison ends at acceptance of the two upstream jobs. Later transfer and processing at C require separate approvals and were outside this measurement. No new AE2 comparison.

**Production.** Bender recipe 384 EU/t × 14 ticks, Wiremill recipe 64 EU/t × 25 ticks per cycle. Both repeats used 5,376 + 3,200 = 8,576 EU with no refill. Each left one steel and two copper ingots in A, two plates and four single wires in its buffer. The two sticks, the empty inlet C, both downstream charges and the prior six double plates and 72 fine wires in the collector were unchanged.

**Compact copy.** On a separate 640 × 480 client the same preset found one plate at C and one single wire in the buffer at A. [The review](images/m1ae-compact.png) proposed one ingot and one cycle per lane. [Edit](images/m1ae-edit.png) kept the calculated cycles. Approval made a plate and two wires for 6,976 EU. No separate before/after measurement for this case. The two new sizes each passed 384 Minecraft font checks in RU, EN and DE, including Unicode on and off, long names, maximum coordinates and large energy values. Visual review was RU only. [36-second RU comparison](images/m1ae.mp4) uses annotated client screenshots.

**Build and protocol.** 21e75e2 passed offline Gradle 9.3.1 on JDK 25, Spotless, Checkstyle, 73 JUnit tests without skips and production and dev JAR inspections. Tags 141–143 carry display-only stock and destination hints. Use matching builds. The server still receives only an existing route choice, revision and cycle counts. A saved downstream request must match the installed recipes and both sections must still be accessible. No new save fields, background orders or free resources.

**Dedicated, 21 December UTC.** Full GTNH 2.9.0 with GTNL 0.2.7, GTNLLib 1.1.6 and BetterQuestingAPI 1.1.3 on loopback with online mode enabled. A fake owner used the reverse ingot order. The test checked the offer round trip, missing and trailing bytes, impossible stock, stale revision, stock changes in each inventory, preset removal, access loss and changed selector. A valid load moved exactly one steel and two copper ingots once. A replay moved nothing. The test restored its inventory in the same tick. Production ran separately in the clients.

**Stopped at 17:52 UTC.** Exit 0 and 92 GTIE pass markers. All five registered nodes matched the saved chunks, including the tier 2 MK I at 8,176 EU. All 7,806 pack quest files matched. Restored and verified 488 server and 74 client files in separate copies. Three stopped client worlds retained 34 nodes on six networks, 12 quest records, 21 player inventory stacks, three stock targets and the original preset after fixture cleanup. Checked remaining ingots, finished products, idle machines, no loose items at the site and exact EU on disk.

The server logged 44 error entries. All three clients logged 918 each. GT-ERR-01 and the background AE2 CSV export exception also occurred on the baseline. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. The load message assumed a collector under every buffer, including A. The wording now covers both outputs. Locale-only commit 9914688 passed all four AssetTest cases and reobfJar. Comparing packaged GTIE classes and resources to 21e75e2 showed changes only in the three language files and version metadata. The post-load message was not rerun in game.

[QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 still need the authorized full session, a populated backed-up copy, sourced ingredients and power.

## D00 M1af one producer for a saved HV pair

**Criterion under #15.** From the upstream inlet, read the receiving preset and the matching stock at the output buffer and receiving chest. If only one ingredient is missing, show the covered amount and the idle machine. One explicit approval may load only the required producer. Both recipes, stocks and permissions must still hold. Keep transfer and downstream processing separate. [Setup and controls](forge-integration.md#producing-just-one-missing-ingredient).

**Matched repeat on 21 December 2026 UTC.** Scripted Survival on two separate reduced RU integrated clients (71 mods, 854 × 480, GUI scale 2) from the same 74-file backup. Test setup supplied two steel and four copper ingots at A and 32,768 EU per machine. A personal 1 + 3 cycle preset at C needed two steel plates and three single copper wires. C and buffer A each had one plate, with no wires in either inventory. Both measurements start in the same world view holding a pickaxe and stop at acceptance of the same two copper ingots in the Wiremill. The old path opens the machine directly. The new one opens the inlet. The comparison starts before either panel opens.

| Repeat through job acceptance | [Direct Wiremill](images/m1af-before.png) · e576e39 | [Inlet A](images/m1af-after.png) · 1042fa9 |
| --- | ---: | ---: |
| World with pickaxe held | 5 | 3 |
| World with tool already held | 4 | 2 |
| Explicit confirmations included | 1 | 1 |

Both paths select the tool and right-click once. The direct Wiremill initially offered steel. Switch to copper, halve four cycles and [approve the two-cycle load](images/m1af-manual.png). At inlet A the preset already selects copper and calculates both cycles. Confirm once. Counts exclude setup, aiming, screenshots, a rejected repeat click and machine time. Transfer and downstream loading still need separate approvals. No new AE2 comparison.

**Real output.** Both repeats made four single copper wires for 2 × 25 ticks × 64 EU/t = 3,200 EU. Two steel and two copper ingots remained in A. The Bender retained all 32,768 EU and the Wiremill retained 29,568 EU. One plate remained in each location. Two unrelated sticks, downstream inventories and power were unchanged.

**[Compact reverse case](images/m1af-compact.png).** At 640 × 480, two wires in the buffer plus two in C covered the request for three. One plate was already in C. Approval loaded one steel ingot and made one plate at 384 EU/t × 14 ticks = 5,376 EU. The Wiremill kept its full charge and all four copper ingots stayed in the chest. No paired measurement for this case. Each updated client passed 432 RU, DE and EN font checks including long names, large values and both Unicode modes. Visual review was RU only.

**Server and protocol.** The paired preview still requires both installed recipes and both raw materials. Tags 144–146 use unsigned shorts for covered buffer counts. Command 5 carries only the eight-byte revision. The server derives one load from its own offer and rechecks both inventories, both routes and access. No changes to the save format. Use matching builds. Existing direct machine selection and the manual paired editor remain available.

**Build and full dedicated smoke.** Offline Gradle 9.3.1 with JDK 25, Spotless, Checkstyle, 74 JUnit tests without skips, production and dev JAR inspections. On 1042fa9, GTNH 2.9.0 with GTNL 0.2.7, GTNLLib 1.1.6 and BetterQuestingAPI 1.1.3 ran on loopback in online mode. A fake owner checked both producers with reversed input stacks, 320 buffered wires, a fully covered request, malformed packets, stale revisions, changed stocks, lost rights, an invalid save and replay. The server test restored the fixture within the same tick. Production was verified separately in the clients.

**Stopped at 18:57 UTC.** Exit 0, 93 GTIE pass markers. Five nodes matched their saved chunks including MK I at 8,176 EU. All 7,806 pack quest files matched. Verified restores of 485 server and 74 client files. Stopped client copies kept 34 nodes on six networks, 12 completed quest records, three targets, 21 inventory stacks and the previous preset. Checked idle machines, no loose items and exact balances on disk.

The server logged 44 errors. The three client logs each contained the same 918 error messages, including an interleaved AE2 CSV export entry. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. The known client GT-ERR-01 and AE2 CSV worker exception also occurred on the baseline. The manual paired editor from this new review was not exercised in the client. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open.

## D00 M1ag one raw stack for a saved HV pair

**Criterion under #15.** [At the upstream inlet](forge-integration.md#producing-from-one-stack-at-the-hv-inlet), load the one producer for a short ingredient when the other ingredient is covered. Require only the raw material to be consumed. Count the covered product from the receiving preset even if a shared input could make a different product. Preserve manual splitting when feasible. Refuse ambiguous producers, changed stock, revoked access and replay.

**Matched repeat on 21 December 2026 UTC.** [36-second RU walkthrough](images/m1ag.mp4) assembled from client screenshots. Two copies of the same verified 74-file backup in reduced RU integrated Survival (71 mods, 854 × 480, scale 2). Test setup supplied four copper ingots at A and 32,768 EU to each upstream machine. A saved 1 + 3 cycle pair at C needed two steel plates and three single copper wires. Buffer A and inlet C each held one plate and no wires. Start in the same world view with a pickaxe. Stop at the acceptance of two copper ingots by the Wiremill. The opened panels differ.

| Repeat through job acceptance | [Wiremill](images/m1ag-before.png) · 9f451cb | [Inlet A](images/m1ag-after.png) · 1edc3fb |
| --- | ---: | ---: |
| Start with pickaxe | 4 | 3 |
| Start with tool selected | 3 | 2 |
| Confirmations included | 1 | 1 |

Both paths select the tool and right-click once. In the Wiremill halve four cycles and [approve the two-cycle order](images/m1ag-manual.png). The inlet already proposes two cycles. Approve once. Setup, aiming, screenshots, the rejected replay probe and processing time are excluded. Transfer and downstream processing require separate confirmations. No new AE2 measurement. The first baseline driver pressed Load while looking for a material toggle. Its four-ingot run was discarded. The corrected driver used a fresh copy and verified the cycle field before approval.

**Output.** Each run made four single copper wires for 2 × 25 ticks × 64 EU/t = 3,200 EU. Two ingots remained at A. The Bender kept 32,768 EU and the Wiremill retained 29,568 EU. The plates, unrelated sticks, downstream inventories and downstream EU stayed unchanged.

**[Compact reverse case](images/m1ag-compact.png).** At 640 × 480, two wires in the buffer and two in C covered three required wires. C held one plate. A single steel ingot in A could not be split. Approval made the missing plate at 384 EU/t × 14 ticks = 5,376 EU. The Wiremill kept all its charge. No paired count for this case. Each updated client ran 432 RU, DE and EN width checks with both Unicode settings, long names and large numbers. Visual review was RU only.

**Protocol and tests.** Tags 147 and 148 carry the active machine and the covered stack for the one-machine and shared-input reviews. Use matching builds. Command 5 still sends only the eight-byte revision. No new save data. The full dedicated server ran GTNH 2.9.0, GTNL 0.2.7, GTNLLib 1.1.6 and BetterQuestingAPI 1.1.3 in online mode on loopback. On 1edc3fb a fake owner checked shared and unsplittable inputs, simulated ambiguous forecasts, changed stocks, revoked access, malformed packets and repeat submission. The fixture restored both inventories within one tick. Actual processing used the isolated clients.

**Build and stopped saves.** Gradle 9.3.1 offline with JDK 25, Spotless, Checkstyle, 74 JUnit tests without skips and inspections of production and dev JARs passed. Server exit 0 at 19:52 UTC with 94 GTIE pass markers. Five server nodes matched the world including MK I at 8,176 EU. All 7,806 pack quest files matched. Restored and verified 499 server and 74 client files. Stopped copies kept 34 nodes across six networks, 12 completed quest records, three targets, 21 inventory stacks and the prior preset. Verified exact stock and EU on disk, idle machines and no loose items.

**Limits.** Server log contained 44 errors. Each client logged 918 errors. Both the baseline and the updated builds reported GT-ERR-01 and an AE2 CSV export exception. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. Manual split editing from this review was not exercised in the client. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open.

## D00 M1ah one raw stack for both shortages

**Criterion under #15.** From one upstream stack, quote both missing products of a saved downstream pair. Count buffer A and inlet C once, round to whole recipes and check the combined debit. Reject stale or excessive loads and repeat approval. Require fresh decisions for transfer and downstream processing.

**One-time setup.** [Two HV squares](forge-integration.md#splitting-one-raw-stack-for-a-saved-pair), a saved C batch of one bending cycle and three drawing cycles, selectors 1/1 and 2/1. The driver supplied inputs, saved the test preset through the server and charged both A machines to 32,768 EU each. Reduced 71-mod integrated RU clients in Survival used independent copies of one verified 74-file world. The driver restored the original personal preset before shutdown. No owner crafting or login.

**Matched repeat.** Same view with pickaxe selected, six copper ingots in a single stack in A, no plates or wire at C or buffer A, two unrelated sticks left untouched. Select the LV Configuration Tool and right-click the lid of A. Both runs end at acceptance of two bending and two drawing cycles. The old editor opened at 1 + 1. Press half of the Bender limit (5), then half of the Wiremill limit (4), then approve. The new review offers 2 + 2 immediately. Scripted actions include approval. Setup, the rejected replay probe, GT processing time and later transfers are outside the count.

| Repeat through acceptance at 854 × 480 | [Before](images/m1ah-before.png) · c0a14f5 | [After](images/m1ah-after.png) · cf0c561 |
| --- | ---: | ---: |
| From the open window at A | 3 | 1 |
| From the world holding a pickaxe | 5 | 3 |
| Confirmations included in either count | 1 | 1 |

[RU walkthrough](images/m1ah.mp4) assembled from real client screenshots. The [manual split](images/m1ah-manual.png) and the proposal each left two ingots in A. GT produced two copper plates (384 EU/t × 15 ticks × 2) and four single copper wires (64 EU/t × 25 ticks × 2), one extra wire. Total 14,720 EU. The Bender retained 21,248 EU, the Wiremill 29,568 EU. No transfer or processing at C.

**Compact check.** [Review](images/m1ah-compact.png) and [editor](images/m1ah-edit.png) at 640 × 480, scale 2 as in the normal run. One plate in C, one wire in buffer A, two ingots in A. Edit retained targets of one plate and two wires, one cycle each. Four actions from the pickaxe including Edit and one approval. The two ingots yielded one plate and two new wires for 7,360 EU. No paired baseline for this case. Each updated client passed 432 font checks across RU/DE/EN and both Unicode settings including long names and large numbers. Visual review in RU only.

**Dedicated check.** Full GTNH 2.9.0 + GTNL 0.2.7 with a Forge fake owner. The shared proposal uses display tag 149. Match builds. Existing command and save formats remain unchanged. Three ingots for a four-ingot order kept manual choice. The server rejected stale counts in A, its buffer or C, a removed preset, revoked access, stale edited quantities, excess debit, malformed slot identity and replay. Valid loads debited four of six and two of two exactly once. The fixture checked both inputs within one tick. The clients above exercised GT processing separately.

**Build and recovery.** JDK 25, Gradle 9.3.1, Spotless, Checkstyle, 74 JUnit tests without skips and inspection of both JARs passed. Server exit 0 at 20:48 UTC on cf0c561, 95 GTIE pass markers. Five saved server members matched including MK I at 8,176 EU. All 7,806 pack quest files matched. Restored copies matched 508 server and 74 client file hashes. Stopped client saves retained 34 nodes across six networks, 12 completed quest records, 21 inventory stacks, three stock targets and the original preset. Exact ingots, products, machine EU and idle state matched on disk, with no loose items at the test sites.

**Limits.** Server log contained 44 errors. Each client logged 918 errors including GT-ERR-01. An AE2 CSV export exception also occurred on both versions. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. [Owner acceptance](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open.

## D00 M1ai two stock totals without a preset

21 December 2026 UTC · #15 · 9facd93. [Setup and limits](forge-integration.md#setting-two-stock-totals-without-a-saved-batch) · [RU walkthrough](images/m1ai.mp4) assembled from client screenshots. Enter two desired totals at A, subtract matching stock in its buffer and the adjacent receiving inlet C and approve one load of whole GT cycles. No sample batch at C, transfer, machine start at C or saved target is part of this command.

**One-time setup.** Two powered HV sections in one chunk with automatic output to their respective buffers. Bender and Wiremill selectors 1 and 1 at A, 2 and 1 at C. LV Configuration Tool with no controller selected. Separate scripted RU Survival runs in a reduced 71-mod integrated client from the same checked 74-file backup. Removed the unrelated preset for the trial and restored it after use. Staged materials and 32,768 EU in each upstream machine.

**Matched repeat.** At 854 × 480, start with a pickaxe selected, six copper ingots in one stack at A, one copper plate at C and one single copper wire in buffer A. Two unrelated sticks remain untouched. Select the tool and right-click the center of the lid of A. Stop counting at acceptance of two bending cycles and two drawing cycles in each run. Exclude setup, finding the known initial balances, the replay probe, processing time and subsequent transfers.

| Actions through acceptance | [Manual](images/m1ai-before.png) · 005f697 | [Stock totals](images/m1ai-review.png) · 9facd93 |
| --- | ---: | ---: |
| From the open window at A | 3 | 8 |
| From the world holding a pickaxe | 5 | 10 |
| Explicit confirmations included | 1 | 1 |

Before, press half of the Bender limit (5), half of the Wiremill limit (4), then confirm. Now [opening A](images/m1ai-open.png) shows the split stock. Focus, digit and Enter for each [target](images/m1ai-totals.png), then review and confirm. Five extra actions in this repeat. The benefit is seeing both counts, the two shortages and the extra wire without counting inventory and calculating cycles by hand.

Both orders left two ingots in A. GT produced two plates (384 EU/t × 15 ticks × 2) and four wires (64 EU/t × 25 ticks × 2) for 14,720 EU. The Bender retained 21,248 EU and the Wiremill 29,568 EU. Combined stock reached three plates and five wires, one wire above target.

**Compact check.** At 640 × 480, [target one plate and three wires](images/m1ai-small.png) from the same ready stock with two input ingots. [Review](images/m1ai-compact.png) shows the idle Bender. The Wiremill consumed one ingot and 1,600 EU to add two wires. One ingot remained, with 32,768 and 31,168 EU in the two machines. Ten actions from the pickaxe including one approval. No paired baseline here. Both sizes used scale 2. Each updated client passed 486 font checks across RU/DE/EN and both Unicode settings including long names and large numbers. Visual review in RU only.

**Dedicated check.** The fake owner quoted two different inputs and a shared stack. Display prefix 150 and command 6 require matching builds. The command carries only the revision and two totals. The server rejected malformed data, a stale revision, changed stock in either chest or the buffer, lost access, a newly saved preset, tampered targets and replay. Accepted pairs of targets (3, 4) and (1, 3) used four ingots in the first case and one in the second, each starting with six. The fixture checked the inputs before GT processing. Existing save format unchanged.

**Server and recovery.** JDK 25, Gradle 9.3.1 offline, Spotless, Checkstyle, 74 JUnit tests without skips and both JAR inspections passed. Dedicated GTNH 2.9.0 + GTNL 0.2.7 on 9facd93 stopped at 21:59 UTC with exit 0 and 96 GTIE pass markers. Five server members matched the saved world including MK I at 8,176 EU. All 7,806 pack quest hashes matched. Recovered archives matched 488 server and 74 client file hashes. Stopped client copies retained 34 nodes across six networks, 12 completed quest records, 21 inventory stacks, three stock targets and the pre-test personal preset. Item, EU and idle machine states matched on disk. No loose items at the test sites.

**Limits.** Server log contained 44 errors. All three client logs had 918 errors including GT-ERR-01. The AE2 CSV export exception occurred on both revisions. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. The baseline driver initially referenced an out-of-scope variable and then expected an older steel fixture. Corrected it against the M1ah archive before measuring. The disk comparison initially expected 32,768 EU in the cold Bender. The prior M1ah result independently records 21,248 EU. Corrected that expectation and rechecked the stopped copies. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 stay open.

## D00 M1aj repeat the last stock targets

21 December 2026 UTC · #15 · bdfd29d · [Setup](forge-integration.md#repeating-the-last-two-stock-targets). Reopen A after taking products. Recover the two confirmed quantities during this session, reprice from current stock and require a new approval. No saved batch, reservation or automatic loading.

**One-time setup.** Separate scripted Survival runs in the reduced 71-mod RU client from the same verified 74-file backup. Two powered HV sections A and C. The fixture set aside an unrelated personal preset and restored it afterwards. It supplied ten copper ingots in A, one copper plate in C, one single copper wire and two unrelated sticks in buffer A, and 32,768 EU per upstream machine. The first order for three plates and four wires took ten actions including one approval in both versions. After processing, the fixture moved the two new plates and four wires to a separate collector outside the count.

**Matched repeat at 854 × 480.** Start from a pickaxe with six ingots, one plate, one wire, 21,248 EU in the Bender and 29,568 EU in the Wiremill. Count scripted player actions through server acceptance of two cycles on each machine. Both runs used the same GUI scale, stock, charge and target. Processing time, the withdrawal and separate downstream steps are excluded.

| Repeat | [a918369](images/m1aj-before.png) | [bdfd29d](images/m1aj-after.png) |
| --- | ---: | ---: |
| From the world holding the pickaxe | 10 | 3 |
| From the open inlet A | 8 | 1 |
| Approvals included in either count | 1 | 1 |

Both runs select the tool and right-click the center of the lid. Previously the player focused each field, entered one digit, pressed Enter, opened review and approved. Now the player sees the fresh review immediately and approves. GT used four ingots and 14,720 EU again. Each run ended with two ingots, three plates, five wires including one surplus, and 9,728 + 26,368 EU. The fixture sampled the balance 220 ticks after acceptance.

**Compact at 640 × 480.** Take only two wires after the first order. [Review](images/m1aj-compact.png) showed a shortfall of one wire. [Edit](images/m1aj-edit.png) retained both goals. Five actions from the pickaxe including edit, review and one confirmation. One ingot and 1,600 EU made two wires. The Bender remained idle. Five ingots remained.

**Server.** The display adds prefix 151 for the last targets. Command 6 still sends only the revision and two quantities. Use matching builds. The [grouped run](#d00-m1ak-last-ingot) checked replacement of approved targets, changed stock, stale edits, lost permission, a changed recipe, preset priority, a fresh fake player with the same profile, session cleanup and invalid packets. Unsuccessful edits could not replace the previous pair. The suggestion has no saved data.

## D00 M1ak last ingot

21 December 2026 UTC · #15 · 6b6f040 · [Setup](forge-integration.md#using-the-last-ingot-for-one-product). Allow a single eligible producer when one stack can fund either machine separately. Refuse a two-product shortage and any partial fill. Start with five copper ingots in the same fixture as M1aj. The first order for three plates and four wires costs four ingots, 14,720 EU and ten actions including one approval. One ingot remains in A.

| Repeat from the pickaxe | 854 × 480 | 640 × 480 |
| --- | --- | --- |
| Withdraw from buffer A | One plate and two wires | Two wires |
| Plates and wires left across A and C | 2 and 3 | 3 and 3 |
| Reopen A | [Both short](images/m1ak-blocked.png) | [Wiremill only](images/m1ak-wire.png) |
| Approved order | [Three of each](images/m1ak-plate.png) | Three plates and four wires |
| Actions including one approval | 9 | 3 |
| GT output and cost | One plate, 5,760 EU | Two wires, 1,600 EU |
| Final EU in Bender and Wiremill | 15,488 and 29,568 | 21,248 and 27,968 |

Both runs selected the tool and opened A. The first showed a disabled review and a prompt to add material. The disabled-button probe sent nothing and is excluded from the task count. Focus the wire field, press End, Backspace, 3 and Enter, then review and approve. In the compact run the previous totals already fit. Approve once. Neither opening loaded a machine. Each accepted order used exactly one ingot. The other machine stayed idle. Before/after action savings for the last ingot are unmeasured. These are different orders.

**Dedicated.** A fake owner checked that a cycle split, preset save, two shortages and an oversized single shortage could not spend the last ingot. Changing the feed or the receiving stock invalidated the quote. Either machine could accept one ingot separately. A second confirmation could not spend it again.

**Build and client coverage.** Both code commits passed offline Gradle 9.3.1 on JDK 25 with Spotless, Checkstyle, 74 JUnit tests each, no skips, reobfuscation and inspection of both JARs. The domain and quest sources were unchanged. Each GUI size used scale 2 and passed 504 font checks on bdfd29d and 510 on 6b6f040. The checks used RU, DE and EN with both Unicode settings, long item names and large numbers. Visual checks used RU only. The first external M1ak client driver failed to compile due to a missing local heading variable. Restored it before launching the client on unchanged mod code.

**Server and recovery.** The grouped GTNH 2.9.0 + GTNL 0.2.7 dedicated run on 6b6f040 stopped at 22:58 UTC with exit 0 and 98 GTIE pass markers. The saved MK I held 8,176 EU. All five members matched across the registry and chunks. All 7,806 pack quest file hashes matched. Separate archive restores matched 499 server and 74 client file hashes. All five stopped client copies retained 34 nodes in six networks, 12 completed quest records, 21 inventory stacks, three saved stock targets and the original personal preset. Machine inputs were clear, item and EU balances matched and there were no dropped items at the test sites.

**Limits.** The server logged 44 errors. Each reduced client logged 918 errors including GT-ERR-01. The AE2 CSV export exception occurred on the baseline and both new commits. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. No authenticated session or owner crafting. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open.

## D00 M1al repeat with one input left

**Criterion for #15.** After a confirmed [two-material load](forge-integration.md#repeating-a-two-material-order-with-one-input-left), reopen the same inlet with only the material for the missing product. Show both original products and quote just the missing cycles. Require one new approval and reject a changed quote. Verified on 7f7284a. This is a D00 experiment outside 0.1.

**One-time setup.** Scripted Survival on separate copies of the same 74-file populated save. RU reduced client with 71 mods, GUI scale 2, no controller selected. The driver supplied materials and 32,768 EU per machine at A. It temporarily removed an unrelated personal preset and restored it after the run. The two sticks already in buffer A stayed there. Inlet C held one steel plate. At 854 × 480, inlet A held one steel and six copper ingots.

The [initial order](images/m1al-first.png) took 10 actions including one approval on each build. Select the tool from the pickaxe, open A, focus each field and type 2 then Enter for steel plates and 3 then Enter for single copper wires, review and approve. GT spent one steel ingot and two copper ingots to make one plate and four wires for 8,576 EU. The driver moved those four wires to a separate collector before each 854 × 480 repeat. Preparing the rig, withdrawing products, captures and waiting are outside the counts. Each client also injected a rejected replay probe after approval, excluded from the player steps. The driver checked actual outputs at least 220 ticks after each receipt.

**Matched repeat.** Start in world view with the pickaxe selected, four copper ingots in A, a steel plate each in buffer A and C and zero wires in either. Stop counting at the server receipt for the same two drawing cycles.

| Build | Action sequence | Actions | Approvals included |
| --- | --- | ---: | ---: |
| 132cd1e | Select tool, [open Wiremill](images/m1al-before.png), [halve four cycles](images/m1al-manual.png), approve | 4 | 1 |
| 7f7284a | Select tool, [open A](images/m1al-after.png), approve | 3 | 1 |

Both runs used two copper ingots and 3,200 EU (64 EU/t for 25 ticks twice). Each produced four single wires, one above target, with two ingots left. Final Bender and Wiremill balances were 27,392 and 26,368 EU. No steel input or downstream load. The comparison is against the GTIE single-machine controls. Standalone GT and AE2 comparisons remain unmeasured.

**Reverse case.** At [640 × 480](images/m1al-compact.png) start with two steel and two copper ingots. After the same setup order, withdraw only the new plate. Four wires already cover the target. Select the tool, open A and approve one Bender cycle. GT used the last steel ingot and 5,376 EU (384 EU/t for 14 ticks) to make one plate. Final balances were 22,016 and 29,568 EU. No matched prior action measurement for this case.

**Server validation.** A fake owner exercised both directions and ordinary cycle selection. The server rejected changes to either stock location, idle machine ownership or selector, preset, feed set or amount, an altered order and repeat confirmation. Checks also covered a truncated display, stale revision and extra command bytes. Display prefix 152 requires matching client and server builds. Command 5 still carries only the revision. No save format change.

**Checks and recovery.** JDK 25 and Gradle 9.3.1 passed the offline build, Spotless, Checkstyle, 74 JUnit tests with no skips and inspection of both JARs. Each new client size passed 516 font checks including RU, DE and EN in both Unicode settings, long names and large numbers. Visual inspection was RU only. The first baseline driver expected steel plates in a copper fixture and stopped before ordering. Corrected the driver and used a fresh copy.

At 23:50 UTC on 21 December the isolated GTNH 2.9.0 + GTNL 0.2.7 dedicated run exited cleanly with 99 GTIE pass markers. The saved MK I held 8,176 EU. All five members matched across chunks and registry. All 7,806 quest file hashes matched. Archive restores matched 480 server and 74 client files. The three stopped clients retained 34 nodes across six networks, 12 completed quest records, 21 inventory stacks, three stock targets and the original preset. Machine inputs were empty, balances matched and no items dropped at the test sites.

**Limits.** The server logged 44 errors. Each reduced client logged 918 errors including GT-ERR-01. The AE2 CSV export exception appeared before and after. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. Full client, authorized play, legitimate crafting and [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) remain open.

## D00 M1am materials at an empty inlet

**22 December 2026 UTC · #15.** [Player steps](forge-integration.md#checking-materials-at-an-empty-hv-inlet). The empty inlet should identify both missing products, subtract carried ingredients from the shopping list and show whole cycles, surplus and EU. The snapshot must never authorize a load, including after the chest is refilled. Code d8a9a85, verified build 20cd4d6. M1an on 52d2531 adds a separate, explicit inventory transfer. It must move exactly the missing inputs, leave both machines idle until a new review and reject stale or repeated requests.

**Setup.** Scripted RU Survival with 71 mods at GUI scale 2 on separate copies of the same 74-file populated save. The driver supplied the ingredients and 32,768 EU to each machine at A. It set aside the unrelated personal preset and restored it after the run. Chest C held one steel plate. Buffer A held two sticks. The inlet had one steel ingot and two copper ingots. Select the tool from the pickaxe, open A, focus each of the two fields, enter 2 and 3 respectively with Enter after each, review and approve. This took 10 actions including one approval on all three builds. GT produced one steel plate and four single copper wires for 8,576 EU.

**Same repeat at 854 × 480.** The driver put that plate and four wires in a separate collector. One plate remained in C. Inlet A was empty. The bag held separate stacks of exactly one steel and two copper ingots. All three measurements start in world view with the pickaxe selected and end at the receipt for one Bender cycle and two Wiremill cycles. Initial placement, withdrawal, screenshots, waiting and a rejected replay probe are excluded.

| Build | Empty inlet | Deposit and submit | Total actions | Approvals included |
| --- | --- | --- | ---: | ---: |
| 1110eea | Quantities known in advance | Open A normally, shift-click both stacks, close, choose tool, open A, approve | 7 | 1 |
| 20cd4d6 | Choose tool, open A, [read the list](images/m1am-after.png), close, switch to pickaxe | Same seven actions ending at [fresh approval](images/m1am-review.png) | 11 | 1 |
| 52d2531 | Choose tool, open A | [Approve deposit](images/m1am-deposit.png), reopen A with the tool, approve load | 5 | 2 |

Reading requires no input. The optional list adds four actions when you already know the quantities. The original direct path remains available. The separate [before capture](images/m1am-before.png) showed only a setup message. The baseline driver returned to the pickaxe before starting the measured run. There is no measurement of how long it took to calculate quantities manually.

**Balance.** On all three builds the repeat consumed one steel ingot (384 EU/t × 14 ticks) and two copper ingots (64 EU/t × 25 ticks twice). The new plate and four wires reached buffer A, one wire above the target. Bender and Wiremill ended at 22,016 and 26,368 EU. The two sticks and C were unchanged.

**[Compact case](images/m1am-compact.png).** At 640 × 480 the driver withdrew only four wires. Buffer A and C covered the two plates. The player carried one copper ingot. The list showed a need for two, one to fetch, two cycles and 3,200 EU. After the list closed the driver supplied the other ingot. The player deposited both and approved a fresh Wiremill load. The Bender stayed idle at 27,392 EU. The Wiremill ended at 26,368 EU. On 52d2531 the [same two cycles](images/m1am-single.png) used two ingots carried from the start. The offer moved only copper and a fresh approval loaded the Wiremill. Matched action savings are unmeasured here because the starting inventory differed.

**Safety.** On 20cd4d6 opening payload tag 153 carried only a two-recipe snapshot. On 52d2531 tag 154 also indicates whether a deposit is available. Use matching client and server builds. No save format change. The dedicated fake owner checked item metadata, exclusion of a renamed stack, one covered target, a changed selector, a conflicting preset, revoked ownership, truncated and trailing bytes and out-of-range goals. The old list refused both a load and a preset save after restocking. A fresh review succeeded once and rejected replay.

**M1an transfer.** The client sends only a revision. A new server check requires the same live container, player, tool, access, empty chest, remembered targets, stocks, recipes, capacity and matching personal stacks. The server debits ordinary inventory slots before the hotbar, then credits the chest. The client received a deposit receipt, synced both inventory slots and had to reopen A. The server observed all ingots in A with EU unchanged before loading. A second press failed. Unit tests checked the command, revision and exact byte count. The dedicated test split copper across two slots, kept excess and renamed items, and rejected changed slots with the same total, a missing stack, a nonempty chest, a changed selector, revoked access, changed stock and replay. A simulated rejected second credit restored the first and all debits.

**Build and recovery.** Fixed Java 8 anonymous type syntax and added the two quantity arguments missing from the initial locale test. Offline Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, 75 JUnit tests for 20cd4d6 and 76 for 52d2531 with no skips, plus inspection of both JARs for each build. Each size passed 558 (20cd4d6) and 576 (52d2531) RU/DE/EN font checks with both Unicode settings, long names and large counts. Visual inspection was RU only. The GTNH 2.9.0 + GTNL 0.2.7 dedicated run stopped at 01:05 UTC with exit 0 and 101 GTIE pass markers. The saved MK I held 8,176 EU. All five members matched the registry and all 7,806 quest file hashes matched. Restores verified 499 server and 74 client files. All five stopped clients preserved 34 nodes across six networks, 12 completed quest records, 21 inventory stacks, three stock targets and the prior preset. Machine inputs were empty, balances matched and no drops remained at the test sites.

**Limits.** The server logged 44 errors. Each reduced client logged 918 errors including GT-ERR-01. The AE2 CSV export exception occurred before and after. No fatal entries or errors attributed to GTIE, BetterQuesting or GTNL. The [21 December QA-001b assessment](#qa-001b-owner-assessment-for-21-december-2026) stands. No change to authorization prerequisites for S4. No login retry or release claim.

## D00 M1ao and M1ap shared material

**22 December 2026 UTC · #15.** [Player steps](forge-integration.md#refilling-a-shared-material). M1ao (6f6822d) must count carried material once across two products and stage only one stack. M1ap (4f45f2e) must credit the existing stack before debiting the bag. Both require a new approval to load. Combined build and game verification on 4f45f2e.

**Matched Survival runs.** Four separate copies of the same verified 74-file save in a reduced 71-mod RU integrated client, GUI scale 2. The script supplied items and 32,768 EU per machine in A, set aside the existing preset and restored it afterwards. One copper plate in C, two unrelated sticks in buffer A. Put three ingots in A for M1ao or four for M1ap. The tool had no controller selected. One-time order setup took ten actions including one approval. Select the tool, open A, focus each field, type 2 and 3 respectively, press Enter after each, review and approve. The script moved the resulting plate and four single wires to a separate collector before each repeat.

| Repeat from the pickaxe to acceptance | Starting ingots in A / bag | Manual actions | With refill | Approvals included |
| --- | ---: | ---: | ---: | ---: |
| M1ao · 854 × 480 | 0 / 3 | [6 on a14bcab](images/m1ao-before.png) | [5 on 4f45f2e](images/m1ao-after.png) | 1 → 2 |
| M1ap · 640 × 480 | 1 / 2 | [6 on 6f6822d](images/m1ap-before.png) | [5 on 4f45f2e](images/m1ap-after.png) | 1 → 2 |

Manual repeat with quantities known in advance — open A normally, shift-click the matching stack, close the chest, select the tool, reopen A and approve. Refill — select the tool, open A, approve the indicated transfer, reopen A, approve the load. Count each deliberate command once. Exclude machine time, withdrawal, separate diagnostic openings, rejected double presses and screenshots. The before captures show the diagnostic openings. The [compact editor](images/m1ap-edit.png) kept both numbers without moving anything. The driver returned to the pickaxe before measuring.

**Actual result.** In all four repeats the inlet held exactly three ingots in one slot before loading. Both machines waited for [fresh approval](images/m1ao-review.png). GT made one plate at 384 EU/t for 15 ticks and four wires at 64 EU/t for two cycles of 25 ticks. One wire above target. Same 8,960 EU per repeat. After two orders the machines held 21,248 and 26,368 EU. No ingots remained in the bag slots or A. C still held one plate. The two sticks remained.

**Dedicated safeguards.** GTNH 2.9.0 + GTNL 0.2.7 with a fake owner on loopback. Two carried ingots could not fund a three-ingot order. The decoder rejected duplicate pocket counts. A combined need of 65 exceeded the slot limit. One covered product reduced the cost to that of the active machine. A split inventory left the excess untouched. The partial refill targeted the original nonzero slot. Changed amounts, moved stacks, extra items, revoked access, stale stock, truncated or inconsistent messages and replay were rejected. The existing rollback test also passed. Opening tag 155 adds a carried count and availability flag to a shared stock page. The server still receives only the deposit revision. No save schema change.

**Evidence.** JDK 25, Gradle 9.3.1 offline, Spotless, Checkstyle, 76 JUnit tests without skips and both JAR inspections passed. Each final size passed 606 font checks including RU/DE/EN, Unicode settings, long names and large counts. Screenshots are RU only. Server stopped at 02:01 UTC with exit 0 and 103 GTIE pass markers. Five registry entries matched the saved tiles, MK I held 8,176 EU, and all 7,806 quest file hashes matched. Backup restores verified 508 server files and 74 client files. The four stopped clients retained 34 nodes, six networks, 12 completed quests, 21 inventory stacks, three stock targets and the original preset. No drops at the test sites.

**Limits.** Server logged 44 errors, reduced clients 918 each including GT-ERR-01. The AE2 CSV export exception appeared before and after. No fatal entries or errors attributed to GTIE, BQ or GTNL. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 still require an authorized full client and sourced materials and power. No sign-in retry.

## D00 M1aq and M1ar batch pickup

**22 December 2026 UTC · #15.** [Player steps](forge-integration.md#collecting-the-last-hv-batch). M1aq (6218536) must give the player both outputs in one approved transfer and preserve older stock. M1ar (8bb9c97) must leave the rounding surplus on request and reuse it on the next order. Both verified together on 8bb9c97.

**Matched Survival trials.** Four independent copies of one verified 74-file save, reduced RU integrated client with 71 mods and GUI scale 2. The script supplied items and 32,768 EU per machine in A, temporarily set aside the original preset and restored it. One plate in C, two sticks in buffer A. Three ingots in A. Initial setup took ten actions including one approval. Select tool, open A, focus each field, type 2 and 3 respectively, press Enter after each, review and approve. GT produced one plate and four single wires for 8,960 EU.

**Repeat boundary.** From the HUD with the tool still selected after production until acceptance of the next identical targets. Each row uses the same carried inputs and withdraws the same items before and after. Counts include each deliberate key command or click, including confirmations. Exclude machine time, screenshots and rejected double presses.

| Repeat | Carried copper | Pickup actions | Total actions | Approvals | Repeat cost |
| --- | ---: | ---: | ---: | ---: | ---: |
| M1aq · 854 × 480 · one plate and four wires | 3 | 5 → 2 | [10 on cd90b35](images/m1aq-before.png) → [6 on 8bb9c97](images/m1aq-after.png) | 2 → 3 | 8,960 EU |
| M1ar · 640 × 480 · one plate and three wires | 2 | 7 → 3 | [12 on 6218536](images/m1ar-before.png) → [7 on 8bb9c97](images/m1ar-after.png) | 2 → 3 | 7,360 EU |

Manual pickup used an empty hand, opened the GT buffer, shift-clicked the plate and either shift-clicked the wire or picked up the stack, returned one wire with a right click and put three in inventory. Close the buffer, reselect the tool. The new path opens A with the tool, optionally selects **Keep surplus**, then confirms pickup. Both paths finish with four actions. Open A, confirm the [deposit](images/m1ar-deposit.png), reopen and confirm the [load](images/m1ar-review.png). An earlier manual trial stopped because the test driver looked up a wrapped GT slot by inventory identity. The corrected driver matched the visible wire sample. Only completed runs count.

**Balances.** For both versions, one bending cycle at 384 EU/t for 15 ticks and either two or one drawing cycles at 64 EU/t for 25 ticks each. Full pickup left four wires in A after the repeat. Keeping one left three, including that wire. Each repeat left one new plate and the two sticks in A and the original plate in C. No ingots remained. The player kept one additional plate and four or three additional wires. The disk checker initially expected the original wire alone. It now checks the merged sample stack of five or four wires, plus one new plate in slot 3 (manual) or 10 (tool), before comparing the remaining inventory to the backup. The stopped clients retained 34 nodes across six networks, all 12 completed quests, three stock targets and the prior preset. No drops at the test sites.

**Dedicated checks.** Full GTNH 2.9.0 + GTNL 0.2.7, loopback, fake owner. Incomplete production gave no pickup. Checked prior matching stock, split products, merging into partial stacks, only the exact amount fitting, insufficient space, changed contents or rights, a rejected inventory write with rollback, packet bounds, replay and fresh approval. Opening tag 154 now carries a pickup mode and two amounts when appropriate. Commands 8 and 9 send only the revision. Match client and server builds. No save format change.

**Evidence.** Gradle 9.3.1, JDK 25, Spotless, Checkstyle, 77 JUnit tests without skips and both JAR inspections passed. Each final resolution passed 672 font checks including RU/DE/EN, Unicode settings, long names and large counts. Screenshots are RU only. Dedicated stopped at 03:01 UTC with exit 0 and 105 GTIE pass markers. Five saved registry entries matched tiles, MK I had 8,176 EU and 7,806 quest file hashes matched. Restores verified 485 server and 74 client files.

**Limits.** Server logged 44 errors, reduced clients 918 each including GT-ERR-01. AE2 CSV export failed before and after. No fatal entries or errors attributed to GTIE, BQ or GTNL in the completed runs. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open. No new authorized session.

## D00 M1as and M1at batch exchange

**22 December 2026 UTC · #15.** [Player steps](forge-integration.md#exchanging-output-for-the-next-batch). M1as (21c692a) must transfer the two outputs and exact raw inputs together on approval, including when spending the inputs creates the only usable space. M1at (a14a947) must show the material deficit before withdrawal and update it on changing the amount. Both exercised on a14a947 in the integrated client.

**Matched repeats.** The two reference runs used 8bb9c97 (same sources as e85b71b). Reused the [recorded pickup and refill trials](#d00-m1aq-and-m1ar-batch-pickup). Each new run started from matching hashes for 74 files and the same client dependencies. Reduced integrated RU Survival, 71 mods, GUI scale 2. The driver supplied items and 32,768 EU per machine in section A. No preset or controller selection during the trial. Initial setup in both versions took ten actions including one approval. Choose the tool, open A, focus, type and submit each of two goals (2 plates and 3 single wires), review and approve. Three copper ingots in A and one plate in C produced one additional plate and four wires for 8,960 EU.

| From HUD with tool selected after production through acceptance of the next load | Previously | Now | Approvals included | Repeat cost |
| --- | ---: | ---: | ---: | ---: |
| 854 × 480 · take 1 copper plate and 4 wires, supply 3 copper ingots | [6](images/m1aq-after.png) | [4](images/m1as-full.png) | 3 → 2 | 8,960 EU |
| 640 × 480 · take 1 copper plate and 3 wires, supply 2 copper ingots | [7](images/m1ar-after.png) | [5](images/m1as-exact.png) | 3 → 2 | 7,360 EU |

Both paths start with opening A and optionally choosing **Keep surplus**. The old path approved pickup, reopened A and approved the [deposit](images/m1ar-deposit.png). The new one approved both movements together. Both reopen A and [approve the actual load](images/m1as-order.png). Counts exclude waiting, screenshots and deliberate test presses on disabled controls and replay probes. With only two ingots, the [full withdrawal](images/m1at-short.png) showed one missing copper ingot and blocked exchange. Leaving a wire covered the gap without moving anything first. Repeats used one bending cycle at 384 EU/t for 15 ticks and two or one drawing cycles at 64 EU/t for 25 ticks each. Final EU matched at 21,248 in the Bender and 26,368 or 27,968 in the Wiremill. One plate remained in C. A held the repeat plate, four or three wires and two untouched sticks.

**Mixed inputs and a full inventory.** Updated an isolated copy of the latest 74-file save from 8bb9c97. Kept the existing copper plate and four single copper wires in the bag. The fixture filled the remaining slots, topped the steel sample up to 64 and supplied one steel and one copper ingot to carry. Section A started with one steel and two copper ingots, C with a steel plate. [One copper ingot missing](images/m1at-mixed.png) for a full repeat. After **Keep surplus**, [Take only was blocked](images/m1as-tight.png) because the inventory was full. The approved exchange put one of each ingot into A, a steel plate in the freed slot and three wires into the existing stack. The machines stayed idle until the [fresh approval](images/m1as-mixed-load.png). Repeat cost 6,976 EU for 14 ticks at 384 EU/t and 25 ticks at 64 EU/t. Five actions including two approvals, no paired measurement for this case. Verified the temporary filler and removed it before saving.

**Server checks.** Full GTNH 2.9.0 + GTNL 0.2.7 on loopback, fake owner, 21c692a, stopped at 03:41 UTC with exit 0. Both two and three ingot trials required a slot freed during exchange. Checked changed inputs, output and recipient, revoked access, wrong selection, rejected chest write with rollback across three inventories, replay and separate load. 107 GTIE pass markers, five matching saved registry entries, 8,176 EU in MK I and 7,806 verified quest files. Opening tag 154 uses flags 8 and 16 for available exchanges. Commands 10 and 11 send only the revision. No save format change. The later shortage preview exposes the incomplete calculation to the UI and keeps the completeness check for transfers. Tested that revision on the integrated client.

**Build and persistence.** Both revisions passed JDK 25, Gradle 9.3.1, Spotless, Checkstyle, 78 JUnit tests without skips and both JAR inspections. Each client ran 732 font checks across RU/DE/EN, including Unicode settings, long names and large counts. RU captures only. Stopped worlds retained the original preset, three stock goals, 34 nodes across six networks and 12 completed quests. No drops at test sites. Archive restores matched all 499 server and 74 client files.

**Limits.** 44 server errors, 918 per completed client including GT-ERR-01. Prior and current clients also logged AE2 CSV export and GT cape lookup failures. No fatal or GTIE/BQ/GTNL error entries in completed trials. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 still require a full authenticated run with sourced materials and power.

## D00 M1au and M1av inlet reserves

**22 December 2026 UTC · #15.** [Setup and controls](forge-integration.md#collecting-a-batch-with-materials-still-in-a). M1au (657637c) must count a shared remainder once after choosing the withdrawal. M1av (2031fda) must credit two different materials separately, including when the total number of ingots would hide a shortage. Both run on 2031fda.

**Matched repeat.** Two RU integrated Survival clients, 71 mods, 854 × 480 at GUI scale 2. Matched starting saves (74 file hashes), dependencies and test supplies. The fixture provided 32,768 EU per machine in A and ingredients. No preset or controller selected. A held four copper ingots, C held one copper plate, the player carried two ingots. Setup took ten actions including one approval. Select the tool, open A, focus, type and submit each target (2 plates and 3 single wires), review and approve. Both trials spent 8,960 EU producing one plate and four wires, with one ingot left in A.

| From HUD with tool selected to acceptance of the same next load | Actions | Approvals included |
| --- | ---: | ---: |
| 18187c7 · select empty hand, open [GT buffer](images/m1au-before.png), shift-click each product, close, select tool, open A, [deposit two](images/m1au-deposit.png), reopen A, approve load | 10 | 2 |
| 2031fda · open A, [collect five and add two](images/m1au-exchange.png), reopen A, approve load | 4 | 2 |

The repeat consumed three ingots and 8,960 EU in both cases (one bending cycle at 384 EU/t for 15 ticks and two drawing cycles at 64 EU/t for 25 ticks each). Final balances were 21,248 and 26,368 EU. The bag gained one plate and four wires. The plate went to slot 3 in the GT path and slot 9 in the exchange. A ended empty with one new plate and four wires in its buffer. C retained one plate. Counts exclude waiting, screenshots and rejected test requests.

**Compact trials, 640 × 480.** No paired baseline for these cases.

- Shared copper, one ingot left and one carried. The [full option](images/m1au-short.png) lacked one ingot. [Keeping a wire](images/m1au-exact.png) allowed the exchange of four products for one ingot. Five actions, two approvals and 7,360 EU for the repeat.
- Mixed steel and copper, on an isolated copy of the last 74-file save from a14a947. Two steel and three copper ingots in A, one steel plate in C. After production A retained one of each ingot. [Keep surplus](images/m1av-covered.png) required no deposit. Switched back to [take five and add one copper](images/m1av-exchange.png). Six actions including both preview changes and two approvals. Each load used 8,576 EU (384 × 14 plus 64 × 25 twice). Only the separate approval loaded either machine.

**Server and build.** Full dedicated GTNH 2.9.0 with GTNL 0.2.7 on loopback, 2031fda, fake owner. Stopped at 04:46 UTC with exit 0 and 110 GTIE pass markers. Covered full bag, stale quantities, moved stacks, denied access, malformed offers, rejected write with rollback, replay and independent approval. Two steel ingots plus one copper still needed one copper. One steel remained after the new load. The opening payload for tag 155 uses the existing stack counts and adds optional pickup details. Match builds. No new client command or save format.

Both commits passed Gradle 9.3.1 on JDK 25, Spotless, Checkstyle, 78 JUnit tests without skips and both JAR inspections. Each new client checked 762 RU/DE/EN font cases with long names, large numbers and both Unicode settings. RU screenshots only. Restores matched 488 server files and 74 client files. Verified 7,806 quest files, five server registry IDs and 8,176 EU in MK I. Client saves retained the preset, three stock goals, 12 completed quests and 34 nodes in six networks. No drops at the test sites. Logs contained 44 server errors and 918 per client including GT-ERR-01. No fatal or GTIE/BQ/GTNL error in the completed runs. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 still require a full authenticated session.

## D00 M1aw and M1ax depleted inputs

**22 December 2026 UTC · #15.** [Setup and actions](forge-integration.md#replacing-a-depleted-material). M1aw (9abd501) must keep the surviving stack and replace the missing feed in its original slot during pickup. M1ax (0312831) must allow a later, independently confirmed deposit after taking the products. Gameplay checks on 0312831. Use matching client and server builds for the extended opening data (154 and 156). No new client command or save format.

**Matched repeat.** Scripted RU integrated Survival, 71 mods, 854 × 480 at scale 2. Identical starting copies (74 hashes) and dependencies. Test supplies included 32,768 EU per machine, two steel and two copper ingots in A, one steel plate in C and two copper ingots in the bag. No controller or preset selected. Setup took ten actions including one approval. Select the tool, open A, focus, type and submit each target (2 steel plates and 3 single copper wires), review and approve. After one load, A had one steel ingot and no copper. The initial fixture stopped before setup on a stance assertion. Both measured versions wait for the player to land.

| From HUD with tool selected through acceptance of the same repeat | Actions | Confirmations included |
| --- | ---: | ---: |
| 86fe628 · empty hand, open [buffer](images/m1aw-before.png), shift-click each product, close, open [chest A](images/m1aw-manual.png), shift-click copper, close, select tool, open A, approve | 11 | 1 |
| 0312831 · open A, [take five and add two copper](images/m1aw-exchange.png), reopen A, approve loading | 4 | 2 |

The earlier path used manual transfers. The new path confirms the exchange and then the load. Each run gained a plate and four wires, left C unchanged and ended with one plate and four wires in the buffer, A empty and no drops. GT merged the plate into slot 5, GTIE into slot 9. Each load spent 8,576 EU (384 × 14 plus two cycles of 64 × 25). Final balances matched at 22,016 and 26,368 EU. Waiting, captures and rejected replay probes are excluded.

**Deferred deposit.** 640 × 480, backed-up copy from 2031fda (86fe628 source tree). A began with one steel and three copper, leaving one copper. With a single copper in the bag the player [withdrew the products](images/m1ax-pickup.png), reopened A, saw [one missing steel](images/m1ax-short.png) and closed. The fixture supplied one steel. Reopening and [depositing one of each](images/m1ax-deposit.png) left the machines idle. Reopen and approve to load. Eight interface actions including three confirmations, excluding acquisition. No paired baseline. Both new clients checked 762 RU/DE/EN text cases each, including long names, large numbers and both Unicode settings. Screenshots are RU only.

**Server and persistence.** Full GTNH 2.9.0 + GTNL 0.2.7, isolated loopback dedicated, fake owner, 116 GTIE passes. Exit 0 at 05:55 UTC. Both paths covered steel only, one copper and two copper left. Checked manual choice, changed stack or slot, denial, rejected writes with rollback, invalid display packets, replay, independent load and the existing single-machine repeat. Restored and matched 475 server files and 74 client files. Verified 7,806 quest hashes, five node identities and 8,176 EU in MK I. The client retained twelve quest records, three stock goals, its original preset and 34 nodes in six networks. Logs contained 44 server errors and 918 per client including GT-ERR-01. No fatal or GTIE/BQ/GTNL error in completed runs. Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, 78 JUnit tests without skips and both JAR inspections. [QA-001b](#qa-001b-owner-assessment-for-21-december-2026) and S4 remain open.

## D00 M1ay and M1az live HV section

**22 December 2026 UTC · #15.** [Setup and use](forge-integration.md#monitoring-a-working-hv-section). M1ay (a53a087) must identify a stopped press and a working wiremill from the same inlet. M1az (531ca39) must track physical stock against both goals as it arrives, excluding work in progress. Both tested on dedicated 66cd9d6 and client 2c274db. Match client and server versions. No new save data. This is an experimental local view under D02. MM-031 and QA-001b remain open.

**Before and after.** Two scripted RU integrated Survival clients, 71 mods, 854 × 480 at scale 2, started on copies of the same 74 files. Another run used 640 × 480. All three used supplied items, one steel plate in C, two steel and four copper ingots in A, and four copper ingots in the inventory. The fixture supplied 32,768 EU to the wiremill and left the press empty until the first observation. It then supplied 32,768 EU to the press and toggled work to prompt a recipe check. No energy cable or material acquisition was tested here.

- Setup took ten actions including one confirmation. Select tool from pickaxe, open A, focus, type and submit each target (2 steel plates, 7 single copper wires), review and approve.
- Observation during the first load was separate. On 07b4664 opening A gave [general setup advice](images/m1ay-before.png). On 2c274db the same action showed [the press at 0/4,096 EU and a running wiremill](images/m1ay-running.png). Three further actions opened the targets, returned to the machines and closed the view. Zero approvals. No equivalent diagnostic was available before. Both new clients checked 972 RU/DE/EN layout cases each, including both Unicode settings, large numbers and long labels. The first width check on 66cd9d6 caught a 130-pixel extreme EU label in a 124-pixel space before ordering. Only the client drawing code changed after the server run. It now sizes the panel and bar to the number. Screenshots are RU only.
- The [compact view](images/m1az-partial.png) showed 2 wires with 5 missing. The [same screen after production](images/m1az-complete.png) showed one plate in C plus one in the buffer and eight wires, one above target. Both machines [returned to idle](images/m1ay-idle.png).

| Repeat from HUD with tool selected to acceptance | Actions | Confirmations included | Measured EU per load |
| --- | ---: | ---: | ---: |
| 07b4664 | 4 | 2 | 11,776 |
| 2c274db | 4 | 2 | 11,776 |

On both versions open A, take nine products and add four copper, reopen A, approve loading. Waiting, captures and rejected replay probes are excluded. Both runs gained one plate and eight wires and ended with one new plate and eight wires in the buffer and an empty inlet. The press used 384 × 14 EU and the wiremill used 64 × 25 EU four times per load. Final balances matched at 22,016 and 19,968 EU. The benefit is identifying the stopped machine and checking stock while production runs.

**Scope and checks.** Updates at most once per five server ticks, for the existing 600-tick session. A missing reading expires after 2.5 seconds. The read-only handler sends 47 or 89 bytes of data and accepts no commands. GT5 5.09.54.265 retries negative progress after a failed energy debit. The monitor uses GT's stored values and the existing charge and stall checks. No energy debit or recipe lookup during polling.

Full isolated dedicated GTNH 2.9.0 + GTNL 0.2.7 on 66cd9d6 with a fake owner logged 118 GTIE passes and stopped at 06:47 UTC with exit 0. The fixture covered a retry, resume, occupied output, loss of local or receiver rights, rejected malformed readings, partial stock and surplus. Verified 496 server and 74 client files after restore, 7,806 quest hashes, five server node identities and 8,176 EU in MK I. Client checks retained 12 quest records, 34 nodes, six networks, three stock samples and the prior preset. Logs contained 44 server errors and 918 per client including GT-ERR-01. No fatal or GTIE/BQ/GTNL errors in completed runs. Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, 78 tests without skips and both JAR inspections after adding the missing surplus argument check to AssetTest. [Owner acceptance](#qa-001b-owner-assessment-for-21-december-2026) remains separate.

## D00 M1ba and M1bb HV cycle and reserve

**22 December 2026 UTC · #15 · 323cef8.** [Setup and controls](forge-integration.md#checking-cycle-output-and-stored-energy). M1ba (5cc30fc) must identify the pending product and recipe rate without relying on a prior order. M1bb (323cef8) must distinguish the initial check from the remaining cycle cost and calculate a shortfall independently for each machine. D02 experiment only. No change to saves or approval. Update both ends for the new monitor packet.

**M1ba.** The [previous monitor](images/m1ay-running.png) showed ticks and slot counts. Opening the same inlet during production now shows [two single copper wires per cycle at 64 EU/t](images/m1ba-cycle.png). The other machine initially has one ingot and no pending plate. On starting, the press reports one steel plate at 384 EU/t. Neither pending item contributes to the stock totals. After completion both pending items and rates disappear. The buffer holds a plate and eight wires, while C still holds one plate.

**M1bb.** One additional press on **EU reserve** shows the [initial 4,096 EU gap](images/m1bb-start.png) and the wiremill's independent reserve. Toggling the view needs no confirmation. The fixture charged the press to 32,768 EU. After the first tick its [remaining 13 ticks cost 4,992 EU](images/m1bb-powered.png), covered by the 32,384 EU left in the machine.

The separate 640 × 480 run used the latest backed-up 74-file save from the preceding iteration. After the initial reading the fixture supplied only 4,096 EU. GT spent 3,840 EU on ten productive ticks, then [interrupted the cycle](images/m1ba-stall.png). The press retained 256 EU and one pending plate. The [reserve view](images/m1bb-retry.png) showed a fresh 14 × 384 = 5,376 EU required and 5,120 EU missing. The wiremill could not cover this deficit. The fixture added 32,512 EU to the press. GT retried and produced the plate once. This run spent 27,392 EU across two loads including the failed attempt. Exclude the induced interruption from the paired comparison.

**Matched repeat.** RU integrated Survival with 71 mods, GUI scale 2, 854 × 480. Reused the [recorded baseline](#d00-m1ay-and-m1az-live-hv-section) at 2c274db. The 74 starting hashes, dependencies, recipe previews, input events, final inventory changes and machine balances matched. Materials and EU were supplied. No sourcing or cable placement. Setup from the pickaxe took ten actions including one confirmation. Select the tool, open A, focus, type and submit each goal, review, approve. Goals were two steel plates and seven single copper wires. Observation of the first load, waiting and replay checks were separate.

| From HUD holding the tool through acceptance | Actions | Confirmations included | EU per load |
| --- | ---: | ---: | ---: |
| 2c274db | 4 | 2 | 11,776 |
| 323cef8 | 4 | 2 | 11,776 |

In each run right-click A, take nine products and deposit four copper ingots together, right-click A again and approve loading. No reduction in the actions needed to order. Both runs finished with 22,016 EU in the Bender and 19,968 EU in the Wiremill.

**Scope.** Verified the pinned GT5 5.09.54.265 fields and debit path. GT rolls the product into `mOutputItems` and uses `mEUt` per productive tick. A negative progress counter represents a retry delay. The monitor reads a copy of a plain result, skips unsupported stacks and uses 64-bit arithmetic. A reading carries 53–107 bytes, with no client command. Full isolated dedicated GTNH 2.9.0 + GTNL 0.2.7 stopped at 07:45 UTC with exit 0. Its fake owner fixture logged 120 GTIE passes including no prior goals, simulated recipe change, tagged output, lost access, invalid rates and counts, retry and large durations. Restores matched 507 server and 74 client files, 7,806 quest hashes, five server node identities and 8,176 EU in MK I. The client retained 12 quest records, six networks, 34 nodes, three samples and the previous preset. Each size passed 1098 font checks for RU/DE/EN including both Unicode settings. Captures are RU only. Logs contained 44 server errors and 918 per client including GT-ERR-01. No fatal or GTIE/BQ/GTNL errors in the completed trials. Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, 78 tests without skips and both JAR inspections. [Owner acceptance](#qa-001b-owner-assessment-for-21-december-2026) remains open.

## D00 M1bc and M1bd HV delivery

**22 December 2026 UTC · #15 · D02 experiment.** [Setup and controls](forge-integration.md#finding-a-blocked-delivery). M1bc must identify the obstruction and leave transfer to GT. M1bd must distinguish a conditional shortage from missing physical stock. Use matching client and server versions. No save, recipe or confirmation change.

**M1bc · 4591669.** A finished plate stayed in the Bender while [automatic output was off](images/m1bc-disabled.png). With eight wires in buffer A, the fixture filled only the free slots with stone and re-enabled the machine's item output. The [full buffer](images/m1bc-blocked.png) accepted zero of one. Removing the test stone [opened the route](images/m1bc-open.png). Native GT transferred one plate at its next 600-tick check, after 219 ticks at 854 × 480 and 135 ticks at 640 × 480. The fixture never transferred the plate. Both runs verified the cleared slot, intact spare items, no drops and exact receipt. There was no comparable timed obstruction trial on the old build.

The server samples the two GT5 5.09.54.265 machine outputs and consults the sided inventory of the same HV Chest Buffer as GTItemTransfer. Each reading checks the machine and buffer owners, direction and slot limits. Each machine sees capacity independently. There is no joint reservation. The monitor sends 59–125 bytes with no return command. Isolated GTNH 2.9.0 + GTNL 0.2.7 dedicated stopped at 08:44 UTC with exit 0. The fake owner fixture logged 121 passes, including wrong facing, sided rejection, 2/4 available space across the buffer, 4/4 across two stacks, access revoked, unknown tagged output and malformed packets. Restoring the backup matched 486 files. The registry retained five matching node IDs and 8,176 EU in MK I. All 7,806 default quest file hashes matched.

**M1bd · f268f53.** On the reduced RU clients, **Last targets** went from [physical counts alone](images/m1bd-before.png) to [stock plus a separate forecast](images/m1bd-cycle.png). The wire gap was 5, with two in the current cycle and 3 still needed on delivery. At 640 × 480 the equivalent gap fell from three to one in the forecast. Raw ingots contributed nothing. With [one plate still inside the machine](images/m1bd-output.png), the real gap remained one and the projected gap was zero. Removing access to C [hid the targets](images/m1bd-lost.png) while local diagnostics remained available. Restoring access and completing the delivery left [two plates and eight wires](images/m1bd-complete.png) against 2/7. The forecast added no stock and triggered no order.

**Repeat from the HUD.** The 854 × 480 client used the same 74-file starting copy, inputs, selectors and goals as 323cef8. Initial setup took ten actions including one approval. The scripted interruption and monitor checks were separate from ordering. Both repeats started with the tool selected, one steel ingot in A, four copper ingots carried, one plate and eight wires in buffer A and one plate in C. The measured sequence was right-click A, approve collecting nine products and depositing four ingots, right-click A and approve the load. Both versions took four actions including two confirmations to acceptance. Each load spent 11,776 EU. No action savings.

**Scope.** The compact run loaded the preceding iteration's backed-up populated copy and included a power interruption costing 3,840 EU extra. Verified all 74 files on restore, six networks, 34 nodes, three stock targets, the preset and twelve quest records. The two reduced 71-mod clients used scripted supplies and EU. Each size passed 1278 RU/DE/EN font checks with both Unicode settings, long names and large numbers. Screenshots are RU only. The initial M1bd build failed because AssetTest did not supply the new format arguments. After adding both counters, Gradle 9.3.1 on JDK 25 passed Spotless, Checkstyle, 78 tests without skips and both JAR inspections. The later client change used the same server and packet logic. Logs contain 44 server errors and 918 per reduced client, including GT-ERR-01 on each client. No fatal or GTIE/BQ/GTNL errors in completed trials. [Owner acceptance](#qa-001b-owner-assessment-for-21-december-2026) remains open.
