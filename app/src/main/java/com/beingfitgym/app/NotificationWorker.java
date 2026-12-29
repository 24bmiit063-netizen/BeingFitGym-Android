package com.beingfitgym.app;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.webkit.CookieManager;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class NotificationWorker extends Worker {

    public static final String HOME_URL = "https://beingfitgym.is-great.net/";
    public static final String NOTIF_URL = "https://beingfitgym.is-great.net/member/notifications.php";
    public static final String NOTIF_API = "https://beingfitgym.is-great.net/api/notifications.php?since_id=";
    public static final String APP_USER_AGENT_TAG = "BeingFitGymApp/2.3";
    public static final String CHANNEL_ID = "beingfit_notifications_v2";
    public static final String PREFS_NAME = "beingfit_prefs";
    public static final String KEY_LAST_NOTIF_ID = "last_notif_id";

    public NotificationWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        checkAndNotify(getApplicationContext());
        return Result.success();
    }

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "BeingFit Gym Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Training plans, diet plans, attendance, membership & welcome alerts");
            channel.enableLights(true);
            channel.setLightColor(Color.parseColor("#FFBF00"));
            channel.enableVibration(true);
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    public static void checkAndNotify(Context context) {
        try {
            String cookies = CookieManager.getInstance().getCookie(HOME_URL);
            if (cookies == null || cookies.trim().isEmpty()) {
                return;
            }

            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            int lastId = prefs.getInt(KEY_LAST_NOTIF_ID, 0);

            URL url = new URL(NOTIF_API + lastId + "&_=" + System.currentTimeMillis());
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Cookie", cookies);
            conn.setRequestProperty("User-Agent", APP_USER_AGENT_TAG);

            try {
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
                    if (isRead == 0 && (!isInitialSync || i == 0)) {
                        String title = item.optString("title", "BeingFit Gym");
                        String body = item.optString("message", "You have a new update.");
                        showNotification(context, id, title, body);
                    }
                }

                if (maxSeenId > lastId) {
                    prefs.edit().putInt(KEY_LAST_NOTIF_ID, maxSeenId).apply();
                }
            } finally {
                conn.disconnect();
            }
        } catch (Exception ignored) {
            // Silent when offline or logged out
        }
    }

    private static void showNotification(Context context, int notifId, String title, String message) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        ensureChannel(context);

        Intent intent = new Intent(context, MainActivity.class);
        intent.putExtra("open_url", NOTIF_URL);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pendingIntent = PendingIntent.getActivity(context, notifId, intent, flags);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setColor(Color.parseColor("#FFBF00"))
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(notifId, builder.build());
        }
    }
}
