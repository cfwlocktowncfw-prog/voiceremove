package dev.voiceremove;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.voiceremove.core.Journal;
import dev.voiceremove.core.Regions;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.TagValueInput;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** Removal, undo and backup jobs. */
final class Jobs {
    interface Factory { Job create() throws IOException; }

    private static final long TICK_BUDGET_NANOS = 10_000_000L;
    private static final int BATCH = 256;
    /** Send to clients | keep neighbour shapes | no drops | skip block entity side effects. */
    private static final int FLAGS = 2 | 16 | 32 | 256;

    private static Path dataDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("voiceremove");
    }

    private static Path regionDir(ServerLevel level) {
        Path root = level.getServer().getWorldPath(LevelResource.ROOT);
        if (level.dimension() == Level.OVERWORLD) return root.resolve("region");
        if (level.dimension() == Level.NETHER) return root.resolve("DIM-1").resolve("region");
        if (level.dimension() == Level.END) return root.resolve("DIM1").resolve("region");
        String[] id = level.dimension().identifier().toString().split(":", 2);
        return root.resolve("dimensions").resolve(id[0]).resolve(id[1]).resolve("region");
    }

    private static String newName() {
        return String.format("%015d", System.currentTimeMillis());
    }

    static Factory remove(ServerPlayer player, Block target, int radius) {
        return () -> new Remove(player, target, radius);
    }

    private static final class Remove extends Job {
        private final ServerLevel level;
        private final BlockPos centre;
        private final int radius;
        private final Set<Block> targets = new HashSet<>();
        private final Deque<Regions.Chunk> chunks = new ArrayDeque<>();
        private final Deque<BlockPos> found = new ArrayDeque<>();
        private final Journal.Writer journal;
        private final Path journalFile;
        private boolean journalled;
        private final Set<String> backedUp = new HashSet<>();
        private final Path backupDir;
        private long removed, skipped, lastReport;

        Remove(ServerPlayer player, Block target, int radius) throws IOException {
            super(player.getUUID());
            this.level = (ServerLevel) player.level();
            this.centre = player.blockPosition();
            this.radius = radius;
            MinecraftServer server = level.getServer();
            // Variants sharing one name (torch / wall torch) are removed together.
            for (Block b : BuiltInRegistries.BLOCK) {
                if (b.getDescriptionId().equals(target.getDescriptionId())) targets.add(b);
            }

            Set<Regions.Chunk> list = new LinkedHashSet<>();
            if (radius < 0) {
                server.saveEverything(true, true, false);
                list.addAll(Regions.list(regionDir(level)));
            } else {
                Set<Regions.Chunk> onDisk = new HashSet<>(Regions.list(regionDir(level)));
                for (int x = (centre.getX() - radius) >> 4; x <= (centre.getX() + radius) >> 4; x++) {
                    for (int z = (centre.getZ() - radius) >> 4; z <= (centre.getZ() + radius) >> 4; z++) {
                        Regions.Chunk c = new Regions.Chunk(x, z);
                        // Only chunks that already exist: never generate new terrain.
                        if (onDisk.contains(c) || level.getChunkSource().hasChunk(x, z)) list.add(c);
                    }
                }
            }
            chunks.addAll(list);
            String name = newName();
            backupDir = dataDir(server).resolve("backups").resolve(name);
            journalFile = dataDir(server).resolve("journals").resolve(name + ".vrj");
            journal = new Journal.Writer(journalFile,
                level.dimension().identifier().toString());
        }

        @Override
        boolean tick(MinecraftServer server) throws Exception {
            ServerPlayer player = server.getPlayerList().getPlayer(owner);
            if (player == null) return true;                 // stop when the requester leaves
            long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
            int loads = 0;
            while (System.nanoTime() < deadline) {
                if (!found.isEmpty()) {
                    removeBatch(player);
                } else if (!chunks.isEmpty() && loads++ < 4) {
                    scan(chunks.poll());
                } else {
                    break;
                }
            }
            if (chunks.isEmpty() && found.isEmpty()) {
                VoiceRemove.tell(player, "Done. Removed " + removed + " blocks"
                    + (skipped > 0 ? ", skipped " + skipped + " protected" : "") + ".");
                return true;
            }
            if (System.currentTimeMillis() - lastReport > 2000) {
                lastReport = System.currentTimeMillis();
                VoiceRemove.tell(player, "Removed " + removed + ", chunks left " + chunks.size());
            }
            return false;
        }

        private void scan(Regions.Chunk pos) throws IOException {
            if (radius < 0) backupRegion(pos);
            LevelChunk chunk = level.getChunk(pos.x(), pos.z());
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                LevelChunkSection section = sections[i];
                if (section.hasOnlyAir() || !section.maybeHas(s -> targets.contains(s.getBlock()))) continue;
                int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    if (!targets.contains(section.getBlockState(x, y, z).getBlock())) continue;
                    int wx = pos.x() * 16 + x, wz = pos.z() * 16 + z;
                    if (radius >= 0 && (Math.abs(wx - centre.getX()) > radius
                            || Math.abs(wz - centre.getZ()) > radius)) continue;
                    found.add(new BlockPos(wx, baseY + y, wz));
                }
            }
        }

        /** Copies a region file before the first change inside it (whole-world mode). */
        private void backupRegion(Regions.Chunk pos) throws IOException {
            String file = "r." + (pos.x() >> 5) + "." + (pos.z() >> 5) + ".mca";
            if (!backedUp.add(file)) return;
            Path source = regionDir(level).resolve(file);
            if (Files.exists(source)) {
                Files.createDirectories(backupDir);
                Files.copy(source, backupDir.resolve(file));
            }
        }

        private void removeBatch(ServerPlayer player) throws IOException {
            List<BlockPos> batch = new ArrayList<>(BATCH);
            while (!found.isEmpty() && batch.size() < BATCH) {
                BlockPos pos = found.poll();
                BlockState state = level.getBlockState(pos);
                if (!targets.contains(state.getBlock())) continue;
                BlockEntity be = level.getBlockEntity(pos);
                if (!level.mayInteract(player, pos)
                        || !PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, be)) {
                    skipped++;
                    continue;
                }
                journal.add(new Journal.Entry(pos.getX(), pos.getY(), pos.getZ(), BlockStateParser.serialize(state),
                    be == null ? null : be.saveWithoutMetadata(level.registryAccess()).toString()));
                batch.add(pos);
                journalled = true;
            }
            journal.flush();                                 // undo data is on disk before any change
            for (BlockPos pos : batch) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof Clearable c) c.clearContent();   // no dropped or duplicated items
                if (level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS)) removed++;
            }
        }

        @Override public void close() throws IOException {
            journal.close();
            if (!journalled) Files.delete(journalFile);      // nothing to undo
        }
    }

    static Factory undo(ServerPlayer player) {
        return () -> new Undo(player);
    }

    private static final class Undo extends Job {
        private final Path file;
        private final Journal.Reader journal;
        private final ServerLevel level;
        private long restored, kept;

        Undo(ServerPlayer player) throws IOException {
            super(player.getUUID());
            MinecraftServer server = ((ServerLevel) player.level()).getServer();
            Path dir = dataDir(server).resolve("journals");
            if (!Files.isDirectory(dir)) throw new IOException("nothing to undo");
            try (Stream<Path> s = Files.list(dir)) {
                file = s.filter(p -> p.toString().endsWith(".vrj")).max(Comparator.naturalOrder())
                    .orElseThrow(() -> new IOException("nothing to undo"));
            }
            journal = new Journal.Reader(file);
            ServerLevel match = null;
            for (ServerLevel l : server.getAllLevels()) {
                if (l.dimension().identifier().toString().equals(journal.dimension)) match = l;
            }
            if (match == null) throw new IOException("dimension not loaded: " + journal.dimension);
            level = match;
        }

        @Override
        boolean tick(MinecraftServer server) throws Exception {
            long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
            for (int i = 0; i < BATCH && System.nanoTime() < deadline; i++) {
                Journal.Entry e = journal.next();
                if (e == null) {
                    journal.close();
                    Files.move(file, file.resolveSibling(file.getFileName() + ".undone"));
                    ServerPlayer p = server.getPlayerList().getPlayer(owner);
                    if (p != null) VoiceRemove.tell(p, "Undo done. Restored " + restored
                        + (kept > 0 ? ", left " + kept + " positions that are no longer empty" : "") + ".");
                    return true;
                }
                restore(e);
            }
            return false;
        }

        private void restore(Journal.Entry e) throws CommandSyntaxException {
            BlockPos pos = new BlockPos(e.x(), e.y(), e.z());
            if (!level.getBlockState(pos).isAir()) {        // never overwrite newer building
                kept++;
                return;
            }
            BlockState state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, e.state(), false).blockState();
            if (!level.setBlock(pos, state, FLAGS)) return;
            restored++;
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null && e.nbt() != null) {
                be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING,
                    level.registryAccess(), TagParser.parseCompoundFully(e.nbt())));
                be.setChanged();
                level.sendBlockUpdated(pos, state, state, 2);
            }
        }

        @Override public void close() throws IOException { journal.close(); }
    }

    static Factory backup(ServerPlayer player) {
        return () -> new Backup(player);
    }

    /** Copies the region files of the current dimension, one per tick. */
    private static final class Backup extends Job {
        private final Deque<Path> files = new ArrayDeque<>();
        private final Path target;

        Backup(ServerPlayer player) throws IOException {
            super(player.getUUID());
            ServerLevel level = (ServerLevel) player.level();
            level.getServer().saveEverything(true, true, false);
            target = dataDir(level.getServer()).resolve("backups").resolve(newName());
            Files.createDirectories(target);
            try (DirectoryStream<Path> s = Files.newDirectoryStream(regionDir(level), "*.mca")) {
                s.forEach(files::add);
            }
        }

        @Override
        boolean tick(MinecraftServer server) throws IOException {
            Path f = files.poll();
            if (f != null) Files.copy(f, target.resolve(f.getFileName()));
            if (!files.isEmpty()) return false;
            ServerPlayer p = server.getPlayerList().getPlayer(owner);
            if (p != null) VoiceRemove.tell(p, "Backup saved in world/voiceremove/backups/" + target.getFileName());
            return true;
        }
    }
}
