# Forge integration prealpha.4
Initial integration only. Build configuration based on GTNH ExampleMod1.7.10's settings convention 2.0.20 and Gradle 9.3.1. The four direct dev dependencies match the [official 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) checked on 2026-12-13. These are GT5-Unofficial 5.09.54.265, GTNHLib 0.11.54, ModularUI2 2.3.94-1.7.10 and StructureLib 1.4.47. The Gradle runtime classpath can differ from the full pack. No automatic publishing.

Registers four items, non-ticking data cable and terminal tiles and the MK I controller. Sneak-right-click a supported GregTech machine as its owner with the configuration tool to view active/idle and stored EU. Missing/invalid readings remain unavailable. See [CONTENT-001b](#content-001b) for sprite sources. The tool also edits owner-scoped cable connections. See CONTENT-001a for the Assembler recipes. The [optional BQ tasks](questbook.md#quest-001a) use a confirmed MK I debit, a fresh cable-connected sensor reading, a recipe observed in the owner’s terminal, an observed cable repair and eight machines reporting simultaneously. The mod never installs quests into a world automatically.

Core CI compiles the pure domain. Forge CI checks formatting, tests and packages the mod. Run the dedicated [smoke test](qa.md) separately. Do not put experimental artifacts into a production world.

## NET-002a

[GT5-Unofficial 5.09.54.265](https://github.com/GTNewHorizons/GT5-Unofficial/tree/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech) registers an MTE through the ID constructor of `CommonMetaTileEntity` between GT preload and postload. Following `MTETieredMachineBlock` and `MTEMonsterRepellent`, GTIE registers one prototype during FML initialization after GregTech. Each placement gets a fresh instance. The GT base tile owns the owner UUID. The GT machine item uses metadata 29300, name `gtie.industrial_controller.mk1` and tier `VoltageIndex.MV`. The casing uses GT’s paintable MV surface. GTIE supplies its own front panel.

29300 is a GTIE save-format choice. It is outside GT reserved ranges and the pinned `MetaTileEntityIDs` enum. GT rejects an occupied slot. Never dynamically renumber a world on conflict. Recheck the full pack and add-ons before distribution. No claim of a global ID allocation.

## NET-002b

The MK I accepts one MV packet per tick (up to 128 V, any face) and has no EU output. GT5's `BaseMetaTileEntity.injectEnergyUnits` may accept a packet larger than the remaining space. The MK I advertises zero available amps above 8064 EU to leave room for a whole MV packet. This also defers smaller packets near capacity. The base tile remains the only store and serializes `mStoredEnergy`. GTIE adds no alternate charging path.

Each enabled server tick costs 16 EU even before sensors are attached. The controller uses `IndustrialNetwork.consumePowerTick`, checks GT's non-forced debit and verifies the actual remainder. A shortfall leaves the balance untouched. The final 16 EU pay for one active tick. Disable, missing or mismatched owner, invalid energy, or unload stops the network. Power is never inferred from the saved GT active bit.

The [physical power test](qa.md#physical-mv-power) accounts for three losses upstream of the controller in GT5 5.09.54.265. `MTEBasicBatteryBuffer` discharges below one third of its capacity. At MV, `GTModHandler.dischargeElectricItem` requests 134 EU from the cell to store 132 EU (`V[2] + B[2]`). `BaseMetaTileEntity.handleEUOutput` charges 130 EU for a successful 128 V packet above the buffer's 2048 EU reserve. `LoaderMetaPipeEntities` sets the loss of 1x insulated copper to 2 EU per metre. `PowerNodePath` and `PowerNodes` apply that loss, leaving 126 EU at the MK I one block of cable away. These values describe the test circuit only. GTIE does not deduct them again.

The root controller UUID is the network ID for this single-controller MVP. `gtieController` stores version 1 and the two UUID halves. A placement without this tag gets an ID on the first eligible server tick. An unrecognized or malformed tag is preserved and blocks operation. See DATA-001a for the save-wide checks.

## NET-003a

The block keeps its existing registration and translation keys. Forge 1.7.10 build 10.13.4.1614 calls `Block.createTileEntity` for a block with `hasTileEntity(metadata)`. The tile ID is `gtie:data_cable`. Only a server-side player placement via `onBlockPlacedBy` sets the owner and a fresh node UUID. The v1 `gtieCable` compound stores the two UUIDs and a six-bit port mask in DOWN, UP, NORTH, SOUTH, WEST, EAST order. New placements allow all six faces. A malformed or future payload stays inert and is preserved. Old passive blocks without owner data remain unclaimed. Use new placements in a disposable world until migration is tested.

`MTEIndustrialController.bindCable` is an internal server operation. The live cable and actor must share the controller owner. Each new binding requires a free position and UUID in the save, the same dimension, space within the cable cap and an adjacent reachable controller or cable with matching opposite ports. Placement alone creates no connection. Breaking the middle cable splits the graph. A replacement needs an explicit binding. Connectivity describes physical reachability and is independent of EU availability.

The pinned `World.blockExists` checks `ChunkProviderServer.chunkExists` before block or tile access. Placement marks the current chunk via `markTileEntityChunkModified`, avoiding the neighbor reads of `TileEntity.markDirty`. No cable update loop or world scan runs. Invalidation, tile reload and chunk unload detach the live link. The registry keeps declarations across unload.

## NET-003b

Right-click an owned MK I to select it, then right-click cables outwards from the controller. Sneak-right-click a cable to unbind it from this network. Sneak-right-click a supported GT machine for owner-only diagnostics. Selection belongs to the player on the logical server. The tool writes no credentials or target coordinates into item NBT. Reselect the controller after replacement or loss of the selection.

In Forge 10.13.4.1614, `ItemInWorldManager.activateBlockOrUseItem` posts `PlayerInteractEvent` and calls `onItemUseFirst` before checking `useItem` and `useBlock`. The tool observes the event and checks its final result, actor, world, position and side inside the item callback. The client returns false to allow `PlayerControllerMP` to send the normal interaction packet. `NetHandlerPlayServer` can replace the held stack with a copy. The server checks the equipped tool, range to the clicked block (up to eight blocks), loaded dimension, current controller instance, owner and both edit permissions. A selected controller can stay behind as the owner extends the line. Each clicked cable must still be within reach. The tool overrides the 1.7.10 default of `Item.canItemEditBlocks()` to avoid bypassing a player's disabled `allowEdit`. Actions share a four-tick cooldown. Test third-party claim integrations separately.

An MK I grants at most 32 conductor expansions per world tick. Queries and edits share that allowance. A rebuild resumes from its frontier, and another topology change invalidates the frontier, reachability and readings. Until a traversal finishes, loaded sensors return WAITING without an old reading, polling is suppressed and new bindings wait for a retry. Controller and cable unload revoke live connectivity. A chunk reload preserves node identity. See DATA-001b for verification. The budget is per controller. Global telemetry scheduling belongs to NET-004b.

The [crafted kit check](qa.md#deploying-a-crafted-kit) exercises the same Forge entry point for placement and tool clicks. GT5-Unofficial 5.09.54.265 `ItemMachines.placeBlockAt` reads the MTE ID from the stack and assigns the placing player's UUID. The monitoring item uses the south edge of the top face to reach the side behind the cable via `GTUtility.determineWrenchingSide`. The owner and visitor pass the same tool between them. The terminal and sensor must both deny the visitor.

## NET-004a

The LV Monitoring Cover uses the existing quest target `gtie:monitoring_cover`. The inventory item and installed cover use separate GTIE sprites. Sneak-right-click a free face of an owned GT machine. The server checks the actual Forge click and edit rights through the same superclass as the Configuration Tool. The client sends the normal interaction packet and leaves placement to the server.

GT5-Unofficial 5.09.54.265 selects the effective side in `BaseMetaTileEntity.onRightclick`. The GTIE `CoverPlacer` predicate requires a free machine face. GT checks the host's placement rules, attaches one cover, handles stack consumption and returns the item on removal. The passive cover allows the same energy, item, fluid and redstone traffic as an uncovered face. Host restrictions still apply. No redstone output, extra tick loop, GUI or client telemetry is added.

GT owns the face, current machine owner and cover serialization. Server placement assigns a random node UUID. Cover data v1 stores only version and UUID halves. Unsupported or malformed data stays inert and round-trips without generating a new identity. GT cover copy/paste is disabled. A replacement gets a new UUID. The owner-scoped `GtTelemetryAdapter` checks the dimension, loaded block, live tile and MTE, current owner, face and UUID before returning an immutable active/idle and EU reading. Bare machines still support the hand diagnostic only. The registry also verifies identity for network membership.

## NET-004b

Use a loaded MK I and an owned GT machine. Select the MK I with the Configuration Tool, bind cables outwards, and put a Monitoring Cover on the face against the last cable. Aim at the edge of a visible machine face toward that cable and right-click with the tool. Sneak-right-click that edge to unbind. GT5-Unofficial 5.09.54.265 `GTUtility.determineWrenchingSide` maps corners to the opposite face. Sneak-right-click the center for the existing hand diagnostic. A controller remains a root. Sensors on different faces of one machine are independent endpoints and never forward a signal.

The logical server uses one queue across dimensions. Forge 1.7.10 posts `TickEvent.ServerTickEvent` on the FML bus before and after the world ticks. During the tick, powered MK Is submit at most one request per network. At END, unserved networks keep their place and must renew their request on the next tick. A served network rejoins at the back. Each network examines at most two slots per tick and the server spends at most 64 slots, including disconnected or failing sensors and expired entries. Controller stop cancels outstanding work. Server stop clears the queue.

A sample expires after 100 server ticks. STALE retains the original sample time and hides its value. ERROR denotes an adapter exception. UNAVAILABLE denotes an unsupported reading. Power loss, path edits and controller invalidation clear cached readings. GT cover removal, destruction or unload detaches the live binding. Sampling and snapshot access recheck the actual host, owner, face and installed UUID so a missed callback cannot expose a replacement. The Configuration Tool still reads a local diagnostic.

## DATA-001a

Forge 10.13.4.1614 shares `World.mapStorage` across dimensions for the save handler. `WorldServerMulti` reuses the primary world's storage. Use `World.loadItemData` and `setItemData` on the logical server. The save key is `gtie_networks`. Minecraft wraps the payload in the `data` compound in `data/gtie_networks.dat`. No additional file writer or chunk scan runs.

Schema 1 stores an integer `version` and a `networks` compound list. Each record stores long `ownerMost` and `ownerLeast` and an ordered `nodes` compound list starting with the MK I. Each node has long `idMost` and `idLeast`, a stable `kind` string and integer `dimension`, `x`, `y`, `z` and `faces`. The root UUID identifies the network. A block reserves its whole position. A sensor reserves a single face. The registry rejects a reused UUID anywhere in this save, including another dimension. It uses the same limits and occupancy checks for edits and decoding. Membership edits mark the save dirty. EU stays in GT. Live flags, queues, topology, tool selection and readings never enter this payload.

`MapStorage.loadData` constructs the object before opening the compressed file and may cache it even on a read error. Start locked. Initialize a new registry only on confirmed absence. Validate the complete file into a separate registry before exposing it. Invalid or future data disables registration and writes for the save. Do not delete the file to bypass this check. Stop the server and investigate a backup. Vanilla storage saves this file separately from chunks, so crash consistency across the two is still unverified.

A saved MK I only activates at its declared position for its owner. A cold or conflicting saved identity accepts no EU until verified. A root unload clears live state for every member. A cable or cover unload clears that endpoint and invalidates reachability. Existing declarations must match the owner, UUID, kind, position and ports, and pass the live path checks. Unbinding or normal removal releases the matching reservation. Removing the root releases the network. Worlds without this registry have no prior declarations to restore. Keep legacy unowned cables inert. See DATA-001b for restart and migration behavior.

## DATA-001b

The [deployed kit restart](qa.md#restarting-a-deployed-kit) checks rejoin while the MK I has no power. An adjacent GT5 MV 1x1 battery buffer retains 2122 EU. Its 2048 EU minimum leaves only 74 EU available. In GT5 5.09.54.265, `BaseMetaTileEntity.handleEUOutput` needs 130 EU for a 128 V packet. A single 134 EU lithium discharge adds 132 EU to the buffer, allowing one packet and leaving 2124 EU. Depending on tile order, the first 16 EU debit occurs on the delivery tick or the next one. The same open terminal must show two current readings four ticks apart and hide stored EU and capacity again when power runs out.

On restart, decode declarations offline. GT5-Unofficial 5.09.54.265 calls `IMetaTileEntity.onPostTick` from `BaseMetaTileEntity.doPostTick`. An enabled MK I submits pending members for end-of-tick verification. Forge 10.13.4.1614 queues chunk tile removals in `Chunk.onChunkUnload` and calls `TileEntity.onChunkUnload` during world processing. The GT unload path suspends the graph, while `BaseMetaTileEntity.invalidate` calls `onRemoval` before discarding the MTE. This lets even an inactive matching root release its declarations. A stale request must be renewed in the current server tick. Stop and removal cancel both queues.

Recovery checks up to eight declarations per network and 64 globally each tick across dimensions, independently of the two and 64 sensor polling budgets. These are provisional engineering limits. A failed lookup moves to the back with a ten-tick retry delay. Only offline declared cables, terminals and covers enter this queue. No chunk tickets, force loads or discovery scans. A lookup revalidates the controller tile at its registered position and the exact loaded endpoint, including ownership, UUID, face or port mask. Success changes only the live state. It never adds a member or rewrites the registry. A machine can return before the intervening cables. It stays disconnected until a complete reciprocal path exists. A reading requires power and a new sample.

No NBT version change. For a backed-up v1 test world from before the registry, an enabled MK I retains its UUID and registers only itself. Explicitly bind owned cables from the controller outwards and then bind the installed covers. Legacy unowned cable blocks remain inert. A missing registry cannot reconstruct intent. A malformed or unsupported registry stays locked. If chunks and registry diverge, conflicting identities remain reserved and offline pending investigation. No automatic deletion, reassignment or repair of interrupted saves.

## GUI-001a — Industrial Terminal MK I

The [Survival client check](qa.md#survival-client-placement) uses Minecraft 1.7.10 `KeyBinding.onTick` for the hotbar and Use keys. It sets the viewing angles and checks the ray trace before each use. Minecraft handles the click and held-stack cleanup. `PlayerControllerMP.onPlayerRightClick` synchronizes the selected slot and sends the normal `C08PacketPlayerBlockPlacement`. The integrated server checks each `PlayerInteractEvent` against the local owner's UUID, slot and target. The client must receive a page through the `telemetry` sync handler of the current ModularUI2 container.

The adjacent cable hides the macerator's north face. The client targets the top face at local X = 0.5 and Z = 0.125. In GT5-Unofficial 5.09.54.265 this selects NORTH through `GTUtility.determineWrenchingSide` even after packet quantization. `KeyBinding.setKeyBindState` drives Sneak for installation. The integrated server verifies the stance on both clicks, the installed face, consumption and binding. After the second opening the test checks the decoded row and reads the current ModularUI2 `TextWidget` keys for position, status and EU. This checks the text supplied for drawing. Pixel layout and clipping still require visual QA.

`SurvivalPowerSmoke` keeps the server container open while the client tracks the same window and nonce. In the idle control the server uses `injectEnergyUnits` once on the MV Macerator so its balance stays nonzero even when the network stops. The MK I receives power only from an adjacent GT buffer. The test checks the cell, buffer and controller balances every tick using the [GT5 losses](#net-002b) for direct contact. Five 128 EU packets fund 40 ticks. Each paid snapshot must match the current GT tile and scheduler tick. The client counts distinct decoded pages, since multiple frames can display one response. After depletion both fields must return to -1 and the EU label must go blank.

In the [recipe run](qa.md#running-the-macerator-in-the-open-terminal) the server precharges the macerator with 32 separate 128 EU inputs. The MK I gets its own 32 packets from the buffer. `SurvivalRecipeSmoke` inserts one block into the GT input slot and checks each processing tick against the pinned `MTEBasicMachine`. GT starts the recipe before its first energy debit, stays active on the final debit when it writes the output, then clears the active flag on the next tick. The test compares the output stack with the unified Nether Quartz dust and verifies that the remaining 960 EU disappear from the terminal when the controller stops.

The [filter run](qa.md#filtering-a-running-machine) finds enabled ModularUI2 buttons by their current `IKey` overlays. `SurvivalFilterSmoke` calls `ButtonWidget.onMousePressed` and `onMouseRelease`. The normal `Search.onUpdate` sends the selected query through `PageSync`. Several state changes in one tick must produce one acknowledged selection. Two separate decoded pages must show no matches while the machine runs. Reset must restore the live row on the next acknowledgement. The client checks the text of all 48 sensor cells while waiting for both replies.

`gtie:industrial_terminal` is a passive endpoint. The terminal and cable share placement, unload, removal and identity validation. Their NBT keys are distinct (`gtieTerminal` and `gtieCable`, both v1). The save registry already supports terminal declarations. The tool binds a maximum of four per MK I and never traverses a terminal. The four horizontal sides show a screen. The top and bottom show vents.

ModularUI2 2.3.94-1.7.10 uses `GuiManager` and `UIFactory` for both local activations and client opening requests. Only a server block interaction supplies an authorized opening. Wire data cannot select a target. Each server container checks the living player, world, owner, edit rights, distance to the block center, exact tile, membership, binding and connected MK I. Loss of access invalidates that opening. Registering an empty `PlayerSlotGroup` prevents the default 36 inventory slots. The panel has no machine actions. Client widgets live in `TerminalView`.

Only the player's current container sends a page, at most once every four server ticks. A navigation request contains an opening nonce, next sequence and page index (17 bytes). The callback buffers one bounded request for validation on the server tick. The response has an 18-byte header plus at most 16 rows of 30 bytes each (498 bytes before ModularUI framing). Rows carry coordinates, face, state and two signed 64-bit EU fields. The server revalidates loaded sensor identities and uses cached readings without extra telemetry polls. Only ACTIVE and IDLE carry numbers. Other states use two -1 sentinels and render blank EU. The nonce separates windows and the sequence rejects replay. Neither grants permission.

The [telemetry task](questbook.md#terminal-telemetry) checks the current `ModularContainer.getGuiData()` against the server opening. With its optional listener enabled, a bound poll reads `getProgress()` and `getMaxProgress()` for a `RecipeMapWorkable` with a non-null map. GT5 `MTEBasicMachine.onPostTick` clears both on output and can set progress to -100 on an energy stall. An unsupported progress read preserves ordinary EU telemetry. Per-opening observation retains at most 16 sensor references and sample ticks between sends. It adds no polls, packets or saved fields.

For [cable diagnosis](questbook.md#cable-diagnosis), `NetworkTile.invalidate` removes an exact registry match before detaching. `onChunkUnload` only detaches. Removing a reachable cable from a powered, fully traversed graph records at most 32 previously reachable sensors. The next completed traversal drops unaffected candidates. Only a verified DISCONNECTED row handed to ModularUI can mark the corresponding break as observed. The owner may leave the terminal for the repair. A later accepted cable reading for that sensor consumes the observation. The controller receives at most one recovery callback per poll. No second traversal, chunk lookup or packet is required.

For [eight machines](questbook.md#eight-machines), the paid cable callback also checks for at least eight sensors. A controller can have at most six direct neighbors, so eight distinct hosts always involve a cable. Only an unfinished, unlocked owner task triggers the position check. Scan up to 32 cached sensor snapshots, then verify identities in loaded chunks only if eight different positions qualify. Stop at the eighth verified host. The checks spend no additional telemetry slots and leave the poll cursor unchanged.

## GUI-001b — terminal search and diagnostics

The client uses ModularUI2 2.3.94-1.7.10 `TextFieldWidget` with a local value, a 32-character cap and a restricted pattern. No generic text sync handler or server widget is involved. `TerminalView` owns the widgets and dynamic status tooltips. `TerminalFeed` coalesces new edits, permits one outstanding request per window and spaces sends by at least 200 ms. Awaiting results for a new query hides the previous rows. After five seconds without a valid update the view hides readings until the same window resumes. This local timeout is separate from the server's STALE state for readings older than 100 ticks.

The original 17-byte navigation request and 498-byte response limit remain unchanged. A query uses the same nonce and next sequence followed by a negative length tag, a state selector (0 for all, otherwise ordinal + 1) and 0–32 ASCII bytes. The complete query is 18–50 bytes before framing. The tag prevents a truncated query being interpreted as navigation. The callback retains one message. The server tick rechecks authority and validates length, sequence, state and characters. The coordinate match is a literal substring of X Y Z with single spaces. Only digits, spaces and a minus sign are accepted.

A query change starts on page one. The server filters up to 32 declarations before pagination, skipping coordinate misses and checking the live identity of loaded matches before applying the state filter. An unfiltered page still checks at most 16. Both paths read cached samples, skip world access for offline sensors and send at most 16 rows. A shrinking result clamps navigation to its last page. Searches and filter choices are per opening. No registry, NBT or machine settings change.

## CONTENT-001a

All seven recipes use the existing GT Assembler. Each row is one batch at its native tier. No fluid is required. Leave the circuit selector empty unless indicated.

| Output | Consumable inputs | Selector | EU/t | Ticks | EU per batch |
| --- | --- | --- | ---: | ---: | ---: |
| 2 Data Transceivers | 1 LV circuit, 4 fine copper wires, 1 steel plate | — | 30 | 100 | 3000 |
| 8 Data Cables | 4 bare 1x copper wires, 2 rubber plates, 1 transceiver | — | 30 | 80 | 2400 |
| 1 Monitoring Cover | 1 LV sensor, 1 transceiver, 2 steel plates | 11 | 30 | 120 | 3600 |
| 1 Configuration Tool | 1 LV circuit, 1 LV sensor, 1 transceiver, 2 steel plates | 12 | 30 | 160 | 4800 |
| 1 Control Processor | 2 MV circuits, 2 aluminium plates, 4 fine copper wires | — | 120 | 200 | 24000 |
| 1 Industrial Controller MK I | 1 MV hull, 2 processors, 2 transceivers, 1 MV sensor, 2 insulated 1x copper cables | — | 120 | 400 | 48000 |
| 1 Industrial Terminal MK I | 1 MV hull, 1 processor, 2 transceivers, 2 glass plates | — | 120 | 200 | 24000 |

The cover consumes a subset of the tool ingredients. GT accepts extra items in the input slots. To avoid ambiguous matches, select 11 or 12 in the machine's configuration slot. These are zero-count GT integrated circuits. The tool still consumes its separate LV circuit. The selector settings are a technical default. On the development classpath, setting 1 also matched three unrelated 7 EU/t recipes with null outputs. Keep the unique-match check in the dedicated test. Ingredient quantities, EU/t and times follow GDD section 16.

`NetworkRecipes` registers during FML post-initialization after GregTech. The pinned GT5 sources above define the Assembler in `RecipeMaps.assemblerRecipes`, with six LV and nine MV input slots in `LoaderMetaTileEntities`. `MaterialsInit` names the LV and MV circuit materials Basic and Good. The adapter follows GT's `AssemblerRecipes` with `GTOreDictUnificator`, `ItemList`, `TierEU.RECIPE_LV` and `TierEU.RECIPE_MV`. `GTUtility.getIntegratedCircuit` supplies selectors. A missing ingredient or rejected recipe aborts registration. No original recipe, registry ID or save schema changes. The controller output remains GT's machine stack with metadata 29300.

The [network kit](qa.md#network-kit) uses the inventory API of GT5 5.09.54.265. `MTEBasicMachine.onPostTick` can finish a batch and start the next on the same tick. The test checks the accumulated output against elapsed processing ticks and the actual EU debit. It moves intermediates via `BaseMetaTileEntity.decrStackSize`, which delegates to `CommonMetaTileEntity` to split a stack or clear the exhausted slot. The returned stack goes to the next machine's input. `MetaTileEntity.setInventorySlotContents` stores the selected circuit at count zero. GT serializes the real inventory in `CommonBaseMetaTileEntity` and the EU store in `BaseMetaTileEntity`. The test's balance record lives only in the disposable world.

## CONTENT-001b

### Artwork provenance

Codex authored all ten [GTIE sprites](../src/main/resources/assets/gtie/textures/) for this project on 2026-12-14. Each was drawn from scratch as a 16×16 character grid with a custom steel, copper and cyan palette. A local Java ImageIO writer mapped each character to one RGBA pixel. The lossless PNGs are the editable assets. No external artwork, tracing, model files or third-party textures were imported. No separate license is assigned here.

| Path relative to `assets/gtie/textures/` | Use |
| --- | --- |
| `items/data_transceiver.png` | Opposing signal arrows and contacts |
| `items/control_processor.png` | Socketed chip with an exposed die |
| `items/configuration_tool.png` | Two-prong probe with a copper grip |
| `items/monitoring_cover.png` | Sensor lens in inventory |
| `blocks/data_cable.png` | Shielded data port on all six faces |
| `blocks/industrial_terminal.png`, `blocks/terminal_vent.png` | Screen on sides and vent on top and bottom |
| `blocks/gtie/monitoring_cover.png` | Installed sensor on the host face |
| `blocks/gtie/controller.png`, `blocks/gtie/controller_active.png` | Dim and lit front panels over the GT MV casing |

Forge handles the item and block atlases. Only client methods register and select the terminal vent. GT5-Unofficial 5.09.54.265 exposes `Textures.BlockIcons.custom(domain, path)`. Its `GTCustomBlockIconContainer.create` caches by path alone, so keep the extra `gtie/` prefix on the three GT icons. Register them at initialization before atlas stitching. The controller selects its panel from GT's existing active flag. The paintable casing still comes from `MACHINE_CASINGS` at runtime. The cable and terminal motifs are static and convey no live readings. No added ticks, packets, facing metadata or save changes.
