# Forge integration prealpha.4
Initial integration only. Build configuration based on GTNH ExampleMod1.7.10's settings convention 2.0.20 and Gradle 9.3.1; GT5-Unofficial 5.09.54.265 and related libraries are pinned to the proposed 2.9.0 manifest. Actual dependency resolution is checked by CI. No automatic publishing.

Registers three items and a passive cable block. Sneak-right-click a supported GregTech machine as its owner with the configuration tool to view active/idle and stored EU. Missing/invalid readings remain unavailable. Uses existing vanilla textures temporarily. No survival recipes, real network cable transport, GT covers, power-consuming controller, terminal or BQ integration yet.

The core CI compiles only the pure domain. Forge CI attempts a real Gradle build, not an in-game smoke test. Do not put experimental artifacts into a production world.
