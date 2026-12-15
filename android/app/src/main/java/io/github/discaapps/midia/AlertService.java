package io.github.discaapps.midia;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import java.util.LinkedList;
import org.json.JSONObject;

/**
 * Un aviso en curso: suena, habla, lo muestra y lo repite hasta que tocan 👍.
 * Si hay varios a la misma hora, van de a uno.
 */
public class AlertService extends Service {
    static final String FIRE = "FIRE", ACK = "ACK";

    private static AlertService running;
    private static int noteId = 100;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinkedList<JSONObject> queue = new LinkedList<>();
    private JSONObject current;
    private PowerManager.WakeLock wake;
    private MediaPlayer player;

    static void ack(Context c) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (running != null) running.next();
            else c.getSystemService(NotificationManager.class).cancelAll(); // ya había dejado de sonar
        });
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "midia:aviso");
        wake.setReferenceCounted(false);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && ACK.equals(i.getAction())) {
            next();
            return START_NOT_STICKY;
        }
        java.util.List<JSONObject> due = Store.takeDue(this);
        if (current == null) {
            queue.addAll(due);
            // Android exige mostrar una notificación apenas arranca, aunque no haya nada que avisar
            if (queue.isEmpty()) foreground(note("Mi Día", "", "", "", true));
            next();
        } else if (!due.isEmpty()) {
            // Un aviso nuevo no espera a que él toque 👍 en el anterior: pasa adelante.
            // El anterior vuelve a la fila, salvo que sea de la misma actividad (ya no sirve).
            JSONObject old = current;
            queue.addAll(0, due);
            boolean same = false;
            for (JSONObject n : due) same |= n.optString("key").equals(old.optString("key"));
            if (!same && timesOf(old) > 0) queue.addLast(old);
            next();
        }
        return START_NOT_STICKY;
    }

    private void next() {
        handler.removeCallbacksAndMessages(null);
        stopSound();
        current = queue.poll();
        while (current != null && current.optLong("until") + 60 * 60_000L < System.currentTimeMillis()) current = queue.poll();
        if (current == null) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            getSystemService(NotificationManager.class).cancelAll();
            stopSelf();
            return;
        }
        wake.acquire(repeatEvery() * (Store.times(this) + 2));
        noteId++;
        show(MainActivity.visible);
        if (!MainActivity.visible) for (int s = 1; s <= 15; s++) handler.postDelayed(this::hushIfVisible, s * 1000L);
        // Con la app a la vista, o con permiso para abrirse sobre otras, se muestra directamente.
        // Con el celular bloqueado la abre la notificación de pantalla completa.
        if (MainActivity.visible || Settings.canDrawOverlays(this)) {
            startActivity(MainActivity.alertIntent(this, current.optString("key"), current.optString("stage")));
        }
        ring(0);
    }

    private boolean hushed;

    private void show(boolean quiet) {
        hushed = quiet;
        foreground(note(current.optString("title") + " " + current.optString("name"), current.optString("text"),
            current.optString("key"), current.optString("stage"), quiet));
    }

    private void hushIfVisible() {
        if (!hushed && current != null && MainActivity.visible) show(true);
    }

    private long repeatEvery() { return Store.every(this) * 60_000L; }

    /** Algunos avisos traen su propio límite de repeticiones (lo de mañana va una sola vez). */
    private int timesOf(JSONObject a) { return a.optInt("times", Store.times(this)); }

    private void ring(int times) {
        if (times > timesOf(current)) { giveUp(); return; }
        chime();
        JSONObject a = current;
        handler.postDelayed(() -> Voice.say(this, a.optString("text"), Store.rate(this), true), 1200);
        // Con la pantalla a la vista se sigue mostrando; al repetir, vuelve a llamar la atención
        if (times > 0) {
            show(false);
            if (MainActivity.visible || android.provider.Settings.canDrawOverlays(this)) {
                startActivity(MainActivity.alertIntent(this, a.optString("key"), a.optString("stage")));
            }
            for (int s = 1; s <= 15; s++) handler.postDelayed(this::hushIfVisible, s * 1000L);
        }
        handler.postDelayed(() -> ring(times + 1), repeatEvery());
    }

    /** Nadie tocó 👍: deja de sonar, pero la notificación queda a la vista. */
    private void giveUp() {
        if (!queue.isEmpty()) { next(); return; }
        current = null;
        stopForeground(STOP_FOREGROUND_DETACH);
        MainActivity.endAlert();
        stopSelf();
    }

    private void chime() {
        if (player != null) player.release();
        AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        player = MediaPlayer.create(this, R.raw.aviso, attrs, getSystemService(AudioManager.class).generateAudioSessionId());
        if (player != null) player.start();
    }

    private void stopSound() {
        Voice.stop();
        if (player != null) { player.release(); player = null; }
    }

    private void foreground(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) startForeground(noteId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(noteId, n);
    }

    private Notification note(String title, String text, String key, String stage, boolean quiet) {
        PendingIntent open = PendingIntent.getActivity(this, 3, MainActivity.alertIntent(this, key, stage),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent ok = PendingIntent.getService(this, 4, new Intent(this, AlertService.class).setAction(ACK),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder n = new Notification.Builder(this, quiet ? App.QUIET : App.CHANNEL)
            .setSmallIcon(R.drawable.ic_note)
            .setColor(0xFF1F7A6E)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "👍 Listo", ok).build());
        if (!quiet) n.setFullScreenIntent(open, true);
        return n.build();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (running == this) running = null;
        if (player != null) player.release();
        if (wake.isHeld()) wake.release();
        Log.i(App.TAG, "fin del aviso");
        super.onDestroy();
    }
}
