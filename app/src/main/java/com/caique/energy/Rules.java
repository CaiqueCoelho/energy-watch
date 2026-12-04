package com.caique.energy;

final class Rules {
    static final long DAY_MS = 86_400_000L;
    static final long CHECKIN_MS = 7_200_000L;
    static final long LOW_SUSTAINED_MS = 600_000L;
    static final long LOW_COOLDOWN_MS = 7_200_000L;
    static final long BED_COOLDOWN_MS = 43_200_000L;
    static final int BED_WINDOW_MINUTES = 30;
    static final int LOW_THRESHOLD = 30;
    static final int SCORE_LOG_INTERVAL = 15;
    static final int SCORE_LOG_MAX = 96;
    static final int CYCLE_MINUTES = 90;
    static final int FALL_ASLEEP_MINUTES = 15;
    static final int MAX_DEBT_SHIFT_MINUTES = 60;
    static final int NIGHTS_KEPT = 7;
    static final int CHECKINS_KEPT = 10;
    static final int[] ALARM_WINDOWS = {15, 30, 45};
    static final String[] CHECKIN_LABELS = {"Com energia", "Normal", "Cansado"};
    static final int[] CHECKIN_VALUES = {8, 0, -12};
    static final int HIGH_SCORE = 60;
    static final int EXACT_ALARM_WINDOW = 0;
    static final int BASELINE_MINUTES = 3;
    static final float MOVEMENT_FLOOR = 0.15f;
    static final float HEART_RISE = 5f;
    static final int PAUSE_LEVEL = 50;
    static final int PAUSE_LEAD_MINUTES = 15;
    static final int PAUSE_GAP_MINUTES = 90;
    static final int PAUSES_MAX = 4;
    static final int COFFEE_CUTOFF_MINUTES = 480;
    static final int PUBLISH_SCORE_STEP = 3;
    static final long PUBLISH_MAX_GAP_MS = 1_800_000L;
    static final long DRAIN_MIN_MS = 1_800_000L;
    static final long SAME_NIGHT_GAP_MS = 1_800_000L;
    static final long MIN_WATCH_SLEEP_MS = 5_400_000L;
    static final long OTHER_NIGHT_MS = 43_200_000L;
    static final int NAP_SHORT_MINUTES = 20;
    static final int NAP_SHORT_NIGHT_MINUTES = 90;
    static final int NAP_BED_GAP_MINUTES = 420;
    static final int NAP_LATE_MINUTES = 120;
    static final int NAP_ONSET_MINUTES = 5;
    static final int NAP_EARLY_AFTER_MINUTES = 10;
    static final int NAP_CYCLE_LIGHT_FROM_MINUTES = 75;
    static final int NAP_REMINDER_WINDOW_MINUTES = 30;
    static final long NAP_REMINDER_COOLDOWN_MS = 43_200_000L;
    static final long NAP_MAX_AHEAD_MS = 10_800_000L;

    enum SleepAction { APPLY, CLEAR, KEEP }

    private Rules() {}

    static int bedMinute(int wakeMinute, int targetMinutes, double debtHours) {
        long shift = Math.min(MAX_DEBT_SHIFT_MINUTES, Math.round(Math.max(0, debtHours) * 15));
        int cycles = Math.max(4, Math.round((targetMinutes + shift) / (float) CYCLE_MINUTES));
        return Math.floorMod(wakeMinute - cycles * CYCLE_MINUTES - FALL_ASLEEP_MINUTES, 1440);
    }

    static double sleepDebt(String history, int targetMinutes) {
        float[] nights = floats(history);
        if (nights == null) return 0;
        double debt = 0;
        for (int i = 0; i < nights.length - 1; i++) {
            if (nights[i] >= 0) debt += Math.max(0, targetMinutes / 60.0 - nights[i]);
        }
        return debt;
    }

    static Float learnedResting(String lows) {
        float[] values = floats(lows);
        if (values == null || values.length < 3) return null;
        float[] sorted = values.clone();
        java.util.Arrays.sort(sorted);
        int mid = sorted.length / 2;
        float median = sorted.length % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
        return Math.max(40f, Math.min(100f, median));
    }

    static String appendNightLow(String lows, float low) {
        return appendKeeping(lows, number(low), NIGHTS_KEPT);
    }

    static int checkinTarget(int checkin) {
        return checkin > 0 ? 80 : checkin < 0 ? 35 : 60;
    }

    static String appendCheckinError(String log, int error) {
        return appendKeeping(log, Integer.toString(error), CHECKINS_KEPT);
    }

    static int checkinOffset(String log) {
        float[] errors = floats(log);
        if (errors == null || errors.length < 3) return 0;
        double sum = 0;
        for (float error : errors) sum += error;
        return (int) Math.max(-10, Math.min(10, Math.round(sum / errors.length * 0.5)));
    }

    static long nextWake(long now, java.time.ZoneId zone, int wakeMinute) {
        java.time.ZonedDateTime current = java.time.Instant.ofEpochMilli(now).atZone(zone);
        java.time.ZonedDateTime wake = current.toLocalDate().atTime(wakeMinute / 60, wakeMinute % 60).atZone(zone);
        if (!wake.isAfter(current)) wake = current.toLocalDate().plusDays(1).atTime(wakeMinute / 60, wakeMinute % 60).atZone(zone);
        return wake.toInstant().toEpochMilli();
    }

    static boolean validAlarmWindow(int minutes) {
        if (minutes == EXACT_ALARM_WINDOW) return true;
        for (int window : ALARM_WINDOWS) if (window == minutes) return true;
        return false;
    }

    static String alarmText(boolean on, int wakeMinute, int window) {
        if (!on) return "Despertador desligado";
        if (window == EXACT_ALARM_WINDOW) return "Despertador: " + clock(wakeMinute) + ", sem antecipar";
        return "Despertador: " + clock(Math.floorMod(wakeMinute - window, 1440)) + "–" + clock(wakeMinute);
    }

    static String clock(int minute) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    static String sleepWaitingText(String sleepStatus) {
        if ("permission_required".equals(sleepStatus)) return "Sono pendente: permita a leitura no celular";
        if ("waiting".equals(sleepStatus)) return "Sono pendente: o celular ainda não tem a noite";
        return "Aguardando sono / registre manualmente";
    }

    static boolean shouldRestartMonitoring(boolean running, boolean paused, boolean sensorsGranted, boolean passiveSupported) {
        return !running && !paused && sensorsGranted && passiveSupported;
    }

    static final class NapPlan {
        final int startMinute, asleepLimit;
        final boolean fullCycle;
        NapPlan(int startMinute, int asleepLimit, boolean fullCycle) {
            this.startMinute = startMinute; this.asleepLimit = asleepLimit; this.fullCycle = fullCycle;
        }
        int inBedMinutes() { return FALL_ASLEEP_MINUTES + asleepLimit; }
    }

    static NapPlan napPlan(int wakeMinute, int bedMinute, float lastNightHours, int targetMinutes, int minute) {
        int startOffset = (int) Math.round(EnergyModel.DIP_HOURS * 60);
        if (Math.floorMod(minute - wakeMinute, 1440) > startOffset + NAP_LATE_MINUTES) return null;
        int start = Math.floorMod(wakeMinute + startOffset, 1440);
        boolean shortNight = lastNightHours >= 0 && lastNightHours * 60 <= targetMinutes - NAP_SHORT_NIGHT_MINUTES;
        if (shortNight && fitsBeforeBed(start, CYCLE_MINUTES, wakeMinute, bedMinute)) return new NapPlan(start, CYCLE_MINUTES, true);
        if (fitsBeforeBed(start, NAP_SHORT_MINUTES, wakeMinute, bedMinute)) return new NapPlan(start, NAP_SHORT_MINUTES, false);
        return null;
    }

    private static boolean fitsBeforeBed(int start, int asleepLimit, int wakeMinute, int bedMinute) {
        int end = start + FALL_ASLEEP_MINUTES + asleepLimit;
        int dayLength = Math.floorMod(bedMinute - wakeMinute, 1440);
        return Math.floorMod(end - wakeMinute, 1440) + NAP_BED_GAP_MINUTES <= dayLength;
    }

    static int napOnset(float[] movement, float[] heart) {
        float baseHeart = median(heart, Math.min(BASELINE_MINUTES, heart.length));
        int run = 0;
        for (int i = 0; i < movement.length; i++) {
            boolean still = Float.isFinite(movement[i]) && movement[i] < MOVEMENT_FLOOR;
            boolean calmHeart = i >= heart.length || !Float.isFinite(heart[i]) || !Float.isFinite(baseHeart) || heart[i] < baseHeart + HEART_RISE;
            run = still && calmHeart ? run + 1 : 0;
            if (run == NAP_ONSET_MINUTES) return i - NAP_ONSET_MINUTES + 1;
        }
        return -1;
    }

    static boolean napRing(float[] movement, float[] heart, int onset, int asleepLimit, boolean earlyWake) {
        if (onset < 0 || !earlyWake || onset >= movement.length) return false;
        int asleep = movement.length - onset;
        float[] asleepMovement = java.util.Arrays.copyOfRange(movement, onset, movement.length);
        float[] asleepHeart = java.util.Arrays.copyOfRange(heart, Math.min(onset, heart.length), heart.length);
        boolean light = lightSleep(asleepMovement, asleepHeart);
        if (asleepLimit < CYCLE_MINUTES) return asleep >= asleepLimit || (asleep >= NAP_EARLY_AFTER_MINUTES && light);
        return asleep >= asleepLimit + FALL_ASLEEP_MINUTES || (asleep >= NAP_CYCLE_LIGHT_FROM_MINUTES && light);
    }

    static int napBoost(int asleepMinutes) {
        if (asleepMinutes >= 60) return 8;
        return asleepMinutes >= NAP_EARLY_AFTER_MINUTES ? 4 : 0;
    }

    static boolean shouldSendNapReminder(int minute, NapPlan plan, long now, long lastReminder, boolean enabled, boolean napActive) {
        if (!enabled || napActive || plan == null || now - lastReminder < NAP_REMINDER_COOLDOWN_MS) return false;
        return Math.floorMod(minute - plan.startMinute, 1440) < NAP_REMINDER_WINDOW_MINUTES;
    }

    static boolean validNapWake(Long napWake, long now) {
        return napWake != null && napWake > now && napWake - now <= NAP_MAX_AHEAD_MS;
    }

    static String napText(NapPlan plan, boolean active, int asleepMinutes, int deadlineMinute, int sleptToday, int boost) {
        String text;
        if (active) text = (asleepMinutes < 0 ? "Soneca: adormecendo…" : "Soneca: dormindo há " + asleepMinutes + " min")
            + "\nAcorda até " + clock(deadlineMinute);
        else if (plan == null) text = "Sem soneca sugerida até deitar";
        else text = "Soneca sugerida: " + clock(plan.startMinute) + "\n"
            + (plan.fullCycle ? "Ciclo completo: até " : "Até ") + plan.asleepLimit + " min de sono (" + plan.inBedMinutes() + " min deitado)";
        if (sleptToday > 0) text += "\nSoneca de hoje: " + sleptToday + " min" + (boost > 0 ? " (+" + boost + " na energia)" : "");
        return text;
    }

    static String scoreWhy(int score, int[] factors, float sleepHours, double awakeHours) {
        if (score < 0 || factors == null || factors.length != 8) return "";
        StringBuilder text = new StringBuilder("Por que " + score + "?\n" + EnergyModel.BASE + " base");
        int sum = EnergyModel.BASE;
        for (int i : byImpact(factors)) {
            sum += factors[i];
            text.append('\n').append(factors[i] > 0 ? "+" : "").append(factors[i]).append(' ')
                .append(factorLabel(i, factors[i], sleepHours, awakeHours));
        }
        if (sum != score) text.append("\n(limitado a ").append(score).append(')');
        return text.toString();
    }

    private static Integer[] byImpact(int[] factors) {
        java.util.List<Integer> order = new java.util.ArrayList<>();
        for (int i = 0; i < factors.length; i++) if (factors[i] != 0) order.add(i);
        order.sort((a, b) -> Integer.compare(Math.abs(factors[b]), Math.abs(factors[a])));
        return order.toArray(new Integer[0]);
    }

    private static String factorLabel(int factor, int value, float sleepHours, double awakeHours) {
        switch (factor) {
            case EnergyModel.SLEEP: return "sono (" + hours(sleepHours) + ")";
            case EnergyModel.AWAKE: return "tempo acordado (" + hours(awakeHours) + ")";
            case EnergyModel.LOAD: return "esforço (frequência cardíaca)";
            case EnergyModel.CHECKIN: return "você disse: " + (value > 0 ? "com energia" : "cansado");
            case EnergyModel.CLOCK: return value < 0 ? "queda da tarde" : "energia do fim do dia";
            case EnergyModel.DEBT: return "dívida de sono";
            case EnergyModel.OFFSET: return "ajuste pelos seus check-ins";
            default: return "soneca de hoje";
        }
    }

    private static String hours(double value) {
        long total = Math.round(Math.max(0, value) * 60);
        return String.format(java.util.Locale.ROOT, "%dh%02d", total / 60, total % 60);
    }

    static String[] napDialText(NapPlan plan, int wakeMinute, int bedMinute, int minute, int sleptToday) {
        if (plan != null) return new String[]{clock(plan.startMinute), "soneca · " + plan.asleepLimit + " min"};
        if (sleptToday > 0) return new String[]{sleptToday + " min", "soneca de hoje"};
        int dayLength = Math.floorMod(bedMinute - wakeMinute, 1440);
        int sinceWake = Math.floorMod(minute - wakeMinute, 1440);
        if (sinceWake >= dayLength) return new String[]{clock(wakeMinute), "acordar"};
        int left = dayLength - sinceWake;
        String remaining = left < 60 ? left + " min" : String.format(java.util.Locale.ROOT, "%dh%02d", left / 60, left % 60);
        return new String[]{remaining, "até deitar"};
    }

    static boolean lightSleep(float[] movement, float[] heart) {
        int last = movement.length - 1;
        if (last < BASELINE_MINUTES || heart.length != movement.length) return false;
        float baseMovement = median(movement, last);
        if (Float.isFinite(movement[last]) && Float.isFinite(baseMovement)
            && movement[last] >= Math.max(MOVEMENT_FLOOR, 2 * baseMovement)) return true;
        float baseHeart = median(heart, last);
        return Float.isFinite(heart[last]) && Float.isFinite(baseHeart) && heart[last] >= baseHeart + HEART_RISE;
    }

    private static float median(float[] values, int count) {
        java.util.ArrayList<Float> finite = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) if (Float.isFinite(values[i])) finite.add(values[i]);
        if (finite.isEmpty()) return Float.NaN;
        java.util.Collections.sort(finite);
        int mid = finite.size() / 2;
        return finite.size() % 2 == 1 ? finite.get(mid) : (finite.get(mid - 1) + finite.get(mid)) / 2;
    }

    private static float[] floats(String csv) {
        if (csv == null || csv.isEmpty()) return null;
        String[] parts = csv.split(",");
        float[] values = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) values[i] = Float.parseFloat(parts[i]);
        } catch (NumberFormatException malformed) { return null; }
        for (float value : values) if (!Float.isFinite(value)) return null;
        return values;
    }

    private static String appendKeeping(String csv, String value, int keep) {
        java.util.ArrayList<String> entries = new java.util.ArrayList<>();
        if (csv != null && !csv.isEmpty()) entries.addAll(java.util.Arrays.asList(csv.split(",")));
        entries.add(value);
        while (entries.size() > keep) entries.remove(0);
        return String.join(",", entries);
    }

    static String number(float value) {
        return value == Math.rint(value) ? Integer.toString((int) value) : Float.toString(value);
    }

    static boolean inQuietHours(int minute, int wakeMinute, int bedMinute) {
        return Math.floorMod(minute - bedMinute, 1440) < Math.floorMod(wakeMinute - bedMinute, 1440);
    }

    static int minutesUntilBed(int minute, int bedMinute) {
        return Math.floorMod(bedMinute - minute, 1440);
    }

    static boolean plausibleBpm(float bpm) {
        return Float.isFinite(bpm) && bpm >= 30 && bpm <= 220;
    }

    static boolean isLow(int score, long now, long sample) {
        return score >= 0 && score <= LOW_THRESHOLD && EnergyModel.fresh(now, sample);
    }

    static boolean shouldSendLowAlert(long now, long lowSince, long lastAlert, boolean quiet) {
        return !quiet && now - lowSince >= LOW_SUSTAINED_MS && now - lastAlert >= LOW_COOLDOWN_MS;
    }

    static boolean shouldSendBedAlert(int untilBed, long now, long lastBedAlert) {
        return untilBed > 0 && untilBed <= BED_WINDOW_MINUTES && now - lastBedAlert >= BED_COOLDOWN_MS;
    }

    static int activeCheckin(long now, long checkTime, int checkin) {
        return now - checkTime < CHECKIN_MS ? checkin : 0;
    }

    static boolean sleepExpired(long now, long wake) {
        return now - wake >= DAY_MS;
    }

    static SleepAction decideSleep(String status, float hours, long wake, long now, long manualAt, boolean autoSleep) {
        return decideSleep(status, hours, wake, now, manualAt, autoSleep, autoSleep ? "phone" : "manual", 0);
    }

    static SleepAction decideSleep(String status, float hours, long wake, long now, long manualAt, boolean autoSleep,
                                   String source, long storedWake) {
        boolean valid = "ready".equals(status) && hours > 0 && hours <= 24 && wake <= now && now - wake < DAY_MS;
        boolean watch = "watch".equals(source);
        if (valid && watch && wake < storedWake - OTHER_NIGHT_MS) return SleepAction.KEEP;
        if (valid && manualAt < wake) return SleepAction.APPLY;
        if (!valid && autoSleep && !watch) return SleepAction.CLEAR;
        return SleepAction.KEEP;
    }

    static final class WatchNight {
        static final WatchNight NONE = new WatchNight(0, 0, 0, 0);
        final long start, asleepMs, asleepAt, wokeAt;
        WatchNight(long start, long asleepMs, long asleepAt, long wokeAt) {
            this.start = start; this.asleepMs = asleepMs; this.asleepAt = asleepAt; this.wokeAt = wokeAt;
        }
    }

    static WatchNight watchSleepEvent(WatchNight night, boolean asleep, long at) {
        if (asleep) {
            if (night.asleepAt > 0) return night;
            if (night.start > 0 && night.wokeAt > 0 && at - night.wokeAt <= SAME_NIGHT_GAP_MS)
                return new WatchNight(night.start, night.asleepMs, at, night.wokeAt);
            return new WatchNight(at, 0, at, 0);
        }
        if (night.asleepAt == 0) return night;
        return new WatchNight(night.start, night.asleepMs + Math.max(0, at - night.asleepAt), 0, at);
    }

    static boolean decideWatchSleep(long asleepMs, long wake, long now, long manualAt, boolean hasSleep, String source, long storedWake) {
        if (asleepMs < MIN_WATCH_SLEEP_MS || wake > now || sleepExpired(now, wake) || manualAt >= wake) return false;
        if (!hasSleep || sleepExpired(now, storedWake) || "watch".equals(source) || "manual".equals(source)) return true;
        return wake - storedWake >= OTHER_NIGHT_MS;
    }

    static int[] pausePlan(double sleep, double awake, double load, double debt, int offset, int minute, int bedMinute, long minutesSinceLastPause) {
        return pausePlan(sleep, awake, load, debt, offset, 0, minute, bedMinute, minutesSinceLastPause);
    }

    static int[] pausePlan(double sleep, double awake, double load, double debt, int offset, int bonus, int minute, int bedMinute, long minutesSinceLastPause) {
        int horizon = minutesUntilBed(minute, bedMinute) - BED_WINDOW_MINUTES;
        if (horizon <= 0) return new int[0];
        double cross = EnergyModel.firstAtOrBelow(PAUSE_LEVEL, sleep, awake, load, debt, offset, bonus, horizon / 60.0);
        if (cross < 0) return new int[0];
        long earliest = Math.max(0, PAUSE_GAP_MINUTES - Math.min(PAUSE_GAP_MINUTES, Math.max(0, minutesSinceLastPause)));
        int first = (int) Math.max(earliest, Math.round(cross * 60) - PAUSE_LEAD_MINUTES);
        java.util.ArrayList<Integer> plan = new java.util.ArrayList<>();
        for (int ahead = first; ahead < horizon && plan.size() < PAUSES_MAX; ahead += PAUSE_GAP_MINUTES) {
            if (ahead == first || EnergyModel.estimate(sleep, awake + ahead / 60.0, load, 0, debt, offset, bonus) <= PAUSE_LEVEL) plan.add(ahead);
        }
        int[] result = new int[plan.size()];
        for (int i = 0; i < result.length; i++) result[i] = plan.get(i);
        return result;
    }

    static String pauseText(int minutesUntilBed) {
        return minutesUntilBed > COFFEE_CUTOFF_MINUTES
            ? "Pausa de 5 minutos: um café ou água e uma volta curta."
            : "Pausa de 5 minutos: água e uma volta curta. Café agora pode atrapalhar o sono.";
    }

    static boolean shouldPublishStatus(int lastScore, int score, long lastAt, long now, boolean stateChanged) {
        return stateChanged || Math.abs(score - lastScore) >= PUBLISH_SCORE_STEP || now - lastAt >= PUBLISH_MAX_GAP_MS;
    }

    static Float drainPerHour(int startLevel, long startAt, int level, long now) {
        if (now - startAt < DRAIN_MIN_MS || level > startLevel) return null;
        return (startLevel - level) / ((now - startAt) / 3_600_000f);
    }

    static String batteryText(Float drain, int sinceMinute, int batches, int publishes, int sensorMinutes) {
        String head = drain == null ? "Bateria do relógio: medindo, aguarde 30 min"
            : String.format(java.util.Locale.forLanguageTag("pt-BR"), "Bateria do relógio: -%.1f%%/h desde %02d:%02d (relógio inteiro)",
                drain, sinceMinute / 60, sinceMinute % 60);
        return head + "\nHoje: " + batches + " lotes de FC, " + publishes + " envios ao celular"
            + (sensorMinutes > 0 ? ", sensor ligado " + sensorMinutes + " min" : "");
    }

    static String appendScoreLog(String log, int minute, int score) {
        String current = log == null ? "" : log;
        if (score < 0) return current;
        java.util.ArrayList<String> entries = new java.util.ArrayList<>();
        if (!current.isEmpty()) {
            try {
                for (String entry : current.split(",")) {
                    String[] parts = entry.split(":");
                    Integer.parseInt(parts[1]);
                    Integer.parseInt(parts[0]);
                    entries.add(entry);
                }
            } catch (RuntimeException malformed) { entries.clear(); }
        }
        if (!entries.isEmpty()) {
            int last = Integer.parseInt(entries.get(entries.size() - 1).split(":")[0]);
            if (minute - last < SCORE_LOG_INTERVAL) return String.join(",", entries);
        }
        entries.add(minute + ":" + score);
        while (entries.size() > SCORE_LOG_MAX) entries.remove(0);
        return String.join(",", entries);
    }

    static boolean validCommand(String action, Integer checkin, Integer wakeMinute, Integer targetMinutes, Float resting) {
        return validCommand(action, checkin, wakeMinute, targetMinutes, resting, null, null);
    }

    static boolean validCommand(String action, Integer checkin, Integer wakeMinute, Integer targetMinutes, Float resting,
                                Boolean alarmOn, Integer alarmWindow) {
        return validCommand(action, checkin, wakeMinute, targetMinutes, resting, alarmOn, alarmWindow, null, 0, null, null);
    }

    static boolean validCommand(String action, Integer checkin, Integer wakeMinute, Integer targetMinutes, Float resting,
                                Boolean alarmOn, Integer alarmWindow, Long napWake, long now, Boolean napEarly, Boolean napReminder) {
        if (action == null) return false;
        switch (action) {
            case "start": case "stop": case "napStop": return true;
            case "nap": return validNapWake(napWake, now);
            case "checkin": return checkin != null && (checkin == 8 || checkin == 0 || checkin == -12);
            case "settings":
                if (wakeMinute == null && targetMinutes == null && resting == null && alarmOn == null && alarmWindow == null
                    && napEarly == null && napReminder == null) return false;
                if (alarmWindow != null && !validAlarmWindow(alarmWindow)) return false;
                if (wakeMinute != null && (wakeMinute < 0 || wakeMinute > 1439)) return false;
                if (targetMinutes != null && (targetMinutes < 360 || targetMinutes > 600)) return false;
                return resting == null || (Float.isFinite(resting) && resting >= 40 && resting <= 100);
            default: return false;
        }
    }

    static boolean permissionsMissing(boolean sensors, boolean notifications, boolean notificationsNeeded) {
        return permissionsMissing(sensors, notifications, notificationsNeeded, true, true);
    }

    static boolean permissionsMissing(boolean sensors, boolean notifications, boolean notificationsNeeded, boolean background, boolean activity) {
        return !sensors || !background || !activity || (notificationsNeeded && !notifications);
    }

    static String permissionText(boolean sensors, boolean notifications, boolean notificationsNeeded) {
        return permissionText(sensors, notifications, notificationsNeeded, true, true);
    }

    static String permissionText(boolean sensors, boolean notifications, boolean notificationsNeeded, boolean background, boolean activity) {
        if (!permissionsMissing(sensors, notifications, notificationsNeeded, background, activity))
            return notificationsNeeded ? "✓ Sensores e notificações permitidos" : "✓ Sensores permitidos";
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        java.util.ArrayList<String> effects = new java.util.ArrayList<>();
        if (!sensors) { names.add("sensores cardíacos"); effects.add("sem leitura cardíaca"); }
        else if (!background) { names.add("sensores em segundo plano"); effects.add("sem leitura com o app fechado"); }
        if (!activity) { names.add("atividade física"); effects.add("sem detecção de sono no relógio"); }
        if (notificationsNeeded && !notifications) { names.add("notificações"); effects.add("sem alertas"); }
        return "⚠ Falta permitir " + joined(names) + ": " + joined(effects);
    }

    private static String joined(java.util.List<String> items) {
        if (items.size() == 1) return items.get(0);
        return String.join(", ", items.subList(0, items.size() - 1)) + " e " + items.get(items.size() - 1);
    }

    enum ScoreBand { UNKNOWN, LOW, MID, HIGH }

    static ScoreBand scoreBand(int score) {
        if (score < 0) return ScoreBand.UNKNOWN;
        if (score < LOW_THRESHOLD) return ScoreBand.LOW;
        return score < HIGH_SCORE ? ScoreBand.MID : ScoreBand.HIGH;
    }
}
