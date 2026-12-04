package com.halid.benzin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Фоновая служба: держит GPS включённым, пока машина у тебя,
 * и считает пройденные метры. Работает и при выключенном экране.
 */
public class TrackingService extends Service implements LocationListener {
    private static final String CHANNEL = "trip";
    private static final int NOTIF_ID = 7;

    /** Скорость, выше которой считаем, что машина едет (м/с ≈ 5 км/ч). */
    private static final float MOVING_SPEED = 1.4f;
    /** Невозможная скорость — точку отбрасываем как сбой GPS (≈ 250 км/ч). */
    private static final double MAX_SPEED = 70.0;

    private LocationManager lm;
    private PowerManager.WakeLock wakeLock;
    private long lastNotif = 0;

    public static void start(Context c) {
        Intent i = new Intent(c, TrackingService.class);
        c.startForegroundService(i);
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, TrackingService.class));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Поездка",
                NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Показывает пройденные километры во время поездки");
        nm.createNotificationChannel(ch);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Store.isTracking(this) || Store.trip(this) == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            Notification n = buildNotification(Store.trip(this));
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            // Система не дала запустить службу (например, нет разрешения).
            stopSelf();
            return START_NOT_STICKY;
        }

        if (wakeLock == null) {
            PowerManager pm = getSystemService(PowerManager.class);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "benzin:trip");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(12 * 60 * 60 * 1000L);
        }

        if (lm == null) {
            lm = getSystemService(LocationManager.class);
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this,
                        Looper.getMainLooper());
            } catch (SecurityException | IllegalArgumentException e) {
                lm = null;
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (lm != null) {
            try {
                lm.removeUpdates(this);
            } catch (Exception ignored) {
            }
            lm = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
        super.onDestroy();
    }

    @Override
    public void onLocationChanged(Location loc) {
        JSONObject t;
        synchronized (Store.LOCK) {
            if (!Store.isTracking(this)) return;
            t = Store.trip(this);
            if (t == null) return;
            try {
                update(t, loc);
            } catch (JSONException ignored) {
            }
            Store.saveTrip(this, t);
        }
        long now = System.currentTimeMillis();
        if (now - lastNotif > 4000) {
            lastNotif = now;
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.notify(NOTIF_ID, buildNotification(t));
        }
    }

    private void update(JSONObject t, Location loc) throws JSONException {
        long now = System.currentTimeMillis();
        float acc = loc.hasAccuracy() ? loc.getAccuracy() : 50f;
        t.put("lastFix", now);
        t.put("acc", (double) acc);

        // Плохая точность — точку не используем, чтобы не набегали лишние метры.
        if (acc > 35f) {
            t.put("speed", 0.0);
            return;
        }

        float speed = loc.hasSpeed() ? loc.getSpeed() : 0f;
        boolean moving = speed > MOVING_SPEED;

        if (!t.has("lat")) {
            putPoint(t, loc, now);
            t.put("moving", moving);
            t.put("speed", (double) speed);
            return;
        }

        float[] r = new float[1];
        Location.distanceBetween(t.getDouble("lat"), t.getDouble("lon"),
                loc.getLatitude(), loc.getLongitude(), r);
        double d = r[0];
        double dt = (now - t.getLong("ptTime")) / 1000.0;
        if (dt <= 0) return;

        if (!loc.hasSpeed()) {
            speed = (float) (d / dt);
            moving = speed > MOVING_SPEED;
        }

        // Время в движении
        long prevTick = t.optLong("tick", now);
        long tickDt = Math.min(10000, Math.max(0, now - prevTick));
        if (moving) t.put("movingMs", t.optLong("movingMs", 0) + tickDt);
        t.put("tick", now);

        // Сбой GPS: «прыжок» с невозможной скоростью. Через минуту без связи принимаем точку.
        if (d / dt > MAX_SPEED && dt < 60) {
            return;
        }

        // На стоянке GPS «дрожит» на несколько метров: такие сдвиги не считаем.
        double threshold = Math.max(8.0, acc);
        if (d >= threshold) {
            t.put("gpsMeters", t.optDouble("gpsMeters", 0) + d);
            putPoint(t, loc, now);
        }
        t.put("moving", moving);
        t.put("speed", (double) speed);
    }

    private static void putPoint(JSONObject t, Location loc, long now) throws JSONException {
        t.put("lat", loc.getLatitude());
        t.put("lon", loc.getLongitude());
        t.put("ptTime", now);
    }

    private Notification buildNotification(JSONObject t) {
        String title = "Поездка идёт";
        String text = "Ищу GPS…";
        if (t != null) {
            double km = t.optDouble("gpsMeters", 0) / 1000.0;
            double liters = km * t.optDouble("cons", 0) / 100.0;
            title = t.optString("carName", "Машина") + " · " + Store.f1(km) + " км";
            text = "Потрачено ≈ " + Store.f1(liters) + " л · "
                    + Store.f2(liters * Store.price(this, t.optString("fuel"))) + " ﷼";
        }
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setColor(0xFF0E7C66)
                .build();
    }

    // Старые версии Android требуют эти методы.
    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {}

    @Override
    public void onProviderEnabled(String provider) {}

    @Override
    public void onProviderDisabled(String provider) {}
}
