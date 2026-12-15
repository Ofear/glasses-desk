package org.smallview.ray;

import java.util.List;
import java.util.Map;

public final class CurveSceneTest {
    private static final Map<Integer,String> APPS = Map.of(10,"left.app",11,"right.app");
    private static final Map<Integer,Integer> SIDES = Map.of(10,-1,11,1);
    private static String window(String pkg,int id,String bounds,String flags) {
        return "  Window #2 Window{abc u0 " + pkg + "/.Page}:\n"
                + " mDisplayId=0 rootTaskId=" + id + "\n mAttrs={ty=BASE_APPLICATION}\n  fl=" + flags
                + "\n mActivityRecord=ActivityRecord{abc u0 " + pkg + "/.Page t" + id + "}\n"
                + " Frames: frame=" + bounds + "\n isVisible=true\n";
    }
    private static void check(boolean pass) { if (!pass) throw new AssertionError(); }
    private static CurveScene.Frame read(String dump,Map<Integer,String> apps,Map<Integer,Integer> curves) {
        return CurveScene.read(dump,apps,curves,10209);
    }
    public static void main(String[] args) {
        String left = window("left.app",10,"[10,12][310,218]","HARDWARE_ACCELERATED");
        String right = window("right.app",11,"[310,12][600,218]","HARDWARE_ACCELERATED");
        List<CurveScene.Pane> both = read(left + right,APPS,SIDES).panes;
        check(both.size() == 2 && both.get(0).equals(new CurveScene.Pane(10,12,310,218,-1))
                && both.get(1).side == 1);
        check(read(left + right,APPS,Map.of(11,1)).panes.size() == 1);
        check(read(left.replace("isVisible=true","isVisible=false"),APPS,SIDES).panes.isEmpty());
        check(read(left.replace("mDisplayId=0","mDisplayId=1"),APPS,SIDES).panes.isEmpty());
        check(read(left.replace("left.app","someone.else"),APPS,SIDES).panes.isEmpty());
        check(read(left + right.replace("HARDWARE_ACCELERATED","SECURE"),APPS,SIDES).needsNative);
        check(read(left + right.replace("HARDWARE_ACCELERATED","81812100"),APPS,SIDES).needsNative);
        String player = window("another.player",12,"[620,12][1200,420]","SECURE");
        CurveScene.Frame curveNextToPlayer = read(left + player,APPS,SIDES);
        check(curveNextToPlayer.needsNative && curveNextToPlayer.panes.isEmpty());
        CurveScene.Frame playerInFront = read(player + left,APPS,SIDES);
        check(playerInFront.needsNative && playerInFront.panes.isEmpty());
        CurveScene.Frame playerHidden = read(player.replace("isVisible=true","isVisible=false") + left,APPS,SIDES);
        check(!playerHidden.needsNative && playerHidden.panes.equals(List.of(both.get(0))));
        String tall = left.replace("[10,12][310,218]", "[400,70][790,1010]")
                .replace("Frames: frame=", "mFrame=").replace("isVisible=true","isOnScreen=true");
        check(read(tall,APPS,SIDES).panes.equals(List.of(new CurveScene.Pane(400,70,790,1010,-1))));
        check(read(tall.replace("HARDWARE_ACCELERATED","SECURE"),APPS,SIDES).needsNative);
        String appDialog = tall.replace("ty=BASE_APPLICATION","ty=APPLICATION");
        check(read(appDialog + tall,APPS,SIDES).panes.size() == 1);
        check(read(appDialog.replace("left.app","other.app") + tall,APPS,SIDES).panes.isEmpty());
        check(read(appDialog.replace("HARDWARE_ACCELERATED","SECURE") + tall,APPS,SIDES).needsNative);
        String inFront = window("popup.app",12,"[100,20][150,150]","");
        check(read(inFront + left + right,APPS,SIDES).panes.equals(List.of(both.get(1))));
        String keyboard = "  Window #1 Window{abcd u0 InputMethod}:\n mDisplayId=0 rootTaskId=1\n"
                + " mAttrs={ty=INPUT_METHOD}\n Frames: frame=[10,110][310,218]\n isVisible=true\n";
        check(read(keyboard + left + right,APPS,SIDES).panes.equals(List.of(both.get(1))));
        check(read(keyboard.replace("isVisible=true","isVisible=false") + left,APPS,SIDES).panes.size() == 1);
        String bars = "  Display: mDisplayId=0\n    InsetsSource id=a type=statusBars frame=[0,0][700,20] visible=true\n";
        List<CurveScene.Pane> underBar = read(bars + left + right,APPS,SIDES).panes;
        check(underBar.size() == 2 && underBar.get(0).top == 20 && underBar.get(1).top == 20);
        check(underBar.get(0).windowBounds().equals(both.get(0)));
        check(underBar.get(1).windowBounds().equals(both.get(1)));
        String nav = "    InsetsSource id=b type=navigationBars frame=[0,200][700,245] visible=true\n";
        CurveScene.Pane betweenBars = read(bars + nav + left + right,APPS,SIDES).panes.get(0);
        check(betweenBars.top == 20 && betweenBars.bottom == 200);
        check(betweenBars.windowBounds().equals(both.get(0)) && !betweenBars.equals(underBar.get(0)));
        check(read(bars.replace("visible=true","visible=false") + left + right,APPS,SIDES).panes.size() == 2);
        check(read(bars.replace("mDisplayId=0","mDisplayId=2") + left,APPS,SIDES).panes.size() == 1);
        check(read(keyboard.replace("INPUT_METHOD","TOAST") + left + right,APPS,SIDES).panes.equals(List.of(both.get(1))));
        String toolbar = "  Window #1 Window{abcd u0 " + CurveScene.CONTROLS_TITLE + "}:\n"
                + " mDisplayId=0\n mOwnerUid=10209 showForAllUsers=false package=org.smallview.ray appop=NONE\n"
                + " mAttrs={ty=ACCESSIBILITY_OVERLAY}\n Frames: frame=[100,8][270,38]\n isVisible=true\n";
        CurveScene.Frame withToolbar = read(toolbar + left + right, APPS, SIDES);
        check(withToolbar.panes.equals(both));
        CurveScene.Frame otherToolbar = read(toolbar.replace("package=org.smallview.ray", "package=other.app")
                + left + right, APPS, SIDES);
        check(otherToolbar.panes.equals(List.of(both.get(1))));
        check(read(toolbar.replace("10209", "10210") + left + right, APPS, SIDES)
                .panes.equals(List.of(both.get(1))));
        String crosshair = toolbar.replace(CurveScene.CONTROLS_TITLE, CurveScene.CROSSHAIR_TITLE);
        CurveScene.Frame withCrosshair = read(crosshair + left + right, APPS, SIDES);
        check(withCrosshair.panes.equals(both) && withCrosshair.battery == null);
        check(read(crosshair.replace("10209", "10210") + left + right, APPS, SIDES)
                .panes.equals(List.of(both.get(1))));
        String battery = toolbar.replace(CurveScene.CONTROLS_TITLE,CurveScene.BATTERY_TITLE);
        CurveScene.Frame withBattery = read(battery + left + right,APPS,SIDES);
        check(withBattery.panes.equals(both) && withBattery.battery.equals(new CurveScene.Pane(100,8,270,38,0)));
        String movedBattery = battery.replace("[100,8][270,38]", "[260,85][308,111]");
        CurveScene.Frame withMovedBattery = read(movedBattery + left + right,APPS,SIDES);
        check(withMovedBattery.panes.equals(both)
                && withMovedBattery.battery.equals(new CurveScene.Pane(260,85,308,111,0)));
        check(read(battery.replace("10209","10210") + left + right,APPS,SIDES)
                .panes.equals(List.of(both.get(1))));
        check(read(toolbar.replace("ty=ACCESSIBILITY_OVERLAY}", "ty=ACCESSIBILITY_OVERLAY}\n fl=SECURE")
                + left + right, APPS, SIDES).needsNative);
        CurveScene.Frame secureBehindToolbar = read(toolbar + left.replace("HARDWARE_ACCELERATED","SECURE"),
                APPS, SIDES);
        check(secureBehindToolbar.needsNative && secureBehindToolbar.panes.isEmpty());
        System.out.println("Top menu keeps both curves, and foreign windows and secure flags still block.");
        System.out.println("Two app curves, Flat, actual bounds, foreground cover, and both secure flag formats passed.");
    }
}
