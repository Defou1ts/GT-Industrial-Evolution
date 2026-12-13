# Forge integration prealpha.4
Initial integration only. Build configuration based on GTNH ExampleMod1.7.10's settings convention 2.0.20 and Gradle 9.3.1. The four direct dev dependencies match the [official 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) checked on 2026-12-13. These are GT5-Unofficial 5.09.54.265, GTNHLib 0.11.54, ModularUI2 2.3.94-1.7.10 and StructureLib 1.4.47. The Gradle runtime classpath can differ from the full pack. No automatic publishing.

Registers three items and a passive cable block. Sneak-right-click a supported GregTech machine as its owner with the configuration tool to view active/idle and stored EU. Missing/invalid readings remain unavailable. Uses existing vanilla textures temporarily. No survival recipes, real network cable transport, GT covers, terminal or BQ integration yet.

Core CI compiles the pure domain. Forge CI checks formatting, tests and packages the mod. Run the dedicated [smoke test](qa.md) separately. Do not put experimental artifacts into a production world.

## NET-002a

[GT5-Unofficial 5.09.54.265](https://github.com/GTNewHorizons/GT5-Unofficial/tree/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech) registers an MTE through the ID constructor of `CommonMetaTileEntity` between GT preload and postload. Following `MTETieredMachineBlock` and `MTEMonsterRepellent`, GTIE registers one prototype during FML initialization after GregTech. Each placement gets a fresh instance. The GT base tile owns the owner UUID. The GT machine item uses metadata 29300, name `gtie.industrial_controller.mk1` and tier `VoltageIndex.MV`. The casing and screen use existing GT textures.

29300 is a GTIE save-format choice. It is outside GT reserved ranges and the pinned `MetaTileEntityIDs` enum. GT rejects an occupied slot. Never dynamically renumber a world on conflict. Recheck the full pack and add-ons before distribution. No claim of a global ID allocation.

## NET-002b

The MK I accepts one MV packet per tick (up to 128 V, any face) and has no EU output. GT5's `BaseMetaTileEntity.injectEnergyUnits` may accept a packet larger than the remaining space. The MK I advertises zero available amps above 8064 EU to leave room for a whole MV packet. This also defers smaller packets near capacity. The base tile remains the only store and serializes `mStoredEnergy`. GTIE adds no alternate charging path.

Each enabled server tick costs 16 EU even before sensors are attached. The controller uses `IndustrialNetwork.consumePowerTick`, checks GT's non-forced debit and verifies the actual remainder. A shortfall leaves the balance untouched. The final 16 EU pay for one active tick. Disable, missing or mismatched owner, invalid energy, or unload stops the network. Power is never inferred from the saved GT active bit.

The root controller UUID is the network ID for this single-controller MVP. `gtieController` stores version 1 and the two UUID halves. A placement without this tag gets an ID on the first eligible server tick. An unrecognized or malformed tag is preserved and blocks operation. This covers the local controller only. Duplicate detection, registry persistence and migration across network nodes are pending DATA-001.
