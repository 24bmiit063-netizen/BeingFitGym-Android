package com.beingfitgym.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String HOME_URL = "https://beingfitgym.is-great.net/";
    private static final String NOTIF_URL = "https://beingfitgym.is-great.net/member/notifications.php";
    private static final String NOTIF_API = "https://beingfitgym.is-great.net/api/notifications.php?since_id=";
    private static final String SITE_HOST = "beingfitgym.is-great.net";
    private static final String CHANNEL_ID = "beingfit_notifications";
    private static final String PREFS_NAME = "beingfit_prefs";
    private static final String KEY_LAST_NOTIF_ID = "last_notif_id";
    private static final long POLL_INTERVAL_MS = 45000L;

    private WebView webView;
    private SwipeRefreshLayout swipeRefresh;
    private ProgressBar progressBar;
    private FrameLayout splashOverlay;
    private FrameLayout offlineOverlay;

    private ValueCallback<Uri[]> filePathCallback;
    private ActivityResultLauncher<Intent> fileChooserLauncher;
    private ActivityResultLauncher<String> notificationPermissionLauncher;

    private final Handler pollHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            checkServerNotifications();
            pollHandler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    private boolean isFirstLoad = true;
    private boolean hasMainFrameError = false;
    private String lastFailedUrl = HOME_URL;
    private long lastBackPressMs = 0L;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        createNotificationChannel();

        webView = findViewById(R.id.webView);
        swipeRefresh = findViewById(R.id.swipeRefresh);
        progressBar = findViewById(R.id.progressBar);
        splashOverlay = findViewById(R.id.splashOverlay);
        offlineOverlay = findViewById(R.id.offlineOverlay);
        View retryButton = findViewById(R.id.retryButton);

        swipeRefresh.setColorSchemeColors(Color.parseColor("#FFBF00"));
        swipeRefresh.setProgressBackgroundColorSchemeColor(Color.parseColor("#111111"));

        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        checkServerNotifications();
                    }
                }
        );
        requestNotificationPermissionIfNeeded();

        fileChooserLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (filePathCallback == null) return;
                    Uri[] results = null;
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Intent data = result.getData();
                        if (data.getClipData() != null) {
                            int count = data.getClipData().getItemCount();
                            results = new Uri[count];
                            for (int i = 0; i < count; i++) {
                                results[i] = data.getClipData().getItemAt(i).getUri();
                            }
                        } else if (data.getData() != null) {
                            results = new Uri[]{data.getData()};
                        }
                    }
                    filePathCallback.onReceiveValue(results);
                    filePathCallback = null;
                }
        );

        // Configure cookies so PHP login sessions persist securely
        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        // Hardened WebView security settings
        WebView.setWebContentsDebuggingEnabled(false);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setAllowContentAccess(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMediaPlaybackRequiresUserGesture(false);

        webView.setBackgroundColor(Color.parseColor("#050505"));

        webView.getViewTreeObserver().addOnScrollChangedListener(
                () -> swipeRefresh.setEnabled(webView.getScrollY() == 0)
        );

        swipeRefresh.setOnRefreshListener(() -> {
            if (isOnline()) {
                hasMainFrameError = false;
                webView.reload();
            } else {
                swipeRefresh.setRefreshing(false);
                showOffline(webView.getUrl() != null ? webView.getUrl() : HOME_URL);
            }
        });

        retryButton.setOnClickListener(v -> {
            if (isOnline()) {
                hasMainFrameError = false;
                offlineOverlay.setVisibility(View.GONE);
                webView.setVisibility(View.VISIBLE);
                webView.loadUrl(lastFailedUrl);
            } else {
                Toast.makeText(this, R.string.offline_title, Toast.LENGTH_SHORT).show();
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase() : "";

                if (!scheme.equals("http") && !scheme.equals("https")) {
                    // Handles upi://, tez://, phonepe://, paytmmp://, bhim://, tel:, mailto:, whatsapp:, etc.
                    openExternally(uri);
                    return true;
                }

                String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
                if (host.equals(SITE_HOST) || host.endsWith("." + SITE_HOST)) {
                    if (scheme.equals("http")) {
                        view.loadUrl(uri.buildUpon().scheme("https").build().toString());
                        return true;
                    }
                    return false;
                }

                openExternally(uri);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                hasMainFrameError = false;
                if (!isFirstLoad) {
                    progressBar.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progressBar.setVisibility(View.GONE);
                swipeRefresh.setRefreshing(false);
                CookieManager.getInstance().flush();

                if (!hasMainFrameError) {
                    offlineOverlay.setVisibility(View.GONE);
                    webView.setVisibility(View.VISIBLE);
                }

                if (isFirstLoad) {
                    isFirstLoad = false;
                    splashOverlay.animate()
                            .alpha(0f)
                            .setDuration(250)
                            .withEndAction(() -> splashOverlay.setVisibility(View.GONE))
                            .start();
                }

                // Check for new member notifications whenever a page finishes loading
                checkServerNotifications();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    hasMainFrameError = true;
                    swipeRefresh.setRefreshing(false);
                    progressBar.setVisibility(View.GONE);
                    showOffline(request.getUrl().toString());
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                if (newProgress >= 100) {
                    progressBar.setVisibility(View.GONE);
                } else if (!isFirstLoad) {
                    progressBar.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                try {
                    fileChooserLauncher.launch(params.createIntent());
                    return true;
                } catch (ActivityNotFoundException e) {
                    filePathCallback = null;
                    Toast.makeText(MainActivity.this, "No file manager found", Toast.LENGTH_SHORT).show();
                    return false;
                }
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (offlineOverlay.getVisibility() == View.VISIBLE) {
                    finish();
                    return;
                }
                if (webView.canGoBack()) {
                    webView.goBack();
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - lastBackPressMs < 2000) {
                    finish();
                } else {
                    lastBackPressMs = now;
                    Toast.makeText(MainActivity.this, "Press back again to exit", Toast.LENGTH_SHORT).show();
                }
            }
        });

        String startUrl = resolveStartUrl(getIntent());
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else if (isOnline()) {
            webView.loadUrl(startUrl);
        } else {
            isFirstLoad = false;
            splashOverlay.setVisibility(View.GONE);
            showOffline(startUrl);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String url = resolveStartUrl(intent);
        if (url != null && webView != null && isOnline()) {
            webView.loadUrl(url);
        }
    }

    private String resolveStartUrl(Intent intent) {
        if (intent != null && intent.hasExtra("open_url")) {
            String candidate = intent.getStringExtra("open_url");
            if (candidate != null && candidate.startsWith("https://" + SITE_HOST + "/")) {
                return candidate;
            }
        }
        return HOME_URL;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "BeingFit Gym Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Welcome, attendance, membership, workout, and diet plan alerts");
            channel.enableLights(true);
            channel.setLightColor(Color.parseColor("#FFBF00"));
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    private void checkServerNotifications() {
        if (!isOnline()) return;
        String cookies = CookieManager.getInstance().getCookie(HOME_URL);
        if (cookies == null || cookies.trim().isEmpty()) return;

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int lastId = prefs.getInt(KEY_LAST_NOTIF_ID, 0);

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(NOTIF_API + lastId);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("Cookie", cookies);

                if (conn.getResponseCode() != 200) {
                    return;
                }

                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                reader.close();

                JSONObject json = new JSONObject(sb.toString());
                if (!json.optBoolean("ok", false)) return;

                JSONArray items = json.optJSONArray("items");
                if (items == null || items.length() == 0) return;

                int maxSeenId = lastId;
                boolean isInitialSync = (lastId == 0);

                for (int i = items.length() - 1; i >= 0; i--) {
                    JSONObject item = items.getJSONObject(i);
                    int id = item.optInt("id", 0);
                    int isRead = item.optInt("is_read", 0);
                    if (id > maxSeenId) {
                        maxSeenId = id;
                    }
                    // On first sync, only alert unread notifications created recently (don't flood old history)
                    if (isRead == 0 && (!isInitialSync || i == 0)) {
                        String title = item.optString("title", "BeingFit Gym");
                        String body = item.optString("message", "You have a new update.");
                        showSystemNotification(id, title, body);
                    }
                }

                if (maxSeenId > lastId) {
                    prefs.edit().putInt(KEY_LAST_NOTIF_ID, maxSeenId).apply();
                }
            } catch (Exception ignored) {
                // Silent failure when offline or unauthenticated
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private void showSystemNotification(int notifId, String title, String message) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("open_url", NOTIF_URL);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pendingIntent = PendingIntent.getActivity(this, notifId, intent, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setColor(Color.parseColor("#FFBF00"))
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(notifId, builder.build());
        }
    }

    private void showOffline(String failedUrl) {
        lastFailedUrl = (failedUrl != null && !failedUrl.isEmpty()) ? failedUrl : HOME_URL;
        webView.setVisibility(View.GONE);
        offlineOverlay.setVisibility(View.VISIBLE);
        splashOverlay.setVisibility(View.GONE);
    }

    private void openExternally(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException ignored) {
            Toast.makeText(this, "No app available to open link", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isOnline() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        Network network = cm.getActiveNetwork();
        if (network == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(network);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    @Override
    protected void onResume() {
        super.onResume();
        pollHandler.postDelayed(pollTask, 5000L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        pollHandler.removeCallbacks(pollTask);
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        pollHandler.removeCallbacks(pollTask);
        executor.shutdownNow();
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }
}
