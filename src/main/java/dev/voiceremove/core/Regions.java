package dev.voiceremove.core;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Lists the chunks that already exist on disk, from the region file headers. */
public final class Regions {
    private static final Pattern NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    public record Chunk(int x, int z) {}

    public static List<Chunk> list(Path regionDir) throws IOException {
        List<Chunk> chunks = new ArrayList<>();
        if (!Files.isDirectory(regionDir)) return chunks;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(regionDir, "*.mca")) {
            for (Path file : files) {
                Matcher m = NAME.matcher(file.getFileName().toString());
                if (!m.matches() || Files.size(file) < 4096) continue;
                int rx = Integer.parseInt(m.group(1)), rz = Integer.parseInt(m.group(2));
                try (DataInputStream in = new DataInputStream(
                        new BufferedInputStream(Files.newInputStream(file)))) {
                    for (int i = 0; i < 1024; i++) {
                        if (in.readInt() != 0) chunks.add(new Chunk(rx * 32 + i % 32, rz * 32 + i / 32));
                    }
                }
            }
        }
        return chunks;
    }
}
