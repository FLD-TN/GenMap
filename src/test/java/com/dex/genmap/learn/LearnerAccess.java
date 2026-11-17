package com.dex.genmap.learn;

import com.dex.genmap.model.Piece;

/** Test access to the package-private helpers of {@link Learner}. */
public final class LearnerAccess {

    private LearnerAccess() {
    }

    public static boolean closed(Piece p) {
        return Learner.closed(p);
    }

    public static Piece openUp(Piece p, long seed) {
        return Learner.openUp(p, seed);
    }
}
