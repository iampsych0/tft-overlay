package com.tftoverlay.app;

/**
 * Where the game draws its item column (the stack of item slots on the left), so the
 * bubble can sit exactly in a slot. All values are fractions of the screen height,
 * measured on full-screen screenshots in landscape.
 *
 * The game scales the slots with the screen height, but moves the column itself
 * depending on the screen shape (and away from a camera cutout), so each shape gets
 * its own measured preset. Shapes without one get an estimate.
 */
final class ItemColumn {

    /** Pixel geometry of the column on one screen. */
    static final class Layout {
        final int size;   // slot width and height, black outline included
        final int x;      // left edge of the slots
        final int top;    // top edge of the first slot
        final int pitch;  // distance from one slot's top to the next
        final boolean measured;

        Layout(int h, float size, float x, float top, float pitch, int extraX, boolean measured) {
            this.size = Math.round(h * size);
            this.x = Math.round(h * x) + extraX;
            this.top = Math.round(h * top);
            this.pitch = Math.round(h * pitch);
            this.measured = measured;
        }

        /** Top edge of slot {@code row} (0 = first slot). */
        int rowY(int row) {
            return top + row * pitch;
        }

        /** The slot row nearest to a bubble whose top edge is at {@code y}. */
        int nearestRow(int y) {
            return Math.max(0, Math.min(MAX_ROW, Math.round((y - top) / (float) pitch)));
        }
    }

    /** The game shows at most ten item slots. */
    static final int MAX_ROW = 9;

    private ItemColumn() {}

    /**
     * @param w, h       full screen size in pixels (landscape: w > h)
     * @param cutoutLeft camera cutout inset on the left edge, in pixels (estimate only)
     * @return the column's geometry, or null in portrait (the game runs in landscape)
     */
    static Layout forScreen(int w, int h, int cutoutLeft) {
        if (w <= h) return null;
        float ratio = (float) w / h;
        // Galaxy Z Fold8 (Wide), folded: cover screen 1972 x 1248 (16:10).
        if (Math.abs(ratio - 1.580f) < 0.04f) {
            return new Layout(h, 0.0801f, 0.1050f, 0.1146f, 0.0841f, 0, true);
        }
        // Galaxy Z Fold8 (Wide), unfolded: main screen 2448 x 1848 (4:3).
        if (Math.abs(ratio - 1.325f) < 0.04f) {
            return new Layout(h, 0.0779f, 0.0206f, 0.1634f, 0.0812f, 0, true);
        }
        // Not measured yet (S series, Flip, other folds): slot size and gap as measured,
        // pushed right by the camera cutout like on the folded Fold8.
        if (Math.abs(ratio - 1.110f) < 0.04f) {
            // Fold7 unfolded 2184x1968; Fold8 Ultra unfolded 2504x2256 measured the same
            // within 2px (resolutions set on a Fold8).
            return new Layout(h, 0.0788f, 0.0600f, 0.1113f, 0.0813f, 0, true);
        }
        if (ratio > 2.1f && ratio < 2.45f) {
            // Long phones: S25/S26 at 2340x1080 and Flip/Fold covers at 2520x1080 measured
            // the same (resolution set on a Fold8): the column follows the height alone.
            if (h < 1150) return new Layout(h, 0.0972f, 0.0630f, 0.1361f, 0.1009f, 0, true);
            // S25+/Ultra class at WQHD+; measured at 2576x1189, the most the Fold8 showed.
            return new Layout(h, 0.0900f, 0.0622f, 0.1287f, 0.0942f, 0, true);
        }
        return new Layout(h, 0.0790f, 0.0210f, 0.1150f, 0.0830f, cutoutLeft, false);
    }
}
