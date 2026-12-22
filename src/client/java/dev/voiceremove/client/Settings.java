package dev.voiceremove.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.voiceremove.VoiceRemove;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** config/voiceremove: settings.json, aliases.txt and the speech models. */
final class Settings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("voiceremove");

    String language = "en";
    int radius = 32;
    boolean wholeWorld = false;

    static Settings load() {
        try {
            Files.createDirectories(DIR.resolve("models/en"));
            Files.createDirectories(DIR.resolve("models/ar"));
            Path f = DIR.resolve("settings.json");
            if (Files.exists(f)) {
                Settings s = GSON.fromJson(Files.readString(f), Settings.class);
                if (s != null) return s;
            }
        } catch (IOException | RuntimeException e) {
            VoiceRemove.LOG.warn("Settings not loaded", e);
        }
        return new Settings();
    }

    void save() {
        try {
            Files.writeString(DIR.resolve("settings.json"), GSON.toJson(this));
        } catch (IOException e) {
            VoiceRemove.LOG.warn("Settings not saved", e);
        }
    }

    /** Lines of "spoken phrase = namespace:block". */
    static Map<String, String> aliases() {
        Path f = DIR.resolve("aliases.txt");
        Map<String, String> map = new LinkedHashMap<>();
        try {
            if (!Files.exists(f)) {
                Files.writeString(f, "حجر = minecraft:stone\nتراب = minecraft:dirt\nرمل = minecraft:sand\n");
            }
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                String[] p = line.split("=", 2);
                if (p.length == 2 && !line.startsWith("#")) map.put(p[0].trim(), p[1].trim());
            }
        } catch (IOException e) {
            VoiceRemove.LOG.warn("Aliases not loaded", e);
        }
        return map;
    }

    static void addAlias(String spoken, String id) throws IOException {
        aliases();
        Files.writeString(DIR.resolve("aliases.txt"), "\n" + spoken + " = " + id + "\n", StandardOpenOption.APPEND);
    }
}
