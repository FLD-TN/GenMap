package com.dex.genmap.model;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What {@code /genmap learn} took from the template map.
 *
 * @param grid          cube grid it was learned on
 * @param cx0           first cube column x of the play area (…cx1, cz0…cz1 inclusive)
 * @param ground        cube layer of the ground (bedrock + ground surface, sunken cubes)
 * @param top           highest cube layer of the play area
 * @param pieces        cube pieces of the random cells (walls of the map's cubes)
 * @param occ           per layer (index = layer - ground): chance a cell has a cube, whatever is below
 * @param occAbove      chance when the cell below has a cube
 * @param occAboveEmpty chance when the cell below is empty
 * @param skeleton      cells that keep their own blocks every week (ground layer, KOTH, road corridors), by cell key
 * @param untouched     columns never written (spawn, areas listed in untouched-areas), by column key
 * @param pitColumns    columns where sunken cubes may be dug (no area on them)
 * @param pits          groups of sunken cubes of the template (moved every week)
 * @param originalPits  ground cells that were sunken in the template (filled with plain ground when a pit moves away)
 * @param plainGround   ground cells that are plain (bedrock + whole surface): used to fill an old pit
 * @param spawnCells    cells of the untouched columns (spawn, ring): only written into a preview world
 */
public record Library(Grid grid, int cx0, int cz0, int cx1, int cz1, int ground, int top,
                      List<Piece> pieces, double[] occ, double[] occAbove, double[] occAboveEmpty,
                      Map<Long, Piece> skeleton, Set<Long> untouched, Set<Long> pitColumns,
                      List<PitGroup> pits, Set<Long> originalPits, List<Long> plainGround,
                      Map<Long, Piece> spawnCells) {

    /** Sunken cubes next to each other: {@code cells[i]} = {dx, dz} from the group's corner, {@code pieces[i]} its blocks. */
    public record PitGroup(int w, int d, List<int[]> cells, List<Piece> pieces) {
    }

    public double chance(int layer, Boolean belowHasCube) {
        int i = layer - ground;
        if (i < 0 || i >= occ.length) return 0;
        if (belowHasCube == null) return occ[i];
        return belowHasCube ? occAbove[i] : occAboveEmpty[i];
    }
}
