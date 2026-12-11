# Game design v0.2
Approved direction: independent hardcore progression from Steam to UXV+, compact and distributed factories with distinct tradeoffs, free choice of storage architecture, energy + computing + logistics + equipment wear, new components and few materials, industrial-to-sci-fi art direction, autonomous expansion in endgame.

## Systems
- Industrial network: control and telemetry, never transports energy or items.
- Districts: logical groups, quotas, production goals and permissions. Shared AE2 has soft quotas; isolated buffers enable hard quotas.
- Modular multiblocks: independently powered processing sections with vanilla GT recipe maps and voltage gates. HV fabrication first; EV refinery and ore processing; IV manufacturing.
- Robotics: chassis, processors, actuators, batteries, tools; virtual simulation with travel time and power costs.
- Construction: parameterized blueprints, material estimates, loaded chunks, actual resource consumption, explicit allowed regions, no arbitrary NBT copying.
- Wear: deterministic degradation and safe shutdown, native GT maintenance remains intact. No random destruction.
- Planetary industry: paid, timed shipments with real cargo buffers, existing unlocked dimensions first.
- Autonomous expansion (UMV+): bounded deterministic planner using player-approved blueprints, resource caps and areas.
- Singularity: independent endgame, multi-district, multi-planet infrastructure and global coordination.

All numeric tuning remains provisional. The original GTNH progression remains playable without GTIE.
