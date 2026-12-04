package org.smallview.ray;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;

public final class CurveConsent extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!CurveService.validRequest(getIntent())) { finish(); return; }
        CurveService.showConsent(true);
        if (state != null) return;
        MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
        Intent permission = Build.VERSION.SDK_INT >= 34
                ? manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                : manager.createScreenCaptureIntent();
        try { startActivityForResult(permission, 1); }
        catch (RuntimeException unavailable) { finish(); }
    }
    @Override protected void onActivityResult(int request, int result, Intent answer) {
        super.onActivityResult(request,result,answer);
        answered = true;
        if (request == 1) {
            if (result == RESULT_OK && answer != null && CurveService.validRequest(getIntent())) {
                Intent service = new Intent(this,CurveService.class).putExtras(getIntent());
                service.putExtra("grant",answer);
                try { startForegroundService(service); }
                catch (RuntimeException unavailable) { CurveService.cancelRequest(getIntent()); }
            } else {
                CurveService.cancelRequest(getIntent());
            }
        }
        finish();
    }
    @Override protected void onDestroy() {
        if (isFinishing() && !answered) CurveService.cancelRequest(getIntent());
        super.onDestroy();
    }
    private boolean answered;
}
