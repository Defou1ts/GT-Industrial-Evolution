package com.gtie.forge;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Only draw verified support and free height on a successful whole-band result. */
@SideOnly(Side.CLIENT)
final class CampusThresholdView {

    final CampusThreshold door;
    final ThresholdScene scene;
    private final GalleryRenderer renderer;

    CampusThresholdView(CampusThreshold door) {
        this.door = door;
        scene = new ThresholdScene(door);
        renderer = new GalleryRenderer(scene);
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static void ribbon(String value, int y, int tint) {
        value = Scada.fit(value, 188);
        GuiDraw.drawRect(0, y - 2, Scada.width(value) + 8, 12, Scada.CANVAS);
        Scada.text(value, 4, y, tint);
    }

    private String sector(Pos p) {
        return CampusPlan.label(door.sheet.layout.plan.sector(p.x, p.z));
    }

    String tile(int button, Bill bill) {
        int site = door.order(button);
        String value = sector(door.floor(site)) + " " + door.mark(site, bill);
        return site == door.site ? "[" + value + "]" : value;
    }

    void draw(CampusFacade wall, Bill full, boolean waiting) {
        renderer.render(0, 0, scene.revision(full));
        for (int i = 0; i < 3; i++) {
            String key = i == 0 ? "street" : i == 1 ? "threshold" : "streetInside";
            Scada.text(Scada.fit(label(key), 92), 203, 2 + 32 * i, Scada.MUTED);
        }
        Pos p = door.floor(door.site);
        String title = "#" + door.sheet.room.number
            + "   "
            + label(door.inside ? "doorOut" : "doorIn")
            + "   "
            + sector(p);
        ribbon(title, 3, Scada.TEXT);
        ribbon("X " + p.x + "   Z " + p.z, 117, Scada.TEXT);
        ribbon(
            label("doorFloor") + " " + p.y + "   " + label("doorGap") + " " + (p.y + 1) + "…" + (p.y + 2),
            129,
            Scada.TEXT);
        if (waiting) ribbon(label("checkWait"), 141, Scada.WARN);
        else if (wall == null) ribbon(label("savePath"), 141, Scada.WARN);
        else if (full == null) {
            ribbon(wall.frame == null ? label("pairSurvey") : label("paneFull"), 141, Scada.WARN);
        } else if (full.issue != Issue.CLEAR) {
            Pos hit = full.problem;
            if (hit != null) ribbon(hit.x + " / " + hit.y + " / " + hit.z, 15, Scada.BLOCKED);
            ribbon(CampusDeckView.problem(full.issue), 141, Scada.BLOCKED);
        } else {
            Cell cell = Survey.type(wall.snapshot(p));
            String base = cell == Cell.EARTH ? label("doorGround") : I18n.format("gtie.plan." + WorkshopBay.key(cell));
            ribbon(base + "   " + label("doorClear"), 141, Scada.GOOD);
        }
        String hint = full != null && full.issue == Issue.CLEAR ? label("doorSix")
            : full == null ? I18n.format("gtie.deck.unverified") : label("doorHold");
        Scada.text(Scada.fit(hint, 92), 203, 141, full != null && full.issue == Issue.CLEAR ? Scada.GOOD : Scada.WARN);
    }
}
