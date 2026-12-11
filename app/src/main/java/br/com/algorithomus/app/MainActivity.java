package br.com.algorithomus.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Entry point for the original Algorithomus experience.
 *
 * The previous prototype replaced the original root page with a generic
 * launcher. This activity now enters the preserved original runtime instead.
 */
public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent launchOriginal = new Intent(this, WebAppActivity.class);
        launchOriginal.putExtra(WebAppActivity.EXTRA_APP_ID, AppInfo.ROOT.id);
        startActivity(launchOriginal);
        finish();
    }
}