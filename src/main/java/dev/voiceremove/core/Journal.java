package dev.voiceremove.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** On-disk record of removed blocks, used for undo. Written and flushed before blocks change. */
public final class Journal {
    private static final int MAGIC = 0x56524A31;

    public record Entry(int x, int y, int z, String state, String nbt) {}

    public static final class Writer implements Closeable {
        private final DataOutputStream out;

        public Writer(Path file, String dimension) throws IOException {
            Files.createDirectories(file.getParent());
            out = new DataOutputStream(new BufferedOutputStream(
                Files.newOutputStream(file, StandardOpenOption.CREATE_NEW)));
            out.writeInt(MAGIC);
            out.writeUTF(dimension);
            out.flush();
        }

        public void add(Entry e) throws IOException {
            out.writeInt(e.x()); out.writeInt(e.y()); out.writeInt(e.z());
            out.writeUTF(e.state());
            byte[] nbt = e.nbt() == null ? new byte[0] : e.nbt().getBytes(StandardCharsets.UTF_8);
            out.writeInt(nbt.length);
            out.write(nbt);
        }

        public void flush() throws IOException { out.flush(); }
        @Override public void close() throws IOException { out.close(); }
    }

    public static final class Reader implements Closeable {
        private final DataInputStream in;
        public final String dimension;

        public Reader(Path file) throws IOException {
            in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)));
            if (in.readInt() != MAGIC) throw new IOException("Not a journal: " + file);
            dimension = in.readUTF();
        }

        /** Returns null at the end, including a record cut short by a crash. */
        public Entry next() throws IOException {
            try {
                int x = in.readInt(), y = in.readInt(), z = in.readInt();
                String state = in.readUTF();
                byte[] nbt = new byte[in.readInt()];
                in.readFully(nbt);
                return new Entry(x, y, z, state,
                    nbt.length == 0 ? null : new String(nbt, StandardCharsets.UTF_8));
            } catch (EOFException end) {
                return null;
            }
        }

        @Override public void close() throws IOException { in.close(); }
    }
}
