package dev.voiceremove;

import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/** Work spread over server ticks. */
abstract class Job implements AutoCloseable {
    final UUID owner;

    Job(UUID owner) { this.owner = owner; }

    /** Does a slice of work; returns true when finished. */
    abstract boolean tick(MinecraftServer server) throws Exception;

    @Override public void close() throws Exception {}
}
