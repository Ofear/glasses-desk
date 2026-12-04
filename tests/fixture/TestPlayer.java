package org.smallview.ray;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.VideoView;

public final class TestPlayer extends Activity {
    private android.media.session.MediaSession session;
    private void reportPlayback() {
        if (session == null) return;
        boolean playing = video.isPlaying();
        int state = playing ? android.media.session.PlaybackState.STATE_PLAYING : android.media.session.PlaybackState.STATE_PAUSED;
        session.setPlaybackState(new android.media.session.PlaybackState.Builder()
                .setState(state, video.getCurrentPosition(), playing ? 1f : 0f).build());
    }
    private VideoView video;
    private Button playback;
    private final Runnable checkPlayback = () -> logWindow("after3s");
    private Rect previousBounds;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        video = new VideoView(this);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(video, new FrameLayout.LayoutParams(-1, -1));
        playback = new Button(this);
        playback.setText("Pause");
        playback.setTextSize(16);
        playback.setOnClickListener(v -> {
            if (video.isPlaying()) { video.pause(); playback.setText("Play"); }
            else { video.start(); playback.setText("Pause"); }
            reportPlayback();
        });
        playback.setOnLongClickListener(v -> {
            if (session == null) session = new android.media.session.MediaSession(this,"QA player");
            session.setActive(true);
            reportPlayback();
            return true;
        });
        float density = getResources().getDisplayMetrics().density;
        frame.addView(playback, new FrameLayout.LayoutParams(Math.round(100 * density), Math.round(48 * density)));
        Button search = new Button(this);
        search.setText("Open search");
        search.setOnClickListener(v -> startActivity(new Intent(this, SearchPage.class)));
        frame.addView(search, new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP | android.view.Gravity.RIGHT));
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            Button ask = new Button(this);
            ask.setText("Test permission");
            ask.setOnClickListener(v -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 4));
            frame.addView(ask, new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.BOTTOM | android.view.Gravity.RIGHT));
        }
        setContentView(frame);
        getWindow().getInsetsController().hide(WindowInsets.Type.systemBars());
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            Rect bounds = getWindowManager().getCurrentWindowMetrics().getBounds();
            if (!bounds.equals(previousBounds)) {
                previousBounds = new Rect(bounds);
                logWindow("layout");
                checkLater();
            }
        });
        video.setOnPreparedListener(player -> {
            player.setLooping(true);
            video.start();
            reportPlayback();
            checkLater();
        });
        video.setVideoURI(Uri.parse("android.resource://" + getPackageName() + "/raw/sample"));
    }

    public static final class SearchPage extends Activity {
        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            android.widget.LinearLayout body = new android.widget.LinearLayout(this);
            body.setOrientation(android.widget.LinearLayout.VERTICAL);
            body.setBackgroundColor(0xff101010);
            body.setFocusableInTouchMode(true);
            android.widget.EditText search = new android.widget.EditText(this);
            search.setHint("Test search");
            search.setSingleLine(true);
            search.setContentDescription("Test search field");
            search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
            android.widget.TextView result = new android.widget.TextView(this);
            search.setOnEditorActionListener((v, action, event) -> {
                if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
                if ("Glass 6".contentEquals(v.getText())) result.setText("Search received");
                return true;
            });
            body.addView(search);
            android.widget.EditText custom = new android.widget.EditText(this);
            custom.setSingleLine(true);
            custom.setHint("Custom action");
            custom.setContentDescription("Custom action field");
            custom.setImeActionLabel("Find", 7001);
            custom.setOnEditorActionListener((v, action, event) -> {
                if (action != 7001) return false;
                result.setText("Custom search received");
                return true;
            });
            body.addView(custom);
            body.addView(result);
            setContentView(body);
            getWindow().getInsetsController().hide(WindowInsets.Type.systemBars());
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        logWindow("existing-task");
        checkLater();
    }

    private void checkLater() {
        video.removeCallbacks(checkPlayback);
        video.postDelayed(checkPlayback, 3000);
    }

    private void logWindow(String event) {
        Log.i("SmallScreenTest", "event=" + event + " task=" + getTaskId()
                + " instance=" + System.identityHashCode(this) + " playing=" + video.isPlaying() + " positionMs=" + video.getCurrentPosition()
                + " display=" + getDisplay().getDisplayId()
                + " bounds=" + getWindowManager().getCurrentWindowMetrics().getBounds()
                + " buttonPx=" + playback.getWidth() + " textPx=" + playback.getTextSize()
                + " dpi=" + getResources().getConfiguration().densityDpi);
    }

    @Override protected void onDestroy() {
        video.removeCallbacks(checkPlayback);
        if (session != null) session.release();
        super.onDestroy();
    }
}
