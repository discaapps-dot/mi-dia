package io.github.discaapps.midia;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Suena la alarma: arranca el servicio que habla y muestra el aviso. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Log.i(App.TAG, "alarma");
        try {
            c.startForegroundService(new Intent(c, AlertService.class).setAction(AlertService.FIRE));
        } catch (RuntimeException e) {
            // Sin permiso de alarmas exactas, Android puede no dejar arrancar el servicio
            Log.e(App.TAG, "no se pudo avisar", e);
            Store.arm(c);
        }
    }
}
