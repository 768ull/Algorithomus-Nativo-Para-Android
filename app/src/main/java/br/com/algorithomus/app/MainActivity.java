package br.com.algorithomus.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Algorithomus Nativo: the phone shell is a native Android Activity.
 * WebView is deliberately not used here. Individual web applications are opened
 * by WebAppActivity, which is the only Activity that creates a WebView.
 */
public final class MainActivity extends Activity {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> iconCache = new HashMap<>();

    private FrameLayout pageHost;
    private GridLayout pageOne;
    private GridLayout pageTwo;
    private TextView clockText;
    private TextView dateText;
    private TextView networkText;
    private TextView batteryText;
    private TextView pageHint;
    private int currentPage = 0;
    private float downX;
    private float downY;

    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private boolean callbackRegistered;

    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            updateClock();
            mainHandler.postDelayed(this, 30_000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        connectivityManager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        buildNativeHome();
        applyImmersiveMode();
        updateDeviceStatus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerNetworkCallback();
        updateDeviceStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyImmersiveMode();
        updateDeviceStatus();
        mainHandler.removeCallbacks(clockTick);
        mainHandler.post(clockTick);
    }

    @Override
    protected void onPause() {
        mainHandler.removeCallbacks(clockTick);
        super.onPause();
    }

    @Override
    protected void onStop() {
        unregisterNetworkCallback();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        for (Bitmap bitmap : iconCache.values()) {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
        iconCache.clear();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersiveMode();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            float dx = event.getX() - downX;
            float dy = event.getY() - downY;
            float threshold = dp(72);
            if (Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                showPage(dx < 0 ? 1 : 0);
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (currentPage != 0) {
            showPage(0);
        } else {
            moveTaskToBack(true);
        }
    }

    private void buildNativeHome() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(7, 11, 19));

        ImageView wallpaper = new ImageView(this);
        wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap wallpaperBitmap = loadAssetBitmap("site/assets/img/bg.webp");
        if (wallpaperBitmap != null) wallpaper.setImageBitmap(wallpaperBitmap);
        root.addView(wallpaper, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View scrim = new View(this);
        scrim.setBackgroundColor(0x8A050A13);
        root.addView(scrim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(16), dp(18), dp(16));
        root.addView(content, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        content.addView(buildStatusRow(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

        TextView productLabel = text("ALGORITHOMUS  •  NATIVO PARA ANDROID", 10,
            0xDCE7F6, Typeface.BOLD);
        productLabel.setLetterSpacing(0.10f);
        productLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(28));
        labelParams.topMargin = dp(10);
        content.addView(productLabel, labelParams);

        clockText = text("--:--", 48, Color.WHITE, Typeface.NORMAL);
        clockText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams clockParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        clockParams.topMargin = dp(2);
        content.addView(clockText, clockParams);

        dateText = text("", 13, 0xD6DDE9, Typeface.NORMAL);
        dateText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(26));
        content.addView(dateText, dateParams);

        TextView subtitle = text("Seu telefone, seus aplicativos.", 12,
            0xB8C4D5, Typeface.NORMAL);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(30));
        subtitleParams.topMargin = dp(6);
        content.addView(subtitle, subtitleParams);

        pageHost = new FrameLayout(this);
        LinearLayout.LayoutParams pageParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        pageParams.topMargin = dp(12);
        pageParams.bottomMargin = dp(6);
        content.addView(pageHost, pageParams);

        pageOne = createGrid(AppInfo.PAGE_ONE);
        pageTwo = createGrid(AppInfo.PAGE_TWO);
        pageHost.addView(pageOne, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pageHost.addView(pageTwo, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pageTwo.setVisibility(View.GONE);

        pageHint = text("", 11, 0xD5DDEC, Typeface.NORMAL);
        pageHint.setGravity(Gravity.CENTER);
        content.addView(pageHint, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(28)));
        showPage(0);

        setContentView(root);
        updateClock();
    }

    private View buildStatusRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView time = text("Algorithomus", 12, Color.WHITE, Typeface.BOLD);
        row.addView(time, new LinearLayout.LayoutParams(0, dp(28), 1f));

        networkText = text("VERIFICANDO REDE", 10, 0xFFBFD4F7, Typeface.BOLD);
        networkText.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        row.addView(networkText, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));

        batteryText = text("—%", 10, 0xFFE8EDF5, Typeface.BOLD);
        batteryText.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        LinearLayout.LayoutParams batteryParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
        batteryParams.leftMargin = dp(12);
        row.addView(batteryText, batteryParams);
        return row;
    }

    private GridLayout createGrid(java.util.List<AppInfo> apps) {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);
        grid.setUseDefaultMargins(false);
        grid.setPadding(0, dp(4), 0, dp(4));

        for (AppInfo app : apps) {
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dp(6), dp(10), dp(6), dp(8));
            tile.setBackground(rounded(0x64192334, 0x465D7797, dp(18)));
            tile.setClickable(true);
            tile.setFocusable(true);
            tile.setContentDescription(app.name);
            tile.setElevation(dp(2));
            tile.setOnClickListener(v -> openApp(app));

            ImageView icon = new ImageView(this);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            Bitmap bitmap = loadAssetBitmap("site/assets/img/Icones/" + app.icon);
            if (bitmap != null) icon.setImageBitmap(bitmap);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(58), dp(58));
            iconParams.bottomMargin = dp(8);
            tile.addView(icon, iconParams);

            TextView label = text(app.name, 12, Color.WHITE, Typeface.BOLD);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(2);
            tile.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

            GridLayout.LayoutParams cell = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
                GridLayout.spec(GridLayout.UNDEFINED, 1f));
            cell.width = 0;
            cell.height = dp(122);
            cell.setMargins(dp(4), dp(5), dp(4), dp(5));
            grid.addView(tile, cell);
        }
        return grid;
    }

    private void openApp(AppInfo app) {
        Intent intent = new Intent(this, WebAppActivity.class);
        intent.putExtra(WebAppActivity.EXTRA_APP_ID, app.id);
        startActivity(intent);
    }

    private void showPage(int page) {
        currentPage = page == 1 ? 1 : 0;
        if (pageOne == null || pageTwo == null) return;
        pageOne.setVisibility(currentPage == 0 ? View.VISIBLE : View.GONE);
        pageTwo.setVisibility(currentPage == 1 ? View.VISIBLE : View.GONE);
        if (pageHint != null) {
            pageHint.setText(currentPage == 0
                ? "●  ○     Deslize para a esquerda"
                : "○  ●     Deslize para a direita");
        }
    }

    private void updateClock() {
        Date now = new Date();
        if (clockText != null) {
            clockText.setText(new SimpleDateFormat("HH:mm", new Locale("pt", "BR")).format(now));
        }
        if (dateText != null) {
            String date = new SimpleDateFormat("EEEE, dd 'de' MMMM", new Locale("pt", "BR")).format(now);
            if (!date.isEmpty()) date = Character.toUpperCase(date.charAt(0)) + date.substring(1);
            dateText.setText(date);
        }
    }

    private void updateDeviceStatus() {
        boolean online = hasValidatedInternet();
        if (networkText != null) {
            if (!online) {
                networkText.setText("OFFLINE · LOCAL");
                networkText.setTextColor(0xFFFFC978);
            } else {
                networkText.setText("ONLINE · " + networkTransportName());
                networkText.setTextColor(0xFF9FE2B5);
            }
        }

        if (batteryText != null) {
            BatteryManager battery = (BatteryManager) getSystemService(BATTERY_SERVICE);
            int percent = battery != null
                ? battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) : -1;
            batteryText.setText(percent >= 0 ? percent + "%" : "—%");
        }
    }

    private boolean hasValidatedInternet() {
        if (connectivityManager == null) return false;
        Network active = connectivityManager.getActiveNetwork();
        if (active == null) return false;
        NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(active);
        return caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    private String networkTransportName() {
        if (connectivityManager == null) return "REDE";
        Network active = connectivityManager.getActiveNetwork();
        NetworkCapabilities caps = active == null ? null : connectivityManager.getNetworkCapabilities(active);
        if (caps == null) return "REDE";
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "WI-FI";
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "4G/5G";
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "ETHERNET";
        return "REDE";
    }

    private void registerNetworkCallback() {
        if (callbackRegistered || connectivityManager == null) return;
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) {
                runOnUiThread(MainActivity.this::updateDeviceStatus);
            }
            @Override public void onLost(Network network) {
                runOnUiThread(MainActivity.this::updateDeviceStatus);
            }
            @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                runOnUiThread(MainActivity.this::updateDeviceStatus);
            }
        };
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback);
            callbackRegistered = true;
        } catch (Exception ignored) {
            callbackRegistered = false;
        }
    }

    private void unregisterNetworkCallback() {
        if (!callbackRegistered || connectivityManager == null || networkCallback == null) return;
        try { connectivityManager.unregisterNetworkCallback(networkCallback); }
        catch (Exception ignored) { }
        callbackRegistered = false;
    }

    private Bitmap loadAssetBitmap(String path) {
        if (iconCache.containsKey(path)) return iconCache.get(path);
        try (InputStream input = getAssets().open(path)) {
            Bitmap bitmap = BitmapFactory.decodeStream(input);
            iconCache.put(path, bitmap);
            return bitmap;
        } catch (Exception ignored) {
            iconCache.put(path, null);
            return null;
        }
    }

    private TextView text(String value, int sizeSp, int color, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create("sans-serif", style));
        view.setIncludeFontPadding(false);
        return view;
    }

    private GradientDrawable rounded(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void applyImmersiveMode() {
        Window window = getWindow();
        if (window == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            );
        }
    }
}
