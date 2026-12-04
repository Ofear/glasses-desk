package org.smallview.ray;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

final class RecentApps {
    private static final int MAX = 6;

    static List<String> read(String saved) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (String name : saved.split("\n")) {
            if (!name.isEmpty()) names.add(name);
            if (names.size() == MAX) break;
        }
        return new ArrayList<>(names);
    }

    static String opened(String saved, String name) {
        return String.join("\n", read(name + "\n" + saved));
    }
}
