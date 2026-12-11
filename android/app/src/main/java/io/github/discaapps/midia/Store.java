package io.github.discaapps.midia;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Lista de avisos que calculó la web, guardada en el celular, y la alarma del próximo.
 * Cada aviso: { id, key, stage, at, until, title, name, text } con horas en milisegundos.
 */
final class Store {
    private static final long MINUTE = 60_000L;

    private Store() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("avisos", Context.MODE_PRIVATE);
    }

    private static JSONArray alerts(Context c) {
        try { return new JSONArray(prefs(c).getString("alerts", "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    /** id -> until de los avisos que ya sonaron (o que no tienen que sonar). */
    private static JSONObject fired(Context c) {
        try { return new JSONObject(prefs(c).getString("fired", "{}")); }
        catch (JSONException e) { return new JSONObject(); }
    }

    static float rate(Context c) { return prefs(c).getFloat("rate", 1f); }
    /** Si no tocan 👍: cada cuántos minutos se repite el aviso, y cuántas veces como máximo. */
    static int every(Context c) { return Math.max(1, Math.min(60, prefs(c).getInt("every", 5))); }
    static int times(Context c) { return Math.max(0, Math.min(20, prefs(c).getInt("times", 6))); }

    /** Reemplaza la lista completa por la que manda la web. */
    static synchronized void schedule(Context c, String json) {
        try {
            JSONObject in = new JSONObject(json);
            JSONArray next = in.getJSONArray("alerts");
            JSONArray old = alerts(c);
            JSONObject fired = fired(c);
            long now = System.currentTimeMillis();

            Set<String> known = new HashSet<>();
            for (int i = 0; i < old.length(); i++) {
                JSONObject a = old.getJSONObject(i);
                known.add(a.getString("id"));
                // La prueba de "avisar en 1 minuto" no viene de la web: hay que conservarla
                if (a.getString("key").equals("test") && a.getLong("until") > now) next.put(a);
            }
            // Un aviso recién cargado cuya hora ya pasó no tiene que sonar de golpe
            for (int i = 0; i < next.length(); i++) {
                JSONObject a = next.getJSONObject(i);
                if (a.getLong("at") < now - MINUTE && !known.contains(a.getString("id"))) fired.put(a.getString("id"), a.getLong("until"));
            }
            for (Iterator<String> it = fired.keys(); it.hasNext(); ) {
                if (fired.getLong(it.next()) < now - 24 * 60 * MINUTE) it.remove();
            }
            prefs(c).edit()
                .putString("alerts", next.toString())
                .putString("fired", fired.toString())
                .putFloat("rate", (float) in.optDouble("rate", 1))
                .putInt("every", in.optInt("every", 5))
                .putInt("times", in.optInt("times", 6))
                .apply();
            Log.i(App.TAG, "agenda: " + next.length() + " avisos");
        } catch (JSONException e) {
            Log.e(App.TAG, "agenda inválida", e);
        }
        arm(c);
    }

    static synchronized void addTest(Context c, String text) {
        try {
            long at = System.currentTimeMillis() + MINUTE;
            JSONArray all = alerts(c);
            all.put(new JSONObject()
                .put("id", "test|" + at).put("key", "test").put("stage", "rutina")
                .put("at", at).put("until", at + 10 * MINUTE)
                .put("title", "⏰ Prueba").put("name", "Aviso de prueba").put("text", text));
            prefs(c).edit().putString("alerts", all.toString()).apply();
        } catch (JSONException e) {
            Log.e(App.TAG, "prueba", e);
        }
        arm(c);
    }

    /** Pone la alarma para el próximo aviso que todavía no sonó. */
    static synchronized void arm(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, AlarmReceiver.class),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long now = System.currentTimeMillis(), best = Long.MAX_VALUE;
        try {
            JSONArray all = alerts(c);
            JSONObject fired = fired(c);
            for (int i = 0; i < all.length(); i++) {
                JSONObject a = all.getJSONObject(i);
                if (a.getLong("until") > now && !fired.has(a.getString("id"))) best = Math.min(best, a.getLong("at"));
            }
        } catch (JSONException e) {
            Log.e(App.TAG, "alarma", e);
        }
        if (best == Long.MAX_VALUE) { am.cancel(pi); return; }
        long when = Math.max(best, now + 1000);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            PendingIntent open = PendingIntent.getActivity(c, 2, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(when, open), pi);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
        Log.i(App.TAG, "próxima alarma en " + (when - now) / 1000 + " s");
    }

    /** Devuelve los avisos que tienen que sonar ahora, los marca como sonados y pone la alarma siguiente. */
    static synchronized List<JSONObject> takeDue(Context c) {
        List<JSONObject> due = new ArrayList<>();
        long now = System.currentTimeMillis();
        try {
            JSONArray all = alerts(c);
            JSONObject fired = fired(c);
            for (int i = 0; i < all.length(); i++) {
                JSONObject a = all.getJSONObject(i);
                if (a.getLong("at") > now + 1500 || a.getLong("until") <= now || fired.has(a.getString("id"))) continue;
                fired.put(a.getString("id"), a.getLong("until"));
                due.add(a);
            }
            prefs(c).edit().putString("fired", fired.toString()).commit();
        } catch (JSONException e) {
            Log.e(App.TAG, "avisos", e);
        }
        arm(c);
        return due;
    }
}
