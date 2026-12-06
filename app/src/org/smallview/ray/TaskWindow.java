package org.smallview.ray;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the focused activity and its actual visible window from one WindowManager snapshot. */
final class TaskWindow {
    private static final Pattern DISPLAY = Pattern.compile("Display: mDisplayId=(\\d+)\\b");
    private static final Pattern FOCUS = Pattern.compile("mCurrentFocus=Window\\{([0-9a-fA-F]+)\\s");
    private static final Pattern ACTIVITY = Pattern.compile("ActivityRecord\\{(\\S+)\\s+u\\d+\\s+([^/\\s]+)/([^\\s}]+)\\s+t(\\d+)\\b");
    private static final Pattern WINDOW = Pattern.compile("Window #\\d+ Window\\{([0-9a-fA-F]+)\\s");
    private static final Pattern UID = Pattern.compile("mOwnerUid=(\\d+)\\b");
    private static final Pattern FRAME = Pattern.compile("\\b(?:frame|mFrame)=\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]");

    static java.util.Set<Integer> freeformTaskIds(String result) {
        if (!result.matches("TASKS(?: [1-9][0-9]{0,8})*")) return null;
        java.util.Set<Integer> ids = new java.util.LinkedHashSet<>();
        if (result.length() > 5)
            for (String id : result.substring(6).split(" ")) ids.add(Integer.parseInt(id));
        return ids;
    }

    private static final Pattern WINDOW_PACKAGE = Pattern.compile("\\bu[0-9]+\\s+([^/\\s}]+)/");
    String windowPackage;
    String focusedPackage;
    String focusedClass;
    String window;
    String activity;
    boolean ownsFocus;
    private boolean keyboardShown;
    private String keyboardTarget;
    boolean keyboardHasFocus() {
        return ownsFocus && keyboardShown && window != null && window.equals(keyboardTarget);
    }
    int task = -1;
    int[] frame;

    boolean isFocusedActivity(String pkg, String cls, String windows) {
        if (window == null || !pkg.equals(focusedPackage) || focusedClass == null) return false;
        String currentClass = focusedClass.startsWith(".") ? pkg + focusedClass : focusedClass;
        return cls.equals(currentClass) && (pkg.equals(windowPackage) || ownsFocusedTitle(windows));
    }

    int toolbarTask(String owners) {
        if (window == null || focusedPackage == null) return -1;
        return focusedPackage.equals(windowPackage) || ownsFocusedTitle(owners) ? task : -1;
    }

    boolean ownsFocusedTitle(String windows) {
        if (windows == null || window == null || focusedPackage == null) return false;
        boolean match = false;
        for (String line : windows.split("\n")) {
            Matcher header = WINDOW.matcher(line);
            if (header.find()) match = window.equals(header.group(1));
            else if (match && line.contains("mOwnerUid="))
                return (line + " ").contains(" package=" + focusedPackage + " ");
        }
        return false;
    }

    static TaskWindow read(String dump, String selected, int appUid) {
        TaskWindow state = new TaskWindow();
        boolean phone = false;
        boolean focusedWindow = false;
        boolean correctUid = false;
        boolean correctActivity = false;
        boolean baseWindow = false;
        int[] baseFrame = null;
        for (String raw : dump.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("Display: ")) {
                Matcher m = DISPLAY.matcher(line);
                phone = m.find() && m.group(1).equals("0");
            } else if (phone && line.startsWith("mCurrentFocus=")) {
                Matcher m = FOCUS.matcher(line);
                state.window = m.find() ? m.group(1) : null;
                Matcher pkg = WINDOW_PACKAGE.matcher(line);
                state.windowPackage = pkg.find() ? pkg.group(1) : null;
            } else if (phone && line.startsWith("mFocusedApp=")) {
                Matcher m = ACTIVITY.matcher(line);
                if (m.find()) {
                    state.activity = m.group(1);
                    state.focusedPackage = m.group(2);
                    state.focusedClass = m.group(3);
                    state.task = Integer.parseInt(m.group(4));
                }
            } else if (phone && line.startsWith("mImeShowing=")) {
                state.keyboardShown = line.startsWith("mImeShowing=true");
            } else if (line.startsWith("imeInputTarget in display# 0 Window{")) {
                int start = line.indexOf('{') + 1;
                int end = line.indexOf(' ', start);
                if (end > start) state.keyboardTarget = line.substring(start, end);
            } else if (line.startsWith("Window #")) {
                Matcher m = WINDOW.matcher(line);
                focusedWindow = m.find() && m.group(1).equals(state.window);
                baseWindow = false;
                correctUid = false;
                correctActivity = false;
            } else if (line.contains("ty=BASE_APPLICATION")) {
                baseWindow = true;
            } else if (line.startsWith("mOwnerUid=")) {
                Matcher m = UID.matcher(line);
                correctUid = m.find() && Integer.parseInt(m.group(1)) == appUid;
            } else if (line.startsWith("mActivityRecord=")) {
                Matcher m = ACTIVITY.matcher(line);
                correctActivity = m.find() && m.group(1).equals(state.activity) && selected.equals(m.group(2))
                        && Integer.parseInt(m.group(4)) == state.task;
                if (focusedWindow && correctUid && correctActivity && selected.equals(state.focusedPackage)) state.ownsFocus = true;
            } else if (baseWindow && correctUid && correctActivity && selected.equals(state.focusedPackage)) {
                Matcher m = FRAME.matcher(line);
                if (m.find()) {
                    baseFrame = new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                            Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4))};
                }
            }
        }
        state.frame = state.ownsFocus ? baseFrame : null;
        return state;
    }

    boolean waitingForPermission() {
        if (focusedClass == null || !focusedClass.endsWith(".GrantPermissionsActivity")) return false;
        return "com.android.permissioncontroller".equals(focusedPackage)
                || "com.google.android.permissioncontroller".equals(focusedPackage)
                || "com.samsung.android.permissioncontroller".equals(focusedPackage)
                || "com.android.packageinstaller".equals(focusedPackage)
                || "com.google.android.packageinstaller".equals(focusedPackage);
    }

    boolean temporaryFocus(String selected) {
        return focusedPackage == null || focusedPackage.equals("android")
                || focusedPackage.equals("com.android.systemui")
                || waitingForPermission()
                || (focusedPackage.equals(selected) && !ownsFocus);
    }

    boolean fits(int left, int top, int right, int bottom) {
        return frame != null && Math.abs(frame[0]-left) <= 3 && Math.abs(frame[1]-top) <= 3
                && Math.abs(frame[2]-right) <= 3 && Math.abs(frame[3]-bottom) <= 3;
    }
}
