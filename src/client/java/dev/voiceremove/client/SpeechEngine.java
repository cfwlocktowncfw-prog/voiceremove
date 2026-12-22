package dev.voiceremove.client;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import dev.voiceremove.VoiceRemove;
import dev.voiceremove.core.Audio;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** Recognises (offline, with Vosk) the audio that Simple Voice Chat captures. */
final class SpeechEngine {
    /** Simple Voice Chat stops sending frames when you stop talking; this ends the sentence. */
    private static final long SILENCE_MS = 500;

    volatile boolean listening = true;
    private volatile boolean ready;
    private volatile int generation;   // an old worker exits when this changes
    private final BlockingQueue<short[]> frames = new ArrayBlockingQueue<>(500);
    private Thread thread;
    private final Consumer<String> partial, result, status;

    SpeechEngine(Consumer<String> partial, Consumer<String> result, Consumer<String> status) {
        this.partial = partial;
        this.result = result;
        this.status = status;
    }

    /** Called on the voice chat microphone thread: only copy and return. */
    void feed(short[] frame) {
        if (ready && listening) frames.offer(frame.clone());
    }

    /** A model is a folder containing "am" or "conf", directly or one level down. */
    private static Path findModel(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir, 1)) {
            return s.filter(p -> Files.isDirectory(p.resolve("am")) || Files.isDirectory(p.resolve("conf")))
                .findFirst().orElseThrow(() -> new IOException("No speech model in " + dir));
        }
    }

    /** The vocabulary limits English recognition to block names; the Arabic model cannot be limited. */
    synchronized void start(String language, List<String> vocabulary) {
        stop();
        int mine = generation;
        thread = new Thread(() -> run(language, vocabulary, mine), "voiceremove-speech");
        thread.setDaemon(true);
        thread.start();
    }

    synchronized void stop() {
        generation++;
        ready = false;
        frames.clear();
        if (thread != null) {
            try {
                thread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
    }

    private static String grammar(List<String> vocabulary) {
        List<String> phrases = new ArrayList<>(vocabulary);
        phrases.add("[unk]");                        // anything else
        return new Gson().toJson(phrases);
    }

    private static String field(String json, String name) {
        var o = JsonParser.parseString(json).getAsJsonObject();
        return o.has(name) ? o.get(name).getAsString().trim() : "";
    }

    private void run(String language, List<String> vocabulary, int mine) {
        try {
            status.accept("Loading speech model...");
            Path dir = findModel(Settings.DIR.resolve("models").resolve(language));
            try (Model model = new Model(dir.toString());
                 Recognizer recognizer = language.equals("en") && !vocabulary.isEmpty()
                     ? new Recognizer(model, 16000f, grammar(vocabulary)) : new Recognizer(model, 16000f)) {
                if (generation != mine) return;
                ready = true;
                VoiceRemove.LOG.info("Speech model ready ({})", language);
                status.accept("Ready (" + language + "). Talk in Simple Voice Chat.");
                boolean speaking = false;
                while (generation == mine) {
                    short[] frame = frames.poll(SILENCE_MS, TimeUnit.MILLISECONDS);
                    if (frame != null) {
                        byte[] pcm = Audio.to16k(frame);
                        speaking = true;
                        if (recognizer.acceptWaveForm(pcm, pcm.length)) {
                            emit(field(recognizer.getResult(), "text"));
                        } else {
                            partial.accept(field(recognizer.getPartialResult(), "partial"));
                        }
                    } else if (speaking) {
                        emit(field(recognizer.getFinalResult(), "text"));
                        speaking = false;
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError e) {
            VoiceRemove.LOG.error("Speech engine", e);
            status.accept("Speech error: " + e.getMessage());
        }
    }

    private void emit(String text) {
        String words = text.replace("[unk]", " ").trim();
        if (!words.isEmpty()) result.accept(words);
    }
}
