package de.bypass;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Bypass Mod: markiert Chunks, in denen eine Base sein kann.
 *  - Player Bypass: der Chunk, in dem ein anderer Spieler gesehen wurde (bleibt gespeichert, bis du loeschst).
 *  - Air Bypass: Chunks mit auffaellig vielen Hohlraeumen in der Tiefe (Deepslate-Bereich).
 * Nutzt nur Daten, die der Server deinem Client ohnehin schickt.
 */
public class BypassMod implements ClientModInitializer {
    static final String ID = "bypass_mod";
    private static final int RED = 0xFFFF3B3B;
    private static final int ORANGE = 0xFFFF9F43;

    private static KeyMapping playerKey, airKey, clearKey, freecamKey, swingKey;

    /** Player-Marken: Name -> {cx, cz}. */
    private static final Map<String, int[]> playerMarks = new LinkedHashMap<>();
    /** Air-Chunks: Chunk-Schluessel -> {cx, cz, Luftbloecke}. */
    private static List<int[]> airMarks = new ArrayList<>();
    private static final Map<Long, int[]> airCache = new HashMap<>();
    private static int tick;
    private static int scanNo;

    @Override
    public void onInitializeClient() {
        Cfg.load();
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "main"));
        playerKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.bypass_mod.player", InputConstants.Type.KEYSYM, InputConstants.KEY_B, cat));
        airKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.bypass_mod.air", InputConstants.Type.KEYSYM, InputConstants.KEY_N, cat));
        freecamKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.bypass_mod.freecam", InputConstants.Type.KEYSYM, InputConstants.KEY_V, cat));
        swingKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.bypass_mod.swing", InputConstants.Type.KEYSYM, InputConstants.KEY_G, cat));
        clearKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.bypass_mod.clear", InputConstants.Type.KEYSYM, InputConstants.KEY_O, cat));

        ClientTickEvents.START_CLIENT_TICK.register(mc -> Freecam.preTick());

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (freecamKey.consumeClick()) {
                Freecam.toggle();
                say("Freecam " + (Freecam.on ? "AN" : "AUS"));
            }
            while (swingKey.consumeClick()) {
                Cfg.swingOn = !Cfg.swingOn;
                say("Slow Swing " + (Cfg.swingOn ? "AN" : "AUS"));
            }
            Freecam.frame();
            while (playerKey.consumeClick()) {
                Cfg.playerOn = !Cfg.playerOn;
                say("Player Bypass " + (Cfg.playerOn ? "AN" : "AUS"));
            }
            while (airKey.consumeClick()) {
                Cfg.airOn = !Cfg.airOn;
                say("Air Bypass " + (Cfg.airOn ? "AN" : "AUS"));
            }
            while (clearKey.consumeClick()) {
                playerMarks.clear();
                airMarks = new ArrayList<>();
                airCache.clear();
                say("Alle Markierungen geloescht");
            }
            if (mc.player == null || mc.level == null) {
                return;
            }
            tick++;
            if (Cfg.playerOn) {
                scanPlayers(mc);
            }
            if (Cfg.airOn && tick % 20 == 0) {
                scanAir(mc);
            }
        });

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(ID, "overlay"),
            (g, counter) -> render(g, counter.getGameTimeDeltaPartialTick(false)));
    }

    static void say(String t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal("[Bypass] " + t), false);
        }
    }

    private static void scanPlayers(Minecraft mc) {
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive()) {
                continue;
            }
            int cx = Math.floorDiv((int) Math.floor(p.getX()), 16);
            int cz = Math.floorDiv((int) Math.floor(p.getZ()), 16);
            String n = p.getName().getString();
            int[] old = playerMarks.get(n);
            if (old == null || old[0] != cx || old[1] != cz) {
                playerMarks.put(n, new int[] {cx, cz});
                say(n + ": Chunk " + cx + "/" + cz + "  (X " + cx * 16 + " bis " + (cx * 16 + 15) + ", Z " + cz * 16 + " bis " + (cz * 16 + 15) + ")");
            }
        }
    }

    /** Luftbloecke im Tiefenbereich zaehlen; nur wenige Chunks pro Lauf neu, der Rest aus dem Zwischenspeicher. */
    private static int airCount(LevelChunk ch) {
        int n = 0;
        int minY = ch.getMinY();
        var secs = ch.getSections();
        for (int i = 0; i < secs.length; i++) {
            var sec = secs[i];
            int base = minY + i * 16;
            if (sec == null || base + 15 < Cfg.airFrom || base > Cfg.airTo) {
                continue;
            }
            if (sec.hasOnlyAir()) {
                n += 16 * 16 * Math.max(0, Math.min(base + 15, Cfg.airTo) - Math.max(base, Cfg.airFrom) + 1);
                continue;
            }
            for (int y = 0; y < 16; y++) {
                int wy = base + y;
                if (wy < Cfg.airFrom || wy > Cfg.airTo) {
                    continue;
                }
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        if (sec.getBlockState(x, y, z).isAir()) {
                            n++;
                        }
                    }
                }
            }
        }
        return n;
    }

    private static void scanAir(Minecraft mc) {
        scanNo++;
        if (airCache.size() > 6000) {
            airCache.clear();
        }
        int budget = 24;
        int r = Math.max(2, mc.options.getEffectiveRenderDistance());
        int cx0 = mc.player.getBlockX() >> 4, cz0 = mc.player.getBlockZ() >> 4;
        List<int[]> hits = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                LevelChunk ch = mc.level.getChunkSource().getChunkNow(cx0 + dx, cz0 + dz);
                if (ch == null) {
                    continue;
                }
                long key = ch.getPos().toLong();
                int[] c = airCache.get(key);
                if (c == null || (scanNo - c[1] >= 30 && budget > 0)) {
                    if (budget <= 0) {
                        continue;
                    }
                    budget--;
                    c = new int[] {airCount(ch), scanNo};
                    airCache.put(key, c);
                }
                if (c[0] >= Cfg.airMin && c[0] <= Cfg.airMax) {
                    hits.add(new int[] {cx0 + dx, cz0 + dz, c[0]});
                }
            }
        }
        hits.sort((a, b) -> Integer.compare(b[2], a[2]));
        airMarks = new ArrayList<>(hits.subList(0, Math.min(Cfg.maxMarks, hits.size())));
    }

    private static void label(GuiGraphics g, Minecraft mc, String text, double cx, double y, int color) {
        int w = mc.font.width(text);
        g.fill((int) cx - w / 2 - 2, (int) y - 1, (int) cx + w / 2 + 2, (int) y + 9, 0x90000000);
        g.drawString(mc.font, text, (int) cx - w / 2, (int) y, color, false);
    }

    private static void render(GuiGraphics g, float pt) {
        Minecraft mc = Minecraft.getInstance();
        Freecam.frame();
        if (mc.player == null || mc.level == null || mc.options.hideGui) {
            return;
        }
        Proj pr = Gfx.proj(pt);
        if (pr != null) {
            if (Cfg.playerOn) {
                for (var e : playerMarks.entrySet()) {
                    int[] m = e.getValue();
                    Gfx.column(g, pr, m[0], m[1], Cfg.bottomY, Cfg.topY, RED);
                    double[] s = pr.project(m[0] * 16 + 8, mc.player.getEyeY(), m[1] * 16 + 8);
                    if (s != null) {
                        label(g, mc, e.getKey(), s[0], s[1], RED);
                    }
                }
            }
            if (Cfg.airOn) {
                for (int[] m : airMarks) {
                    Gfx.column(g, pr, m[0], m[1], Cfg.bottomY, Cfg.topY, ORANGE);
                    double[] s = pr.project(m[0] * 16 + 8, mc.player.getEyeY(), m[1] * 16 + 8);
                    if (s != null) {
                        label(g, mc, "Luft " + m[2], s[0], s[1], ORANGE);
                    }
                }
            }
        }
        int y = 6;
        String[] lines = {
            "Player Bypass [B]: " + (Cfg.playerOn ? "AN" : "AUS") + "  (" + playerMarks.size() + " Chunks)",
            "Air Bypass [N]: " + (Cfg.airOn ? "AN" : "AUS") + "  (" + airMarks.size() + " Chunks)",
            "Freecam [V]: " + (Freecam.on ? "AN" : "AUS") + "   Slow Swing [G]: " + (Cfg.swingOn ? "AN" : "AUS"),
            "[O] alles loeschen"
        };
        for (String s : lines) {
            int w = mc.font.width(s);
            g.fill(2, y - 1, 8 + w, y + 10, 0x99101319);
            g.fill(2, y - 1, 4, y + 10, RED);
            g.drawString(mc.font, s, 7, y, 0xFFE8EBF2, false);
            y += 12;
        }
    }
}
