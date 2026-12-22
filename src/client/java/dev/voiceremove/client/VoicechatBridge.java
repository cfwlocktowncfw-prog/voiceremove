package dev.voiceremove.client;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;

/** Simple Voice Chat plugin: listens to our own microphone audio without changing it. */
public final class VoicechatBridge implements VoicechatPlugin {
    @Override
    public String getPluginId() {
        return "voiceremove";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(ClientSoundEvent.class, event -> {
            VoiceRemoveClient mod = VoiceRemoveClient.instance;
            if (mod != null && mod.speech != null) mod.speech.feed(event.getRawAudio());
        });
    }
}
