package org.smallview.ray;

final class PickerPage {
    final int columns, rows, capacity;

    PickerPage(int widthDp, int heightDp) {
        columns = widthDp >= 440 ? 5 : widthDp >= 320 ? 4 : widthDp >= 210 ? 3 : 2;
        rows = heightDp >= 206 ? 3 : heightDp >= 118 ? 2 : 1;
        capacity = start(rows);
    }

    static int pagerHeight(int heightDp) {
        return Math.min(heightDp / 3, Math.min(44, Math.max(26, heightDp / 5)));
    }

    static int arrowWidth(int availableDp) {
        return Math.max(1, Math.min(48, (availableDp - 32) / 2));
    }

    int width(int row) {
        return rows == 1 || row % 2 == 1 ? columns : columns - 1;
    }

    int start(int row) {
        int index = 0;
        for (int i = 0; i < row; i++) index += width(i);
        return index;
    }

    int count(int row, int pageSize) {
        return Math.max(0, Math.min(width(row), pageSize - start(row)));
    }

    int rowOf(int slot) {
        int row = 0;
        while (row + 1 < rows && slot >= start(row + 1)) row++;
        return row;
    }

    int vertical(int slot, int direction, int pageSize) {
        int row = rowOf(slot);
        int next = Math.max(0, Math.min(rowOf(pageSize - 1), row + direction));
        int shifted = Math.round(slot - start(row) + (count(next, pageSize) - count(row, pageSize)) / 2f);
        return start(next) + Math.max(0, Math.min(count(next, pageSize) - 1, shifted));
    }
}
