package org.smallview.ray;

import static org.smallview.ray.WindowProtection.State.*;

public final class WindowProtectionTest {
    private static String window(String app, int id, int pid, int display, String flags) {
        return "Window #0 Window{abc u0 " + app + "/.Activity}:\n"
                + " mDisplayId=" + display + " taskId=" + id + " mSession=Session{abc " + pid + ":u0a10461}\n"
                + " fl=" + flags + "\n isVisible=true\n";
    }

    private static String codecs(String resources) {
        return "ResourceManagerService: 0x01\n  Processes:\n" + resources + "  Process Pid override:\n"
                + "  Events logs (most recent at top):\n"
                + "  addResource(pid 63, resources secure-codec/hw-video-codec:[]:1)\n";
    }

    private static void check(String windows, String codecs, int display, int task,
                              WindowProtection.State expected) {
        WindowProtection.State actual = new WindowProtection(windows, codecs).state(display, task);
        if (actual != expected) throw new AssertionError("expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        String ordinary = window("example.feed", 32, 42, 0, "81810100");
        String player = window("example.player", 34, 63, 0, "81810180");
        String normalCodec = "    Pid: 42\nnon-secure-codec/hw-video-codec:[]:1\n";
        String protectedCodec = "    Pid: 63\nsecure-codec/hw-video-codec:[]:1\n";
        String playing = codecs(normalCodec + protectedCodec);
        check(ordinary + player, codecs(normalCodec), 0, 34, CLEAR);
        check(ordinary + player, playing, 0, 34, PROTECTED);
        check(ordinary + player, playing, 0, 32, CLEAR);
        check(ordinary + player, playing, 0, 0, PROTECTED);
        check(ordinary + player, codecs(normalCodec), 0, 34, CLEAR);
        check(ordinary + player.replace("example.player", "another.app"), playing, 0, 34, PROTECTED);
        check(ordinary + player.replace("isVisible=true", "isVisible=false"), playing, 0, 0, CLEAR);
        check(ordinary + player.replace("mDisplayId=0", "mDisplayId=25"), playing, 25, 0, PROTECTED);
        check(ordinary + player.replace("mDisplayId=0", "mDisplayId=25"), playing, 0, 0, CLEAR);
        check(ordinary + player.replace("taskId=34", "rootTaskId=34"), playing, 0, 34, PROTECTED);
        String nested = player.replace("taskId=34", "rootTaskId=20")
                + " mActivityRecord=ActivityRecord{abc u0 example.player/.Activity t34}\n";
        check(ordinary + nested, playing, 0, 34, PROTECTED);
        check(player + "DUMP FAILED", playing, 0, 34, UNKNOWN);
        check(player.replace("81810180", "81812180"), codecs(normalCodec), 0, 34, PROTECTED);
        check(player.replace("81810180", "SECURE HARDWARE_ACCELERATED"), null, 0, 34, PROTECTED);
        check(player, codecs("    Pid: 63\nsecure-codec/sw-audio-codec:[]:1\n"), 0, 34, CLEAR);
        check(player, "  Processes:\n" + protectedCodec, 0, 34, UNKNOWN);
        check(player, null, 0, 34, UNKNOWN);
        check(player, playing, 0, 32, UNKNOWN);
        check("*** DUMP TIMEOUT ***", playing, 0, 0, UNKNOWN);
        String hosted = window("any.player", 41, 63, 25, "81810180");
        String immersive = hosted + " Requested non-default-visibility types: statusBars navigationBars captionBar\n";
        if (!WindowProtection.hidesSystemBars(immersive, 25, 41)
                || WindowProtection.hidesSystemBars(immersive, 0, 41)
                || WindowProtection.hidesSystemBars(immersive, 25, 42)
                || WindowProtection.hidesSystemBars(immersive.replace("isVisible=true","isVisible=false"), 25, 41)
                || WindowProtection.hidesSystemBars(hosted, 25, 41)) throw new AssertionError("Immersive window");
        System.out.println("Browsing, protected playback, ordinary video, return to browsing and missing data passed.");
    }
}
