package org.smallview.ray;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class RecentAppsTest {
    public static void main(String[] args) {
        equal(RecentApps.read(""), Collections.emptyList());
        String saved = "";
        for (String app : Arrays.asList("a", "b", "c", "d", "e", "f", "g")) {
            saved = RecentApps.opened(saved, app);
        }
        equal(RecentApps.read(saved), Arrays.asList("g", "f", "e", "d", "c", "b"));
        equal(RecentApps.read(RecentApps.opened(saved, "d")), Arrays.asList("d", "g", "f", "e", "c", "b"));
        equal(RecentApps.read("a\na\n\nb"), Arrays.asList("a", "b"));
        System.out.println("PASS: recent apps are unique, newest first, limited to six");
    }

    private static void equal(List<String> actual, List<String> expected) {
        if (!actual.equals(expected)) throw new AssertionError(actual + " != " + expected);
    }
}
