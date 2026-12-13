# Forge integration prealpha.4
Initial integration only. Build configuration based on GTNH ExampleMod1.7.10's settings convention 2.0.20 and Gradle 9.3.1. The four direct dev dependencies match the [official 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) checked on 2026-12-13. These are GT5-Unofficial 5.09.54.265, GTNHLib 0.11.54, ModularUI2 2.3.94-1.7.10 and StructureLib 1.4.47. The Gradle runtime classpath can differ from the full pack. No automatic publishing.

Registers three items, a non-ticking data cable tile and the MK I controller. Sneak-right-click a supported GregTech machine as its owner with the configuration tool to view active/idle and stored EU. Missing/invalid readings remain unavailable. Uses existing vanilla textures temporarily. The cable topology API is internal. The player binding tool, survival recipes, GT covers, terminal and BQ integration are pending.

Core CI compiles the pure domain. Forge CI checks formatting, tests and packages the mod. Run the dedicated [smoke test](qa.md) separately. Do not put experimental artifacts into a production world.

## NET-002a

[GT5-Unofficial 5.09.54.265](https://github.com/GTNewHorizons/GT5-Unofficial/tree/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech) registers an MTE through the ID constructor of `CommonMetaTileEntity` between GT preload and postload. Following `MTETieredMachineBlock` and `MTEMonsterRepellent`, GTIE registers one prototype during FML initialization after GregTech. Each placement gets a fresh instance. The GT base tile owns the owner UUID. The GT machine item uses metadata 29300, name `gtie.industrial_controller.mk1` and tier `VoltageIndex.MV`. The casing and screen use existing GT textures.

29300 is a GTIE save-format choice. It is outside GT reserved ranges and the pinned `MetaTileEntityIDs` enum. GT rejects an occupied slot. Never dynamically renumber a world on conflict. Recheck the full pack and add-ons before distribution. No claim of a global ID allocation.

## NET-002b

The MK I accepts one MV packet per tick (up to 128 V, any face) and has no EU output. GT5's `BaseMetaTileEntity.injectEnergyUnits` may accept a packet larger than the remaining space. The MK I advertises zero available amps above 8064 EU to leave room for a whole MV packet. This also defers smaller packets near capacity. The base tile remains the only store and serializes `mStoredEnergy`. GTIE adds no alternate charging path.

Each enabled server tick costs 16 EU even before sensors are attached. The controller uses `IndustrialNetwork.consumePowerTick`, checks GT's non-forced debit and verifies the actual remainder. A shortfall leaves the balance untouched. The final 16 EU pay for one active tick. Disable, missing or mismatched owner, invalid energy, or unload stops the network. Power is never inferred from the saved GT active bit.

The root controller UUID is the network ID for this single-controller MVP. `gtieController` stores version 1 and the two UUID halves. A placement without this tag gets an ID on the first eligible server tick. An unrecognized or malformed tag is preserved and blocks operation. This covers the local controller only. Duplicate detection, registry persistence and migration across network nodes are pending DATA-001.

## NET-003a

The block keeps its existing registration and translation keys. Forge 1.7.10 build 10.13.4.1614 calls `Block.createTileEntity` for a block with `hasTileEntity(metadata)`. The tile ID is `gtie:data_cable`. Only a server-side player placement via `onBlockPlacedBy` sets the owner and a fresh node UUID. The v1 `gtieCable` compound stores the two UUIDs and a six-bit port mask in DOWN, UP, NORTH, SOUTH, WEST, EAST order. New placements allow all six faces. A malformed or future payload stays inert and is preserved. Old passive blocks without owner data remain unclaimed. Use new placements in a disposable world until migration is tested.

`MTEIndustrialController.bindCable` is an internal server operation. The live cable and actor must share the controller owner. Each explicit binding requires a free position and UUID in this graph, the same dimension, space within the cable cap and an adjacent reachable controller or cable with matching opposite ports. Placement alone creates no connection. Breaking the middle cable splits the graph. A replacement needs an explicit binding. Connectivity describes physical reachability and is independent of EU availability.

The pinned `World.blockExists` checks `ChunkProviderServer.chunkExists` before block or tile access. Placement marks the current chunk via `markTileEntityChunkModified`, avoiding the neighbor reads of `TileEntity.markDirty`. No cable update loop or world scan runs. Invalidation, tile reload and chunk unload detach the live link. Network membership is transient and requires rebind after reload. Tool authorization, bounded dirty traversal and unload handling continue in NET-003b. Durable membership, global collision checks and migration remain DATA-001.
