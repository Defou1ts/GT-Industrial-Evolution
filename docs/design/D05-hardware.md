# D05 · Starter hardware and balance fixtures

[Design](D05-industrial-robotics.md) · [Backlog](D05-backlog.md)

Two IV chassis and five priority tools are product choices. Names, values, prices and counts below are candidates for developer tests. A working robot contains exactly one chassis, removable processor, battery and tool. Store charge and wear on the actual parts. No second payload when moving the robot to an item. Allow normal pickup only while empty, idle and unleased at an authorized dock.

| IV candidate | Wheeled | Flying |
|---|---|---|
| Generic item slots with gripper | 4 | 2 |
| Base movement | 1 block/s | 2 blocks/s |
| Base energy per block | 1,000 EU | 2,500 EU |
| Added cost per occupied cargo slot per block | 100 EU | 250 EU |
| Powered waiting | 0 EU/t parked | 40 EU/t hovering |
| Candidate battery | 4,000,000 EU | 4,000,000 EU |
| Launch area | Floor with clearance | Clear launch and landing volume |
| Candidate operating radius from home | 32 blocks | 32 blocks |

Use game ticks and actual traversed distance. Count ascent in flight distance. Initial path steps are orthogonal. Reject jobs outside authorized radius even if their Euclidean shortcut looks affordable through walls. Recheck return budget per step. The same service mission fits both chassis. Flight pays for vertical access and faster travel. Compare equal work over a level aisle and a split-level floor. Tune energy from measured trips and charging waits.

### Tool contracts

| Key | Capability | Hard boundary |
|---|---|---|
| RT01 service head | One dedicated exchange cradle for one compatible spare or returned part. Candidate 8,000 EU per successful exchange. | No separate gripper needed. One-for-one swap requires a reserved return destination. |
| RT02 gripper | Carry actual item stacks up to chassis slot and item limits. | Preserve metadata, job ownership and exact counts. No independent ME extraction. |
| RT03 sealed carrier | Carry one approved sealed container as an intact item. | Preserve fluid identity, fill level and container. No conversion to a free fluid network. |
| RT04 installation head | Carry a prepaid placement kit for an approved D06 step. | Disabled for world writes until D06 permissions, placement and receipt contract exists. |
| RT05 scanner | Read permitted condition and compare known blocks with a blueprint manifest. | No mutations or inventory disclosure. Full blueprint comparison needs D06. |

### Proposed construction anchors

Start from existing GT machines and D01–D04 components. Each row yields one assembly. Validate exact donor items, tier availability, stack limits, recipe slots, selectors, recipe EU, duration and unique NEI display before enabling. Split intermediate components if needed. No registration IDs reserved here.

| Assembly | Candidate ingredients | Purpose |
|---|---|---|
| IV wheel chassis | 1 IV frame, 2 IV motors, 4 wheel assemblies, 2 structural plates | Heavy floor transport |
| IV flight chassis | 1 IV frame, 4 IV motors, 4 rotor assemblies, 2 light structural plates, 1 IV sensor | Vertical access |
| Wheel / rotor assembly | Wheel uses 1 shaft and 2 rubber rings. Rotor uses 1 shaft and 4 matched blades. | Separate material cost |
| Processor | 1 IV board, 2 IV circuits, 1 data transceiver | Ability and compatible graph profile |
| Battery pack | 1 verified empty rechargeable donor, 1 IV power coupler, 2 plates | Capacity bounded by donor and profile. Never craft stored EU. |
| Service head | 1 D02 actuator, 1 IV sensor, 1 calibrated exchange fixture | Equivalent part swap |
| Gripper | 2 pistons, 1 actuator, 2 structural fingers | Item custody |
| Sealed carrier | 1 gripper, 1 containment shell, 2 seals | Container restraint |
| Installation head | 1 actuator, 1 placement fixture, 1 IV emitter | Approved construction |
| Scanner | 1 IV sensor, 1 lens, 1 transceiver | Read-only survey |
| Charging dock | 1 IV hull, 1 IV power coupler, 1 IV board, 2 rated cables | One physical berth, real metered charge and home identity |
| Fleet console upgrade | 1 D04 console component, 1 IV board, 2 transceivers | Fleet views and dispatch configuration |

New fixture, finger, seal and shell intermediates require explicit obtainable recipes or reviewed existing equivalents. No circular dependency on robot production. The first dock shares a real D03 depot port. No separate new fleet megastructure is needed for one robot. Later charging banks, production facilities and wireless power require independent cost and progression review.

Initial test of IPU integration uses 16 IPU per dispatch planning pass under D04, charged once per actual pass. Preserve pending state on partial service. No extra IPU charge just for drawing a visual actor. Recalculate if routes change. Set hard bounds on return-path work independent of app budgets. Later wear profiles must use recorded actual active work. Do not infer robot part lifetimes from D03 factory wear values without balancing.
