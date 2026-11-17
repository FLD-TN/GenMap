package com.dex.genmap.model;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** {@code data/library.bin}: the learned library, gzip. */
public final class LibraryIO {

    private static final int MAGIC = 0x474D4150; // GMAP
    private static final int VERSION = 2;

    private LibraryIO() {
    }

    public static void save(Library lib, File file) throws IOException {
        Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
        File tmp = new File(file.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(
                Files.newOutputStream(tmp.toPath()))))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(lib.grid().ox());
            out.writeInt(lib.grid().oy());
            out.writeInt(lib.grid().oz());
            for (int v : new int[]{lib.cx0(), lib.cz0(), lib.cx1(), lib.cz1(), lib.ground(), lib.top()}) out.writeInt(v);
            out.writeInt(lib.pieces().size());
            for (Piece p : lib.pieces()) piece(out, p);
            doubles(out, lib.occ());
            doubles(out, lib.occAbove());
            doubles(out, lib.occAboveEmpty());
            out.writeInt(lib.skeleton().size());
            for (Map.Entry<Long, Piece> e : lib.skeleton().entrySet()) {
                out.writeLong(e.getKey());
                piece(out, e.getValue());
            }
            longs(out, lib.untouched());
            longs(out, lib.pitColumns());
            out.writeInt(lib.pits().size());
            for (Library.PitGroup grp : lib.pits()) {
                out.writeInt(grp.w());
                out.writeInt(grp.d());
                out.writeInt(grp.cells().size());
                for (int i = 0; i < grp.cells().size(); i++) {
                    out.writeInt(grp.cells().get(i)[0]);
                    out.writeInt(grp.cells().get(i)[1]);
                    piece(out, grp.pieces().get(i));
                }
            }
            longs(out, lib.originalPits());
            longs(out, lib.plainGround());
            out.writeInt(lib.spawnCells().size());
            for (Map.Entry<Long, Piece> e : lib.spawnCells().entrySet()) {
                out.writeLong(e.getKey());
                piece(out, e.getValue());
            }
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    public static Library load(File file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(
                Files.newInputStream(file.toPath()))))) {
            if (in.readInt() != MAGIC) throw new IOException("not a GenMap library");
            int version = in.readInt();
            if (version < 1 || version > VERSION) throw new IOException("library version " + version + ", run /genmap learn again");
            Grid grid = new Grid(in.readInt(), in.readInt(), in.readInt());
            int cx0 = in.readInt();
            int cz0 = in.readInt();
            int cx1 = in.readInt();
            int cz1 = in.readInt();
            int ground = in.readInt();
            int top = in.readInt();
            int n = in.readInt();
            List<Piece> pieces = new ArrayList<>(n);
            for (int i = 0; i < n; i++) pieces.add(piece(in));
            double[] occ = doubles(in);
            double[] occAbove = doubles(in);
            double[] occAboveEmpty = doubles(in);
            int sk = in.readInt();
            Map<Long, Piece> skeleton = new LinkedHashMap<>();
            for (int i = 0; i < sk; i++) skeleton.put(in.readLong(), piece(in));
            Set<Long> untouched = new HashSet<>(longs(in));
            Set<Long> pitColumns = new HashSet<>(longs(in));
            int groups = in.readInt();
            List<Library.PitGroup> pits = new ArrayList<>(groups);
            for (int gi = 0; gi < groups; gi++) {
                int w = in.readInt();
                int d = in.readInt();
                int c = in.readInt();
                List<int[]> cells = new ArrayList<>(c);
                List<Piece> ps = new ArrayList<>(c);
                for (int i = 0; i < c; i++) {
                    cells.add(new int[]{in.readInt(), in.readInt()});
                    ps.add(piece(in));
                }
                pits.add(new Library.PitGroup(w, d, cells, ps));
            }
            Set<Long> originalPits = new HashSet<>(longs(in));
            List<Long> plain = longs(in);
            Map<Long, Piece> spawn = new LinkedHashMap<>();
            if (version >= 2) {
                int n2 = in.readInt();
                for (int i = 0; i < n2; i++) spawn.put(in.readLong(), piece(in));
            }
            return new Library(grid, cx0, cz0, cx1, cz1, ground, top, pieces, occ, occAbove, occAboveEmpty, skeleton,
                    untouched, pitColumns, pits, originalPits, plain, spawn);
        }
    }

    private static void piece(DataOutputStream out, Piece p) throws IOException {
        out.writeShort(p.palette().length);
        for (String s : p.palette()) out.writeUTF(s);
        boolean small = p.palette().length <= 256;
        out.writeBoolean(small);
        for (short b : p.blocks()) {
            if (small) out.writeByte(b);
            else out.writeShort(b);
        }
    }

    private static Piece piece(DataInputStream in) throws IOException {
        int n = in.readUnsignedShort();
        String[] pal = new String[n];
        for (int i = 0; i < n; i++) pal[i] = in.readUTF().intern();
        boolean small = in.readBoolean();
        short[] blocks = new short[4096];
        for (int i = 0; i < 4096; i++) blocks[i] = small ? (short) in.readUnsignedByte() : in.readShort();
        return new Piece(pal, blocks);
    }

    private static void doubles(DataOutputStream out, double[] a) throws IOException {
        out.writeInt(a.length);
        for (double d : a) out.writeDouble(d);
    }

    private static double[] doubles(DataInputStream in) throws IOException {
        double[] a = new double[in.readInt()];
        for (int i = 0; i < a.length; i++) a[i] = in.readDouble();
        return a;
    }

    private static void longs(DataOutputStream out, java.util.Collection<Long> c) throws IOException {
        out.writeInt(c.size());
        for (long l : c) out.writeLong(l);
    }

    private static List<Long> longs(DataInputStream in) throws IOException {
        int n = in.readInt();
        List<Long> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) l.add(in.readLong());
        return l;
    }
}
