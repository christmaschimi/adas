package com.chimi.menu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The gold "PROFIT OF THE DAY" box with the win streak. */
public final class ProfitCard {
    private ProfitCard() {}

    public static final int W = 160, H = 50;

    public static void draw(GuiGraphicsExtractor g, Minecraft mc, int x, int y) {
        double total = ChimiMenuClient.todayProfit();
        HudShape.box(g, x, y, W, H, 0xFFFFB000, 0xCC3D2A08);
        g.fill(x + 2, y + 3, x + 5, y + H - 3, 0xFFFFB000);
        HudText.draw(g, mc, "PROFIT OF THE DAY", x + 9, y + 5, 0xFFE8EEFF);
        g.pose().pushMatrix();
        g.pose().translate(x + 9, y + 17);
        g.pose().scale(1.6f, 1.6f);
        String money = (total < 0 ? "-$" : "$") + EconomyCore.format(Math.abs(total));
        HudText.draw(g, mc, money, 0, 0, total < 0 ? 0xFFFF6B6B : 0xFFFFFFFF);
        g.pose().popMatrix();
        String label = "Win streak: ";
        int lx = x + 40;
        HudText.draw(g, mc, label, lx, y + 36, 0xFFE8EEFF);
        HudText.draw(g, mc, String.valueOf(Config.I.winStreak), lx + HudText.width(mc, label), y + 36, 0xFFFFF03D);
    }
}
