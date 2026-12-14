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

The [dedicated check](qa.md#betterquesting-retrievals) imports the seven fragments into a separate in-memory database. They are non-consuming possession checks with no rewards. Holding an item cannot establish crafting provenance or a powered, connected network. The other 55 drafts stay out of BQ until their events have authoritative evidence. There is no live quest line or automatic install. Never use `QuestCommandDefaults.load` to merge fragments into an existing pack. It clears the current quest database.
