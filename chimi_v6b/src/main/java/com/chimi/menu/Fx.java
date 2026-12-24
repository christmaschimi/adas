package com.chimi.menu;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Menu looks: wavy title, moving rainbow line and glow, backgrounds, open animations, brightness. */
public final class Fx {
    private Fx() {}

    public static final String TITLE = "Chimi's DonutSMP Mod";
    public static final String[] TITLE_STYLES = {"Gold wave", "Plain", "Rainbow", "Ocean", "Fire"};
    public static final String[] ANIMS = {"Zoom", "Pop", "Slide down", "Drop", "Zoom fade", "Fade", "None"};
    public static final String[] BACKGROUNDS = {"Theme", "Solid", "Gradient", "Glass", "Grid", "Stripes", "Dots", "Stars"};

    private static float phase(long period) { return (System.currentTimeMillis() % period) / (float) period; }

    static int lerp(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** -50..+50: darker or lighter, keeping the see-through amount. */
    public static int bright(int argb) {
        float t = Math.max(-50, Math.min(50, Config.I.brightness)) / 100f;
        int rgb = lerp(argb, t >= 0 ? 0xFFFFFF : 0x000000, Math.abs(t));
        return (argb & 0xFF000000) | (rgb & 0xFFFFFF);
    }

    /** Title with each letter riding a wave, like a snake. */
    public static void title(GuiGraphicsExtractor g, Font font, int x, int y) {
        String style = Config.I.titleStyle;
        double time = System.currentTimeMillis() / 180.0;
        float flow = phase(3000);
        int cx = x;
        for (int i = 0; i < TITLE.length(); i++) {
            String ch = String.valueOf(TITLE.charAt(i));
            float wave = (float) (0.5 + 0.5 * Math.sin((i / 20f + flow) * Math.PI * 2));
            int color = switch (style) {
                case "Plain" -> 0xFFFFFFFF;
                case "Rainbow" -> Palette.hsv(i / 20f - flow, 0.75f, 1f);
                case "Ocean" -> lerp(0x3B8BFF, 0x7CFFF0, wave);
                case "Fire" -> lerp(0xFF3B1F, 0xFFE14D, wave);
                default -> lerp(0xFFD23F, 0xFFFFFF, wave);
            };
            int dy = (int) Math.round(Math.sin(time - i * 0.55) * 2.0);
            g.text(font, ch, cx, y + dy, color);
            cx += font.width(ch);
        }
    }

    /** A line whose colours travel across the whole width, with a soft fade under it. */
    public static void rainbowLine(GuiGraphicsExtractor g, int x, int y, int w) {
        float flow = phase(5000);
        for (int i = 0; i < w; i += 2) {
            int c = Palette.hsv(i / (float) w - flow, 0.8f, 1f) & 0xFFFFFF;
            int end = Math.min(x + w, x + i + 2);
            g.fill(x + i, y, end, y + 2, 0xFF000000 | c);
            g.fill(x + i, y + 2, end, y + 3, 0x66000000 | c);
            g.fill(x + i, y + 3, end, y + 4, 0x2A000000 | c);
        }
    }

    /** Rainbow glow around the whole panel, fading outwards. */
    public static void glow(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        float flow = phase(5000);
        int[] alpha = {0xB0, 0x60, 0x30, 0x14};
        float loop = 2f * (w + h);
        for (int ring = 0; ring < alpha.length; ring++) {
            int o = ring + 1, a = alpha[ring] << 24;
            for (int i = -o; i < w + o; i += 4) {
                int end = x + Math.min(i + 4, w + o);
                g.fill(x + i, y - o, end, y - o + 1, a | (Palette.hsv(i / loop - flow, 0.8f, 1f) & 0xFFFFFF));
                g.fill(x + i, y + h + o - 1, end, y + h + o, a | (Palette.hsv((2 * w + h - i) / loop - flow, 0.8f, 1f) & 0xFFFFFF));
            }
            for (int j = -o + 1; j < h + o - 1; j += 4) {
                int end = y + Math.min(j + 4, h + o - 1);
                g.fill(x + w + o - 1, y + j, x + w + o, end, a | (Palette.hsv((w + j) / loop - flow, 0.8f, 1f) & 0xFFFFFF));
                g.fill(x - o, y + j, x - o + 1, end, a | (Palette.hsv((2 * w + 2 * h - j) / loop - flow, 0.8f, 1f) & 0xFFFFFF));
            }
        }
    }

    /** Extra background drawn over the panel colour (classic themes only). */
    public static void background(GuiGraphicsExtractor g, int x, int y, int w, int h, int base, int accent) {
        int rgb = accent & 0xFFFFFF;
        switch (Config.I.menuBg) {
            case "Solid" -> g.fill(x, y, x + w, y + h, bright(0xFF000000 | base));
            case "Gradient" -> {
                for (int j = 0; j < h; j += 2)
                    g.fill(x, y + j, x + w, Math.min(y + h, y + j + 2), bright(lerp(base, lerp(base, rgb, 0.55f), j / (float) h)));
            }
            case "Glass" -> {
                for (int j = 0; j < h / 2; j += 2) {
                    int a = 40 - 40 * j / Math.max(1, h / 2);
                    g.fill(x, y + j, x + w, y + j + 2, (a << 24) | 0xFFFFFF);
                }
            }
            case "Grid" -> {
                for (int i = 0; i < w; i += 12) g.fill(x + i, y, x + i + 1, y + h, 0x30000000 | rgb);
                for (int j = 0; j < h; j += 12) g.fill(x, y + j, x + w, y + j + 1, 0x30000000 | rgb);
            }
            case "Stripes" -> {
                int shift = (int) (phase(2000) * 24);
                for (int j = 0; j < h; j += 3)
                    for (int i = -24 + ((shift + j) % 24); i < w; i += 24)
                        g.fill(x + Math.max(0, i), y + j, x + Math.max(0, Math.min(w, i + 10)), Math.min(y + h, y + j + 3), 0x22000000 | rgb);
            }
            case "Dots" -> {
                for (int j = 6; j < h - 2; j += 10)
                    for (int i = 6; i < w - 2; i += 10) g.fill(x + i, y + j, x + i + 2, y + j + 2, 0x45000000 | rgb);
            }
            case "Stars" -> {
                long t = System.currentTimeMillis();
                for (int i = 0; i < 90; i++) {
                    int sx = x + Math.floorMod(i * 7919, Math.max(1, w - 1));
                    int sy = y + Math.floorMod(i * 104729 / 7, Math.max(1, h - 1));
                    int a = 60 + (int) (150 * (0.5 + 0.5 * Math.sin(t / 400.0 + i)));
                    g.fill(sx, sy, sx + 1, sy + 1, (a << 24) | 0xFFFFFF);
                }
            }
            default -> {}
        }
    }

    /** Moves or scales the whole menu while it is opening. t goes from 0 to 1. The caller pops the pose. */
    public static void openTransform(GuiGraphicsExtractor g, float t, int midX, int midY, int screenH) {
        float ease = 1 - (1 - t) * (1 - t) * (1 - t);
        float scale = 1, dy = 0;
        switch (Config.I.openAnim) {
            case "Zoom" -> scale = 0.6f + 0.4f * ease;
            case "Pop" -> {
                float u = t - 1;
                scale = 0.5f + 0.5f * (1 + 3.2f * u * u * u + 2.2f * u * u);
            }
            case "Slide down" -> dy = -(screenH * 0.35f) * (1 - ease);
            case "Drop" -> {
                float b;
                if (t < 0.7f) b = (t / 0.7f) * (t / 0.7f);
                else b = 1 - 0.06f * (float) Math.sin((t - 0.7f) / 0.3f * Math.PI);
                dy = -screenH * (1 - b);
            }
            case "Zoom fade" -> scale = 1.25f - 0.25f * ease;
            default -> {}
        }
        g.pose().translate(midX, midY + dy);
        g.pose().scale(scale, scale);
        g.pose().translate(-midX, -midY);
    }

    public static int animMillis() { return "Drop".equals(Config.I.openAnim) ? 320 : "None".equals(Config.I.openAnim) ? 1 : 200; }
}
