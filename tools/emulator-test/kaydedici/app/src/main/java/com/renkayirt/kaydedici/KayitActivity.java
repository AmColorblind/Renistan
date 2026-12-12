package com.renkayirt.kaydedici;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;

/** Izin penceresini acar; onaylaninca servisi baslatir ve kapanir. "durdur" ekstrasi ile servisi durdurur. */
public class KayitActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().getBooleanExtra("durdur", false)) {
            stopService(new Intent(this, KayitServisi.class));
            finish();
            return;
        }
        MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(m.createScreenCaptureIntent(), 1);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res == RESULT_OK && data != null) {
            Intent i = new Intent(this, KayitServisi.class).putExtra("kod", res).putExtra("veri", data);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        }
        finish();
    }
}
