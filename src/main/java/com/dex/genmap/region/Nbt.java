package com.dex.genmap.region;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal NBT reader for chunk data: compounds become {@code Map<String, Object>}, lists {@code List<Object>},
 * numbers boxed, arrays {@code byte[] / int[] / long[]}, strings {@code String}.
 */
public final class Nbt {

    private Nbt() {
    }

    /** The root compound of an uncompressed NBT stream. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> read(InputStream in) throws IOException {
        DataInputStream d = new DataInputStream(in);
        int type = d.readByte();
        if (type != 10) throw new IOException("root is not a compound: " + type);
        d.readUTF();
        return (Map<String, Object>) payload(d, type);
    }

    private static String string(DataInputStream d) throws IOException {
        int n = d.readUnsignedShort();
        byte[] b = new byte[n];
        d.readFully(b);
        // modified UTF-8 and plain UTF-8 agree for block names / properties
        return new String(b, StandardCharsets.UTF_8);
    }

    static Object payload(DataInputStream d, int type) throws IOException {
        switch (type) {
            case 1:
                return d.readByte();
            case 2:
                return d.readShort();
            case 3:
                return d.readInt();
            case 4:
                return d.readLong();
            case 5:
                return d.readFloat();
            case 6:
                return d.readDouble();
            case 7: {
                byte[] b = new byte[d.readInt()];
                d.readFully(b);
                return b;
            }
            case 8:
                return string(d);
            case 9: {
                int et = d.readByte();
                int n = d.readInt();
                List<Object> l = new ArrayList<>(Math.max(0, n));
                for (int i = 0; i < n; i++) l.add(payload(d, et));
                return l;
            }
            case 10: {
                Map<String, Object> m = new HashMap<>();
                while (true) {
                    int t = d.readByte();
                    if (t == 0) return m;
                    String name = string(d);
                    m.put(name, payload(d, t));
                }
            }
            case 11: {
                int[] a = new int[d.readInt()];
                for (int i = 0; i < a.length; i++) a[i] = d.readInt();
                return a;
            }
            case 12: {
                long[] a = new long[d.readInt()];
                for (int i = 0; i < a.length; i++) a[i] = d.readLong();
                return a;
            }
            default:
                throw new IOException("unknown tag " + type);
        }
    }
}
