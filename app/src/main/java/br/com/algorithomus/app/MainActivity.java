package br.com.algorithomus.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Keeps a native recovery screen underneath the original simulator.
 * If Android kills/fails the WebView activity, the app stays open and offers
 * a retry instead of returning straight to the phone launcher.
 */
public final class MainActivity extends Activity {
    private boolean launchPending;
    private boolean firstResume = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showRecoveryScreen(false, null);
        launchOriginal();
    }

    private void launchOriginal() {
        try {
            launchPending = true;
            Intent intent = new Intent(this, WebAppActivity.class);
            intent.putExtra(WebAppActivity.EXTRA_APP_ID, AppInfo.ROOT.id);
            startActivity(intent);
        } catch (Exception error) {
            launchPending = false;
            showRecoveryScreen(true, error);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (firstResume) {
            firstResume = false;
            return;
        }
        if (launchPending) {
            launchPending = false;
            showRecoveryScreen(true, null);
        }
    }

    private void showRecoveryScreen(boolean failed, Throwable error) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(48, 48, 48, 48);
        panel.setBackgroundColor(Color.rgb(8, 12, 20));

        TextView title = new TextView(this);
        title.setText(failed
            ? "O Algorithomus não conseguiu manter a tela principal aberta."
            : "Abrindo o Algorithomus…");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER);
        panel.addView(title);

        TextView detail = new TextView(this);
        detail.setText(error == null
            ? "A tela original será aberta. Se ela falhar, este painel permitirá tentar novamente."
            : error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage()));
        detail.setTextColor(Color.LTGRAY);
        detail.setTextSize(14);
        detail.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = 24;
        panel.addView(detail, detailParams);

        Button retry = new Button(this);
        retry.setText("Abrir Algorithomus novamente");
        retry.setOnClickListener(view -> launchOriginal());
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        buttonParams.topMargin = 32;
        panel.addView(retry, buttonParams);
        setContentView(panel);
    }
}