package de.bypass;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import net.fabricmc.loader.api.FabricLoader;

/** Einstellungen aus config/bypass_mod.properties (wird beim ersten Start angelegt). */
final class Cfg {
    static int topY = 80;          // Oberkante der roten Saeule
    static int bottomY = -8;       // Unterkante = Anfang der Deepslate-Schicht
    static int airFrom = -60;      // Air Bypass: von dieser Hoehe ...
    static int airTo = -9;         // ... bis zu dieser Hoehe wird nach Hohlraeumen gesucht
    static int airMin = 40;        // mindestens so viele Luftbloecke im Bereich
    static int airMax = 2500;      // hoechstens so viele (riesige Hoehlen ausblenden)
    static int maxMarks = 12;      // so viele Air-Chunks maximal anzeigen (die staerksten)
    static double freecamSpeed = 12; // Freecam-Tempo (Bloecke pro Sekunde)
    static double swingFactor = 2.5; // Slow Swing: 1 = normal, 2.5 = 2,5x so langsam
    static boolean swingOn = true;
    static boolean playerOn = true;
    static boolean airOn = true;

    static void load() {
        Path p = FabricLoader.getInstance().getConfigDir().resolve("bypass_mod.properties");
        Properties pr = new Properties();
        try {
            if (Files.exists(p)) {
                try (var in = Files.newInputStream(p)) {
                    pr.load(in);
                }
            } else {
                pr.setProperty("topY", String.valueOf(topY));
                pr.setProperty("bottomY", String.valueOf(bottomY));
                pr.setProperty("airFrom", String.valueOf(airFrom));
                pr.setProperty("airTo", String.valueOf(airTo));
                pr.setProperty("airMin", String.valueOf(airMin));
                pr.setProperty("airMax", String.valueOf(airMax));
                pr.setProperty("maxMarks", String.valueOf(maxMarks));
                pr.setProperty("freecamSpeed", String.valueOf(freecamSpeed));
                pr.setProperty("swingFactor", String.valueOf(swingFactor));
                try (var out = Files.newOutputStream(p)) {
                    pr.store(out, "Bypass Mod: Hoehen (Y) und Grenzen fuer den Air Bypass");
                }
            }
        } catch (Exception ignored) {
            // Standardwerte
        }
        topY = i(pr, "topY", topY);
        bottomY = i(pr, "bottomY", bottomY);
        airFrom = i(pr, "airFrom", airFrom);
        airTo = i(pr, "airTo", airTo);
        airMin = i(pr, "airMin", airMin);
        airMax = i(pr, "airMax", airMax);
        maxMarks = i(pr, "maxMarks", maxMarks);
        freecamSpeed = i(pr, "freecamSpeed", (int) freecamSpeed);
        try {
            swingFactor = Double.parseDouble(pr.getProperty("swingFactor", String.valueOf(swingFactor)).trim());
        } catch (NumberFormatException ignored) {
            // Standardwert
        }
        swingFactor = Math.max(1.0, Math.min(6.0, swingFactor));
    }

    private static int i(Properties p, String k, int d) {
        try {
            return Integer.parseInt(p.getProperty(k, String.valueOf(d)).trim());
        } catch (NumberFormatException e) {
            return d;
        }
    }

    private Cfg() {
    }
}
