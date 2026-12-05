package org.smallview.ray;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds visible app windows in the phone picture and keeps the app controls flat. */
final class CurveScene {
    static final class Pane {
        final int left, top, right, bottom, side;
        private final Pane window;

        Pane(int l, int t, int r, int b, int side) {
            this(l,t,r,b,side,null);
        }
        private Pane(int l, int t, int r, int b, int side, Pane window) {
            left = l; top = t; right = r; bottom = b; this.side = side;
            this.window = window;
        }
        Pane windowBounds() { return window == null ? this : window; }
        private Pane crop(int l, int t, int r, int b) {
            return new Pane(l,t,r,b,side,windowBounds());
        }
        boolean intersects(Pane b) {
            return left < b.right && b.left < right && top < b.bottom && b.top < bottom;
        }
        Pane outsideBar(Pane bar) {
            if (!intersects(bar)) return this;
            if (bar.left <= left && bar.right >= right) {
                if (bar.top <= top && bar.bottom < bottom) return crop(left,bar.bottom,right,bottom);
                if (bar.bottom >= bottom && bar.top > top) return crop(left,top,right,bar.top);
            }
            if (bar.top <= top && bar.bottom >= bottom) {
                if (bar.left <= left && bar.right < right) return crop(bar.right,top,right,bottom);
                if (bar.right >= right && bar.left > left) return crop(left,top,bar.left,bottom);
            }
            return null;
        }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Pane)) return false;
            Pane b = (Pane)o;
            return left == b.left && top == b.top && right == b.right && bottom == b.bottom
                    && side == b.side && java.util.Objects.equals(window,b.window);
        }
        @Override public int hashCode() { return java.util.Objects.hash(left, top, right, bottom, side, window); }
    }

    private static final Pattern TASK = Pattern.compile("mActivityRecord=ActivityRecord\\{[^\\n]*? u\\d+ ([^/ ]+)/[^\\n]*? t(\\d+)\\b");
    private static final Pattern FRAME = Pattern.compile("\\b(?:frame|mFrame)=\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]");
    private static final Pattern PROTECTED = Pattern.compile("(?m)^\\s*fl=[^\\n]*\\bSECURE\\b");
    private static final String OWNER = "org.smallview.ray";
    static final String CONTROLS_TITLE = "Small Screen window controls";
    static final String BATTERY_TITLE = "Small Screen phone battery";
    private static final Pattern CONTROL_OWNER = Pattern.compile(
            "(?m)^\\s*mOwnerUid=(\\d+)[^\\n]*\\bpackage=" + Pattern.quote(OWNER) + "(?:\\s|$)");
    private static final Pattern PHONE = Pattern.compile("\\bmDisplayId=0\\b");
    private static final Pattern COVER = Pattern.compile("ty=(?:INPUT_METHOD(?:_DIALOG)?|NOTIFICATION_SHADE|TOAST|SYSTEM_DIALOG|APPLICATION_OVERLAY|ACCESSIBILITY_OVERLAY|APPLICATION_(?:ATTACHED_DIALOG|PANEL|SUB_PANEL|ABOVE_SUB_PANEL))\\b");
    static boolean protectedApp(String pkg) {
        return "com.netflix.mediaclient".equals(pkg) || "com.crunchyroll.crunchyroid".equals(pkg);
    }

    static final class Frame {
        final List<Pane> panes = new ArrayList<>();
        Pane battery;
        boolean needsNative;
    }

    private static List<Pane> systemBars(String displayDump) {
        List<Pane> bars = new ArrayList<>();
        boolean phone = false;
        for (String line : displayDump.split("\n")) {
            if (line.contains("Display: mDisplayId=")) { phone = PHONE.matcher(line).find(); continue; }
            if (!phone || !line.contains("InsetsSource") || !line.contains("visible=true")) continue;
            if (!line.contains("type=statusBars") && !line.contains("type=navigationBars")) continue;
            Matcher frame = FRAME.matcher(line);
            if (frame.find()) bars.add(bounds(frame,0));
        }
        return bars;
    }

    private static Pane bounds(Matcher frame,int side) {
        return new Pane(Integer.parseInt(frame.group(1)), Integer.parseInt(frame.group(2)),
                Integer.parseInt(frame.group(3)), Integer.parseInt(frame.group(4)),side);
    }
    static Frame read(String dump, Map<Integer,String> packages, Map<Integer,Integer> sides, int ownerUid) {
        Frame scene = new Frame();
        String[] windows = dump.split("(?m)^\\s*Window #\\d+ Window\\{");
        List<Pane> bars = systemBars(windows[0]);
        List<Pane> inFront = new ArrayList<>();
        List<Integer> owners = new ArrayList<>();
        for (int i = 1; i < windows.length; i++) {
            String w = windows[i];
            boolean visible = w.contains("isVisible=true") || (!w.contains("isVisible=") && w.contains("isOnScreen=true"));
            if (!PHONE.matcher(w).find() || !visible) continue;
            Matcher task = TASK.matcher(w), frame = FRAME.matcher(w);
            if (PROTECTED.matcher(w).find()) {
                scene.needsNative = true;
                break;
            }
            if (!frame.find()) continue;
            boolean app = task.find();
            String title = w.split("\\n", 2)[0];
            if (!app && w.contains("ty=ACCESSIBILITY_OVERLAY")
                    && (title.endsWith(" " + CONTROLS_TITLE + "}:") || title.endsWith(" " + BATTERY_TITLE + "}:"))) {
                Matcher owner = CONTROL_OWNER.matcher(w);
                if (owner.find() && owner.group(1).equals(Integer.toString(ownerUid))) {
                    if (scene.battery == null && title.endsWith(" " + BATTERY_TITLE + "}:"))
                        scene.battery = bounds(frame,0);
                    continue;
                }
            }
            if (!app && (!COVER.matcher(w).find() || w.split("\\n",2)[0].contains(" Small Screen touch guard}"))) continue;
            String pkg = app ? task.group(1) : "";
            if (protectedApp(pkg)) {
                scene.needsNative = true;
                break;
            }
            int id = app ? Integer.parseInt(task.group(2)) : -1;
            int direction = pkg.equals(packages.get(id)) ? sides.getOrDefault(id, 0) : 0;
            Pane box = bounds(frame,direction);
            boolean covered = false;
            for (int j=0; j<inFront.size(); j++) {
                Pane front = inFront.get(j);
                if (!box.intersects(front)) continue;
                if (id == owners.get(j) && front.left >= box.left && front.right <= box.right
                        && front.top >= box.top && front.bottom <= box.bottom) continue;
                covered = true;
                break;
            }
            if (direction != 0 && w.contains("ty=BASE_APPLICATION") && box.left < box.right && box.top < box.bottom
                    && !covered) {
                Pane content = box;
                for (Pane bar : bars) {
                    content = content.outsideBar(bar);
                    if (content == null) break;
                }
                if (content != null) scene.panes.add(content);
            }
            // The top window already contains anything underneath. Never sample its pixels for a lower window.
            inFront.add(box);
            owners.add(app && pkg.equals(packages.get(id)) ? id : -1);
        }
        if (scene.needsNative) scene.panes.clear();
        return scene;
    }
}
