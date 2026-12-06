package org.smallview.ray;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WindowProtection {
    enum State { CLEAR, PROTECTED, UNKNOWN }

    static final String WINDOW_FIELDS =
            "Window #[0-9]+ Window|mDisplayId=|mOwnerUid=|ty=| fl=|mActivityRecord=|Frames:|mFrame=|isOnScreen=|isVisible=|DUMP TIMEOUT|DUMP FAILED|Permission Denial";
    static final String CODECS =
            "dumpsys -t 1 media.resource_manager | sed '/^[[:space:]]*Process Pid override:/q'";
    private static final String WINDOW = "(?m)^\\s*Window #\\d+ Window\\{";
    private static final Pattern DISPLAY = Pattern.compile("(?m)^\\s*mDisplayId=(\\d+)\\b");
    private static final Pattern ACTIVITY_TASK = Pattern.compile(
            "(?m)^\\s*mActivityRecord=ActivityRecord\\{[^\\n]*? t(\\d+)\\b");
    private static final Pattern TASK = Pattern.compile("(?m)^\\s*mDisplayId=[^\\n]*? (?:taskId|rootTaskId)=(\\d+)\\b");
    private static final Pattern PID = Pattern.compile("mSession=Session\\{\\S+ (\\d+):");
    private static final Pattern FLAGS = Pattern.compile("(?m)^\\s*fl=([^\\n]*)");
    private static final Pattern SECURE = Pattern.compile("\\bSECURE\\b");
    private static final Pattern HEX = Pattern.compile("^(?:0x)?([0-9a-fA-F]{1,8})(?:\\s|$)");
    private static final int FLAG_SECURE = 0x2000; // WindowManager.LayoutParams.FLAG_SECURE
    private static final Pattern HIDDEN_SYSTEM_BARS = Pattern.compile(
            "(?m)^\\s*Requested non-default-visibility types: [^\\n]*\\bstatusBars\\b[^\\n]*\\bnavigationBars\\b");
    private final String[] windows;
    private final Set<Integer> securePlayers;

    WindowProtection(String visibleWindows, String codecs) {
        windows = valid(visibleWindows) ? visibleWindows.split(WINDOW) : new String[0];
        securePlayers = securePlayers(codecs);
    }

    static WindowProtection current() throws IOException, InterruptedException {
        return new WindowProtection(run("dumpsys -t 1 window visible"), run(CODECS));
    }

    private static String run(String command) throws IOException, InterruptedException {
        Process dump = new ProcessBuilder("/system/bin/sh", "-c", command).start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(dump.getInputStream()))) {
            StringBuilder data = new StringBuilder();
            for (String line; (line = reader.readLine()) != null;) data.append(line).append('\n');
            return dump.waitFor() == 0 ? data.toString() : null;
        } finally {
            dump.destroy();
        }
    }

    private static boolean valid(String dump) {
        return dump != null && !dump.contains("DUMP TIMEOUT") && !dump.contains("DUMP FAILED")
                && !dump.contains("Permission Denial");
    }

    static boolean visible(String window) {
        return window.contains("isVisible=true")
                || (!window.contains("isVisible=") && window.contains("isOnScreen=true"));
    }

    static boolean secureFlag(String window) {
        Matcher flags = FLAGS.matcher(window);
        if (!flags.find()) return false;
        String value = flags.group(1);
        if (SECURE.matcher(value).find()) return true;
        Matcher number = HEX.matcher(value);
        return number.find() && (Long.parseLong(number.group(1), 16) & FLAG_SECURE) != 0;
    }

    private static Set<Integer> securePlayers(String dump) {
        if (!valid(dump)) return null;
        Set<Integer> players = new HashSet<>();
        boolean processes = false;
        int pid = -1;
        for (String line : dump.split("\\n")) {
            String value = line.trim();
            if (value.equals("Processes:")) processes = true;
            if (!processes) continue;
            if (value.startsWith("Process Pid override:")) return players;
            if (value.matches("Pid: \\d+")) pid = Integer.parseInt(value.substring(5));
            if (pid > 0 && value.matches("secure-codec/(?:hw-|sw-)?video-codec:.*")) players.add(pid);
        }
        return null;
    }

    private static boolean matchesTask(String window, int task) {
        Matcher activity = ACTIVITY_TASK.matcher(window);
        if (activity.find() && Integer.parseInt(activity.group(1)) == task) return true;
        Matcher id = TASK.matcher(window);
        return id.find() && Integer.parseInt(id.group(1)) == task;
    }

    static boolean hidesSystemBars(int display, int task) throws IOException, InterruptedException {
        return hidesSystemBars(run("dumpsys -t 1 window visible"), display, task);
    }

    static boolean hidesSystemBars(String dump, int display, int task) {
        if (!valid(dump)) return false;
        String[] windows = dump.split(WINDOW);
        for (int i = 1; i < windows.length; i++) {
            String window = windows[i];
            if (onDisplay(window, display) && visible(window) && matchesTask(window, task)
                    && HIDDEN_SYSTEM_BARS.matcher(window).find()) return true;
        }
        return false;
    }

    private static boolean onDisplay(String window, int display) {
        Matcher id = DISPLAY.matcher(window);
        return id.find() && Integer.parseInt(id.group(1)) == display;
    }

    State state(int display, int task) {
        boolean matched = false;
        for (int i = 1; i < windows.length; i++) {
            String window = windows[i];
            if (!onDisplay(window, display) || !visible(window)) continue;
            if (task > 0 && !matchesTask(window, task)) continue;
            matched = true;
            if (secureFlag(window)) return State.PROTECTED;
            Matcher pid = PID.matcher(window);
            if (securePlayers != null && pid.find()
                    && securePlayers.contains(Integer.parseInt(pid.group(1)))) return State.PROTECTED;
        }
        return matched && securePlayers != null ? State.CLEAR : State.UNKNOWN;
    }
}
