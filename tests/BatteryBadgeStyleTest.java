package org.smallview.ray;

public final class BatteryBadgeStyleTest {
    public static void main(String[] args) {
        int[] starts = {0,16,31,51};
        int[] ends = {15,30,50,100};
        int[] colors = {0xffff796e,0xffffad63,0xffffde77,0xffa0ee99};
        for (int i = 0; i < starts.length; i++) {
            for (int percent = starts[i]; percent <= ends[i]; percent++) {
                if (BatteryBadgeStyle.color(percent) != colors[i]) throw new AssertionError(percent);
            }
        }
        if (BatteryBadgeStyle.opacity(0) != 35 || BatteryBadgeStyle.opacity(250) != 100
                || BatteryBadgeStyle.opacity(65) != 65) throw new AssertionError("Opacity");
        System.out.println("All battery color levels and opacity limits passed.");
    }
}
