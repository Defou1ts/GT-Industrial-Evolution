# Forge integration prealpha.4
Initial integration only. Build configuration based on GTNH ExampleMod1.7.10's settings convention 2.0.20 and Gradle 9.3.1; The four direct dev dependencies match the [official 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) checked on 2026-12-13. These are GT5-Unofficial 5.09.54.265, GTNHLib 0.11.54, ModularUI2 2.3.94-1.7.10 and StructureLib 1.4.47. The Gradle runtime classpath can differ from the full pack. No automatic publishing.

Registers three items and a passive cable block. Sneak-right-click a supported GregTech machine as its owner with the configuration tool to view active/idle and stored EU. Missing/invalid readings remain unavailable. Uses existing vanilla textures temporarily. No survival recipes, real network cable transport, GT covers, terminal or BQ integration yet.

The core CI compiles only the pure domain. Forge CI attempts a real Gradle build, not an in-game smoke test. Do not put experimental artifacts into a production world.

## NET-002a

[GT5-Unofficial 5.09.54.265](https://github.com/GTNewHorizons/GT5-Unofficial/tree/bb00f3f1023e20d3cce84cf09abb442d22a3a5a5/src/main/java/gregtech) registers an MTE through the ID constructor of `CommonMetaTileEntity` between GT preload and postload. Following `MTETieredMachineBlock` and `MTEMonsterRepellent`, GTIE registers one prototype during FML initialization after GregTech. Each placement gets a fresh instance. The GT base tile owns the owner UUID. The GT machine item uses metadata 29300, name `gtie.industrial_controller.mk1` and tier `VoltageIndex.MV`. The casing and screen use existing GT textures.

29300 is a GTIE save-format choice. It is outside GT reserved ranges and the pinned `MetaTileEntityIDs` enum. GT rejects an occupied slot. Never dynamically renumber a world on conflict. Recheck the full pack and add-ons before distribution. No claim of a global ID allocation.
