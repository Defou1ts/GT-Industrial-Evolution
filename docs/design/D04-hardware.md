# D04 · Digital hardware and applications

[Design](D04-digital-industry.md) · [Tasks](D04-backlog.md)

Proposed catalog, not confirmed recipes. EV is the first integration target. Keep D01 terminals usable. Never gate existing AE2 behind GTIE. Tiers move later if actual ingredients require it. No duplicate native crafting CPU, fluid cell, pattern inventory or wireless transport.

| ID | Target | Device | Physical role | Candidate cost anchors |
|---|---|---|---|---|
| DH01 | EV | ME Gateway | One physical authorized ME link and GTIE endpoint. Offline until both networks valid | EV hull, actual compatible ME interface, 2 data transceivers, EV board |
| DH02 | EV | Industrial Server | Policy, application scheduling and a bounded planning queue | EV hull, 2 EV circuits, EV board, data storage component |
| DH03 | EV | Operator Console | Local SCADA and one verified server session | D01 MK II terminal, EV board, display |
| DH04 | EV | Pattern Station | One physical blank input, output holding slot and reviewed assignment batch | EV hull, compatible original pattern terminal component, EV board, conveyor |
| DH05 | EV | Reservation Port | ACL-controlled view of D02 finite item/fluid assemblies with lot locks | D02 buffer assembly, pump, conveyor, D01 sensor array |
| DH06 | IV | Computing Rack | Adds powered IPU capacity to one server | IV frame, 2 IV circuits, IV board, power coupler |
| DH07 | IV | Dispatch Controller | Coordinates eligible processing requests across plants | IV hull, 2 IV boards, D01 router, D02 control component |

Every listed component is a symbolic candidate. Resolve exact references, quantities, selectors, voltages and unique outputs before enabling. Use original production stations and actual tier ingredients. Missing or charged donors block conversion. Additive GTIE recipes only. The console is an enhanced local access point. A supported existing terminal can still show appropriate diagnostics. Pattern Station writes require actual blanks and a verified adapter. Reservation Port adds no virtual tank. Dispatch Controller supplies no physical lanes or cross-district permission.

Initial tuning fixture: an EV server supplies 64 IPU at 128 EU/t, an IV rack adds 256 IPU at 512 EU/t. No service from unpaid ticks. Use a 20-loaded-tick scheduling window with proportional contribution for paid ticks and no carry-over of unused IPU. Initial task costs 1 IPU for a summary refresh, 4 per candidate pattern validation, 16 for a quote, 32 for a dispatch planning pass, 64 for a district forecast. Permit work to accumulate paid steps across windows for larger tasks, never bank unused capacity. At 64 IPU a player may allocate 32 to dispatch, 16 to quotes and 16 to analytics. A 64-unit forecast then takes four fully served windows. Test overload and app reprioritization. Tune costs by measurement.

Power costs for gateway, console and other hardware require real adapter measurements and a separately displayed GTIE ledger. Never count the same ME network draw twice. The initial development fixture must disclose any unmodeled draw. Survival acceptance requires measured input and a published cost table.

Five dashboard panels link to Orders, Stock, District Flow, Utilities and Diagnostics. Pattern Studio and Compute Manager are separate tools. All mutations share one server-side authorization path. Reuse D01 claims, alarms and history, D02 operation identity and D03 heat/service state. Record exact API evidence and UI coverage per device in the implementation PR.
