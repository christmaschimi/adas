package com.chimi.menu;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The purple "CONFIRM PAYMENT" box. Esc or Cancel sends nothing. */
public class ConfirmPayScreen extends Screen {
    private final String name, command;
    private final double amount;

    ConfirmPayScreen(String name, double amount, String command) {
        super(Component.literal("Confirm payment"));
        this.name = name;
        this.amount = amount;
        this.command = command;
    }

    @Override
    protected void init() {
        int x = width / 2 - 110, y = height / 2 - 65;
        addRenderableWidget(Button.builder(Component.empty(), b -> onClose()).bounds(x + 10, y + 102, 96, 18).build());
        addRenderableWidget(Button.builder(Component.empty(), b -> {
            onClose();
            PayConfirm.send(command);
        }).bounds(x + 114, y + 102, 96, 18).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        int x = width / 2 - 110, y = height / 2 - 65;
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(x - 2, y - 2, x + 222, y + 132, 0xFFE93BEA);
        g.fill(x, y, x + 220, y + 130, 0xFF2A1650);
        super.extractRenderState(g, mx, my, delta);
        center(g, "CONFIRM PAYMENT", y + 10, 0xFFFF7CF5);
        g.fill(x + 10, y + 24, x + 210, y + 25, 0xFFE93BEA);
        g.text(font, "You are paying", x + 14, y + 34, 0xFFFFFFFF);
        g.text(font, name, x + 14, y + 46, 0xFFFFC53D);
        g.text(font, "$" + EconomyCore.format(amount), x + 14, y + 58, 0xFFFF5F6D);
        double tax = amount * Config.I.taxPercent / 100.0;
        g.text(font, "+ $" + EconomyCore.format(tax) + " tax (" + Config.I.taxPercent + "%)", x + 14, y + 76, 0xFFD8D4FF);
        g.text(font, "Total cost: $" + EconomyCore.format(amount + tax), x + 14, y + 88, 0xFFFFFFFF);
        button(g, "Cancel", x + 10, y + 102, mx, my, 0xFF8A2F5C);
        button(g, "Confirm", x + 114, y + 102, mx, my, 0xFF2F7A6E);
    }

    private void center(GuiGraphicsExtractor g, String s, int y, int color) {
        g.text(font, s, (width - font.width(s)) / 2, y, color);
    }

    private void button(GuiGraphicsExtractor g, String s, int x, int y, int mx, int my, int color) {
        boolean hover = mx >= x && mx < x + 96 && my >= y && my < y + 18;
        g.fill(x, y, x + 96, y + 18, hover ? Fx.lerp(color, 0xFFFFFF, 0.2f) : color);
        g.text(font, s, x + (96 - font.width(s)) / 2, y + 5, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
