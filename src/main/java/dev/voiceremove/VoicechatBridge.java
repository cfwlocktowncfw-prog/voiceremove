package dev.voiceremove;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;

import java.util.function.Consumer;

/**
 * Simple Voice Chat plugin. It loads on dedicated servers too, so it must not touch client classes.
 * The client sets {@link #microphone} to receive its own audio.
 */
public final class VoicechatBridge implements VoicechatPlugin {
    public static volatile Consumer<short[]> microphone = frame -> {};

    @Override
    public String getPluginId() {
        return "voiceremove";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(ClientSoundEvent.class, event -> microphone.accept(event.getRawAudio()));
    }
}
