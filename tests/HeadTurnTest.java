package org.smallview.ray;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class HeadTurnTest {
    private static void check(boolean expected, String message) {
        if (!expected) throw new AssertionError(message);
    }

    private static byte[] motion(int tick, float spin) {
        ByteBuffer packet = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
        packet.put(0, (byte) 0x99);
        packet.put(1, (byte) 0x65);
        packet.put(2, (byte) 0x40);
        packet.putFloat(8, 9.8f);
        packet.putFloat(20, spin);
        packet.putInt(40, tick);
        return packet.array();
    }

    private static byte[] nod(int tick, float tilt, float pitchRate) {
        byte[] report = motion(tick, pitchRate);
        ByteBuffer packet = ByteBuffer.wrap(report).order(ByteOrder.LITTLE_ENDIAN);
        double angle = Math.toRadians(tilt);
        packet.putFloat(4, 9.8f * (float)Math.sin(angle));
        packet.putFloat(8, 0);
        packet.putFloat(12, 9.8f * (float)Math.cos(angle));
        packet.putFloat(16, 3f);
        return report;
    }

    public static void main(String[] args) {
        HeadTurn tracker = new HeadTurn();
        check(Float.isNaN(tracker.add(new byte[0], 0)), "empty report");
        byte[] ack = motion(0, 0);
        ack[1] = (byte) 0xc8;
        check(Float.isNaN(tracker.add(ack, ack.length)), "ack is not motion");
        float yaw = 0f;
        int sample = 0;
        for (; sample < 350; sample++) yaw = tracker.add(motion(sample * 20, 1.5f), 64);
        check(yaw == 0f, "still readings establish the zero");
        for (; sample < 850; sample++) yaw = tracker.add(motion(sample * 20, -32.5f), 64);
        check(Math.abs(yaw - 34f) < .2f, "right turn moves 34 degrees");
        for (; sample < 1350; sample++) yaw = tracker.add(motion(sample * 20, 35.5f), 64);
        check(Math.abs(yaw) < .2f, "turning back returns to the middle");
        check(Float.isNaN(tracker.add(motion((sample - 1) * 20, 0), 64)),
                "repeated reports do not keep the motion signal alive");
        check(Float.isNaN(tracker.add(motion(sample * 20 + 2000, 0), 64)),
                "a large jump is not fresh movement");
        check(HeadTurn.relativeAngle(0, 360f) == 0d && HeadTurn.relativeAngle(34, -326f) == 0d,
                "angles wrap around the viewer");
        HeadTurn slowStart = new HeadTurn();
        float steady = 0f;
        for (int i = 0; i < 300; i++) slowStart.add(motion(i * 20, 5f), 64);
        for (int i = 300; i < 850; i++) steady = slowStart.add(motion(i * 20, 0f), 64);
        check(Math.abs(steady) < .3f, "slow turns at startup do not become still bias");
        HeadTurn movingAtStart = new HeadTurn();
        for (int i = 0; i < 300; i++) movingAtStart.add(motion(i * 20, -3f), 64);
        check(!movingAtStart.ready(), "do not lock the room while the wearer starts in motion");
        for (int i = 300; i < 3000; i++) yaw = movingAtStart.add(motion(i * 20, 0f), 64);
        check(movingAtStart.ready() && Math.abs(yaw) < .1f, "slow movement at startup does not cause drift at rest");

        HeadTurn holdingStill = new HeadTurn();
        for (int i = 0; i < 500; i++) holdingStill.add(motion(i * 20, 0f), 64);
        for (int i = 500; i < 15500; i++) yaw = holdingStill.add(motion(i * 20, .7f), 64);
        check(Math.abs(yaw) < .1f, "small sensor errors do not drag the workspace while still");
        for (int i = 15500; i < 16000; i++) yaw = holdingStill.add(motion(i * 20, -6f), 64);
        check(yaw > 5f, "slow intentional turns still move the view");

        HeadTurn slowTurn = new HeadTurn();
        for (int i = 0; i < 500; i++) slowTurn.add(motion(i * 20, 0f), 64);
        for (int i = 500; i < 5500; i++) yaw = slowTurn.add(motion(i * 20, -1f), 64);
        check(Math.abs(yaw - 10f) < .2f, "a slow turn does not get added to the sensor bias");
        slowTurn.recenter();
        check(slowTurn.ready() && Math.abs(slowTurn.add(motion(5500 * 20, 0), 64)) < .1f,
                "recenter keeps the sensor bias and moves the room straight ahead");

        float s = (float)Math.sin(Math.toRadians(20));
        float c = (float)Math.cos(Math.toRadians(20));
        // Start pose from the S23/GT Max test. Leave Y out of the pitch change.
        float[] level = {.62265f, 0f, .78250f};
        float[] raised = {level[0] * c + level[2] * s, 0f, level[2] * c - level[0] * s};
        float[] lowered = {level[0] * c - level[2] * s, 0f, level[2] * c + level[0] * s};
        check(Math.abs(HeadTurn.gtMaxPitch(level, raised) - 20f) < .1f
                && Math.abs(HeadTurn.gtMaxPitch(level, lowered) + 20f) < .1f,
                "automatically read GT Max up and down without saved settings");
        check(Math.abs(HeadTurn.gtMaxPitch(level, new float[]{level[0] * .8f, .6f, level[2] * .8f})) < .01f,
                "sideways tilt does not change height");
        check(Math.abs(HeadTurn.gtMaxPitch(raised, raised)) < .01f, "recenter at a raised head angle");
        check(Float.isNaN(HeadTurn.gtMaxPitch(level, new float[]{0, 1, 0})),
                "preserve the last height if the pitch reading has no usable angle");
        float[] upright = {0, 0, 1};
        check(HeadTurn.steadyView(0f, .04f) == 0f && HeadTurn.steadyView(0f, -.04f) == 0f,
                "normal small movements do not shake the picture");
        check(HeadTurn.steadyView(0f, 2f) == 2f, "a deliberate change updates the picture");
        check(HeadTurn.steadyView(179.98f, -179.98f) == 179.98f, "no shake at the full turn boundary");

        HeadTurn biasedNod = new HeadTurn();
        for (int i = 0; i < 500; i++) biasedNod.add(nod(i * 20, 0f, 0f), 64);
        check(biasedNod.ready(), "a sideways sensor offset does not block startup");
        for (int i = 500; i < 1500; i++) biasedNod.add(nod(i * 20, (i - 499) * .04f, -20f), 64);
        for (int i = 1500; i < 2500; i++) yaw = biasedNod.add(nod(i * 20, 40f, 0f), 64);
        check(Math.abs(yaw) < .2f, "a gyro bias must not turn a nod into a false left/right turn");

        HeadTurn quickTilt = new HeadTurn();
        byte[] uprightReport = motion(0, 0);
        ByteBuffer uprightPacket = ByteBuffer.wrap(uprightReport).order(ByteOrder.LITTLE_ENDIAN);
        uprightPacket.putFloat(8, 0);
        uprightPacket.putFloat(12, 9.8f);
        quickTilt.add(uprightReport, uprightReport.length);
        for (int i = 1; i <= 50; i++) {
            byte[] report = motion(i * 20, 0);
            ByteBuffer packet = ByteBuffer.wrap(report).order(ByteOrder.LITTLE_ENDIAN);
            float headAngle = (float)Math.toRadians(i * .4);
            packet.putFloat(4, 9.8f * (float)Math.sin(headAngle));
            packet.putFloat(8, 0f);
            packet.putFloat(12, 9.8f * (float)Math.cos(headAngle));
            packet.putFloat(20, -200f);
            quickTilt.add(report, report.length);
        }
        check(Math.abs(HeadTurn.gtMaxPitch(upright, quickTilt.gravity()) - 20f) < .5f,
                "the gravity estimate follows a real fast tilt without waiting for the slow correction");
        float lead = HeadTurn.gtMaxPitch(upright, quickTilt.gravityAtDisplay())
                - HeadTurn.gtMaxPitch(upright, quickTilt.gravity());
        check(lead > 1.2f && lead < 1.6f, "the draw gets a short and bounded lead during a turn");

        HeadTurn stillHead = new HeadTurn();
        stillHead.add(uprightReport, uprightReport.length);
        for (int i = 1; i <= 30; i++) {
            byte[] report = motion(i * 20, 0);
            ByteBuffer packet = ByteBuffer.wrap(report).order(ByteOrder.LITTLE_ENDIAN);
            packet.putFloat(4, 9.8f * s);
            packet.putFloat(8, 0f);
            packet.putFloat(12, 9.8f * c);
            stillHead.add(report, report.length);
        }
        check(Math.abs(HeadTurn.gtMaxPitch(upright, stillHead.gravity())) < 5f,
                "a short acceleration without a turn cannot cause a full tilt");
        check(Math.abs(HeadTurn.gtMaxPitch(upright, stillHead.gravityAtDisplay())
                - HeadTurn.gtMaxPitch(upright, stillHead.gravity())) < .01f,
                "no lead is added while the wearer holds still");
        System.out.println("GT reports, still calibration, yaw and fixed window positions passed.");
    }
}
