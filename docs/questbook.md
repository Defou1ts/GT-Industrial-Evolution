# The Industrial Journey
12 chapters, 62 draft quests, 186 localized entries (English, Russian, German). Full original catalog migrated to questbook/parts. Stable UUIDv5 keys preserve identity across localization and source split. Read questbook/README.md for regeneration and validation.

## QUEST-001a

The [GTNH 2.9.0 manifest](https://github.com/GTNewHorizons/DreamAssemblerXXL/blob/master/releases/manifests/2.9.0.json) pins [BetterQuesting 3.8.92-GTNH](https://github.com/GTNewHorizons/BetterQuesting/tree/17d5f92f74144594c2890babc051c52032b7ec40/src/main/java). The fork includes Standard Expansion. `TaskRetrieval` reads each required stack through `JsonHelper.JsonToItemStack` and `BigItemStack`. Use the full Forge registry name, integer Count and short Damage. The icon always shows one item. Objective counts come from the original quests. For example, the controller needs two processors, so the processor quest requires two one-item Assembler batches.

| Quest key | Registry name | Damage | Required |
| --- | --- | ---: | ---: |
| network.transceiver | gtie:data_transceiver | 0 | 2 |
| network.cable | gtie:data_cable | 0 | 8 |
| network.cover | gtie:monitoring_cover | 0 | 1 |
| network.tool | gtie:configuration_tool | 0 | 1 |
| network.processor | gtie:control_processor | 0 | 2 |
| network.controller | gregtech:gt.blockmachines | 29300 | 1 |
| network.terminal | gtie:industrial_terminal | 0 | 1 |

Each fragment uses signed 64-bit UUID halves for quests and prerequisites. `UuidConverter.encodeUuid` retains Base64 URL padding in filenames. `QuestTranslation` uses unpadded `betterquesting.quest.<uuid>.name` and `.desc` keys and falls back to the literal English property. Preserve the full catalog's `gtie.quest.*` keys separately.

The [dedicated check](qa.md#betterquesting-tasks) loads eight fragments into a separate in-memory database. The seven retrievals check possession without consuming items. They cannot establish crafting provenance.

### MK I power event

`network.power` retains UUID `fa12b7d3-71df-53de-9561-979929cf128b` and requires `network.controller`. Its only task is `gtie:controller_powered` in slot 0. The generator rejects changes to the target, count or prerequisite. The task title uses the GTIE language files. Keep the event tied to the actual server debit even when the MK I is already active.

With BetterQuesting and Standard Expansion loaded, GTIE registers the optional task through `ApiReference.TASK_REG` during post-init. The pinned registry requires `IFactoryData` despite its deprecation. The listener looks up the quest by UUID in `ApiReference.QUEST_DB` after a successful 16 EU tick. It checks the prerequisite for the current owner, rejects shared or repeatable power quests, and rechecks the live controller before marking that owner's task complete. Repeated ticks skip completed tasks. Manual Detect does nothing. A listener exception disables further calls until restart so the controller can continue serving the network.

BQ's `TaskBase` persists completion UUIDs and marks changes dirty. BQ handles the subsequent quest update. GTIE stores no extra progress in the tile or world registry. There are no rewards in these fragments. Test live progression, teams, restart and rewards separately under QUEST-001b.

The other 54 drafts stay out of BQ until their events have authoritative evidence. There is no live quest line or automatic install. Never use `QuestCommandDefaults.load` to merge fragments into an existing pack. It clears the current quest database.
