package com.chimi.menu;

import net.minecraft.client.Minecraft;

/** Holds back "/pay name amount" at or over your limit until you press Confirm. */
public final class PayConfirm {
    private PayConfirm() {}

    private static String waitingCommand, waitingName;
    private static double waitingAmount;
    private static boolean sending;

    /** Return false to stop the command from being sent. */
    public static boolean allow(String command) {
        if (sending || !Config.I.payConfirm || !BalanceTracker.onDonut(Minecraft.getInstance())) return true;
        String[] p = command.trim().split("\\s+");
        if (p.length != 3 || !p[0].equalsIgnoreCase("pay")) return true;
        double amount = ChimiScreen.parseMoney(p[2]);
        if (amount <= 0 || amount < ChimiScreen.parseMoney(Config.I.payConfirmOver)) return true;
        waitingCommand = command;
        waitingName = p[1];
        waitingAmount = amount;
        return false;
    }

    /** Opens the box once the chat screen has closed. */
    public static void tick(Minecraft mc) {
        if (waitingCommand == null || mc.player == null || mc.gui.screen() != null) return;
        mc.gui.setScreen(new ConfirmPayScreen(waitingName, waitingAmount, waitingCommand));
        waitingCommand = null;
        PaySounds.confirm();
    }

    static void send(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        sending = true;
        try {
            mc.player.connection.sendCommand(command);
        } finally {
            sending = false;
        }
    }

    public static void reset() { waitingCommand = null; }
}
