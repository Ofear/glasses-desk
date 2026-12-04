package org.smallview.ray;

import java.io.BufferedReader;
import java.io.IOException;

final class MirrorTarget {
    static boolean copiesPhone(BufferedReader lines, String uniqueId, int id) throws IOException {
        boolean found = false, autoMirror = false, sourceIsPhone = false, logicalDisplay = false;
        String heading = "Display " + id + ":";
        for (String line; (line = lines.readLine()) != null;) {
            String value = line.trim();
            if (value.startsWith("Display ") && value.endsWith(":")) {
                logicalDisplay = value.equals(heading);
            } else if (logicalDisplay && value.startsWith("mHasContent=")) {
                return sourceIsPhone && value.equals("mHasContent=false");
            } else if (value.startsWith("mUniqueId=")) {
                found = value.equals("mUniqueId=" + uniqueId);
                autoMirror = false;
            } else if (found && value.startsWith("mFlags=")) {
                try {
                    int flags = Integer.decode(value.substring(7));
                    autoMirror = (flags & 16) != 0 && (flags & 8) == 0;
                } catch (NumberFormatException invalid) { return false; }
            } else if (found && value.startsWith("mDisplayIdToMirror=")) {
                sourceIsPhone = autoMirror && value.equals("mDisplayIdToMirror=0");
                found = false;
            } else if (!line.isEmpty() && !Character.isWhitespace(line.charAt(0))) {
                found = false;
                logicalDisplay = false;
            }
        }
        return false;
    }
}
