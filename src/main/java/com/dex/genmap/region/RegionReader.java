package com.dex.genmap.region;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Reads blocks straight from the region files ({@code r.X.Z.mca}) of a world folder (Minecraft 1.18+ chunk format):
 * no world has to be loaded, so it runs off the main thread.
 */
public final class RegionReader {

    /** A 16x16x16 chunk section: {@code palette} block states ("minecraft:oak_stairs[facing=north,...]"). */
    public record Section(int y, String[] palette, long[] data) {

        /** Palette index of local x, y, z (0..15). */
        public int index(int x, int y, int z) {
            if (palette.length == 1 || data == null || data.length == 0) return 0;
            int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.length - 1));
            int per = 64 / bits;
            int i = (y << 8) | (z << 4) | x;
            long l = data[i / per];
            return (int) ((l >>> ((i % per) * bits)) & ((1L << bits) - 1));
        }

        public String state(int x, int y, int z) {
            int i = index(x, y, z);
            return i < palette.length ? palette[i] : palette[0];
        }
    }

    public interface ChunkVisitor {
        void chunk(int cx, int cz, List<Section> sections);
    }

    private final File regionDir;

    public RegionReader(File regionDir) {
        this.regionDir = regionDir;
    }

    /** Visits every saved chunk with {@code cx0 <= cx <= cx1}, {@code cz0 <= cz <= cz1}. Returns the chunk count. */
    public int read(int cx0, int cz0, int cx1, int cz1, ChunkVisitor visitor) throws IOException {
        int count = 0;
        for (int rx = Math.floorDiv(cx0, 32); rx <= Math.floorDiv(cx1, 32); rx++) {
            for (int rz = Math.floorDiv(cz0, 32); rz <= Math.floorDiv(cz1, 32); rz++) {
                File f = new File(regionDir, "r." + rx + "." + rz + ".mca");
                if (!f.isFile() || f.length() < 8192) continue;
                try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
                    byte[] header = new byte[4096];
                    raf.readFully(header);
                    for (int i = 0; i < 1024; i++) {
                        int off = ((header[i * 4] & 0xFF) << 16) | ((header[i * 4 + 1] & 0xFF) << 8) | (header[i * 4 + 2] & 0xFF);
                        if (off == 0) continue;
                        int cx = rx * 32 + (i & 31);
                        int cz = rz * 32 + (i >> 5);
                        if (cx < cx0 || cx > cx1 || cz < cz0 || cz > cz1) continue;
                        Map<String, Object> root = chunk(raf, off, cx, cz);
                        if (root == null) continue;
                        visitor.chunk(cx, cz, sections(root));
                        count++;
                    }
                }
            }
        }
        return count;
    }

    private Map<String, Object> chunk(RandomAccessFile raf, int sectorOffset, int cx, int cz) throws IOException {
        raf.seek(sectorOffset * 4096L);
        int length = raf.readInt();
        int type = raf.readByte() & 0xFF;
        byte[] body;
        if ((type & 128) != 0) {
            // oversized chunk stored next to the region file
            File ext = new File(regionDir, "c." + cx + "." + cz + ".mcc");
            if (!ext.isFile()) return null;
            body = Files.readAllBytes(ext.toPath());
            type &= 127;
        } else {
            if (length <= 1) return null;
            body = new byte[length - 1];
            raf.readFully(body);
        }
        InputStream in = switch (type) {
            case 1 -> new GZIPInputStream(new ByteArrayInputStream(body));
            case 2 -> new InflaterInputStream(new ByteArrayInputStream(body));
            case 3 -> new ByteArrayInputStream(body);
            default -> throw new IOException("chunk " + cx + " " + cz + ": compression " + type
                    + " not supported (set region-file-compression=deflate in server.properties)");
        };
        try (in) {
            return Nbt.read(in);
        }
    }

    @SuppressWarnings("unchecked")
    static List<Section> sections(Map<String, Object> root) {
        Object level = root.get("Level");
        if (level instanceof Map<?, ?> m) root = (Map<String, Object>) m;
        List<Section> out = new ArrayList<>();
        Object list = root.get("sections");
        if (!(list instanceof List<?> secs)) return out;
        for (Object o : secs) {
            if (!(o instanceof Map<?, ?> s)) continue;
            Object bs = s.get("block_states");
            Object y = s.get("Y");
            if (!(bs instanceof Map<?, ?> states) || !(y instanceof Number ny)) continue;
            Object pal = states.get("palette");
            if (!(pal instanceof List<?> pl) || pl.isEmpty()) continue;
            String[] palette = new String[pl.size()];
            for (int i = 0; i < pl.size(); i++) palette[i] = state((Map<String, Object>) pl.get(i));
            Object data = states.get("data");
            out.add(new Section(ny.intValue(), palette, data instanceof long[] d ? d : null));
        }
        return out;
    }

    /** "name[k=v,...]" with the properties sorted, as {@code Bukkit.createBlockData} reads it. */
    @SuppressWarnings("unchecked")
    public static String state(Map<String, Object> entry) {
        String name = String.valueOf(entry.get("Name"));
        Object props = entry.get("Properties");
        if (!(props instanceof Map<?, ?> p) || p.isEmpty()) return name;
        StringBuilder sb = new StringBuilder(name).append('[');
        boolean first = true;
        for (Map.Entry<String, Object> e : new TreeMap<>((Map<String, Object>) p).entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.append(']').toString();
    }
}
