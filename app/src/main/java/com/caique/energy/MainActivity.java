package com.caique.energy;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.util.*;

public class MainActivity extends Activity {
    static final String EXTRA_START = "start";
    static final int PERMISSIONS_REQUEST = 11;
    private static final int FALL_ASLEEP_AND_SHORT_NAP = Rules.FALL_ASLEEP_MINUTES + Rules.NAP_SHORT_MINUTES;
    private TextView permissionsText;
    private Button allow;
    private boolean openSettings;
    private Boolean lastMissing;
    private LinearLayout column;
    private TextView status;
    private TextView plan;
    private TextView scoreWhy;
    private TextView pause;
    private TextView battery;
    private Button monitor;
    private NapDialView napDial;
    private TextView nap;
    private Button napStart;
    private Button napEarly;
    private Button napReminder;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        public void run() { update(); handler.postDelayed(this, 5000); }
    };
    private final Map<String, LinearLayout> pages = new LinkedHashMap<>();
    private String current = "home";
    private ScrollView scroll;
    private LinearLayout root;
    private ScoreRingView ring;
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private static GradientDrawable rounded(int color, float radius) {
        GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(radius); return shape;
    }
    private LinearLayout.LayoutParams spaced(int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top); return params;
    }
    private TextView label(String value, int size) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setLineSpacing(0, 1.15f);
        view.setTextColor(Theme.TEXT); view.setGravity(Gravity.CENTER); column.addView(view, spaced(6)); return view;
    }
    private TextView muted(String value, int size) { TextView view = label(value, size); view.setTextColor(Theme.MUTED); return view; }
    private Button styled(String title, Runnable action, int color) {
        Button b = new Button(this); b.setText(title); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(Theme.TEXT);
        b.setBackground(rounded(color, dp(24))); b.setMinHeight(dp(48)); b.setPadding(dp(14), dp(6), dp(14), dp(6)); b.setStateListAnimator(null);
        column.addView(b, spaced(6)); b.setOnClickListener(v -> action.run()); return b;
    }
    private Button button(String title, Runnable action) { return styled(title, action, Theme.CARD); }
    private Button primary(String title, Runnable action) { return styled(title, action, Theme.PRIMARY); }
    private void page(String name, String title) {
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setTag("page_" + name); page.setVisibility("home".equals(name) ? View.VISIBLE : View.GONE);
        root.addView(page, spaced(0)); pages.put(name, page); column = page;
        if (title != null) { TextView heading = label(title, 17); heading.setTypeface(Typeface.DEFAULT_BOLD); }
    }
    private void backButton(String name) { styled("‹ Voltar", this::onBackPressed, Theme.TRACK).setTag("back_" + name); }
    private void menuItem(String name, String title) { button(title, () -> open(name)).setTag("menu_" + name); }
    void open(String name) {
        for (Map.Entry<String, LinearLayout> page : pages.entrySet()) page.getValue().setVisibility(page.getKey().equals(name) ? View.VISIBLE : View.GONE);
        current = name;
        scroll.scrollTo(0, 0);
    }
    @Override public void onBackPressed() {
        if ("home".equals(current)) super.onBackPressed();
        else open("menu".equals(current) ? "home" : "menu");
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        scroll = new ScrollView(this); scroll.setBackgroundColor(Theme.BACKGROUND);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(18), dp(26), dp(18), dp(40));
        scroll.addView(root); setContentView(scroll);

        page("home", null);
        TextView brand = muted("ENERGY WATCH", 11); brand.setLetterSpacing(0.2f);
        ring = new ScoreRingView(this); ring.setTag("ring");
        column.addView(ring, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(140)));
        status = label("", 13); status.setTag("status");
        scoreWhy = muted("", 12); scoreWhy.setTag("scoreWhy");
        permissionsText = label("", 12); permissionsText.setTag("permissions");
        allow = primary("Permitir", this::allowPermissions); allow.setTag("allow");
        monitor = primary("", this::toggleMonitoring); monitor.setTag("monitor");
        button("☰  Menu", () -> open("menu")).setTag("menu");

        page("menu", "Menu");
        menuItem("wellbeing", "🧘  Bem-estar");
        menuItem("nap", "😴  Soneca");
        menuItem("sleep", "🌙  Sono e despertador");
        menuItem("settings", "⚙  Ajustes");
        backButton("menu");

        page("wellbeing", "Bem-estar");
        button("Como estou?", () -> new AlertDialog.Builder(this).setTitle("Como você se sente?")
            .setItems(Rules.CHECKIN_LABELS, (d, which) -> { State.checkin(this, Rules.CHECKIN_VALUES[which]); changed(); }).show()).setTag("checkin");
        primary("Respirar por 1 minuto", this::breathe).setTag("breathe");
        pause = muted("", 13); pause.setTag("pause");
        backButton("wellbeing");

        page("nap", "Soneca");
        napDial = new NapDialView(this); napDial.setTag("napDial");
        column.addView(napDial, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(150)));
        nap = label("", 13); nap.setTag("nap");
        napStart = primary("", this::toggleNap); napStart.setTag("napStart");
        napEarly = button("", () -> flip("napEarly", true)); napEarly.setTag("napEarly");
        napReminder = button("", () -> flip("napReminder", false)); napReminder.setTag("napReminder");
        backButton("nap");

        page("sleep", "Sono e despertador");
        plan = label("", 13); plan.setTag("plan");
        primary("Registrar sono", () -> number("Horas dormidas (0–16)", "8", 0, 16, hours -> {
            State.newDay(this);
            new TimePickerDialog(this, (view, h, m) -> {
                ZonedDateTime wake = LocalDate.now().atTime(h, m).atZone(ZoneId.systemDefault());
                if (wake.toInstant().isAfter(Instant.now())) wake = wake.minusDays(1);
                State.prefs(this).edit().putBoolean("autoSleep", false).putString("sleepSource", "manual").putLong("manualAt", System.currentTimeMillis()).putFloat("sleep", hours).putLong("wake", wake.toInstant().toEpochMilli()).apply(); changed();
            }, LocalTime.now().getHour(), LocalTime.now().getMinute(), true).show();
        })).setTag("logSleep");
        button("Horário de acordar", () -> new TimePickerDialog(this, (v,h,m) -> {
            State.prefs(this).edit().putInt("wakeMinute", h*60+m).apply(); Alarm.schedule(this); changed();
        }, 7, 0, true).show()).setTag("wakeTime");
        button("Despertador inteligente", this::chooseAlarm).setTag("alarm");
        button("Meta de sono", () -> number("Meta em horas (6–10)", "8", 6, 10, n -> {
            State.prefs(this).edit().putInt("targetMinutes", Math.round(n*60)).apply(); changed();
        })).setTag("sleepGoal");
        backButton("sleep");

        page("settings", "Ajustes");
        button("FC habitual em repouso", () -> number("Sua FC em repouso (40–100)", "65", 40, 100, n -> { State.prefs(this).edit().putFloat("resting", n).apply(); changed(); })).setTag("resting");
        battery = muted("", 12); battery.setTag("battery");
        Intent usage = new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
        if (usage.resolveActivity(getPackageManager()) != null) button("Uso de bateria", () -> startActivity(usage)).setTag("batteryUsage");
        styled("Apagar dados", () -> new AlertDialog.Builder(this).setMessage("Apagar todos os registros locais?")
            .setPositiveButton("Apagar", (d,w) -> { Monitoring.pause(this); Nap.cancel(this); State.clearAll(this); changed(); })
            .setNegativeButton("Cancelar", null).show(), Theme.DANGER).setTag("clear");
        muted("Estimativa experimental de bem-estar. Sono via celular, detecção do relógio ou registro manual. FC elevada também pode refletir movimento. Alertas exigem monitoramento ativo. Sem diagnóstico médico.", 11);
        backButton("settings");

        if (!handleStartRequest(getIntent())) Monitoring.ensure(this);
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); handleStartRequest(intent); }
    private boolean handleStartRequest(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_START, false)) return false;
        intent.removeExtra(EXTRA_START);
        start();
        return true;
    }
    private void flip(String key, boolean fallback) {
        android.content.SharedPreferences p = State.prefs(this);
        p.edit().putBoolean(key, !p.getBoolean(key, fallback)).apply();
        changed();
    }
    private void toggleNap() {
        if (Nap.active(this, System.currentTimeMillis())) { Nap.cancel(this); update(); return; }
        Rules.NapPlan suggested = Nap.plan(this);
        LocalTime wake = LocalTime.now().plusMinutes(suggested == null ? FALL_ASLEEP_AND_SHORT_NAP : suggested.inBedMinutes());
        new TimePickerDialog(this, (v, h, m) -> {
            ZonedDateTime end = LocalDate.now().atTime(h, m).atZone(ZoneId.systemDefault());
            if (!end.toInstant().isAfter(Instant.now())) end = end.plusDays(1);
            if (!Nap.start(this, end.toInstant().toEpochMilli()))
                Toast.makeText(this, "Escolha um horário nas próximas 3 horas", Toast.LENGTH_LONG).show();
            update();
        }, wake.getHour(), wake.getMinute(), true).show();
    }
    private void toggleMonitoring() {
        if (State.prefs(this).getBoolean("running", false)) Monitoring.pause(this);
        else start();
        update();
    }
    private boolean granted(String permission) { return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }
    private boolean backgroundGranted() {
        return Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.BODY_SENSORS_BACKGROUND);
    }
    private ArrayList<String> missingPermissions() {
        ArrayList<String> permissions = new ArrayList<>();
        if (!granted(Manifest.permission.BODY_SENSORS)) permissions.add(Manifest.permission.BODY_SENSORS);
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!granted(Manifest.permission.ACTIVITY_RECOGNITION)) permissions.add(Manifest.permission.ACTIVITY_RECOGNITION);
        // Android only grants background sensors in a request of their own, after the foreground one.
        if (permissions.isEmpty() && !backgroundGranted()) permissions.add(Manifest.permission.BODY_SENSORS_BACKGROUND);
        return permissions;
    }
    private void showPermissions() {
        boolean notificationsNeeded = Build.VERSION.SDK_INT >= 33;
        boolean sensors = granted(Manifest.permission.BODY_SENSORS);
        boolean notifications = !notificationsNeeded || granted(Manifest.permission.POST_NOTIFICATIONS);
        boolean background = backgroundGranted();
        boolean activity = granted(Manifest.permission.ACTIVITY_RECOGNITION);
        boolean missing = Rules.permissionsMissing(sensors, notifications, notificationsNeeded, background, activity);
        if (!missing) openSettings = false;
        if (lastMissing != null && lastMissing != missing) StatusPublisher.publish(this);
        lastMissing = missing;
        permissionsText.setText(Rules.permissionText(sensors, notifications, notificationsNeeded, background, activity));
        permissionsText.setTextColor(missing ? Theme.WARN : Theme.OK);
        permissionsText.setVisibility(missing ? View.VISIBLE : View.GONE);
        allow.setVisibility(missing ? View.VISIBLE : View.GONE);
        allow.setText(openSettings ? "Abrir configurações" : "Permitir");
    }
    private void allowPermissions() {
        if (openSettings) {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName())));
            return;
        }
        ArrayList<String> permissions = missingPermissions();
        if (!permissions.isEmpty()) requestPermissions(permissions.toArray(new String[0]), PERMISSIONS_REQUEST);
    }
    private void start() {
        if (!granted(Manifest.permission.BODY_SENSORS)) { requestPermissions(missingPermissions().toArray(new String[0]), 10); return; }
        Monitoring.resume(this);
        Toast.makeText(this, "Monitoramento iniciado", Toast.LENGTH_SHORT).show();
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        boolean blocked = false;
        for (String missing : missingPermissions()) if (!shouldShowRequestPermissionRationale(missing)) blocked = true;
        // Without a rationale after a denial, Android won't show the dialog again, so only settings can grant it.
        openSettings = blocked;
        showPermissions();
        if (checkSelfPermission(Manifest.permission.BODY_SENSORS) == PackageManager.PERMISSION_GRANTED) {
            if (code == 10) Monitoring.resume(this); else Monitoring.ensure(this);
            update();
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                Toast.makeText(this, "Ative notificações nas configurações para receber alertas", Toast.LENGTH_LONG).show();
        }
    }
    private interface NumberAction { void accept(float value); }
    private void number(String title, String initial, float min, float max, NumberAction action) {
        EditText input = new EditText(this); input.setInputType(8194); input.setText(initial);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(input).setPositiveButton("Salvar", null).setNegativeButton("Cancelar", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                float n = Float.parseFloat(input.getText().toString().replace(',', '.'));
                if (!Float.isFinite(n) || n < min || n > max) throw new NumberFormatException();
                action.accept(n); dialog.dismiss();
            } catch (NumberFormatException e) { input.setError("Informe um valor de " + min + " a " + max); }
        })); dialog.show();
    }
    private void breathe() {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(12), dp(8), dp(12), 0);
        TextView text = new TextView(this); text.setGravity(Gravity.CENTER); text.setTextSize(20); box.addView(text);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Respire confortavelmente")
            .setView(box).setNegativeButton("Encerrar", null).create();
        List<Button> answers = new ArrayList<>();
        for (int i = 0; i < Rules.CHECKIN_LABELS.length; i++) {
            int value = Rules.CHECKIN_VALUES[i];
            Button answer = new Button(this); answer.setText(Rules.CHECKIN_LABELS[i]); answer.setAllCaps(false);
            answer.setTag("breatheCheckin" + i); answer.setVisibility(View.GONE);
            answer.setOnClickListener(v -> { State.checkin(this, value); changed(); dialog.dismiss(); });
            box.addView(answer, spaced(4)); answers.add(answer);
        }
        CountDownTimer timer = new CountDownTimer(60000, 1000) {
            public void onTick(long left) { text.setText(((60-left/1000)%10 < 4 ? "Inspire suavemente" : "Expire suavemente") + "\n" + left/1000 + "s"); }
            public void onFinish() {
                text.setText("Concluído. Como você se sente?");
                for (Button answer : answers) answer.setVisibility(View.VISIBLE);
                Button skip = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
                if (skip != null) skip.setText("Pular");
            }
        };
        dialog.setOnDismissListener(d -> timer.cancel()); dialog.show(); timer.start();
    }
    private void chooseAlarm() {
        new AlertDialog.Builder(this).setTitle("Acordar no sono leve")
            .setItems(new String[]{"Desligado", "Janela de 15 min", "Janela de 30 min", "Janela de 45 min", "No horário, sem antecipar"}, (d, which) -> {
                android.content.SharedPreferences.Editor edit = State.prefs(this).edit().putBoolean("alarmOn", which > 0);
                if (which > 0) edit.putInt("alarmWindow", which > Rules.ALARM_WINDOWS.length ? Rules.EXACT_ALARM_WINDOW : Rules.ALARM_WINDOWS[which - 1]);
                edit.apply(); Alarm.schedule(this); changed();
            }).show();
    }
    private static String clock(int minute) { return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60); }
    private void changed() { update(); StatusPublisher.publish(this); }
    private void update() {
        showPermissions();
        State.newDay(this);
        android.content.SharedPreferences p = State.prefs(this);
        int score = State.score(this);
        long age = Math.max(0, System.currentTimeMillis() - p.getLong("sample", 0))/60000;
        int bed = State.bedMinute(this);
        String heart = p.contains("sample") ? Math.round(p.getFloat("bpm",0))+" bpm · há "+age+" min" : "Aguardando leitura cardíaca";
        String source = State.sleepSource(this);
        String sleep = "watch".equals(source) ? "Sono do relógio" : "phone".equals(source) ? "Sono automático" : "Sono manual / pendente";
        ring.show(score);
        status.setText((score < 0 ? Rules.sleepWaitingText(p.getString("sleepStatus", null)) + "\n" : "")+sleep+"\n♥ "+heart+"\nMeta de deitar "+clock(bed));
        String why = Rules.scoreWhy(score, State.factors(this), p.getFloat("sleep", 0), State.awakeHours(this, System.currentTimeMillis()));
        scoreWhy.setText(why);
        scoreWhy.setVisibility(why.isEmpty() ? View.GONE : View.VISIBLE);
        boolean running = p.getBoolean("running", false);
        monitor.setBackground(rounded(running ? Theme.CARD : Theme.PRIMARY, dp(24)));
        monitor.setText(running ? "Pausar monitoramento" : p.getBoolean("paused", false) ? "Retomar monitoramento" : "Iniciar monitoramento");
        int[] pauses = State.pauseMinutes(this);
        pause.setText(pauses.length == 0 ? "Sem pausa sugerida até deitar" : "Próxima pausa sugerida: " + clock(pauses[0]));
        battery.setText(State.batteryText(this));
        int forecast = State.forecastMinute(this);
        int wake = p.getInt("wakeMinute", 420);
        plan.setText((forecast < 0 ? "Sem queda forte prevista até deitar" : "Cansaço previsto por volta de " + clock(forecast))
            + "\n" + Rules.alarmText(p.getBoolean("alarmOn", false), wake, p.getInt("alarmWindow", Alarm.DEFAULT_WINDOW)));
        showNap(p, wake, bed);
    }
    private void showNap(android.content.SharedPreferences p, int wake, int bed) {
        long now = System.currentTimeMillis();
        Rules.NapPlan suggested = Nap.plan(this);
        boolean napping = Nap.active(this, now);
        long deadline = p.getLong("napDeadline", 0);
        long asleepAt = napping ? p.getLong("napAsleepAt", 0) : 0;
        ZonedDateTime end = Instant.ofEpochMilli(deadline).atZone(ZoneId.systemDefault());
        nap.setText(Rules.napText(suggested, napping, asleepAt > 0 ? (int) ((now - asleepAt) / 60000) : -1,
            end.getHour() * 60 + end.getMinute(), p.getInt("napSlept", 0), p.getInt("napBoost", 0)));
        napStart.setText(napping ? "Cancelar soneca" : "Iniciar soneca");
        napEarly.setText("Acordar antes no sono leve: " + (p.getBoolean("napEarly", true) ? "ligado" : "desligado"));
        napReminder.setText("Lembrar da soneca: " + (p.getBoolean("napReminder", false) ? "ligado" : "desligado"));
        LocalTime time = LocalTime.now();
        napDial.show(wake, bed, time.getHour() * 60 + time.getMinute(), suggested, p.getInt("napSlept", 0),
            napping ? p.getLong("napStartedAt", 0) : 0, napping ? deadline : 0, asleepAt, now);
    }
    @Override public void onResume() { super.onResume(); handler.post(refresh);
        com.google.android.gms.wearable.Wearable.getDataClient(this).getDataItems().addOnSuccessListener(items -> {
            try { for (com.google.android.gms.wearable.DataItem item : items) {
                String path = item.getUri().getPath();
                if ("/energy/sleep".equals(path)) SleepReceiver.apply(this, com.google.android.gms.wearable.DataMapItem.fromDataItem(item).getDataMap());
                else if (Commands.PATH.equals(path)) Commands.apply(this, com.google.android.gms.wearable.DataMapItem.fromDataItem(item).getDataMap());
            } } finally { items.release(); }
            StatusPublisher.publish(this);
        }).addOnFailureListener(e -> {}); }
    @Override public void onPause() { handler.removeCallbacks(refresh); super.onPause(); }
}
