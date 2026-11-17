package com.dex.genmap.learn;

import com.dex.genmap.model.Piece;
import com.dex.genmap.region.RegionReader;

import java.io.File;
import java.io.IOException;

/** Blocks of the template map (not air), whatever stores them. */
public interface BlockSource {

    interface Visitor {
        void block(int x, int y, int z, String state);
    }

    /** Every block that is not air within the box (inclusive). */
    void forEach(int x0, int z0, int x1, int z1, int y0, int y1, Visitor v) throws IOException;

    /** The region files of a world folder ({@code <folder>/region/r.X.Z.mca}). */
    static BlockSource regionFolder(File world) {
        File region = new File(world, "region");
        return (x0, z0, x1, z1, y0, y1, v) -> {
            if (!region.isDirectory()) throw new IOException("no region folder in " + world);
            new RegionReader(region).read(Math.floorDiv(x0, 16), Math.floorDiv(z0, 16), Math.floorDiv(x1, 16),
                    Math.floorDiv(z1, 16), (cx, cz, sections) -> {
                        for (RegionReader.Section s : sections) {
                            int sy = s.y() * 16;
                            if (sy + 15 < y0 || sy > y1) continue;
                            String[] pal = s.palette();
                            boolean allAir = true;
                            for (String p : pal) {
                                if (!Piece.isAir(p)) {
                                    allAir = false;
                                    break;
                                }
                            }
                            if (allAir) continue;
                            for (int ly = 0; ly < 16; ly++) {
                                int y = sy + ly;
                                if (y < y0 || y > y1) continue;
                                for (int lz = 0; lz < 16; lz++) {
                                    int z = cz * 16 + lz;
                                    if (z < z0 || z > z1) continue;
                                    for (int lx = 0; lx < 16; lx++) {
                                        int x = cx * 16 + lx;
                                        if (x < x0 || x > x1) continue;
                                        String st = s.state(lx, ly, lz);
                                        if (!Piece.isAir(st)) v.block(x, y, z, st);
                                    }
                                }
                            }
                        }
                    });
        };
    }
}
