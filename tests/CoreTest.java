import dev.voiceremove.core.*;
import java.nio.file.*;
import java.util.*;

public class CoreTest {
    static int failed = 0, passed = 0;

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] args) throws Exception {
        BlockMatcher m = new BlockMatcher();
        List<String[]> blocks = Files.readAllLines(Path.of("tests/blocks-1.21.11.tsv")).stream()
            .map(l -> l.split("\t")).toList();
        for (String[] b : blocks) if (!b[0].endsWith(":air")) m.addBlock(b[0], b[1]);

        // Every block must resolve from its own registry id (unique by definition).
        int ids = 0, byName = 0, total = 0;
        List<String> shared = new ArrayList<>();
        for (String[] b : blocks) {
            if (b[0].endsWith(":air")) continue;
            total++;
            String path = b[0].substring(10).replace('_', ' ');
            if (m.match(path).map(r -> r.blockId().equals(b[0])).orElse(false)) ids++;
            if (m.match(b[1]).map(r -> r.blockId().equals(b[0])).orElse(false)) byName++;
            else shared.add(b[0] + "=" + b[1]);
        }
        System.out.println("blocks=" + total + " resolvedById=" + ids + " resolvedByDisplayName=" + byName);
        System.out.println("names not unique in this data: " + shared.size() + " e.g. "
            + shared.subList(0, Math.min(5, shared.size())));

        String[][] cases = {
            {"Grass Block", "grass_block"}, {"Dirt", "dirt"}, {"Diamond Ore", "diamond_ore"},
            {"Oak Log", "oak_log"}, {"remove all oak logs", "oak_log"}, {"Obsidian", "obsidian"},
            {"Sand", "sand"}, {"delete the stone", "stone"}, {"obsidien", "obsidian"},
            {"dimond ore", "diamond_ore"}, {"إيرون بلوك", "iron_block"}, {"ايرون بلوك", "iron_block"}};
        for (String[] c : cases) {
            Optional<BlockMatcher.Match> r = m.match(c[0]);
            check(r.isPresent() && !r.get().ambiguous() && r.get().blockId().equals("minecraft:" + c[1]),
                c[0] + " -> " + r);
        }
        // Arabic names need the game's ar_sa file or an alias.
        m.addAlias("حجر", "minecraft:stone");
        check(m.match("احذف الحجر").map(r -> r.blockId().equals("minecraft:stone")).orElse(false), "ahdhif alhajar");
        check(m.match("hello how are you today").isEmpty(), "unrelated speech is ignored");
        check(m.match("remove all").isEmpty(), "command words alone do nothing");

        System.out.println("Arabic transliteration samples (information only):");
        for (String s : new String[]{"ديرت", "ساند", "ستون", "اوبسيديان", "دايموند اور", "اوك لوج", "جراس بلوك", "جولد بلوك"})
            System.out.println("  " + s + " -> " + m.match(s).map(r ->
                (r.ambiguous() ? "AMBIGUOUS " + r.candidates() : r.blockId())).orElse("no match"));

        Path dir = Files.createTempDirectory("vr");
        Path j = dir.resolve("a.vrj");
        String big = "x".repeat(200_000);
        try (Journal.Writer w = new Journal.Writer(j, "minecraft:overworld")) {
            w.add(new Journal.Entry(-1, -64, 3, "minecraft:stone", null));
            w.add(new Journal.Entry(2, 70, -5, "minecraft:chest[facing=north]", big));
        }
        try (Journal.Reader r = new Journal.Reader(j)) {
            check(r.dimension.equals("minecraft:overworld"), "journal dimension");
            check(r.next().equals(new Journal.Entry(-1, -64, 3, "minecraft:stone", null)), "journal entry 1");
            check(r.next().nbt().equals(big), "journal large nbt");
            check(r.next() == null, "journal end");
        }
        byte[] all = Files.readAllBytes(j);
        Files.write(j, Arrays.copyOf(all, all.length - 100));
        try (Journal.Reader r = new Journal.Reader(j)) {
            r.next();
            check(r.next() == null, "truncated journal tail is ignored");
        }

        byte[] header = new byte[8192];
        header[3] = 1;                        // index 0
        header[(33 * 4) + 3] = 1;             // index 33 = local (1,1)
        Files.write(dir.resolve("r.-1.2.mca"), header);
        check(Regions.list(dir).equals(List.of(new Regions.Chunk(-32, 64), new Regions.Chunk(-31, 65))),
            "region header " + Regions.list(dir));

        byte[] pcm = Audio.to16k(new short[]{300, 600, 900, -300, -300, -300});
        check(Arrays.equals(pcm, new byte[]{(byte) 600, 2, (byte) -300, -2}), "48k to 16k " + Arrays.toString(pcm));
        check(Audio.to16k(new short[960]).length == 640, "one 20 ms frame");

        System.out.println("passed=" + passed + " failed=" + failed);
        if (failed > 0 || ids != total) System.exit(1);
    }
}
