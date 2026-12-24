package com.chimi.menu;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chat giveaways. Viewers type "!join <minecraft name>" in the live chat while entries are open. Each name is looked up
 * (does the Minecraft account exist?), the skin head is downloaded, and when the timer ends a game picks the winner. No player limit.
 */
public final class Giveaway {
    private Giveaway() {}

    public static final String[] GAMES = {"Race", "Free-for-all", "Roulette", "Hot Potato", "Bracket", "High Roll", "Spotlight", "Random"};

    public static final int IDLE = 0, OPEN = 1;

    /** One player. status 1 = account exists. png is the 64x64 head (null = no skin could be loaded, a coloured tile is drawn). */
    public static final class Entrant {
        public final String viewer;
        public volatile String name;
        public volatile String uuid = "";
        public volatile byte[] png;
        public final int color;
        Identifier tex;
        boolean texTried;

        Entrant(String viewer, String name, int color) {
            this.viewer = viewer;
            this.name = name;
            this.color = color;
        }
    }

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}|\\.[A-Za-z0-9_]{1,16}"); // ".name" = Bedrock
    private static final Pattern XUID = Pattern.compile("\"xuid\"\\s*:\\s*\"?(\\d+)");
    private static final Pattern TEXTURE = Pattern.compile("\"texture_id\"\\s*:\\s*\"([0-9a-f]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{32,36})\"");
    private static final Pattern PROPER = Pattern.compile("\"name\"\\s*:\\s*\"([A-Za-z0-9_]{1,16})\"");
    private static final Pattern PROFILE_VALUE = Pattern.compile("\"value\"\\s*:\\s*\"([A-Za-z0-9+/=]+)\"");
    private static final Pattern SKIN_URL = Pattern.compile("\"SKIN\"\\s*:\\s*\\{[^}]*?/texture/([0-9a-f]+)");
    private static final int[] TILE = {0xFF5B8CFF, 0xFFFF6B9A, 0xFF4FD8A0, 0xFFFFB02E, 0xFFA66BFF, 0xFF35C8E8, 0xFFE86B4F, 0xFF8BD450};

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "chimi-giveaway");
        t.setDaemon(true);
        return t;
    });
    private static final SecureRandom RNG = new SecureRandom();

    private static final List<Entrant> ENTRIES = new ArrayList<>();
    private static final Set<String> VIEWERS = new HashSet<>();
    private static final Set<String> UUIDS = new HashSet<>();
    private static final List<Identifier> TEXTURES = new ArrayList<>();
    public static final List<String> HISTORY = new ArrayList<>();

    public static volatile int state = IDLE;
    private static volatile int gen;
    private static volatile int pending;
    private static volatile long closeAt;
    private static int texCounter;
    /** Shown on the Giveaways page: what happened last (rejected names, nobody joined...). */
    public static volatile String notice = "";

    // ---------- control ----------
    public static boolean active() { return state != IDLE; }

    public static void start() {
        reset();
        int seconds = Math.max(5, AuctionScreen.parseDuration(Config.I.gvTime, 60));
        closeAt = System.currentTimeMillis() + seconds * 1000L;
        state = OPEN;
        notice = "";
    }

    public static void cancel() {
        state = IDLE;
        gen++;
        notice = "Giveaway cancelled.";
    }

    /** Stops taking entries and plays the game right away. */
    public static void endNow() {
        if (state == IDLE) return;
        closeAt = System.currentTimeMillis();
    }

    private static void reset() {
        gen++;
        synchronized (ENTRIES) {
            ENTRIES.clear();
            VIEWERS.clear();
            UUIDS.clear();
        }
        pending = 0;
        releaseTextures();
    }

    private static void releaseTextures() {
        Minecraft mc = Minecraft.getInstance();
        for (Identifier id : TEXTURES) {
            try { mc.getTextureManager().release(id); } catch (Exception ignored) { /* already gone */ }
        }
        TEXTURES.clear();
    }

    public static int count() { synchronized (ENTRIES) { return ENTRIES.size(); } }
    public static int pendingCount() { return pending; }
    public static long secondsLeft() { return Math.max(0, (closeAt - System.currentTimeMillis() + 999) / 1000); }

    /** m:ss, or h:mm:ss for an hour or more. */
    public static String timeLeft() {
        long s = secondsLeft();
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    public static List<Entrant> entries() { synchronized (ENTRIES) { return new ArrayList<>(ENTRIES); } }

    // ---------- chat ----------
    /** Called for every live chat message (any platform). */
    public static void onChat(int platform, String user, String text) {
        if (state != OPEN || text == null || System.currentTimeMillis() >= closeAt) return;
        String cmd = Config.I.gvCommand == null ? "" : Config.I.gvCommand.trim();
        if (cmd.isEmpty()) return;
        String t = text.trim();
        if (t.length() < cmd.length() || !t.regionMatches(true, 0, cmd, 0, cmd.length())) return;
        String rest = t.substring(cmd.length());
        if (!rest.isEmpty() && !Character.isWhitespace(rest.charAt(0))) return; // "!joined" is not "!join"
        rest = rest.trim();
        String arg = rest.isEmpty() ? "" : rest.split("\\s+")[0];
        arg = arg.replaceAll("^[<@\\[(]+|[>\\])]+$", "");
        if (arg.isEmpty()) arg = user == null ? "" : user.replaceAll("[^A-Za-z0-9_]", ""); // no name typed: try the chat name
        String viewerKey = platform + ":" + (user == null ? "?" : user.toLowerCase());
        enter(viewerKey, arg, false);
    }

    private static void enter(String viewerKey, String mcName, boolean test) {
        if (!NAME.matcher(mcName).matches()) {
            notice = "Ignored '" + shorten(mcName) + "': not a Minecraft name";
            return;
        }
        final int g = gen;
        synchronized (ENTRIES) {
            if (VIEWERS.contains(viewerKey)) return;
            VIEWERS.add(viewerKey);
            pending++;
        }
        POOL.execute(() -> {
            try {
                String[] who = lookup(mcName);
                if (g != gen) return;
                if (who == null) {
                    synchronized (ENTRIES) { VIEWERS.remove(viewerKey); } // they may try again with the right name
                    notice = "No Minecraft account called '" + shorten(mcName) + "'";
                    return;
                }
                String uuid = who[0].replace("-", "").toLowerCase();
                synchronized (ENTRIES) {
                    if (!UUIDS.add(uuid)) { notice = who[1] + " is already in"; return; }
                }
                Entrant e = new Entrant(viewerKey, who[1], TILE[Math.floorMod(uuid.hashCode(), TILE.length)]);
                e.uuid = uuid;
                e.png = loadHead(uuid, who[1]);
                if (g != gen) return;
                synchronized (ENTRIES) { ENTRIES.add(e); }
                // skin services sometimes fail or are busy: try again (they're already entered either way)
                for (int attempt = 1; attempt <= 3 && e.png == null && g == gen; attempt++) {
                    Thread.sleep(attempt * 1500L);
                    e.png = loadHead(uuid, who[1]);
                }
            } catch (Exception ex) {
                synchronized (ENTRIES) { VIEWERS.remove(viewerKey); }
            } finally {
                synchronized (ENTRIES) { if (g == gen) pending = Math.max(0, pending - 1); }
            }
        });
    }

    private static String shorten(String s) { return s.length() > 18 ? s.substring(0, 16) + ".." : s; }

    // ---------- Mojang lookup and skin ----------
    /** {uuid, properName} or null when the account doesn't exist (or can't be checked). */
    static String[] lookup(String name) {
        if (name.startsWith(".")) {
            // Bedrock: the server adds the "." and turns spaces in the gamertag into "_"
            String tag = name.substring(1).replace("_", "%20");
            Matcher x = XUID.matcher(getText("https://api.geysermc.org/v2/xbox/xuid/" + tag));
            return x.find() ? new String[]{"xuid" + x.group(1), name} : null;
        }
        String[] urls = {"https://api.mojang.com/users/profiles/minecraft/" + name,
                "https://api.minecraftservices.com/minecraft/profile/lookup/name/" + name};
        for (String u : urls) {
            try {
                HttpRequest rq = HttpRequest.newBuilder(URI.create(u)).timeout(Duration.ofSeconds(7))
                        .header("User-Agent", "ChimiMenu/1.8").GET().build();
                HttpResponse<String> r = HTTP.send(rq, HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() == 200) {
                    Matcher id = ID.matcher(r.body());
                    Matcher nm = PROPER.matcher(r.body());
                    if (id.find()) return new String[]{id.group(1), nm.find() ? nm.group(1) : name};
                }
                if (r.statusCode() == 404 || r.statusCode() == 204) return null; // really doesn't exist
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return null;
            } catch (Exception ignored) {
                // try the next service
            }
        }
        return null;
    }

    private static String getText(String url) {
        try {
            HttpRequest rq = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "ChimiMenu/1.9").GET().build();
            HttpResponse<String> r = HTTP.send(rq, HttpResponse.BodyHandlers.ofString());
            return r.statusCode() == 200 ? r.body() : "";
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return "";
        } catch (Exception e) {
            return "";
        }
    }

    /** One go at getting a player's face; null if nothing answered. */
    static byte[] loadHead(String uuid, String name) {
        if (name.startsWith(".")) return bedrockHead(uuid);
        byte[] png = fetchHead(uuid, name);
        return png != null ? png : mojangHead(uuid);
    }

    /** Face of a Bedrock skin (from GeyserMC), or null if GeyserMC has no skin saved for that player. */
    static byte[] bedrockHead(String key) {
        Matcher t = TEXTURE.matcher(getText("https://api.geysermc.org/v2/skin/" + key.substring(4)));
        return t.find() ? textureFace(t.group(1)) : null;
    }

    /** Backup for Java players: asks Mojang itself which skin they wear. */
    static byte[] mojangHead(String uuid) {
        Matcher v = PROFILE_VALUE.matcher(getText("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid));
        if (!v.find()) return null;
        try {
            String json = new String(java.util.Base64.getDecoder().decode(v.group(1)), java.nio.charset.StandardCharsets.UTF_8);
            Matcher t = SKIN_URL.matcher(json);
            return t.find() ? textureFace(t.group(1)) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Downloads a skin from Mojang's texture server and cuts out the face. */
    private static byte[] textureFace(String id) {
        try {
            HttpRequest rq = HttpRequest.newBuilder(URI.create("https://textures.minecraft.net/texture/" + id))
                    .timeout(Duration.ofSeconds(8)).header("User-Agent", "ChimiMenu/1.9").GET().build();
            HttpResponse<byte[]> r = HTTP.send(rq, HttpResponse.BodyHandlers.ofByteArray());
            BufferedImage skin = r.statusCode() == 200 ? ImageIO.read(new ByteArrayInputStream(r.body())) : null;
            return skin == null ? null : face(skin);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Cuts the face and hat layer out of a full skin and enlarges it to 64x64. */
    static byte[] face(BufferedImage skin) throws java.io.IOException {
        int u = skin.getWidth() / 64; // 1 for normal skins, 2 for 128px ones
        BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        var g2 = out.createGraphics();
        g2.drawImage(skin, 0, 0, 64, 64, 8 * u, 8 * u, 16 * u, 16 * u, null);
        g2.drawImage(skin, 0, 0, 64, 64, 40 * u, 8 * u, 48 * u, 16 * u, null);
        g2.dispose();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        ImageIO.write(out, "png", bo);
        return bo.toByteArray();
    }

    /** A 64x64 PNG of the player's face (with the hat layer), from the first skin service that answers. */
    static byte[] fetchHead(String uuid, String name) {
        String[] urls = {"https://mc-heads.net/avatar/" + uuid + "/64",
                "https://crafatar.com/avatars/" + uuid + "?size=64&overlay",
                "https://minotar.net/helm/" + name + "/64.png"};
        for (String u : urls) {
            try {
                HttpRequest rq = HttpRequest.newBuilder(URI.create(u)).timeout(Duration.ofSeconds(8))
                        .header("User-Agent", "ChimiMenu/1.8").GET().build();
                HttpResponse<byte[]> r = HTTP.send(rq, HttpResponse.BodyHandlers.ofByteArray());
                if (r.statusCode() != 200 || r.body().length < 80) continue;
                BufferedImage src = ImageIO.read(new ByteArrayInputStream(r.body()));
                if (src == null) continue;
                BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
                var g2 = out.createGraphics();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g2.drawImage(src, 0, 0, 64, 64, null);
                g2.dispose();
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                ImageIO.write(out, "png", bo);
                return bo.toByteArray();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return null;
            } catch (Exception ignored) {
                // next service
            }
        }
        return null;
    }

    // ---------- textures ----------
    private static Identifier texture(Entrant e) {
        if (e.tex != null) return e.tex;
        byte[] png = e.png;
        if (png == null || e.texTried) return null;
        e.texTried = true;
        try {
            NativeImage ni = NativeImage.read(new ByteArrayInputStream(png));
            Identifier id = Identifier.fromNamespaceAndPath(ChimiMenuClient.ID, "gv_" + (texCounter++));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "chimismenu_giveaway", ni));
            TEXTURES.add(id);
            e.tex = id;
        } catch (Exception ex) {
            e.png = null;
        }
        return e.tex;
    }

    /** Draws a player's head (or a coloured tile with the first letter when there is no skin). */
    public static void head(GuiGraphicsExtractor g, Minecraft mc, Entrant e, int x, int y, int size) {
        if (size < 2) return;
        Identifier id = texture(e);
        if (id != null) {
            g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, size, size, 64, 64, 64, 64);
            return;
        }
        g.fill(x, y, x + size, y + size, e.color);
        if (size >= 10) {
            String s = e.name.isEmpty() ? "?" : e.name.substring(0, 1).toUpperCase();
            g.text(mc.font, s, x + (size - mc.font.width(s)) / 2, y + (size - 8) / 2, 0xFFFFFFFF);
        }
    }

    // ---------- tick and game start ----------
    public static void tick(Minecraft mc) {
        if (state == IDLE) return;
        long now = System.currentTimeMillis();
        if (state == OPEN && now >= closeAt) {
            if (pending > 0 && now < closeAt + 20_000L) return; // let names typed at the last second finish checking
            Screen s = mc.gui.screen();
            if (s != null && !(s instanceof ChimiScreen)) return; // wait until the player isn't in another menu
            List<Entrant> list = entries();
            state = IDLE;
            if (list.isEmpty()) { notice = "Nobody joined - no winner."; return; }
            play(mc, list);
        }
    }

    private static void play(Minecraft mc, List<Entrant> list) {
        String game = Config.I.gvGame;
        if (game == null || game.equals("Random") || !java.util.Arrays.asList(GAMES).contains(game)) {
            game = GAMES[RNG.nextInt(GAMES.length - 1)];
        }
        mc.gui.setScreen(new GiveawayGameScreen(list, game, Config.I.gvPrize));
    }

    /** Opens the chosen game with made-up players, to see how it looks. */
    public static void preview(Minecraft mc, int players) {
        List<Entrant> list = new ArrayList<>();
        String[] names = {"Notch", "jeb_", "Dinnerbone", "Grumm", "Steve_77", "Alex_X", "CreeperKing", "Enderman", "PixelPig",
                "Zombie_Z", "DiamondDan", "RedstoneRay", "Blaze", "Ghast", "Wither99", "Piglin", "Axolotl", "Warden", "Allay",
                "Sniffer", "Camel", "Strider", "Vex", "Phantom"};
        for (int i = 0; i < players; i++) {
            String n = i < names.length ? names[i] : "Player" + (i + 1);
            list.add(new Entrant("test:" + i, n, TILE[i % TILE.length]));
        }
        play(mc, list);
    }

    /** Adds real, well-known accounts so the lookup and skin download can be tried without any chat. */
    public static void addTestPlayers() {
        if (!active()) return;
        String[] real = {"Notch", "jeb_", "Dinnerbone", "Grumm", "Searge", "C418", "Technoblade", "TommyInnit"};
        for (String n : real) enter("test:" + n, n, true);
    }

    // ---------- HUD ----------
    public static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (state == IDLE || !Config.I.gvHud) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        String l3 = statusLine(count(), timeLeft());
        float sc = HudLayout.scale(HUD_ID);
        int[] pos = HudLayout.pos(HUD_ID, boxW(mc, l3), BOX_H, false);
        g.pose().pushMatrix();
        g.pose().scale(sc, sc);
        drawBox(g, mc, Math.round(pos[0] / sc), Math.round(pos[1] / sc), l3);
        g.pose().popMatrix();
    }

    // ---------- the box itself (also used by the HUD editor) ----------
    static final int HUD_ID = 6, BOX_H = 49;
    static final String SAMPLE_L3 = statusLine(12, "1:00");

    private static String statusLine(int entries, String time) { return "Entries: " + entries + "   -   starts in " + time; }

    private static String line1() {
        String p = Config.I.gvPrize;
        return "GIVEAWAY" + (p == null || p.isBlank() ? "" : "  -  " + p.trim());
    }

    private static String line2() { return "Type  " + Config.I.gvCommand.trim() + " <your Minecraft name>"; }

    static int boxW(Minecraft mc, String l3) {
        int top = Math.max(HudText.width(mc, line1()), HudText.width(mc, line2()));
        return Math.max(top, Math.max(HudText.width(mc, "Game: " + Config.I.gvGame), HudText.width(mc, l3))) + 16;
    }

    static void drawBox(GuiGraphicsExtractor g, Minecraft mc, int x, int y, String l3) {
        String l1 = line1(), l2 = line2();
        int w = boxW(mc, l3);
        g.fill(x, y, x + w, y + BOX_H, 0xB0101018);
        g.fill(x, y, x + w, y + 2, 0xFFFFD24A);
        HudText.draw(g, mc, l1, x + (w - HudText.width(mc, l1)) / 2, y + 5, 0xFFFFD24A);
        HudText.draw(g, mc, l2, x + (w - HudText.width(mc, l2)) / 2, y + 16, 0xFFFFFFFF);
        String mode = "Game: " + Config.I.gvGame;
        HudText.draw(g, mc, mode, x + (w - HudText.width(mc, mode)) / 2, y + 27, 0xFF8FB8FF);
        HudText.draw(g, mc, l3, x + (w - HudText.width(mc, l3)) / 2, y + 38, 0xFFB8F0C8);
    }

    // ---------- helpers for the game screen ----------
    public static int pickWinner(int n) { return n <= 1 ? 0 : RNG.nextInt(n); }
}
