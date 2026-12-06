package org.smallview.ray;

public final class TaskWindowTest {
    private static final String PHONE = "  Display: mDisplayId=0 (organized)\n"
            + "  mCurrentFocus=Window{3f91 u0 org.example/org.example.Player}\n"
            + "  mFocusedApp=ActivityRecord{33ab u0 org.example/.Player t74}\n";
    private static final String EXTERNAL = "  Display: mDisplayId=2\n"
            + "  mCurrentFocus=Window{11aa u0 someone.else/.Home}\n"
            + "  mFocusedApp=ActivityRecord{22aa u0 someone.else/.Home t22}\n";
    private static final String PLAYER = "  Window #4 Window{3f91 u0 org.example/org.example.Player}:\n"
            + "    mOwnerUid=10129 showForAllUsers=false package=org.example appop=NONE\n"
            + "    mAttrs={(0,0)(fillxfill) ty=BASE_APPLICATION}\n"
            + "    mActivityRecord=ActivityRecord{33ab u0 org.example/.Player t74}\n"
            + "    Frames: parent=[0,0][1920,1080] display=[0,0][1920,1080] frame=[320,180][1600,900] last=[0,0][1920,1080]\n";

    private static void focusForToolbar() {
        TaskWindow app = TaskWindow.read(EXTERNAL + PHONE, "", -1);
        check(app.toolbarTask(null) == 74, "normal title resolves the native menu");
        String title = PHONE.replace("u0 org.example/org.example.Player", "u0 Player/PlaybackSurface");
        TaskWindow custom = TaskWindow.read(title, "", -1);
        check("Player".equals(custom.windowPackage), "a custom title can look like a package");
        check(custom.toolbarTask(null) == -1, "a title alone cannot claim another app's focus");
        check(custom.toolbarTask(PLAYER) == 74, "use the window's real owner when its title has a slash");
        check(custom.toolbarTask(PLAYER.replace("package=org.example", "package=com.android.systemui")) == -1,
                "an unrelated overlay cannot open the player menu");
        check(custom.toolbarTask(PLAYER.replace("Window{3f91", "Window{f15")) == -1,
                "an older window from the same app cannot claim focus");
        String shade = PHONE.replace("u0 org.example/org.example.Player", "u0 NotificationShade");
        TaskWindow plain = TaskWindow.read(shade, "", -1);
        check(plain.windowPackage == null && plain.toolbarTask(PLAYER) == 74, "titles without a slash still work");
    }

    public static void main(String[] args) {
        focusForToolbar();
        check(TaskWindow.freeformTaskIds("TASKS").isEmpty(), "no freeform tasks before a launch");
        java.util.Set<Integer> opened = TaskWindow.freeformTaskIds("TASKS 8 26");
        opened.removeAll(TaskWindow.freeformTaskIds("TASKS 8"));
        check(opened.equals(java.util.Collections.singleton(26)), "Home restores the new task only");
        check(TaskWindow.freeformTaskIds("TASKS 0") == null && TaskWindow.freeformTaskIds("") == null,
                "a failed task read does not count as an empty list");
        String launcher = PHONE.replace("org.example", "chosen.launcher").replace(".Player", ".Home");
        check(TaskWindow.read(launcher, "", -1).isFocusedActivity("chosen.launcher", "chosen.launcher.Home", launcher),
                "the resolved Home activity has focus on the phone");
        check(!TaskWindow.read(launcher.replace("mDisplayId=0", "mDisplayId=2"), "", -1)
                .isFocusedActivity("chosen.launcher", "chosen.launcher.Home", launcher), "Home on another display");
        check(!TaskWindow.read(launcher.replace("mCurrentFocus=Window{3f91 u0 chosen.launcher/chosen.launcher.Home}",
                "mCurrentFocus=Window{abc u0 NotificationShade}"), "", -1)
                .isFocusedActivity("chosen.launcher", "chosen.launcher.Home", launcher), "a system window covers Home");
        String dump = PHONE + EXTERNAL + PLAYER;
        TaskWindow player = TaskWindow.read(dump, "org.example", 10129);
        check(player.task == 74 && player.fits(320,180,1600,900), "actual focused player");
        check(!player.fits(300,180,1600,900), "different width");
        String offsetFrame = dump.replace("parent=[0,0][1920,1080]", "parent=[344,204][1371,822]")
                .replace("frame=[320,180][1600,900]",
                "frame=[936,144][1963,762]");
        check(TaskWindow.read(offsetFrame, "org.example", 10129).fits(936,144,1963,762),
                "Galaxy-style offset uses the visible app frame");
        check(TaskWindow.read(dump, "org.example", 11129).frame == null, "other user");
        check(TaskWindow.read(dump, "other.package", 10129).frame == null, "wrong package");
        check(TaskWindow.read(PHONE + PLAYER.replace("t74}", "t72}"), "org.example", 10129).frame == null,
                "old task in same app");
        check(TaskWindow.read(PHONE + PLAYER.replace("Window{3f91", "Window{1123"), "org.example", 10129).frame == null,
                "background window");
        check(TaskWindow.read(EXTERNAL + PLAYER, "org.example", 10129).frame == null, "wrong display");
        check(TaskWindow.read(PHONE.replace("Window{3f91 u0 org.example/org.example.Player}", "null") + PLAYER,
                "org.example", 10129).frame == null, "system transition");
        check(!TaskWindow.read(PHONE + PLAYER.replace("frame=[320,180][1600,900]", "frame=[0,0][1920,1080]"),
                "org.example", 10129).fits(320,180,1600,900), "full-screen player");
        String dialog = PLAYER.replace("ty=BASE_APPLICATION", "ty=APPLICATION")
                .replace("frame=[320,180][1600,900]", "frame=[550,300][1000,650]");
        String baseBehindDialog = PLAYER.replace("Window{3f91", "Window{55cc");
        check(TaskWindow.read(PHONE + dialog + baseBehindDialog, "org.example", 10129).fits(320,180,1600,900),
                "an app dialog has input focus, the underlying real app keeps the right size");
        check(TaskWindow.read(PHONE + dialog, "org.example", 10129).frame == null,
                "a popup alone cannot prove app size");
        TaskWindow noFrame = TaskWindow.read(PHONE + PLAYER.replace(" frame=", " missing="), "org.example", 10129);
        check(noFrame.ownsFocus && noFrame.frame == null, "return to picker when the app frame is missing");
        String inputWindow = "  imeInputTarget in display# 0 Window{" + player.window + " u0 org.example/.Player}\n";
        String shown = "        mImeShowing=true        showImePostLayout not scheduled\n";
        check(TaskWindow.read(PHONE + shown + PLAYER + inputWindow, "org.example", 10129).keyboardHasFocus(),
                "the keyboard belongs to the selected window");
        check(!TaskWindow.read(PHONE + shown + PLAYER + inputWindow.replace(player.window, "aaa"),
                "org.example", 10129).keyboardHasFocus(), "another window owns the keyboard");
        check(!TaskWindow.read(PHONE + PLAYER + inputWindow, "org.example", 10129).keyboardHasFocus(),
                "the closed keyboard leaves Back to the app");
        TaskWindow permission = TaskWindow.read(PHONE.replace("org.example/.Player", "com.google.android.permissioncontroller/.GrantPermissionsActivity"),
                "org.example", 10129);
        for (int elapsedSeconds = 0; elapsedSeconds <= 120; elapsedSeconds += 2) {
            check(permission.waitingForPermission(), "a real permission screen at " + elapsedSeconds + "s keeps the pending check");
        }
        check(!player.waitingForPermission() && player.fits(320,180,1600,900), "size check resumes after the long prompt");
        check(!TaskWindow.read(PHONE.replace("org.example/.Player", "other.permissioncontroller/.GrantPermissionsActivity"),
                "org.example", 10129).temporaryFocus("org.example"), "unrelated permission-named app ends the wait");
        check(!TaskWindow.read(PHONE.replace("org.example/.Player", "com.android.permissioncontroller/.Settings"),
                "org.example", 10129).waitingForPermission(), "an unrelated settings screen ends the wait");
        check(permission.temporaryFocus("org.example") && !permission.ownsFocus, "wait for Android permission");
        check(!TaskWindow.read(PHONE.replace("org.example/.Player", "some.other/.App"), "org.example", 10129)
                .temporaryFocus("org.example"), "leave unrelated app alone");
        check(TaskWindow.read("  Display: mDisplayId=0\n mFocusedApp=null\n", "org.example", 10129)
                .temporaryFocus("org.example"), "wait for window transition");
        System.out.println("PASS: focused player frame, app identity, display, warm task, transition and full screen");
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }
}
