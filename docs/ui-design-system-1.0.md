# GTIE UI Design System 1.0 · B / Industrial SCADA

Owner selection D00.UI, 21 December 2026. Use B across GTIE, starting with UX-01. This is a visual reference for implementation. No game verification implied.

![Three stock targets with separate order preview](scada-stock.svg)

## Shared rules

| Role | RGB |
| --- | --- |
| Canvas / action text | #0B1C22 |
| Order surface / divider | #12343B / #29444B |
| Primary / secondary text | #F3F6FE / #9BB8BF |
| Main action / stock fill | #50E5C4 |
| Healthy / in process | #81D899 / #89CFFF |
| Attention / blocked | #FFC34F / #FF8F88 |

Use opaque colors, Minecraft font at readable native scale, left aligned names, right aligned values, a text status alongside every semantic color. Use a single strong button per step. Hover highlights the hit area, keyboard focus gets a visible outline, disabled actions explain why. Use native item renders only where identity is reliable. Never use decoration in place of state.

## UX-01 · StockView

- Top: screen name, actual source (local inventory or ME), connection and freshness. No fabricated district name.
- Left: three live rows at current StockTargets.LIMIT. Show held / goal, incoming, missing and state. Solid held bar plus striped incoming capped at goal, preserving actual numbers. Unknown is labelled and never drawn as zero. Use numeric values before localized formatting. Use existing StockPlan arithmetic.
- Right: eligible quantities after batch rounding, total and separate excluded reasons. Only display known causes. Example assumes unit batches, valid CPU capacity and two eligible items. 80 held + 16 incoming towards 128 leaves 32. 24 towards 64 leaves 40. Exclude the four missing circuits with no pattern. Review 72, explicitly confirm once, show tracked separately from delivered. Keep server authorization, revision checks and duplicate protection. Local inventory has goal controls and no ME ordering.
- Preserve hotbar selection, target entry, remove and save. First empty view teaches selection and saving. Keep editing away from confirmation. Stale data blocks submission. No new order on redraw.
- Starting layout in scaled GUI units: 296 wide content, 190 + 6 gap + 100 summary, 33 high ME rows, 16 item icon, 4 padding, 18 high actions. These are engineering defaults. Measure RU/EN/DE widths. If cramped, move review to a dedicated step with visible total and back control, retaining context. No tiny text or clipped button labels. Preserve existing screen bounds where feasible.
- Check empty, three targets, long names, large quantities, missing pattern, CPU busy, stale, ready and accepted states at compact and normal GUI scales. Record client evidence when available. Keep all existing inventory, network and persistence gates.

Carry the same header, state colors and action hierarchy to TerminalView and FabricationView with their own domain controls. Resume D00 after UX-01. No theme switcher or wholesale rewrite required.
