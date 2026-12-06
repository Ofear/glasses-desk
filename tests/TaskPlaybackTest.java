package org.smallview.ray;

import java.io.BufferedReader;
import java.io.StringReader;

public final class TaskPlaybackTest {
    private static void check(boolean session, String text, TaskPlayback.State expected) throws Exception {
        BufferedReader input = new BufferedReader(new StringReader(text));
        if (TaskPlayback.parse(input, "test.player", 10212, session) != expected) throw new AssertionError(text);
    }

    public static void main(String[] args) throws Exception {
        String media = "MEDIA SESSION SERVICE\npackage=test.player\n";
        String audio = "PlaybackActivityMonitor dump time\n";
        check(true, media + "state=PlaybackState {state=PLAYING(3)", TaskPlayback.State.PLAYING);
        check(true, media + "state=PlaybackState {state=PAUSED(2)", TaskPlayback.State.IDLE);
        check(true, media + "package=other.app\nstate=PlaybackState {state=PLAYING(3)", TaskPlayback.State.IDLE);
        check(false, audio + "AudioPlaybackConfiguration piid:1 u/pid:10212/4 state:started usage=USAGE_MEDIA", TaskPlayback.State.PLAYING);
        check(false, audio, TaskPlayback.State.IDLE);
        check(false, audio + "*** SERVICE 'audio' DUMP TIMEOUT (1s) EXPIRED ***", TaskPlayback.State.UNKNOWN);
        check(true, media + "*** SERVICE 'media_session' DUMP FAILED ***", TaskPlayback.State.UNKNOWN);
        check(true, "Permission Denial", TaskPlayback.State.UNKNOWN);
        if (!TaskPlayback.allowsHostedPlayback("com.reddit.frontpage")
                || TaskPlayback.allowsHostedPlayback("com.crunchyroll.crunchyroid")
                || TaskPlayback.allowsHostedPlayback("com.netflix.mediaclient")
                || TaskPlayback.allowsHostedPlayback("com.android.chrome")
                || TaskPlayback.allowsHostedPlayback(null)) throw new AssertionError("Hosted playback policy");
        System.out.println("Playing, paused, other app, empty and partial playback reports passed.");
    }
}
