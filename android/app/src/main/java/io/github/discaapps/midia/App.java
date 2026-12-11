package io.github.discaapps.midia;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;

public class App extends Application {
    static final String TAG = "MiDia";
    static final String SITE = "https://discaapps-dot.github.io/mi-dia/";
    static final String HOST = "discaapps-dot.github.io";
    static final String CHANNEL = "avisos", QUIET = "en-pantalla";

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Avisos", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Avisos de alistarse, salir y rutinas");
        ch.setSound(null, null); // el sonido y la voz los pone AlertService, con volumen de alarma
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 500, 250, 500});
        ch.setLockscreenVisibility(android.app.Notification.VISIBILITY_PUBLIC);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        // Para cuando el aviso ya se ve en pantalla: la notificación queda chiquita y no tapa el pictograma
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(QUIET, "Aviso en pantalla", NotificationManager.IMPORTANCE_LOW));
        Store.arm(this);
        SyncJob.ensure(this);
    }
}
