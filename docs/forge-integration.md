# Forge integration prealpha.4
Initial integration only. Build configuration based on GTNH ExampleMod1.7.10's settings convention 2.0.20 and Gradle 9.3.1; The four direct dev dependencies match the [official 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) checked on 2026-12-13. These are GT5-Unofficial 5.09.54.265, GTNHLib 0.11.54, ModularUI2 2.3.94-1.7.10 and StructureLib 1.4.47. The Gradle runtime classpath can differ from the full pack. No automatic publishing.

Registers three items and a passive cable block. Sneak-right-click a supported GregTech machine as its owner with the configuration tool to view active/idle and stored EU. Missing/invalid readings remain unavailable. Uses existing vanilla textures temporarily. No survival recipes, real network cable transport, GT covers, power-consuming controller, terminal or BQ integration yet.

The core CI compiles only the pure domain. Forge CI attempts a real Gradle build, not an in-game smoke test. Do not put experimental artifacts into a production world.
