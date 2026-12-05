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
        expect(2286, BatteryBadgeStyle.offset(2400,102,12,12,BatteryBadgeStyle.DEFAULT_HORIZONTAL));
        expect(10, BatteryBadgeStyle.offset(1080,54,10,30,BatteryBadgeStyle.DEFAULT_VERTICAL));
        expect(30, BatteryBadgeStyle.offset(2400,102,30,12,-1));
        expect(503, BatteryBadgeStyle.offset(1080,54,10,30,50));
        expect(996, BatteryBadgeStyle.offset(1080,54,10,30,120));
        expect(0, BatteryBadgeStyle.offset(20,48,8,8,100));
        expect(50, BatteryBadgeStyle.positionAt(140,280,48,8));
        expect(0, BatteryBadgeStyle.positionAt(0,280,48,8));
        expect(100, BatteryBadgeStyle.positionAt(280,280,48,8));
        System.out.println("Battery colors, opacity, defaults, touch position and screen edges passed.");
    }

    private static void expect(int expected,int actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
}
