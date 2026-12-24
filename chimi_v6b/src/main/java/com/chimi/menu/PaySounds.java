package com.chimi.menu;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** Sounds for getting paid and for the confirm-payment box. */
public final class PaySounds {
    private PaySounds() {}

    public static final String[] NAMES = {"XP orb", "Pling", "Bell", "Chime", "Level up", "Villager", "Item pickup", "Click", "Off"};
    private static final String[] IDS = {"entity.experience_orb.pickup", "block.note_block.pling", "block.note_block.bell",
            "block.amethyst_block.chime", "entity.player.levelup", "entity.villager.yes", "entity.item.pickup", "ui.button.click", null};

    public static void paid() { play(Config.I.paySound); }
    public static void confirm() { play(Config.I.confirmSound); }

    /** Volume 0-200%. One copy of a sound tops out at 100%, so anything above is a second copy on top. */
    private static void play(String name) {
        for (int i = 0; i < NAMES.length; i++) {
            if (!NAMES[i].equals(name) || IDS[i] == null) continue;
            SoundEvent e = SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace(IDS[i]));
            float left = Math.max(0, Math.min(200, Config.I.soundVolume)) / 100f;
            while (left > 0.001f) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(e, 1.0f, Math.min(1f, left)));
                left -= 1f;
            }
        }
    }
}
