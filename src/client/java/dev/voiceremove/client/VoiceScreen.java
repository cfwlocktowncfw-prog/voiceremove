package dev.voiceremove.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;

final class VoiceScreen extends Screen {
    private static final int[] RADII = {8, 16, 32, 64, 128, 256, 512};
    private final VoiceRemoveClient mod;
    private EditBox alias;

    VoiceScreen(VoiceRemoveClient mod) {
        super(Component.literal("Voice Remove"));
        this.mod = mod;
    }

    private boolean arabic() { return mod.settings.language.equals("ar"); }

    private String t(String en, String ar) { return arabic() ? ar : en; }

    private void button(String label, int column, int row, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
            .bounds(width / 2 - 155 + column * 160, 30 + row * 22, 150, 20).build());
    }

    @Override
    protected void init() {
        Settings s = mod.settings;
        button(t("Voice commands: ", "الأوامر الصوتية: ") + (mod.speech.listening ? "ON" : "OFF"), 0, 0,
            () -> { mod.toggleMic(); rebuildWidgets(); });
        button(t("Language: English", "اللغة: العربية"), 1, 0, () -> {
            s.language = arabic() ? "en" : "ar";
            mod.restartSpeech();
            rebuildWidgets();
        });
        button(t("Radius: ", "نصف القطر: ") + s.radius, 0, 1, () -> {
            int next = RADII[0];
            for (int r : RADII) if (r > s.radius) { next = r; break; }
            s.radius = next;
            s.save();
            rebuildWidgets();
        });
        button(t("Whole world: ", "العالم كله: ") + (s.wholeWorld ? "ON" : "OFF"), 0, 2, () -> {
            s.wholeWorld = !s.wholeWorld;
            s.save();
            rebuildWidgets();
        });
        button(t("Back up dimension", "نسخ احتياطي"), 1, 2, () -> mod.send("voiceremove backup"));
        button(t("Confirm removal", "تأكيد الحذف"), 0, 3, () -> mod.send("voiceremove confirm"));
        button(t("Cancel", "إلغاء"), 1, 3, () -> mod.send("voiceremove cancel"));
        button(t("Undo last removal", "تراجع"), 0, 4, () -> mod.send("voiceremove undo"));
        button(t("Reload block names", "تحديث الأسماء"), 1, 4, mod::buildDictionary);

        alias = new EditBox(font, width / 2 - 155, 140, 230, 20, Component.literal("alias"));
        alias.setMaxLength(120);
        alias.setHint(Component.literal("name = minecraft:block"));
        addRenderableWidget(alias);
        addRenderableWidget(Button.builder(Component.literal(t("Add alias", "إضافة اسم")), b -> {
            String[] p = alias.getValue().split("=", 2);
            if (p.length != 2) return;
            try {
                Settings.addAlias(p[0].trim(), p[1].trim());
                mod.buildDictionary();
                mod.restartSpeech();
                alias.setValue("");
            } catch (IOException e) {
                mod.status = "Alias not saved: " + e.getMessage();
            }
        }).bounds(width / 2 + 80, 140, 75, 20).build());

        for (int i = 0; i < Math.min(3, mod.candidates.size()); i++) {
            String id = mod.candidates.get(i);
            addRenderableWidget(Button.builder(Component.literal(id), b -> mod.request(id))
                .bounds(width / 2 - 100, 166 + i * 22, 200, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFFFF);
        String[] lines = {mod.status, "Heard: " + mod.heard, "Block: " + mod.detected, mod.server};
        for (int i = 0; i < lines.length; i++) {
            graphics.drawCenteredString(font, Component.literal(lines[i]), width / 2, height - 48 + i * 11, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
