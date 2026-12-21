package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widgets.ButtonWidget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Native-size type and controls shared by industrial panels. */
@SideOnly(Side.CLIENT)
final class Scada {

    static final int CANVAS = 0xff0b1c22, SURFACE = 0xff12343b, RULE = 0xff29444b;
    static final int TEXT = 0xfff3f6fe, MUTED = 0xff9bb8bf, ACTION = 0xff50e5c4;
    static final int GOOD = 0xff81d899, INCOMING = 0xff89cfff, WARN = 0xffffc34f, BLOCKED = 0xffff8f88;

    private Scada() {}

    private static class Control extends ButtonWidget<Control> {
    }

    static FontRenderer font() {
        return Minecraft.getMinecraft().fontRenderer;
    }

    static int width(String text) {
        return font().getStringWidth(text);
    }

    static String fit(String text, int space) {
        if (width(text) <= space) return text;
        return font().trimStringToWidth(text, Math.max(0, space - width("…"))) + "…";
    }

    static void text(String text, int x, int y, int color) {
        font().drawString(text, x, y, color);
    }

    static void alignRight(String text, int x, int y, int color) {
        text(text, x - width(text), y, color);
    }

    static ButtonWidget<?> button(Supplier<String> label, BooleanSupplier enabled, BooleanSupplier primary,
        BooleanSupplier action) {
        return new Control() {

            @Override
            public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
                boolean active = enabled.getAsBoolean();
                boolean strong = active && primary.getAsBoolean();
                int w = getArea().w(), h = getArea().h();
                int fill = strong ? ACTION : active ? RULE : SURFACE;
                GuiDraw.drawRect(0, 0, w, h, active && isHovering() ? TEXT : fill);
                GuiDraw.drawRect(1, 1, w - 2, h - 2, fill);
                String value = label.get();
                text(value, (w - Scada.width(value)) / 2, (h - 8) / 2, strong ? CANVAS : active ? TEXT : MUTED);
            }
        }.background(IDrawable.NONE)
            .hoverBackground(IDrawable.NONE)
            .onMousePressed(key -> key == 0 && enabled.getAsBoolean() && action.getAsBoolean());
    }
}
