package com.halid.benzin;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/** Всё хранится в SharedPreferences в виде JSON. */
public final class Store {
    public static final Object LOCK = new Object();

    public static final String[] FUELS = {"91", "95", "98", "diesel"};
    public static final String[] FUEL_NAMES = {"Бензин 91", "Бензин 95", "Бензин 98", "Дизель"};
    private static final float[] DEFAULT_PRICES = {2.18f, 2.33f, 5.09f, 1.79f};

    public static final String[] TANK_NAMES = {
            "Не указывать", "Почти пустой (1/8)", "1/4", "3/8", "Половина (1/2)",
            "5/8", "3/4", "7/8", "Полный"
    };

    private Store() {}

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("benzin", Context.MODE_PRIVATE);
    }

    // ---------- машины ----------
    public static JSONArray cars(Context c) {
        return arr(p(c).getString("cars", "[]"));
    }

    public static void saveCars(Context c, JSONArray a) {
        p(c).edit().putString("cars", a.toString()).apply();
    }

    public static JSONObject findCar(Context c, String id) {
        JSONArray a = cars(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(o.optString("id"))) return o;
        }
        return null;
    }

    // ---------- история ----------
    public static JSONArray history(Context c) {
        return arr(p(c).getString("history", "[]"));
    }

    public static void saveHistory(Context c, JSONArray a) {
        p(c).edit().putString("history", a.toString()).apply();
    }

    public static void addHistory(Context c, JSONObject entry) {
        JSONArray old = history(c);
        JSONArray a = new JSONArray();
        a.put(entry);
        for (int i = 0; i < old.length() && i < 500; i++) a.put(old.opt(i));
        saveHistory(c, a);
    }

    // ---------- активная поездка ----------
    public static boolean isTracking(Context c) {
        return p(c).getBoolean("tracking", false);
    }

    public static void setTracking(Context c, boolean on) {
        p(c).edit().putBoolean("tracking", on).commit();
    }

    public static JSONObject trip(Context c) {
        String s = p(c).getString("trip", null);
        if (s == null) return null;
        try {
            return new JSONObject(s);
        } catch (JSONException e) {
            return null;
        }
    }

    public static void saveTrip(Context c, JSONObject t) {
        if (t == null) p(c).edit().remove("trip").commit();
        else p(c).edit().putString("trip", t.toString()).commit();
    }

    // ---------- цены ----------
    public static int fuelIndex(String fuel) {
        for (int i = 0; i < FUELS.length; i++) if (FUELS[i].equals(fuel)) return i;
        return 0;
    }

    public static String fuelName(String fuel) {
        return FUEL_NAMES[fuelIndex(fuel)];
    }

    public static float price(Context c, String fuel) {
        int i = fuelIndex(fuel);
        return p(c).getFloat("price_" + FUELS[i], DEFAULT_PRICES[i]);
    }

    public static void setPrice(Context c, String fuel, float v) {
        p(c).edit().putFloat("price_" + fuel, v).apply();
    }

    public static boolean askedBattery(Context c) {
        return p(c).getBoolean("asked_battery", false);
    }

    public static void setAskedBattery(Context c) {
        p(c).edit().putBoolean("asked_battery", true).apply();
    }

    public static boolean askedNotif(Context c) {
        return p(c).getBoolean("asked_notif", false);
    }

    public static void setAskedNotif(Context c) {
        p(c).edit().putBoolean("asked_notif", true).apply();
    }

    // ---------- утилиты ----------
    public static JSONArray arr(String s) {
        try {
            return new JSONArray(s);
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    public static String f1(double v) {
        return String.format(Locale.US, "%.1f", v);
    }

    public static String f2(double v) {
        return String.format(Locale.US, "%.2f", v);
    }

    /** "8,5" и "8.5" оба читаются как 8.5; пусто или ошибка — -1. */
    public static double parse(String s) {
        if (s == null) return -1;
        s = s.trim().replace(',', '.').replace(" ", "");
        if (s.isEmpty()) return -1;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String duration(long ms) {
        long min = Math.max(0, ms) / 60000;
        long h = min / 60;
        long m = min % 60;
        if (h > 0) return h + " ч " + m + " мин";
        return m + " мин";
    }
}
