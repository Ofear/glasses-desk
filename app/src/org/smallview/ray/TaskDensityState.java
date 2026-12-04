package org.smallview.ray;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Reads the task's own density override, including an explicit value equal to the phone's. */
final class TaskDensityState {
    private final Constructor<?> reader;
    private final Method next, readBytes, readInt;
    private final int wantedTask;

    static int original(int task) throws Exception {
        Process dump = new ProcessBuilder("/system/bin/dumpsys", "-t", "2", "window", "--proto").start();
        try (InputStream input = dump.getInputStream()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int length;
            while ((length = input.read(chunk)) != -1) {
                if (bytes.size() + length > 4 * 1024 * 1024) throw new IOException("Window tree too large");
                bytes.write(chunk, 0, length);
            }
            if (dump.waitFor() != 0) throw new IOException("Missing window tree");
            TaskDensityState tree = new TaskDensityState(task);
            // WindowManagerServiceDumpProto.root_window_container.window_container
            int value = tree.search(tree.path(bytes.toByteArray(), 2, 1));
            if (value < 0) throw new IOException("Missing task density");
            return value;
        } finally {
            dump.destroy();
        }
    }

    private TaskDensityState(int task) throws Exception {
        wantedTask = task;
        Class<?> type = Class.forName("android.util.proto.ProtoInputStream");
        reader = type.getConstructor(byte[].class);
        next = type.getMethod("nextField");
        readBytes = type.getMethod("readBytes", long.class);
        readInt = type.getMethod("readInt", long.class);
    }

    private int search(byte[] window) throws Exception {
        // Field numbers from Android's windowmanagerservice.proto (WindowContainerChildProto).
        for (byte[] child : messages(window, 5)) {
            byte[] task = path(child, 5);
            byte[] container;
            if (task != null) {
                container = path(task, 31, 1); // TaskProto.task_fragment.window_container
                if (container == null) container = path(task, 1); // older Android
                if (number(task, 2, -1) == wantedTask && container != null) {
                    byte[] config = path(container, 1); // ConfigurationContainerProto
                    if (config == null) return -1;
                    return number(path(config, 1), 18, 0); // override_configuration.density_dpi
                }
            } else {
                container = path(child, 4, 1); // display area
                if (container == null) container = path(child, 3, 21, 1); // display
                if (container == null) container = path(child, 9, 1); // task fragment
                if (container == null) container = path(child, 2); // generic container
            }
            if (container != null) {
                int result = search(container);
                if (result >= 0) return result;
            }
        }
        return -1;
    }

    private byte[] path(byte[] data, int... fields) throws Exception {
        for (int field : fields) {
            List<byte[]> matches = messages(data, field);
            if (matches.isEmpty()) return null;
            data = matches.get(0);
        }
        return data;
    }

    private List<byte[]> messages(byte[] data, int field) throws Exception {
        List<byte[]> matches = new ArrayList<>();
        if (data == null) return matches;
        Object input = reader.newInstance((Object) data);
        for (int tag; (tag = (int) next.invoke(input)) != -1;) {
            if (tag == field) matches.add((byte[]) readBytes.invoke(input, 0x10c00000000L | field));
        }
        return matches;
    }

    private int number(byte[] data, int field, int fallback) throws Exception {
        if (data == null) return fallback;
        Object input = reader.newInstance((Object) data);
        for (int tag; (tag = (int) next.invoke(input)) != -1;) {
            if (tag == field) return (int) readInt.invoke(input, 0x10500000000L | field);
        }
        return fallback;
    }
}
