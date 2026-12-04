package org.smallview.ray;

public final class PickerPageTest {
    public static void main(String[] args) {
        PickerPage large = new PickerPage(850, 480);
        check(large.capacity == 13 && large.width(0) == 4 && large.width(1) == 5 && large.width(2) == 4);
        check(large.vertical(0, 1, 13) == 5);
        check(large.vertical(12, -1, 13) == 8);
        check(large.vertical(3, 1, 6) == 5);
        PickerPage small = new PickerPage(210, 118);
        check(small.capacity == 5 && small.rows == 2);
        check(new PickerPage(150, 85).capacity == 2);
        check(PickerPage.pagerHeight(85) == 26);
        check(PickerPage.arrowWidth(114) == 41);
        check(PickerPage.pagerHeight(480) == 44 && PickerPage.arrowWidth(600) == 48);
        for (int width : new int[]{120, 210, 320, 440, 850}) {
            for (int height : new int[]{75, 118, 206, 480}) {
                PickerPage grid = new PickerPage(width, height);
                for (int total = 1; total <= grid.capacity; total++) {
                    int seen = 0;
                    for (int row = 0; row < grid.rows; row++) {
                        int count = grid.count(row, total);
                        for (int col = 0; col < count; col++) {
                            int slot = grid.start(row) + col;
                            check(slot == seen++ && grid.rowOf(slot) == row);
                            for (int swipe = -5; swipe <= 5; swipe++) {
                                int target = grid.vertical(slot, swipe, total);
                                check(target >= 0 && target < total);
                            }
                        }
                    }
                    check(seen == total);
                }
            }
        }
        System.out.println("PASS: staggered 4/5/4 rows, compact pages, all final-page slots and vertical moves");
    }

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError();
    }
}
