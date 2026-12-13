# Forge integration prealpha.4
Initial integration only. Build configuration based on GTNH ExampleMod1.7.10's settings convention 2.0.20 and Gradle 9.3.1. The four direct dev dependencies match the [official 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) checked on 2026-12-13. These are GT5-Unofficial 5.09.54.265, GTNHLib 0.11.54, ModularUI2 2.3.94-1.7.10 and StructureLib 1.4.47. The Gradle runtime classpath can differ from the full pack. No automatic publishing.

Registers four items, a non-ticking data cable tile and the MK I controller. Sneak-right-click a supported GregTech machine as its owner with the configuration tool to view active/idle and stored EU. Missing/invalid readings remain unavailable. Uses existing vanilla textures temporarily. The tool also edits owner-scoped cable connections. Survival recipes, terminal and BQ integration are pending.

Core CI compiles the pure domain. Forge CI checks formatting, tests and packages the mod. Run the dedicated [smoke test](qa.md) separately. Do not put experimental artifacts into a production world.

## NET-002a

[GT5-Unofficial 5.09.54.265](https://github.com/GTNewHorizons/GT5-Unofficial/tree/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech) registers an MTE through the ID constructor of `CommonMetaTileEntity` between GT preload and postload. Following `MTETieredMachineBlock` and `MTEMonsterRepellent`, GTIE registers one prototype during FML initialization after GregTech. Each placement gets a fresh instance. The GT base tile owns the owner UUID. The GT machine item uses metadata 29300, name `gtie.industrial_controller.mk1` and tier `VoltageIndex.MV`. The casing and screen use existing GT textures.

29300 is a GTIE save-format choice. It is outside GT reserved ranges and the pinned `MetaTileEntityIDs` enum. GT rejects an occupied slot. Never dynamically renumber a world on conflict. Recheck the full pack and add-ons before distribution. No claim of a global ID allocation.

## NET-002b

The MK I accepts one MV packet per tick (up to 128 V, any face) and has no EU output. GT5's `BaseMetaTileEntity.injectEnergyUnits` may accept a packet larger than the remaining space. The MK I advertises zero available amps above 8064 EU to leave room for a whole MV packet. This also defers smaller packets near capacity. The base tile remains the only store and serializes `mStoredEnergy`. GTIE adds no alternate charging path.

Each enabled server tick costs 16 EU even before sensors are attached. The controller uses `IndustrialNetwork.consumePowerTick`, checks GT's non-forced debit and verifies the actual remainder. A shortfall leaves the balance untouched. The final 16 EU pay for one active tick. Disable, missing or mismatched owner, invalid energy, or unload stops the network. Power is never inferred from the saved GT active bit.

The root controller UUID is the network ID for this single-controller MVP. `gtieController` stores version 1 and the two UUID halves. A placement without this tag gets an ID on the first eligible server tick. An unrecognized or malformed tag is preserved and blocks operation. See DATA-001a for the save-wide checks.

## NET-003a

The block keeps its existing registration and translation keys. Forge 1.7.10 build 10.13.4.1614 calls `Block.createTileEntity` for a block with `hasTileEntity(metadata)`. The tile ID is `gtie:data_cable`. Only a server-side player placement via `onBlockPlacedBy` sets the owner and a fresh node UUID. The v1 `gtieCable` compound stores the two UUIDs and a six-bit port mask in DOWN, UP, NORTH, SOUTH, WEST, EAST order. New placements allow all six faces. A malformed or future payload stays inert and is preserved. Old passive blocks without owner data remain unclaimed. Use new placements in a disposable world until migration is tested.

`MTEIndustrialController.bindCable` is an internal server operation. The live cable and actor must share the controller owner. Each new binding requires a free position and UUID in the save, the same dimension, space within the cable cap and an adjacent reachable controller or cable with matching opposite ports. Placement alone creates no connection. Breaking the middle cable splits the graph. A replacement needs an explicit binding. Connectivity describes physical reachability and is independent of EU availability.

The pinned `World.blockExists` checks `ChunkProviderServer.chunkExists` before block or tile access. Placement marks the current chunk via `markTileEntityChunkModified`, avoiding the neighbor reads of `TileEntity.markDirty`. No cable update loop or world scan runs. Invalidation, tile reload and chunk unload detach the live link. The registry keeps declarations across unload.

## NET-003b

Right-click an owned MK I to select it, then right-click cables outwards from the controller. Sneak-right-click a cable to unbind it from this network. Sneak-right-click a supported GT machine for owner-only diagnostics. Selection belongs to the player on the logical server. The tool writes no credentials or target coordinates into item NBT. Reselect the controller after replacement or loss of the selection.

In Forge 10.13.4.1614, `ItemInWorldManager.activateBlockOrUseItem` posts `PlayerInteractEvent` and calls `onItemUseFirst` before checking `useItem` and `useBlock`. The tool observes the event and checks its final result, actor, world, position and side inside the item callback. The client returns false to allow `PlayerControllerMP` to send the normal interaction packet. `NetHandlerPlayServer` can replace the held stack with a copy. The server checks the equipped tool, range to the clicked block (up to eight blocks), loaded dimension, current controller instance, owner and both edit permissions. A selected controller can stay behind as the owner extends the line. Each clicked cable must still be within reach. The tool overrides the 1.7.10 default of `Item.canItemEditBlocks()` to avoid bypassing a player's disabled `allowEdit`. Actions share a four-tick cooldown. Test third-party claim integrations separately.

An MK I grants at most 32 conductor expansions per world tick. Queries and edits share that allowance. A rebuild resumes from its frontier, and another topology change invalidates the frontier, reachability and readings. Until a traversal finishes, loaded sensors return WAITING without an old reading, polling is suppressed and new bindings wait for a retry. Controller and cable unload revoke live connectivity. A chunk reload preserves node identity and requires explicit rebind until DATA-001b. The budget is per controller. Global telemetry scheduling belongs to NET-004b.

## NET-004a

The LV Monitoring Cover uses the existing quest target `gtie:monitoring_cover`. The clock item icon and the GT activity detector overlay are temporary references to existing assets. No textures are bundled. Sneak-right-click a free face of an owned GT machine. The server checks the actual Forge click and edit rights through the same superclass as the Configuration Tool. The client sends the normal interaction packet and leaves placement to the server.

GT5-Unofficial 5.09.54.265 selects the effective side in `BaseMetaTileEntity.onRightclick`. The GTIE `CoverPlacer` predicate requires a free machine face. GT checks the host's placement rules, attaches one cover, handles stack consumption and returns the item on removal. The passive cover allows the same energy, item, fluid and redstone traffic as an uncovered face. Host restrictions still apply. No redstone output, extra tick loop, GUI or client telemetry is added.

GT owns the face, current machine owner and cover serialization. Server placement assigns a random node UUID. Cover data v1 stores only version and UUID halves. Unsupported or malformed data stays inert and round-trips without generating a new identity. GT cover copy/paste is disabled. A replacement gets a new UUID. The owner-scoped `GtTelemetryAdapter` checks the dimension, loaded block, live tile and MTE, current owner, face and UUID before returning an immutable active/idle and EU reading. Bare machines still support the hand diagnostic only. The registry also verifies identity for network membership.

## NET-004b

Use a loaded MK I and an owned GT machine. Select the MK I with the Configuration Tool, bind cables outwards, and put a Monitoring Cover on the face against the last cable. Aim at the edge of a visible machine face toward that cable and right-click with the tool. Sneak-right-click that edge to unbind. GT5-Unofficial 5.09.54.265 `GTUtility.determineWrenchingSide` maps corners to the opposite face. Sneak-right-click the center for the existing hand diagnostic. A controller remains a root. Sensors on different faces of one machine are independent endpoints and never forward a signal.

The logical server uses one queue across dimensions. Forge 1.7.10 posts `TickEvent.ServerTickEvent` on the FML bus before and after the world ticks. During the tick, powered MK Is submit at most one request per network. At END, unserved networks keep their place and must renew their request on the next tick. A served network rejoins at the back. Each network examines at most two slots per tick and the server spends at most 64 slots, including disconnected or failing sensors and expired entries. Controller stop cancels outstanding work. Server stop clears the queue.

A sample expires after 100 server ticks. STALE retains the original sample time and hides its value. ERROR denotes an adapter exception. UNAVAILABLE denotes an unsupported reading. Power loss, path edits and controller invalidation clear cached readings. GT cover removal, destruction or unload detaches the live binding. Sampling and snapshot access recheck the actual host, owner, face and installed UUID so a missed callback cannot expose a replacement. Rebind after reload. The Configuration Tool still reads a local diagnostic. A network terminal is pending.

## DATA-001a

Forge 10.13.4.1614 shares `World.mapStorage` across dimensions for the save handler. `WorldServerMulti` reuses the primary world's storage. Use `World.loadItemData` and `setItemData` on the logical server. The save key is `gtie_networks`. Minecraft wraps the payload in the `data` compound in `data/gtie_networks.dat`. No additional file writer or chunk scan runs.

Schema 1 stores an integer `version` and a `networks` compound list. Each record stores long `ownerMost` and `ownerLeast` and an ordered `nodes` compound list starting with the MK I. Each node has long `idMost` and `idLeast`, a stable `kind` string and integer `dimension`, `x`, `y`, `z` and `faces`. The root UUID identifies the network. A block reserves its whole position. A sensor reserves a single face. The registry rejects a reused UUID anywhere in this save, including another dimension. It uses the same limits and occupancy checks for edits and decoding. Membership edits mark the save dirty. EU stays in GT. Live flags, queues, topology, tool selection and readings never enter this payload.

`MapStorage.loadData` constructs the object before opening the compressed file and may cache it even on a read error. Start locked. Initialize a new registry only on confirmed absence. Validate the complete file into a separate registry before exposing it. Invalid or future data disables registration and writes for the save. Do not delete the file to bypass this check. Stop the server and investigate a backup. Vanilla storage saves this file separately from chunks, so crash consistency across the two is still unverified.

A saved MK I only activates at its declared position for its owner. A cold or conflicting saved identity accepts no EU until verified. A root unload clears live state for every member. A cable or cover unload clears that endpoint and invalidates reachability. Explicitly rebind from the controller outwards after reload. Existing declarations must match the owner, UUID, kind, position and ports, and pass the live path checks. Unbinding or normal removal releases the matching reservation. Removing the root releases the network. Worlds without this registry have no prior declarations to restore. Keep legacy unowned cables inert. Automatic rejoin, migration and stale reservation recovery remain DATA-001b.
