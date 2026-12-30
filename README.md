# GregTech: Industrial Evolution (GTIE)

Hardcore industrial engineering expansion for GTNH 2.9.0 (Minecraft 1.7.10).

**Development branch: v0.1.0-prealpha.4. Experimental. Not a playable release.**

[Демо на русском и установка на тестовые клиент и сервер](docs/demo-ru.md)

## Design pillars
Industrial networks and districts, modular manufacturing and AE2, computing and wear, robotics, blueprint construction, planetary industry and autonomous expansion.

## Development
- Pure Java network and milestone ledger: bash test.sh (JDK 21).
- Experimental Forge build: Gradle 9.3.1 on JDK 25, `gradle --no-daemon spotlessCheck build`. See [integration notes](docs/forge-integration.md). Industrial Controller MK I consumes real GT energy. See [dedicated tests](docs/qa.md). Use the Configuration Tool to select your loaded MK I, then right-click adjacent data cables to bind them. Sneak-right-click a cable to unbind or a GT machine to read its status. The world saves membership. Enable your MK I after restart. Declared cables, terminals and covers reconnect automatically as their chunks load and their identities are verified. Worlds from before the registry need one explicit binding from the controller outwards. Sneak-right-click a free face of your GT machine with the LV Monitoring Cover to install a sensor. Connect a cable to that face. With the MK I selected, right-click the corresponding edge of a visible machine face to bind the sensor. Sneak-right-click the edge to disconnect it. A powered controller polls connected sensors.
- Use the GT Assembler for the [seven network recipes](docs/forge-integration.md#content-001a). Start with LV Data Transceivers. Select circuit 11 for the Monitoring Cover or 12 for the Configuration Tool. The Control Processor, controller and terminal require MV.
- Place an Industrial Terminal MK I against the controller or a connected cable. Use the selected tool to bind it. Sneak-right-click with the tool to unbind. Right-click with an empty hand as the owner within eight blocks to view up to 16 sensors per page. Type part of the X Y Z coordinates to search across pages. Left- or right-click the state selector to cycle in either direction, click the small x to reset and hover over a status for help. Only live active or idle readings show EU. The terminal cannot control a machine or extend a cable path.
- Run `python3 tools/build_questbook.py` to preview all [62 original EN/RU/DE drafts](questbook/README.md). To play the twelve network quests in a test world, [prepare a new copy from a stopped backup](docs/questbook.md#quest-001c). Normal startup leaves your questbook unchanged.
- [Design](docs/GDD-1.0.md) · [Roadmap](docs/development-roadmap-1.0.md) · [QA gates](docs/qa.md)

Do not install untested experimental artifacts into a production world. License not yet selected.
