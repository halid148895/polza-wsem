package com.halid.benzin;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int GREEN = 0xFF0E7C66;
    private static final int GREEN_LIGHT = 0xFFE3F2EE;
    private static final int DARK = 0xFF1F2A28;
    private static final int GREY = 0xFF6B7A76;
    private static final int RED = 0xFFD64545;
    private static final int ORANGE = 0xFFE08A00;
    private static final int ORANGE_LIGHT = 0xFFFFF4DF;
    private static final int REQ_PERMS = 1;

    private LinearLayout root;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String pendingCarId;

    private TextView liveKm, liveLiters, liveSar, liveStatus, liveTime, liveGps;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateLive();
            handler.postDelayed(this, 1000);
        }
    };

    // =====================================================================
    // Жизненный цикл
    // =====================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(32));
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private void render() {
        handler.removeCallbacks(tick);
        root.removeAllViews();
        header();
        JSONObject t = Store.trip(this);
        if (Store.isTracking(this) && t != null) {
            TrackingService.start(this); // на случай, если система остановила службу
            renderActive(t);
            handler.post(tick);
        } else {
            renderHome();
        }
    }

    private void header() {
        TextView title = text("⛽ Бензин", 28, GREEN, true);
        root.addView(title);
        TextView sub = text("Сколько бензина залить в чужую машину", 14, GREY, false);
        sub.setPadding(0, dp(2), 0, dp(12));
        root.addView(sub);
    }

    // =====================================================================
    // Главный экран: машины, история, цены
    // =====================================================================

    private void renderHome() {
        JSONArray cars = Store.cars(this);
        root.addView(section("Мои машины"));

        if (cars.length() == 0) {
            LinearLayout c = card(Color.WHITE);
            c.addView(text("Пока нет машин", 17, DARK, true));
            TextView t = text("Добавь машину, которую берёшь: название и расход бензина "
                    + "на 100 км. Потом просто нажимай «Взял машину».", 14, GREY, false);
            t.setPadding(0, dp(4), 0, 0);
            c.addView(t);
            root.addView(c);
        }

        for (int i = 0; i < cars.length(); i++) {
            final JSONObject car = cars.optJSONObject(i);
            if (car == null) continue;
            LinearLayout c = card(Color.WHITE);
            c.addView(text("🚗 " + car.optString("name"), 18, DARK, true));
            String info = "Расход " + Store.f1(car.optDouble("cons")) + " л/100 км · "
                    + Store.fuelName(car.optString("fuel"));
            if (car.optDouble("tank", 0) > 0) info += " · бак " + Math.round(car.optDouble("tank")) + " л";
            TextView ti = text(info, 14, GREY, false);
            ti.setPadding(0, dp(2), 0, dp(10));
            c.addView(ti);

            LinearLayout row = row();
            Button take = button("Взял машину", GREEN, Color.WHITE);
            take.setOnClickListener(v -> onTake(car.optString("id")));
            row.addView(take, weighted(2));
            Button edit = button("Изменить", GREEN_LIGHT, GREEN);
            edit.setOnClickListener(v -> carDialog(car));
            LinearLayout.LayoutParams lp = weighted(1);
            lp.leftMargin = dp(8);
            row.addView(edit, lp);
            c.addView(row);
            root.addView(c);
        }

        Button add = button("+ Добавить машину", GREEN_LIGHT, GREEN);
        add.setOnClickListener(v -> carDialog(null));
        root.addView(add, fullWidth(dp(4), dp(8)));

        // История
        JSONArray hist = Store.history(this);
        if (hist.length() > 0) {
            root.addView(section("История поездок"));
            double sumKm = 0, sumL = 0, sumSar = 0;
            for (int i = 0; i < hist.length(); i++) {
                JSONObject e = hist.optJSONObject(i);
                if (e == null) continue;
                sumKm += e.optDouble("km");
                sumL += e.optDouble("usedL");
                sumSar += e.optDouble("usedSar");
            }
            TextView total = text("Всего: " + hist.length() + " поездок · " + Store.f1(sumKm)
                    + " км · " + Store.f1(sumL) + " л · " + Store.f2(sumSar) + " ﷼", 13, GREY, false);
            total.setPadding(dp(4), 0, 0, dp(6));
            root.addView(total);

            for (int i = 0; i < hist.length() && i < 50; i++) {
                final JSONObject e = hist.optJSONObject(i);
                if (e == null) continue;
                LinearLayout c = card(Color.WHITE);
                c.setPadding(dp(14), dp(10), dp(14), dp(10));
                LinearLayout r = row();
                LinearLayout left = new LinearLayout(this);
                left.setOrientation(LinearLayout.VERTICAL);
                left.addView(text(e.optString("carName"), 15, DARK, true));
                left.addView(text(date(e.optLong("startTime")) + " · " + Store.f1(e.optDouble("km"))
                        + " км", 13, GREY, false));
                r.addView(left, weighted(1));
                TextView need = text(Store.f1(e.optDouble("needL")) + " л", 17, ORANGE, true);
                need.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
                r.addView(need);
                c.addView(r);
                c.setOnClickListener(v -> showResult(e, false));
                root.addView(c);
            }
        }

        // Цены
        root.addView(section("Цены за литр"));
        LinearLayout pc = card(Color.WHITE);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Store.FUELS.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(Store.FUEL_NAMES[i]).append(" — ")
                    .append(Store.f2(Store.price(this, Store.FUELS[i]))).append(" ﷼");
        }
        pc.addView(text(sb.toString(), 15, DARK, false));
        Button pb = button("Изменить цены", GREEN_LIGHT, GREEN);
        pb.setOnClickListener(v -> pricesDialog());
        pc.addView(pb, fullWidth(dp(10), 0));
        root.addView(pc);

        // Батарея
        if (!ignoringBattery()) {
            LinearLayout bc = card(ORANGE_LIGHT);
            bc.addView(text("🔋 Чтобы GPS не отключался", 15, DARK, true));
            TextView bt = text("Некоторые телефоны выключают приложения в фоне ради экономии "
                    + "батареи. Разреши «Бензину» работать без ограничений — тогда километры "
                    + "не потеряются при выключенном экране.", 13, GREY, false);
            bt.setPadding(0, dp(4), 0, 0);
            bc.addView(bt);
            Button bb = button("Разрешить", ORANGE, Color.WHITE);
            bb.setOnClickListener(v -> askBattery());
            bc.addView(bb, fullWidth(dp(10), 0));
            root.addView(bc);
        }
    }

    // =====================================================================
    // Экран поездки
    // =====================================================================

    private void renderActive(JSONObject t) {
        LinearLayout c = card(Color.WHITE);
        c.setPadding(dp(18), dp(18), dp(18), dp(18));
        c.addView(text("🚗 " + t.optString("carName"), 20, DARK, true));
        liveStatus = text("", 15, GREY, true);
        liveStatus.setPadding(0, dp(4), 0, dp(8));
        c.addView(liveStatus);

        liveKm = text("0.0 км", 48, GREEN, true);
        c.addView(liveKm);
        c.addView(text("проехал (по GPS)", 13, GREY, false));

        LinearLayout r = row();
        r.setPadding(0, dp(14), 0, 0);
        LinearLayout b1 = statBox("Потрачено бензина");
        liveLiters = (TextView) b1.getChildAt(1);
        LinearLayout b2 = statBox("Стоимость");
        liveSar = (TextView) b2.getChildAt(1);
        r.addView(b1, weighted(1));
        LinearLayout.LayoutParams lp = weighted(1);
        lp.leftMargin = dp(8);
        r.addView(b2, lp);
        c.addView(r);

        liveTime = text("", 14, GREY, false);
        liveTime.setPadding(0, dp(12), 0, 0);
        c.addView(liveTime);
        liveGps = text("", 12, GREY, false);
        c.addView(liveGps);
        root.addView(c);

        LinearLayout hint = card(GREEN_LIGHT);
        hint.addView(text("Экран можно выключить — километры считаются в фоне. "
                + "Не закрывай уведомление «Поездка идёт».", 13, DARK, false));
        root.addView(hint);

        Button refuel = button("⛽ Заправил по дороге", GREEN_LIGHT, GREEN);
        refuel.setOnClickListener(v -> refuelDialog());
        root.addView(refuel, fullWidth(dp(4), 0));

        Button end = button("Вернул машину", RED, Color.WHITE);
        end.setTextSize(18);
        end.setOnClickListener(v -> endDialog());
        LinearLayout.LayoutParams elp = fullWidth(dp(10), 0);
        elp.height = dp(58);
        root.addView(end, elp);

        Button cancel = button("Отменить поездку", Color.TRANSPARENT, GREY);
        cancel.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Отменить поездку?")
                .setMessage("Поездка не сохранится в истории.")
                .setPositiveButton("Отменить поездку", (d, w) -> {
                    synchronized (Store.LOCK) {
                        Store.setTracking(this, false);
                        Store.saveTrip(this, null);
                    }
                    TrackingService.stop(this);
                    render();
                })
                .setNegativeButton("Назад", null)
                .show());
        root.addView(cancel, fullWidth(dp(16), 0));

        updateLive();
    }

    private LinearLayout statBox(String label) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.setBackground(round(ORANGE_LIGHT, 12));
        b.addView(text(label, 12, GREY, false));
        b.addView(text("—", 22, ORANGE, true));
        return b;
    }

    private void updateLive() {
        JSONObject t = Store.trip(this);
        if (t == null || !Store.isTracking(this)) {
            render();
            return;
        }
        if (liveKm == null) return;
        double km = t.optDouble("gpsMeters", 0) / 1000.0;
        double liters = km * t.optDouble("cons", 0) / 100.0;
        double price = Store.price(this, t.optString("fuel"));
        liveKm.setText(Store.f1(km) + " км");
        liveLiters.setText(Store.f1(liters) + " л");
        liveSar.setText(Store.f2(liters * price) + " ﷼");

        long now = System.currentTimeMillis();
        long lastFix = t.optLong("lastFix", 0);
        if (lastFix == 0 || now - lastFix > 15000) {
            liveStatus.setText("● Ищу GPS… (на улице находит быстрее)");
            liveStatus.setTextColor(GREY);
        } else if (t.optBoolean("moving")) {
            liveStatus.setText("● Едешь · " + Math.round(t.optDouble("speed", 0) * 3.6) + " км/ч");
            liveStatus.setTextColor(GREEN);
        } else {
            liveStatus.setText("● Стоишь");
            liveStatus.setTextColor(ORANGE);
        }

        String time = "Машина у тебя: " + Store.duration(now - t.optLong("startTime", now))
                + " · в движении: " + Store.duration(t.optLong("movingMs", 0));
        double refuel = t.optDouble("refuelL", 0);
        if (refuel > 0) time += "\nУже залил по дороге: " + Store.f1(refuel) + " л";
        liveTime.setText(time);
        if (lastFix > 0) {
            liveGps.setText("Точность GPS: " + Math.round(t.optDouble("acc", 0)) + " м");
        } else {
            liveGps.setText("");
        }
    }

    // =====================================================================
    // Начало поездки
    // =====================================================================

    private void onTake(String carId) {
        pendingCarId = carId;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
                || (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !Store.askedNotif(this))) {
            List<String> perms = new ArrayList<>();
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            if (Build.VERSION.SDK_INT >= 33) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS);
                Store.setAskedNotif(this);
            }
            requestPermissions(perms.toArray(new String[0]), REQ_PERMS);
            return;
        }
        startDialog(carId);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQ_PERMS) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            if (pendingCarId != null) startDialog(pendingCarId);
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Нужен доступ к GPS")
                    .setMessage("Без точной геолокации приложение не сможет считать километры. "
                            + "Открой настройки → Разрешения → Местоположение → "
                            + "«Разрешить при использовании» и включи «Точное местоположение».")
                    .setPositiveButton("Открыть настройки", (d, w) -> {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    })
                    .setNegativeButton("Позже", null)
                    .show();
        }
    }

    private void startDialog(String carId) {
        final JSONObject car = Store.findCar(this, carId);
        if (car == null) return;

        LocationManager lm = getSystemService(LocationManager.class);
        if (lm != null && !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            new AlertDialog.Builder(this)
                    .setTitle("GPS выключен")
                    .setMessage("Включи местоположение (геолокацию) на телефоне и нажми «Взял машину» ещё раз.")
                    .setPositiveButton("Включить", (d, w) ->
                            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                    .setNegativeButton("Отмена", null)
                    .show();
            return;
        }

        LinearLayout form = form();
        TextView info = text("Расход: " + Store.f1(car.optDouble("cons")) + " л/100 км · "
                + Store.fuelName(car.optString("fuel")), 14, GREY, false);
        form.addView(info);
        form.addView(label("Пробег на одометре сейчас, км (необязательно, но так точнее)"));
        final EditText odo = input("Например 154230", true);
        form.addView(odo);
        form.addView(label("Сколько бензина в баке сейчас"));
        final Spinner tank = spinner(Store.TANK_NAMES);
        form.addView(tank);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Взял: " + car.optString("name"))
                .setView(wrap(form))
                .setPositiveButton("Поехали", null)
                .setNegativeButton("Отмена", null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double o = Store.parse(odo.getText().toString());
            if (!odo.getText().toString().trim().isEmpty() && o < 0) {
                odo.setError("Только цифры");
                return;
            }
            dlg.dismiss();
            startTrip(car, o, tank.getSelectedItemPosition());
        }));
        dlg.show();
    }

    private void startTrip(JSONObject car, double startOdo, int tankIdx) {
        JSONObject t = new JSONObject();
        try {
            long now = System.currentTimeMillis();
            t.put("carId", car.optString("id"));
            t.put("carName", car.optString("name"));
            t.put("cons", car.optDouble("cons"));
            t.put("fuel", car.optString("fuel"));
            t.put("tank", car.optDouble("tank", 0));
            t.put("startTime", now);
            t.put("tick", now);
            t.put("startOdo", startOdo);
            t.put("startTank", tankIdx > 0 ? tankIdx / 8.0 : -1);
            t.put("gpsMeters", 0.0);
            t.put("movingMs", 0);
            t.put("refuelL", 0.0);
            t.put("lastFix", 0);
        } catch (JSONException e) {
            return;
        }
        synchronized (Store.LOCK) {
            Store.saveTrip(this, t);
            Store.setTracking(this, true);
        }
        TrackingService.start(this);
        render();
        if (!ignoringBattery() && !Store.askedBattery(this)) {
            Store.setAskedBattery(this);
            new AlertDialog.Builder(this)
                    .setTitle("Совет")
                    .setMessage("Чтобы телефон не выключил подсчёт в фоне, разреши приложению "
                            + "работать без экономии батареи.")
                    .setPositiveButton("Разрешить", (d, w) -> askBattery())
                    .setNegativeButton("Не сейчас", null)
                    .show();
        }
    }

    // =====================================================================
    // Во время поездки
    // =====================================================================

    private void refuelDialog() {
        LinearLayout form = form();
        form.addView(label("Сколько литров залил"));
        final EditText l = input("Например 10", true);
        form.addView(l);
        form.addView(label("Это вычтется из того, что нужно залить при возврате."));
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Заправил по дороге")
                .setView(wrap(form))
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double liters = Store.parse(l.getText().toString());
            if (liters <= 0) {
                l.setError("Укажи литры");
                return;
            }
            synchronized (Store.LOCK) {
                JSONObject t = Store.trip(this);
                if (t != null) {
                    try {
                        t.put("refuelL", t.optDouble("refuelL", 0) + liters);
                    } catch (JSONException ignored) {
                    }
                    Store.saveTrip(this, t);
                }
            }
            dlg.dismiss();
            updateLive();
        }));
        dlg.show();
    }

    private void endDialog() {
        final JSONObject t = Store.trip(this);
        if (t == null) return;
        final double startOdo = t.optDouble("startOdo", -1);
        final boolean askTank = t.optDouble("startTank", -1) >= 0 && t.optDouble("tank", 0) > 0;

        LinearLayout form = form();
        final EditText odo = input("Например 154260", true);
        final Spinner tank = spinner(Store.TANK_NAMES);
        if (startOdo >= 0) {
            form.addView(label("Пробег на одометре сейчас, км (в начале было "
                    + Math.round(startOdo) + ")"));
            form.addView(odo);
        }
        if (askTank) {
            form.addView(label("Сколько бензина в баке сейчас"));
            form.addView(tank);
        }
        if (startOdo < 0 && !askTank) {
            form.addView(text("Посчитаю, сколько бензина ты потратил по GPS-километрам.", 15, DARK, false));
        }

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Вернул машину?")
                .setView(wrap(form))
                .setPositiveButton("Посчитать", null)
                .setNegativeButton("Ещё еду", null)
                .create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double endOdo = -1;
            if (startOdo >= 0) {
                String s = odo.getText().toString().trim();
                if (!s.isEmpty()) {
                    endOdo = Store.parse(s);
                    if (endOdo < startOdo) {
                        odo.setError("Меньше, чем было в начале (" + Math.round(startOdo) + ")");
                        return;
                    }
                }
            }
            int tankIdx = askTank ? tank.getSelectedItemPosition() : 0;
            dlg.dismiss();
            finishTrip(endOdo, tankIdx);
        }));
        dlg.show();
    }

    private void finishTrip(double endOdo, int endTankIdx) {
        JSONObject t;
        synchronized (Store.LOCK) {
            Store.setTracking(this, false);
            t = Store.trip(this);
        }
        TrackingService.stop(this);
        if (t == null) {
            render();
            return;
        }

        double gpsKm = t.optDouble("gpsMeters", 0) / 1000.0;
        double startOdo = t.optDouble("startOdo", -1);
        double odoKm = (startOdo >= 0 && endOdo >= startOdo) ? endOdo - startOdo : -1;
        double km = odoKm >= 0 ? odoKm : gpsKm;
        double cons = t.optDouble("cons", 0);
        double usedL = km * cons / 100.0;
        double refuelL = t.optDouble("refuelL", 0);
        double needL = Math.max(0, usedL - refuelL);
        String fuel = t.optString("fuel");
        double price = Store.price(this, fuel);
        double cap = t.optDouble("tank", 0);
        double startTank = t.optDouble("startTank", -1);
        double tankNeedL = -1;
        if (startTank >= 0 && endTankIdx > 0 && cap > 0) {
            tankNeedL = Math.max(0, (startTank - endTankIdx / 8.0) * cap);
        }

        JSONObject e = new JSONObject();
        try {
            e.put("carName", t.optString("carName"));
            e.put("fuel", fuel);
            e.put("cons", cons);
            e.put("startTime", t.optLong("startTime"));
            e.put("endTime", System.currentTimeMillis());
            e.put("movingMs", t.optLong("movingMs", 0));
            e.put("gpsKm", gpsKm);
            e.put("odoKm", odoKm);
            e.put("km", km);
            e.put("usedL", usedL);
            e.put("usedSar", usedL * price);
            e.put("refuelL", refuelL);
            e.put("needL", needL);
            e.put("needSar", needL * price);
            e.put("price", price);
            e.put("tankNeedL", tankNeedL);
        } catch (JSONException ignored) {
        }
        Store.addHistory(this, e);
        Store.saveTrip(this, null);
        render();
        showResult(e, true);
    }

    // =====================================================================
    // Итог поездки
    // =====================================================================

    private void showResult(final JSONObject e, boolean fresh) {
        LinearLayout v = form();

        TextView top = text("Нужно залить", 14, GREY, false);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        v.addView(top);
        TextView big = text(Store.f1(e.optDouble("needL")) + " л", 46, ORANGE, true);
        big.setGravity(Gravity.CENTER_HORIZONTAL);
        v.addView(big);
        TextView sar = text("≈ " + Store.f2(e.optDouble("needSar")) + " ﷼ · "
                + Store.fuelName(e.optString("fuel")), 16, DARK, true);
        sar.setGravity(Gravity.CENTER_HORIZONTAL);
        sar.setPadding(0, 0, 0, dp(14));
        v.addView(sar);

        StringBuilder sb = new StringBuilder();
        sb.append("🚗 ").append(e.optString("carName")).append('\n');
        sb.append(date(e.optLong("startTime"))).append(" — ")
                .append(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(e.optLong("endTime"))))
                .append(" (").append(Store.duration(e.optLong("endTime") - e.optLong("startTime"))).append(")\n\n");
        double odoKm = e.optDouble("odoKm", -1);
        if (odoKm >= 0) {
            sb.append("Проехал: ").append(Store.f1(odoKm)).append(" км по одометру\n");
            sb.append("GPS насчитал: ").append(Store.f1(e.optDouble("gpsKm"))).append(" км\n");
        } else {
            sb.append("Проехал: ").append(Store.f1(e.optDouble("km"))).append(" км (по GPS)\n");
        }
        sb.append("Расход машины: ").append(Store.f1(e.optDouble("cons"))).append(" л/100 км\n");
        sb.append("Потрачено: ").append(Store.f1(e.optDouble("usedL"))).append(" л · ")
                .append(Store.f2(e.optDouble("usedSar"))).append(" ﷼\n");
        if (e.optDouble("refuelL", 0) > 0) {
            sb.append("Уже залил по дороге: ").append(Store.f1(e.optDouble("refuelL"))).append(" л\n");
        }
        double tankNeed = e.optDouble("tankNeedL", -1);
        if (tankNeed >= 0) {
            sb.append("\nПо стрелке бака нужно ≈ ").append(Store.f1(tankNeed))
                    .append(" л. Стрелка неточная, главный ориентир — расход выше.");
        }
        v.addView(text(sb.toString(), 14, DARK, false));

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(fresh ? "Поездка окончена" : "Поездка")
                .setView(wrap(v))
                .setPositiveButton("Готово", null);
        if (!fresh) {
            b.setNeutralButton("Удалить", (d, w) -> new AlertDialog.Builder(this)
                    .setTitle("Удалить поездку из истории?")
                    .setPositiveButton("Удалить", (d2, w2) -> {
                        JSONArray h = Store.history(this);
                        JSONArray out = new JSONArray();
                        for (int i = 0; i < h.length(); i++) {
                            JSONObject o = h.optJSONObject(i);
                            if (o != null && o.optLong("startTime") == e.optLong("startTime")
                                    && o.optLong("endTime") == e.optLong("endTime")) continue;
                            out.put(o);
                        }
                        Store.saveHistory(this, out);
                        render();
                    })
                    .setNegativeButton("Отмена", null)
                    .show());
        }
        b.show();
    }

    // =====================================================================
    // Машины и цены
    // =====================================================================

    private void carDialog(final JSONObject car) {
        LinearLayout form = form();
        form.addView(label("Название"));
        final EditText name = input("Например: Камри Ахмада", false);
        form.addView(name);
        form.addView(label("Расход, литров на 100 км"));
        final EditText cons = input("Например 8.5", true);
        form.addView(cons);
        form.addView(label("Какой бензин"));
        final RadioGroup fuel = new RadioGroup(this);
        for (int i = 0; i < Store.FUELS.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(1000 + i);
            rb.setText(Store.FUEL_NAMES[i]);
            rb.setTextSize(15);
            fuel.addView(rb);
        }
        form.addView(fuel);
        form.addView(label("Объём бака, литров (необязательно)"));
        final EditText tank = input("Например 60", true);
        form.addView(tank);

        if (car != null) {
            name.setText(car.optString("name"));
            cons.setText(Store.f1(car.optDouble("cons")));
            fuel.check(1000 + Store.fuelIndex(car.optString("fuel")));
            if (car.optDouble("tank", 0) > 0) tank.setText(String.valueOf(Math.round(car.optDouble("tank"))));
        } else {
            fuel.check(1000);
        }

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(car == null ? "Новая машина" : "Изменить машину")
                .setView(wrap(form))
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null);
        if (car != null) {
            b.setNeutralButton("Удалить", (d, w) -> new AlertDialog.Builder(this)
                    .setTitle("Удалить «" + car.optString("name") + "»?")
                    .setMessage("История поездок останется.")
                    .setPositiveButton("Удалить", (d2, w2) -> {
                        JSONArray a = Store.cars(this);
                        JSONArray out = new JSONArray();
                        for (int i = 0; i < a.length(); i++) {
                            JSONObject o = a.optJSONObject(i);
                            if (o != null && !car.optString("id").equals(o.optString("id"))) out.put(o);
                        }
                        Store.saveCars(this, out);
                        render();
                    })
                    .setNegativeButton("Отмена", null)
                    .show());
        }
        final AlertDialog dlg = b.create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = name.getText().toString().trim();
            double c = Store.parse(cons.getText().toString());
            double tk = Store.parse(tank.getText().toString());
            if (n.isEmpty()) {
                name.setError("Напиши название");
                return;
            }
            if (c <= 0 || c > 60) {
                cons.setError("Расход обычно от 4 до 20 литров");
                return;
            }
            int fi = fuel.getCheckedRadioButtonId() - 1000;
            if (fi < 0 || fi >= Store.FUELS.length) fi = 0;

            JSONArray a = Store.cars(this);
            String id = car != null ? car.optString("id") : String.valueOf(System.currentTimeMillis());
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("name", n);
                o.put("cons", c);
                o.put("fuel", Store.FUELS[fi]);
                o.put("tank", tk > 0 ? tk : 0);
            } catch (JSONException ignored) {
            }
            JSONArray out = new JSONArray();
            boolean replaced = false;
            for (int i = 0; i < a.length(); i++) {
                JSONObject old = a.optJSONObject(i);
                if (old != null && id.equals(old.optString("id"))) {
                    out.put(o);
                    replaced = true;
                } else {
                    out.put(old);
                }
            }
            if (!replaced) out.put(o);
            Store.saveCars(this, out);
            dlg.dismiss();
            render();
        }));
        dlg.show();
    }

    private void pricesDialog() {
        LinearLayout form = form();
        final EditText[] fields = new EditText[Store.FUELS.length];
        for (int i = 0; i < Store.FUELS.length; i++) {
            form.addView(label(Store.FUEL_NAMES[i] + ", ﷼ за литр"));
            fields[i] = input("", true);
            fields[i].setText(Store.f2(Store.price(this, Store.FUELS[i])));
            form.addView(fields[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle("Цены на бензин")
                .setView(wrap(form))
                .setPositiveButton("Сохранить", (d, w) -> {
                    for (int i = 0; i < fields.length; i++) {
                        double v = Store.parse(fields[i].getText().toString());
                        if (v > 0) Store.setPrice(this, Store.FUELS[i], (float) v);
                    }
                    render();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    // =====================================================================
    // Батарея
    // =====================================================================

    private boolean ignoringBattery() {
        PowerManager pm = getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void askBattery() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception e2) {
                Toast.makeText(this, "Открой настройки батареи вручную", Toast.LENGTH_LONG).show();
            }
        }
    }

    // =====================================================================
    // Маленькие помощники для интерфейса
    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s, 16, DARK, true);
        t.setPadding(dp(4), dp(16), 0, dp(8));
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 13, GREY, false);
        t.setPadding(0, dp(12), 0, dp(2));
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private LinearLayout card(int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(round(color, 16));
        c.setElevation(color == Color.WHITE ? dp(1) : 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout.LayoutParams weighted(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    private LinearLayout.LayoutParams fullWidth(int top, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        lp.topMargin = top;
        lp.bottomMargin = bottom;
        return lp;
    }

    private Button button(String s, int bg, int fg) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(fg);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(round(bg, 12));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(48));
        return b;
    }

    private LinearLayout form() {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(22), dp(8), dp(22), dp(4));
        return f;
    }

    private View wrap(View v) {
        ScrollView sv = new ScrollView(this);
        sv.addView(v);
        return sv;
    }

    private EditText input(String hint, boolean decimal) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        if (decimal) {
            e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        }
        return e;
    }

    private Spinner spinner(String[] items) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, items);
        s.setAdapter(a);
        return s;
    }

    private String date(long ms) {
        return new SimpleDateFormat("d MMM, HH:mm", new Locale("ru")).format(new Date(ms));
    }
}
