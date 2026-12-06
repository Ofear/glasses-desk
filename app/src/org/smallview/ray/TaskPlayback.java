package org.smallview.ray;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;

/** Keep the selected player's layout steady while Android reports active playback. */
final class TaskPlayback {
    enum State { PLAYING, IDLE, UNKNOWN }

    static boolean active(String pkg, int uid) {
        return CurveScene.protectedApp(pkg) || reported(pkg,uid);
    }

    static boolean reported(String pkg, int uid) {
        return read(pkg, uid, true) == State.PLAYING || read(pkg, uid, false) == State.PLAYING;
    }

    static boolean allowsHostedPlayback(String pkg) {
        return "com.reddit.frontpage".equals(pkg);
    }

    static boolean waitBeforeMenuResize(String pkg, int uid) {
        if (!CurveScene.protectedApp(pkg)) return reported(pkg, uid);
        return read(pkg, uid, true) != State.IDLE || read(pkg, uid, false) != State.IDLE;
    }

    private static State read(String pkg, int uid, boolean session) {
        Process dump = null;
        try {
            dump = new ProcessBuilder("/system/bin/dumpsys", "-t", "1", session ? "media_session" : "audio").start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(dump.getInputStream()))) {
                State state = parse(reader, pkg, uid, session);
                if (state != State.IDLE) return state;
                return dump.waitFor() == 0 ? State.IDLE : State.UNKNOWN;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return State.UNKNOWN;
        } catch (IOException unavailable) {
            return State.UNKNOWN;
        } finally {
            if (dump != null) dump.destroy();
        }
    }

    static State parse(BufferedReader reader, String pkg, int uid, boolean session) throws IOException {
        boolean selected = false;
        boolean valid = false;
        String uidField = " u/pid:" + uid + "/";
        for (String line; (line = reader.readLine()) != null;) {
            line = line.trim();
            if (line.contains("DUMP TIMEOUT") || line.contains("DUMP FAILED")) return State.UNKNOWN;
            if (line.contains(session ? "MEDIA SESSION SERVICE" : "PlaybackActivityMonitor")
                    || line.startsWith(session ? "package=" : "AudioPlaybackConfiguration piid:")) valid = true;
            if (session) {
                if (line.startsWith("package=")) selected = line.equals("package=" + pkg);
                if (selected && line.startsWith("state=PlaybackState")
                        && (line.contains("state=PLAYING") || line.contains("state=3,"))) return State.PLAYING;
            } else if (line.startsWith("AudioPlaybackConfiguration piid:") && line.contains(uidField)
                    && line.contains("state:started") && line.contains("usage=USAGE_MEDIA")) return State.PLAYING;
        }
        return valid ? State.IDLE : State.UNKNOWN;
    }
}
