package org.smallview.ray;

import java.io.BufferedReader;
import java.io.StringReader;

public final class MirrorTargetTest {
    private static void check(String dump, boolean expected) throws Exception {
        if (MirrorTarget.copiesPhone(new BufferedReader(new StringReader(dump)), "glasses", 2) != expected)
            throw new AssertionError(dump);
    }

    public static void main(String[] args) throws Exception {
        String device = "    mUniqueId=glasses\n";
        String empty = "\n  Display 2:\n    mHasContent=false";
        check(device + "    mFlags=19\n    mDisplayIdToMirror=0" + empty, true);
        check(device + "    mFlags=19\n    mDisplayIdToMirror=0\n  Display 2:\n    mHasContent=true", false);
        check(device + "    mFlags=19\n    mDisplayIdToMirror=0\n  Display 4:\n    mHasContent=false", false);
        check(device + "    mFlags=27\n    mDisplayIdToMirror=0" + empty, false);
        check(device + "    mFlags=3\n    mDisplayIdToMirror=0" + empty, false);
        check(device + "    mFlags=19\n    mDisplayIdToMirror=7" + empty, false);
        check(device + "    mFlags=19\n    mUniqueId=other\n    mDisplayIdToMirror=0" + empty, false);
        check(device + "Section:\n    mFlags=19\n    mDisplayIdToMirror=0" + empty, false);
        System.out.println("Passed: only the chosen virtual mirror of the phone qualifies");
    }
}
