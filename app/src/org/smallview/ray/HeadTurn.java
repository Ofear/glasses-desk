package org.smallview.ray;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class HeadTurn {
    static final int SPACING = 34;

    private boolean hasTick;
    private int tick;
    private float biasX, biasY, biasZ, seconds, yaw, stillSpeed;
    private float x, y, z, quietSeconds;
    private float rateX, rateY, rateZ;
    private float stillX, stillY, stillZ;

    float add(byte[] bytes, int length) {
        if (length == 0) return Float.NaN;
        int start = bytes[0] == 0 ? 1 : 0;
        if (length - start < 44 || bytes[start] != (byte) 0x99 || bytes[start + 1] != 0x65)
            return Float.NaN;
        ByteBuffer packet = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        float ax = packet.getFloat(start + 4), ay = packet.getFloat(start + 8), az = packet.getFloat(start + 12);
        float gravity = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        if (!Float.isFinite(gravity) || gravity < 5 || gravity > 16) return Float.NaN;
        float gx = packet.getFloat(start + 16), gy = packet.getFloat(start + 20), gz = packet.getFloat(start + 24);
        if (!Float.isFinite(gx) || !Float.isFinite(gy) || !Float.isFinite(gz)) return Float.NaN;
        if (Math.max(Math.abs(gx), Math.max(Math.abs(gy), Math.abs(gz))) > 1500f) return Float.NaN;
        float speed = (float)Math.sqrt(gx * gx + gy * gy + gz * gz);
        if (speed > 1500f) return Float.NaN;
        float yawSpeed = Math.abs((ax * gx + ay * gy + az * gz) / gravity);

        int nextTick = packet.getInt(start + 40);
        long elapsed = Integer.toUnsignedLong(nextTick - tick);
        tick = nextTick;
        if (!hasTick) {
            hasTick = true;
            stillSpeed = yawSpeed;
            x = ax / gravity;
            y = ay / gravity;
            z = az / gravity;
            return yaw;
        }
        if (elapsed == 0 || elapsed > 1000) return Float.NaN;
        float dt = elapsed / 10000f;
        if (!ready()) {
            stillSpeed += Math.min(1f, dt / .04f) * (yawSpeed - stillSpeed);
            if (seconds == 0f) {
                stillX = ax / gravity;
                stillY = ay / gravity;
                stillZ = az / gravity;
            }
            float upright = (stillX * ax + stillY * ay + stillZ * az) / gravity;
            if (speed < 8f && stillSpeed < 2.5f && upright > .99985f) {
                seconds += dt;
                adjustBias(gx - biasX, gy - biasY, gz - biasZ, dt / seconds);
            } else {
                seconds = 0f;
                biasX = biasY = biasZ = 0f;
            }
            updateGravity(gx - biasX, gy - biasY, gz - biasZ, ax, ay, az, gravity, dt);
            return yaw;
        }
        float turnX = gx - biasX, turnY = gy - biasY, turnZ = gz - biasZ;
        updateGravity(turnX, turnY, turnZ, ax, ay, az, gravity, dt);
        if (turnX * turnX + turnY * turnY + turnZ * turnZ < .25f * .25f) {
            quietSeconds += dt;
            if (quietSeconds > .25f) adjustBias(turnX, turnY, turnZ, Math.min(1f, dt / 2f));
        } else {
            quietSeconds = 0f;
        }
        // Remove the bias in sensor space before projecting yaw onto the changing up axis.
        float turn = -(x * turnX + y * turnY + z * turnZ);
        if (Math.abs(turn) >= .8f) yaw += turn * dt;
        if (yaw > 180f) yaw -= 360f;
        else if (yaw < -180f) yaw += 360f;
        return yaw;
    }

    private void adjustBias(float dx, float dy, float dz, float weight) {
        biasX += dx * weight;
        biasY += dy * weight;
        biasZ += dz * weight;
    }

    private void updateGravity(float gx, float gy, float gz, float ax, float ay, float az,
            float length, float dt) {
        // Follow the gyro during a turn. Use gravity slowly to remove gyro drift.
        float smoothRate = Math.min(1f, dt / .012f);
        rateX += smoothRate * (gx - rateX);
        rateY += smoothRate * (gy - rateY);
        rateZ += smoothRate * (gz - rateZ);
        float radians = (float)Math.toRadians(dt);
        float nextX = x + radians * (gz * y - gy * z);
        float nextY = y + radians * (gx * z - gz * x);
        float nextZ = z + radians * (gy * x - gx * y);
        if (length > 8f && length < 12f) {
            float correction = Math.min(1f, dt / .25f);
            nextX += correction * (ax / length - nextX);
            nextY += correction * (ay / length - nextY);
            nextZ += correction * (az / length - nextZ);
        }
        float normal = (float)Math.sqrt(nextX * nextX + nextY * nextY + nextZ * nextZ);
        if (normal < .1f) return;
        x = nextX / normal;
        y = nextY / normal;
        z = nextZ / normal;
    }

    boolean ready() { return seconds >= .45f; }

    void recenter() { yaw = 0f; }

    float[] gravity() { return new float[]{x, y, z}; }

    float[] gravityAtDisplay() {
        // Predict one 60 Hz frame. Keep the lead short at fast turns.
        float speed = (float)Math.sqrt(rateX * rateX + rateY * rateY + rateZ * rateZ);
        float advance = (float)Math.toRadians(Math.min(1f / 60f, 1.5f / Math.max(1f, speed)));
        return new float[]{x + advance * (rateZ * y - rateY * z),
                y + advance * (rateX * z - rateZ * x), z + advance * (rateY * x - rateX * y)};
    }

    static float gtMaxPitch(float[] level, float[] gravity) {
        // GT Max nods rotate gravity in the X/Z plane. Use the start pose as zero.
        double across = level[2] * gravity[0] - level[0] * gravity[2];
        double forward = level[0] * gravity[0] + level[2] * gravity[2];
        if (across * across + forward * forward < .01) return Float.NaN;
        return (float)Math.toDegrees(Math.atan2(across, forward));
    }

    static float steadyView(float previous, float measured) {
        if (Float.isNaN(previous)) return measured;
        float change = (measured - previous + 540f) % 360f - 180f;
        return Math.abs(change) < .08f ? previous : measured;
    }

    static double relativeAngle(double target, double yaw) {
        double offset = (target - yaw) % 360d;
        if (offset > 180d) return offset - 360d;
        return offset < -180d ? offset + 360d : offset;
    }

}
