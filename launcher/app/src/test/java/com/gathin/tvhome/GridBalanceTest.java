package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class GridBalanceTest {

    @Test
    public void centersRowsSymmetricallyBelowClock() {
        // 1080p xhdpi (density 2): grid area ~840px tall, item ~222px, library ~128px, minPad 28px.
        int gridH = 840;
        int itemH = 222;
        int libH = 128;
        int minPad = 28;

        // 1 row (5 apps) + library = 350px -> (840 - 350) / 2 = 245px top & bottom
        assertEquals(245, AppAdapter.balancedVerticalPaddingPx(gridH, 5, 5, itemH, true, libH, minPad));

        // 2 rows (10 apps) + library = 572px -> (840 - 572) / 2 = 134px top & bottom
        assertEquals(134, AppAdapter.balancedVerticalPaddingPx(gridH, 10, 5, itemH, true, libH, minPad));

        // 3 rows (15 apps) + library = 794px -> (840 - 794) / 2 = 23px -> clamped to minPad (28px)
        assertEquals(minPad, AppAdapter.balancedVerticalPaddingPx(gridH, 15, 5, itemH, true, libH, minPad));

        // 4 rows (20 apps) exceeds height -> clamped to minPad (28px)
        assertEquals(minPad, AppAdapter.balancedVerticalPaddingPx(gridH, 20, 5, itemH, true, libH, minPad));
    }

    @Test
    public void handlesPartialLastRowAndNoLibrary() {
        int gridH = 840;
        int itemH = 222;
        int minPad = 28;

        // 7 apps in 5 columns = 2 rows = 444px -> (840 - 444) / 2 = 198px
        assertEquals(198, AppAdapter.balancedVerticalPaddingPx(gridH, 7, 5, itemH, false, 128, minPad));
    }
}
