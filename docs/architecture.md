# Architecture
A modular monolith; dependency-free Java domain and application services with Forge, GregTech, AE2, BetterQuesting and NBT adapters. UI never changes domain state directly. Server thread owns world mutations. Persist UUIDs, schema version and validated bindings; no forced chunk loading, no global scans, bounded tick budgets. Transfer real items through buffers and reconcile crash recovery; do not assume transactions across different mods.

Provisional dependencies for GTNH 2.9.0: GT5-Unofficial 5.09.54.265, GTNHLib 0.11.54, ModularUI2 2.3.94-1.7.10, StructureLib 1.4.47, AE2 rv3-beta-1095-GTNH, BQ 3.8.92-GTNH. Verify resolution against official ExampleMod and the target modpack before integration. GTNL optional.
