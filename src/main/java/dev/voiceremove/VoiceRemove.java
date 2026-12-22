package dev.voiceremove;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server side: commands, confirmation and the job queue. Also runs inside single-player. */
public final class VoiceRemove implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("voiceremove");
    public static final String PREFIX = "[VoiceRemove] ";

    private record Pending(Block block, int radius, long expires) {}

    private final Map<UUID, Pending> pending = new HashMap<>();
    private Job job;

    static void tell(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal(PREFIX + message));
    }

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (job == null) return;
            try {
                if (job.tick(server)) end();
            } catch (Exception e) {
                LOG.error("Job failed", e);
                ServerPlayer p = server.getPlayerList().getPlayer(job.owner);
                if (p != null) tell(p, "Stopped by an error: " + e.getMessage() + " (see server log)");
                end();
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (job != null) end();
            pending.clear();
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(
            Commands.literal("voiceremove")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("request")
                    .then(Commands.argument("block", IdentifierArgument.id())
                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.BLOCK.keySet(), b))
                        .then(Commands.literal("world").executes(c -> request(c, -1)))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 512))
                            .executes(c -> request(c, IntegerArgumentType.getInteger(c, "radius"))))))
                .then(Commands.literal("confirm").executes(this::confirm))
                .then(Commands.literal("cancel").executes(this::cancel))
                .then(Commands.literal("undo").executes(c -> start(c, Jobs.undo(c.getSource().getPlayerOrException()))))
                .then(Commands.literal("backup").executes(c -> start(c, Jobs.backup(c.getSource().getPlayerOrException()))))));
    }

    private void end() {
        try {
            job.close();
        } catch (Exception e) {
            LOG.error("Closing job", e);
        }
        job = null;
    }

    private int request(CommandContext<CommandSourceStack> c, int radius) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Identifier id = IdentifierArgument.getId(c, "block");
        Block block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (block == null || block.defaultBlockState().isAir()) {
            tell(player, "Unknown block: " + id);
            return 0;
        }
        pending.put(player.getUUID(), new Pending(block, radius, System.currentTimeMillis() + 30_000));
        tell(player, "Detected " + id + ". Remove it from " + (radius < 0
            ? "EVERY GENERATED CHUNK of this dimension" : "a radius of " + radius + " blocks")
            + "? Press Y or run /voiceremove confirm (30 s).");
        return 1;
    }

    private int confirm(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Pending p = pending.remove(player.getUUID());
        if (p == null || p.expires() < System.currentTimeMillis()) {
            tell(player, "Nothing to confirm.");
            return 0;
        }
        return start(c, Jobs.remove(player, p.block(), p.radius()));
    }

    private int cancel(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        pending.remove(player.getUUID());
        if (job != null) end();
        tell(player, "Cancelled. Blocks already removed can be restored with undo.");
        return 1;
    }

    private int start(CommandContext<CommandSourceStack> c, Jobs.Factory factory) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (job != null) {
            tell(player, "Another job is running. Wait or cancel it.");
            return 0;
        }
        try {
            job = factory.create();
            tell(player, "Started.");
            return 1;
        } catch (Exception e) {
            LOG.error("Could not start job", e);
            tell(player, "Could not start: " + e.getMessage());
            return 0;
        }
    }
}
