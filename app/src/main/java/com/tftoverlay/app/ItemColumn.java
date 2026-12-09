package com.tftoverlay.app;

/**
 * Where the game draws its item column (the stack of item slots on the left), so the
 * bubble can sit exactly in a slot. All values are fractions of the screen height,
 * measured on full-screen screenshots in landscape.
 *
 * The game scales the slots with the screen height, but places the column depending
 * on the screen shape, so each shape gets its own measured preset (shapes without one
 * get an estimate), and moves it away from a camera cutout (see forScreen).
 */
final class ItemColumn {

    /** Pixel geometry of the column on one screen. */
    static final class Layout {
        final int size;   // slot width and height, black outline included
        final int x;      // left edge of the slots
        final int top;    // top edge of the first slot
        final int pitch;  // distance from one slot's top to the next
        final boolean measured;

        Layout(int h, float size, float x, float top, float pitch, int dx, int dy,
               boolean measured) {
            this.size = Math.round(h * size);
            this.x = Math.round(h * x) + dx;
            this.top = Math.round(h * top) + dy;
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
     * The game keeps its HUD out of the camera cutout: with the camera on the left the
     * column moves right, with the camera at the top it moves down (by the cutout's
     * inset), on the other sides it stays. So each preset is the column with no cutout
     * in the way, and the current cutout insets are added on top.
     *
     * @param w, h full screen size in pixels (landscape: w > h)
     * @param cut  the display cutout's insets on this screen, as it is turned now
     * @param rotation the display's rotation now (Surface.ROTATION_*)
     * @return the column's geometry, or null in portrait (the game runs in landscape)
     */
    static Layout forScreen(int w, int h, android.graphics.Rect cut, int rotation) {
        if (w <= h) return null;
        float ratio = (float) w / h;
        // Galaxy Z Fold8 (Wide), folded: cover screen 1972 x 1248. Measured at x 131 with
        // the camera on the left; its inset comes off for the base position.
        if (Math.abs(ratio - 1.580f) < 0.04f) {
            int side = Math.max(cut.left, cut.right);
            return new Layout(h, 0.0801f, 0.1050f, 0.1146f, 0.0841f, cut.left - side, cut.top, true);
        }
        // Galaxy Z Fold8 (Wide), unfolded: main screen 2448 x 1848. First slot at y 206
        // with the camera at the bottom, 302 with it at the top right. That camera sits
        // under the screen: the system gives the game a 96px cutout at the top in the
        // screen's natural landscape (rotation 0), but reports no cutout to anyone else.
        if (Math.abs(ratio - 1.325f) < 0.04f) {
            int top = cut.top > 0 ? cut.top
                    : rotation == android.view.Surface.ROTATION_0 ? Math.round(h * 96f / 1848f) : 0;
            return new Layout(h, 0.0779f, 0.0206f, 0.1113f, 0.0812f, cut.left, top, true);
        }
        if (Math.abs(ratio - 1.110f) < 0.04f) {
            // Fold7 unfolded 2184x1968; Fold8 Ultra unfolded 2504x2256 measured the same
            // within 2px (resolutions set on a Fold8).
            return new Layout(h, 0.0788f, 0.0600f, 0.1113f, 0.0813f, cut.left, cut.top, true);
        }
        if (ratio > 2.1f && ratio < 2.45f) {
            // Long phones: S25/S26 at 2340x1080 and Flip/Fold covers at 2520x1080 measured
            // the same (resolution set on a Fold8): the column follows the height alone.
            if (h < 1150) {
                return new Layout(h, 0.0972f, 0.0630f, 0.1361f, 0.1009f, cut.left, cut.top, true);
            }
            // S25+/Ultra class at WQHD+; measured at 2576x1189, the most the Fold8 showed.
            return new Layout(h, 0.0900f, 0.0622f, 0.1287f, 0.0942f, cut.left, cut.top, true);
        }
        return new Layout(h, 0.0790f, 0.0210f, 0.1150f, 0.0830f, cut.left, cut.top, false);
    }
}
