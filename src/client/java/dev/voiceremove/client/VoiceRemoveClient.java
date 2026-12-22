package dev.voiceremove.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.voiceremove.VoiceRemove;
import dev.voiceremove.VoicechatBridge;
import dev.voiceremove.core.BlockMatcher;
import dev.voiceremove.core.Text;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Map;

public final class VoiceRemoveClient implements ClientModInitializer {

    Settings settings;
    SpeechEngine speech;
    private BlockMatcher matcher;
    String heard = "", detected = "", status = "Waiting for speech model", server = "";
    List<String> candidates = List.of();
    private long visibleUntil;
    private KeyMapping mic, menu, confirm;

    @Override
    public void onInitializeClient() {
        settings = Settings.load();
        Minecraft mc = Minecraft.getInstance();
        speech = new SpeechEngine(
            text -> mc.execute(() -> { if (!text.isEmpty()) { heard = text; show(); } }),
            text -> mc.execute(() -> recognised(text)),
            text -> mc.execute(() -> { status = text; show(); }));

        VoicechatBridge.microphone = speech::feed;

        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("voiceremove", "keys"));
        mic = key("mic", GLFW.GLFW_KEY_K, category);
        menu = key("menu", GLFW.GLFW_KEY_J, category);
        confirm = key("confirm", GLFW.GLFW_KEY_Y, category);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (mic.consumeClick()) toggleMic();
            while (menu.consumeClick()) client.setScreen(new VoiceScreen(this));
            while (confirm.consumeClick()) send("voiceremove confirm");
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            buildDictionary();
            startSpeech();
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> speech.stop());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> speech.stop());
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String text = message.getString();
            if (text.startsWith(VoiceRemove.PREFIX)) {
                server = text.substring(VoiceRemove.PREFIX.length());
                show();
            }
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("voiceremove", "hud"), (graphics, delta) -> {
            if (mc.screen != null || (System.currentTimeMillis() > visibleUntil)) return;
            String[] lines = {
                (speech.listening ? "[VOICE ON] " : "[VOICE OFF] ") + status,
                "Heard: " + heard, "Block: " + detected, server};
            for (int i = 0; i < lines.length; i++) {
                graphics.drawString(mc.font, Component.literal(lines[i]), 6, 6 + i * 11, 0xFFFFFFFF);
            }
        });
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        return KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.voiceremove." + name, InputConstants.Type.KEYSYM, code, category));
    }

    void show() { visibleUntil = System.currentTimeMillis() + 10_000; }

    void toggleMic() {
        speech.listening = !speech.listening;
        show();
    }

    void restartSpeech() {
        settings.save();
        startSpeech();
    }

    private void startSpeech() {
        speech.start(settings.language, matcher == null ? List.of() : matcher.englishVocabulary());
    }

    /** Names for every registered block, vanilla and modded, in English and Arabic. */
    void buildDictionary() {
        var resources = Minecraft.getInstance().getResourceManager();
        ClientLanguage english = ClientLanguage.loadFrom(resources, List.of("en_us"), false);
        ClientLanguage arabic = ClientLanguage.loadFrom(resources, List.of("ar_sa"), true);
        BlockMatcher m = new BlockMatcher();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block.defaultBlockState().isAir()) continue;
            String key = block.getDescriptionId();
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            m.addBlock(id, english.getOrDefault(key));
            if (arabic.has(key)) m.addName(id, arabic.getOrDefault(key));
        }
        for (Map.Entry<String, String> a : Settings.aliases().entrySet()) m.addAlias(a.getKey(), a.getValue());
        matcher = m;
    }

    private void recognised(String text) {
        heard = text;
        show();
        String normal = Text.normalize(text);
        if (normal.equals("undo") || normal.equals("تراجع")) {
            send("voiceremove undo");
            return;
        }
        if (normal.equals("cancel") || normal.equals("stop") || normal.equals("الغاء") || normal.equals("توقف")) {
            send("voiceremove cancel");
            return;
        }
        if (matcher == null) return;
        var match = matcher.match(text);
        VoiceRemove.LOG.info("Heard '{}' -> {}", text, match.map(x -> x.candidates().toString()).orElse("no block"));
        candidates = List.of();
        if (match.isEmpty()) {
            detected = "(no block matched)";
        } else if (match.get().ambiguous()) {
            candidates = match.get().candidates();
            detected = "Unsure: " + String.join(" / ", candidates) + "  (press J to pick)";
        } else {
            request(match.get().blockId());
        }
    }

    /** Only asks; nothing is removed until the player confirms. */
    void request(String id) {
        detected = id;
        send("voiceremove request " + id + (settings.wholeWorld ? " world" : " " + settings.radius));
    }

    void send(String command) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.connection.sendCommand(command);
        show();
    }
}
