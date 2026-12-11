package br.com.algorithomus.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.util.Log;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.CookieManager;
import android.webkit.ConsoleMessage;
import android.webkit.MimeTypeMap;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.Gravity;

import androidx.annotation.NonNull;
import androidx.webkit.WebViewAssetLoader;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Iterator;
import org.json.JSONObject;

/**
 * The only screen in the native test APK that owns a WebView.
 * Each WebAppActivity instance hosts one original application from assets/site/apps.
 * The native launcher itself is a normal Android View hierarchy.
 */
public final class WebAppActivity extends Activity {
    public static final String EXTRA_APP_ID = "br.com.algorithomus.nativo.test.APP_ID";

    private static final String OFFICIAL_HOST = "algorithomus.com.br";
    private static final String OFFICIAL_ORIGIN = "https://" + OFFICIAL_HOST;
    private static final int LOCAL_MODE_NONE = 0;
    private static final int LOCAL_MODE_FORCED = 1;

    private WebView webView;
    private FrameLayout webViewHost;
    private WebViewAssetLoader assetLoader;
    private int renderRestartAttempts = 0;
    private AppInfo app;
    private final Map<String, String> mediaAliases = new HashMap<>();
    private volatile int localMode = LOCAL_MODE_NONE;
    private boolean destroyed;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private boolean networkCallbackRegistered;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            initializeOriginalRuntime(state);
        } catch (Throwable error) {
            showStartupFailure(error);
        }
    }

    private void initializeOriginalRuntime(Bundle state) {
        applyImmersiveMode();

        String appId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_APP_ID);
        // Launch the complete original Algorithomus root by default. The nine
        // individual app routes remain addressable for diagnostics and testing.
        app = (appId == null || appId.trim().isEmpty())
            ? AppInfo.ROOT : AppInfo.find(appId);

        if (app == null) {
            Toast.makeText(this, "Este aplicativo não está disponível.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        loadMediaAliases();
        assetLoader = new WebViewAssetLoader.Builder()
            .setDomain(OFFICIAL_HOST)
            .addPathHandler("/", new SitePathHandler())
            .build();

        connectivityManager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);

        webViewHost = new FrameLayout(this);
        webViewHost.setBackgroundColor(Color.BLACK);
        setContentView(webViewHost);

        // Keep the official URL as the page origin in both modes. When offline,
        // WebViewAssetLoader serves the matching bundled file at that same origin.
        // localStorage/cookies therefore survive online/offline transitions.
        localMode = hasValidatedInternet() ? LOCAL_MODE_NONE : LOCAL_MODE_FORCED;
        createWebViewAndLoad(officialUrl());
    }

    private void createWebViewAndLoad(String url) {
        if (destroyed || webViewHost == null) return;

        WebView created = new WebView(this);
        created.setBackgroundColor(Color.BLACK);
        created.setVerticalScrollBarEnabled(false);
        created.setHorizontalScrollBarEnabled(false);
        created.setOverScrollMode(View.OVER_SCROLL_NEVER);
        created.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        created.setHapticFeedbackEnabled(false);

        WebSettings settings = created.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setSaveFormData(false);
        settings.setGeolocationEnabled(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 26) settings.setSafeBrowsingEnabled(true);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(created, false);

        created.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage message) {
                Log.i("AlgorithomusRoot", "WEB_CONSOLE " + message.message()
                    + " -- " + message.sourceId() + ":" + message.lineNumber());
                return true;
            }

            @Override
            public void onProgressChanged(WebView view, int progress) {
                Log.i("AlgorithomusRoot", "LOAD_PROGRESS " + progress);
                super.onProgressChanged(view, progress);
            }
        });
        created.setWebViewClient(new AppWebViewClient());
        webViewHost.removeAllViews();
        webViewHost.addView(created, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        webView = created;
        Log.i("AlgorithomusRoot", "LOAD_REQUEST url=" + url + " localMode=" + localMode);
        created.loadUrl(url);
    }

    private void recoverRenderer(WebView crashedView, RenderProcessGoneDetail detail) {
        if (crashedView != webView) return;
        Log.e("AlgorithomusCrash", "O processo do WebView encerrou. didCrash="
            + detail.didCrash() + " priority=" + detail.rendererPriorityAtExit());
        if (renderRestartAttempts >= 2) {
            showStartupFailure(new IllegalStateException(
                "O mecanismo WebView encerrou duas vezes seguidas. O aplicativo foi mantido aberto para diagnóstico."));
            return;
        }

        renderRestartAttempts++;
        String restoreUrl = officialUrl();
        localMode = hasValidatedInternet() ? LOCAL_MODE_NONE : LOCAL_MODE_FORCED;

        try {
            if (crashedView.getParent() instanceof ViewGroup) {
                ((ViewGroup) crashedView.getParent()).removeView(crashedView);
            }
            crashedView.stopLoading();
            crashedView.setWebViewClient(null);
            crashedView.setWebChromeClient(null);
            crashedView.destroy();
        } catch (Exception ignored) { }

        webView = null;
        if (!destroyed) {
            Toast.makeText(this, "Reiniciando o aplicativo interno…", Toast.LENGTH_SHORT).show();
            createWebViewAndLoad(restoreUrl);
        }
    }

    private void showStartupFailure(Throwable error) {
        Log.e("AlgorithomusCrash", "Falha ao iniciar o Algorithomus", error);
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.setWebViewClient(null);
                webView.setWebChromeClient(null);
                webView.destroy();
            } catch (Exception cleanupError) {
                Log.w("AlgorithomusCrash", "Falha ao liberar o WebView depois do erro.", cleanupError);
            }
            webView = null;
        }
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(40, 40, 40, 40);
        panel.setBackgroundColor(Color.rgb(8, 12, 20));

        TextView title = new TextView(this);
        title.setText("O Algorithomus encontrou um erro ao abrir.");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER);
        panel.addView(title);

        TextView detail = new TextView(this);
        String message = error == null ? "Erro desconhecido"
            : error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
        detail.setText(message + "\\n\\nO aplicativo ficou aberto para não voltar sozinho à tela inicial.");
        detail.setTextColor(Color.LTGRAY);
        detail.setTextSize(14);
        detail.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = 24;
        panel.addView(detail, detailParams);

        Button retry = new Button(this);
        retry.setText("Tentar abrir novamente");
        retry.setOnClickListener(view -> recreate());
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        buttonParams.topMargin = 32;
        panel.addView(retry, buttonParams);
        setContentView(panel);
    }

    private String officialUrl() {
        if (app == AppInfo.ROOT) return OFFICIAL_ORIGIN + "/";
        return OFFICIAL_ORIGIN + "/" + app.onlinePath;
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerNetworkCallback();
    }

    @Override
    protected void onStop() {
        unregisterNetworkCallback();
        super.onStop();
    }

    private void registerNetworkCallback() {
        if (networkCallbackRegistered || connectivityManager == null) return;
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                updateNetworkMode();
            }

            @Override
            public void onLost(Network network) {
                runOnUiThread(() -> {
                    if (!destroyed && !hasValidatedInternet()) {
                        localMode = LOCAL_MODE_FORCED;
                    }
                });
            }

            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
                boolean validated = capabilities != null
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                runOnUiThread(() -> {
                    if (!destroyed) {
                        // Keep the currently displayed original screen alive. New
                        // static requests use the server again after reconnection.
                        localMode = validated ? LOCAL_MODE_NONE : LOCAL_MODE_FORCED;
                    }
                });
            }
        };
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback);
            networkCallbackRegistered = true;
        } catch (Exception error) {
            networkCallbackRegistered = false;
            Log.w("AlgorithomusNetwork", "Não foi possível registrar callback de rede.", error);
        }
    }

    private void updateNetworkMode() {
        runOnUiThread(() -> {
            if (!destroyed) {
                localMode = hasValidatedInternet() ? LOCAL_MODE_NONE : LOCAL_MODE_FORCED;
            }
        });
    }

    private void unregisterNetworkCallback() {
        if (!networkCallbackRegistered || connectivityManager == null || networkCallback == null) return;
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        } catch (Exception ignored) { }
        networkCallbackRegistered = false;
    }

    private void logOriginalRootReadiness(WebView view, String url) {
        if (app != AppInfo.ROOT || !isOfficialUrl(Uri.parse(url))) return;
        String script =
            "(function(){" +
            "var q=function(s){return !!document.querySelector(s)};" +
            "return ['stage='+q('.stage'),'device='+q('#device')," +
            "'screen='+q('#screen'),'lock='+q('#lock')," +
            "'home='+q('#home'),'recents='+q('#recents')," +
            "'iframes='+document.querySelectorAll('iframe').length].join(';');" +
            "})()";
        view.evaluateJavascript(script, value ->
            Log.i("AlgorithomusRoot", "DOM " + (value == null ? "unavailable" : value)));
    }

    private boolean hasValidatedInternet() {
        ConnectivityManager manager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (manager == null) return false;
        Network active = manager.getActiveNetwork();
        if (active == null) return false;
        NetworkCapabilities capabilities = manager.getNetworkCapabilities(active);
        return capabilities != null
            && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    private void switchToLocalCopy(String reason) {
        if (destroyed || webView == null || localMode == LOCAL_MODE_FORCED) return;
        localMode = LOCAL_MODE_FORCED;
        Log.w("AlgorithomusRoot", "SWITCH_TO_LOCAL reason=" + reason + " url=" + officialUrl());
        Toast.makeText(this, "Usando a cópia local de " + app.name + ".", Toast.LENGTH_SHORT).show();
        webView.loadUrl(officialUrl());
    }

    private final class AppWebViewClient extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (!isOfficialUrl(uri)) return null;

            // Dynamic server routes must remain online. The original site uses
            // these endpoints for calculator checks, diary, messages, and Wi-Fi.
            // Never let the static asset handler turn an API call into a fake 404.
            if (isApiRequest(uri)) return null;

            // Prefer the original files bundled in the APK, even while online.
            // This makes the initial interface deterministic and avoids depending
            // on the remote homepage/CDN to render the simulator shell.
            if (hasBundledAsset(uri)) {
                WebResourceResponse response = assetLoader.shouldInterceptRequest(uri);
                if (response != null) return response;
            }

            // A file absent from the package may still be available from the
            // official server. Use that copy while connected; offline, return a
            // clear local 404 instead of retrying the same failing URL forever.
            if (localMode == LOCAL_MODE_FORCED || !hasValidatedInternet()) {
                return errorResponse();
            }
            return null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (isOfficialUrl(uri)) return false;

            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ("about".equals(scheme) || "blob".equals(scheme) || "data".equals(scheme)) return false;

            try {
                Intent external = new Intent(Intent.ACTION_VIEW, uri);
                startActivity(external);
            } catch (ActivityNotFoundException ignored) {
                Toast.makeText(WebAppActivity.this, "Não há aplicativo para abrir este link.", Toast.LENGTH_SHORT).show();
            }
            return true;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            super.onReceivedError(view, request, error);
            Log.e("AlgorithomusRoot", "LOAD_ERROR mainFrame=" + request.isForMainFrame()
                + " url=" + request.getUrl() + " code=" + error.getErrorCode()
                + " description=" + error.getDescription());
            if (request.isForMainFrame() && isOfficialUrl(request.getUrl()) && localMode == LOCAL_MODE_NONE) {
                switchToLocalCopy("network");
            } else if (request.isForMainFrame() && localMode == LOCAL_MODE_FORCED) {
                Toast.makeText(WebAppActivity.this,
                    "A cópia local deste aplicativo não está completa.", Toast.LENGTH_LONG).show();
            }
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
            super.onReceivedHttpError(view, request, response);
            Log.w("AlgorithomusRoot", "HTTP_ERROR mainFrame=" + request.isForMainFrame()
                + " url=" + request.getUrl() + " status=" + response.getStatusCode());
            if (request.isForMainFrame() && isOfficialUrl(request.getUrl())
                && response.getStatusCode() >= 400 && localMode == LOCAL_MODE_NONE) {
                switchToLocalCopy("http-" + response.getStatusCode());
            }
        }

        @Override
        public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            Log.i("AlgorithomusRoot", "PAGE_STARTED url=" + url);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            Log.i("AlgorithomusRoot", "PAGE_FINISHED url=" + url);
            renderRestartAttempts = 0;
            applyImmersiveMode();
            logOriginalRootReadiness(view, url);
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            recoverRenderer(view, detail);
            return true;
        }
    }

    private boolean isApiRequest(Uri uri) {
        if (uri == null) return false;
        String path = uri.getPath();
        return path != null && ("/api".equals(path) || path.startsWith("/api/"));
    }

    private boolean hasBundledAsset(Uri uri) {
        if (uri == null) return false;
        String path = uri.getPath();
        if (path == null || path.isEmpty() || "/".equals(path)) {
            path = "index.html";
        } else {
            while (path.startsWith("/")) path = path.substring(1);
        }
        if (path.contains("..")) return false;
        return assetExists(resolveLocalAssetPath(path));
    }

    private boolean isOfficialUrl(Uri uri) {
        if (uri == null || uri.getHost() == null) return false;
        String host = uri.getHost();
        return OFFICIAL_HOST.equalsIgnoreCase(host)
            || ("www." + OFFICIAL_HOST).equalsIgnoreCase(host);
    }

    private WebResourceResponse errorResponse() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse(
            "text/plain",
            "utf-8",
            404,
            "Not Found",
            headers,
            new ByteArrayInputStream("Arquivo local não encontrado".getBytes(java.nio.charset.StandardCharsets.UTF_8))
        );
    }

    private void loadMediaAliases() {
        try (InputStream input = getAssets().open("media-index.json")) {
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) >= 0) output.write(buffer, 0, read);
            JSONObject root = new JSONObject(output.toString("UTF-8"));
            JSONObject aliases = root.optJSONObject("duplicateMediaAliases");
            if (aliases == null) return;
            Iterator<String> keys = aliases.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                String value = aliases.optString(key, "");
                if (!key.contains("..") && !value.contains("..") &&
                    (value.startsWith("site/") || value.startsWith("media/"))) {
                    mediaAliases.put(key, value);
                }
            }
        } catch (Exception ignored) {
            mediaAliases.clear();
        }
    }

    private boolean assetExists(String path) {
        try (InputStream ignored = getAssets().open(path)) {
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private String resolveLocalAssetPath(String requestPath) {
        String path = requestPath == null ? "" : requestPath;
        String relativeMedia = null;
        if (path.startsWith("assets/media/")) {
            relativeMedia = path.substring("assets/media/".length());
        } else if (path.startsWith("media/")) {
            relativeMedia = path.substring("media/".length());
        }
        if (relativeMedia != null) {
            String direct = "media/" + relativeMedia;
            if (assetExists(direct)) return direct;
            String alias = mediaAliases.get(relativeMedia);
            if (alias != null) return alias;
        }
        return "site/" + path;
    }

    private final class SitePathHandler implements WebViewAssetLoader.PathHandler {
        @Override
        public WebResourceResponse handle(@NonNull String rawPath) {
            String path = Uri.decode(rawPath == null ? "" : rawPath);
            path = path.replace('\\', '/');
            while (path.startsWith("/")) path = path.substring(1);
            if (path.isEmpty() || path.endsWith("/")) path += "index.html";
            if (path.contains("..") || path.startsWith(".") || path.indexOf(0) >= 0) {
                return errorResponse();
            }

            String assetPath = resolveLocalAssetPath(path);
            try {
                InputStream stream = getAssets().open(assetPath);
                String type = mimeFor(path);
                Map<String, String> headers = new HashMap<>();
                headers.put("Access-Control-Allow-Origin", OFFICIAL_ORIGIN);
                headers.put("Cache-Control", "no-cache");
                headers.put("X-Content-Type-Options", "nosniff");
                return new WebResourceResponse(type, charsetFor(type), 200, "OK", headers, stream);
            } catch (Exception ignored) {
                return errorResponse();
            }
        }
    }

    private String mimeFor(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".js")) return "application/javascript";
        if (lower.endsWith(".mjs")) return "text/javascript";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".ogg") || lower.endsWith(".oga")) return "audio/ogg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".m4a")) return "audio/mp4";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".vtt")) return "text/vtt";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ttf")) return "font/ttf";
        if (lower.endsWith(".otf")) return "font/otf";
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(
            MimeTypeMap.getFileExtensionFromUrl(path)
        ) == null ? "application/octet-stream" :
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(path));
    }

    private String charsetFor(String contentType) {
        if (contentType.startsWith("text/") || contentType.contains("javascript")
            || contentType.contains("json") || contentType.contains("svg")) return "utf-8";
        return null;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            webView.resumeTimers();
        }
        applyImmersiveMode();
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            webView.onPause();
            webView.pauseTimers();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        unregisterNetworkCallback();
        if (webView != null) {
            webView.stopLoading();
            webView.setWebViewClient(null);
            webView.setWebChromeClient(null);
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView == null) return;
        if (app == AppInfo.ROOT) {
            // Delegate Android Back to the original Algorithomus navigation
            // controller. It routes Back to the open iframe app, shade,
            // recents and the original home screen without closing the process.
            webView.evaluateJavascript(
                "(function(){" +
                "var s=window.Celular;" +
                "if(s&&s.nav&&typeof s.nav.back==='function'){s.nav.back();return 'routed';}" +
                "document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',code:'Escape',bubbles:true,cancelable:true}));" +
                "return 'escape';" +
                "})()",
                null
            );
            return;
        }
        if (webView.canGoBack()) webView.goBack();
        else finish();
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
