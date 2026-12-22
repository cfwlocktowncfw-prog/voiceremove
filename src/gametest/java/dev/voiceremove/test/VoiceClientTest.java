package dev.voiceremove.test;

import dev.voiceremove.VoicechatBridge;
import dev.voiceremove.core.BlockMatcher;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

/** Speaks "gold block" into the voice chat hook and checks the block really disappears. */
@SuppressWarnings("UnstableApiUsage")
public final class VoiceClientTest implements FabricClientGameTest {
    private static void say(String s) { System.out.println("VRTEST " + s); }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        say("ok: " + what);
    }

    private static void copy(Path from, Path to) {
        try (Stream<Path> s = Files.walk(from)) {
            for (Path p : s.toList()) {
                Path target = to.resolve(from.relativize(p));
                if (Files.isDirectory(p)) Files.createDirectories(target);
                else Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        List<String> chat = new CopyOnWriteArrayList<>();
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> chat.add(message.getString()));
        copy(Path.of(System.getenv("VR_MODEL")),
            FabricLoader.getInstance().getConfigDir().resolve("voiceremove/models/en"));

        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender();
            context.waitTicks(300);                                   // speech model loads
            world.getServer().runCommand("op @a");
            BlockPos gold = world.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().get(0);
                BlockPos pos = player.blockPosition().offset(3, 1, 0);
                server.overworld().setBlockAndUpdate(pos, Blocks.GOLD_BLOCK.defaultBlockState());
                return pos;
            });
            context.waitTicks(20);

            byte[] pcm;
            try {
                pcm = Files.readAllBytes(Path.of(System.getenv("VR_AUDIO")));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            for (int at = 0; at + 1920 <= pcm.length; at += 1920) {      // 20 ms frames, as voice chat sends
                short[] frame = new short[960];
                for (int i = 0; i < 960; i++) {
                    frame[i] = (short) ((pcm[at + 2 * i] & 0xff) | (pcm[at + 2 * i + 1] << 8));
                }
                VoicechatBridge.microphone.accept(frame);
            }

            context.waitFor(mc -> chat.stream().anyMatch(m -> m.contains("Detected")), 1200);
            say("chat " + chat);
            check(chat.stream().anyMatch(m -> m.contains("Detected minecraft:gold_block")), "spoken words recognised");
            check(world.getServer().computeOnServer(s -> s.overworld().getBlockState(gold).is(Blocks.GOLD_BLOCK)),
                "block still there before confirmation");
            context.getInput().pressKey(GLFW.GLFW_KEY_Y);
            context.waitFor(mc -> chat.stream().anyMatch(m -> m.contains("Done.")), 600);
            check(world.getServer().computeOnServer(s -> s.overworld().getBlockState(gold).isAir()),
                "block removed after pressing Y");
            context.runOnClient(mc -> mc.player.connection.sendCommand("voiceremove undo"));
            context.waitFor(mc -> chat.stream().anyMatch(m -> m.contains("Undo done")), 600);
            check(world.getServer().computeOnServer(s -> s.overworld().getBlockState(gold).is(Blocks.GOLD_BLOCK)),
                "undo restored it");

            context.getInput().pressKey(GLFW.GLFW_KEY_J);
            context.waitTicks(20);
            check(context.computeOnClient(mc -> mc.screen != null
                && mc.screen.getClass().getSimpleName().equals("VoiceScreen")), "menu opens and draws");
            context.takeScreenshot("voiceremove-menu");
            context.setScreen(() -> null);

            context.runOnClient(mc -> {
                ClientLanguage arabic = ClientLanguage.loadFrom(mc.getResourceManager(), List.of("ar_sa"), true);
                BlockMatcher matcher = new BlockMatcher();
                for (Block block : BuiltInRegistries.BLOCK) {
                    String key = block.getDescriptionId();
                    if (arabic.has(key) && !block.defaultBlockState().isAir()) {
                        matcher.addName(BuiltInRegistries.BLOCK.getKey(block).toString(), arabic.getOrDefault(key));
                    }
                }
                say("arabic names " + matcher.size());
                for (String b : new String[]{"stone", "dirt", "sand", "gold_block", "iron_block", "diamond_ore",
                        "oak_log", "grass_block", "obsidian"}) {
                    String name = arabic.getOrDefault("block.minecraft." + b);
                    var match = matcher.match("احذف " + name);
                    say("ar " + b + " = " + name + " -> " + match.map(BlockMatcher.Match::blockId).orElse("none"));
                }
            });
        }
        say("PASSED");
    }
}
