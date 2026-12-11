package io.github.discaapps.midia;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.WebView;

/**
 * Más o menos cada una hora abre la web sin mostrarla, para traer los cambios que
 * los padres hicieron en otro dispositivo y rehacer las alarmas.
 */
public class SyncJob extends JobService {
    private static final int ID = 1;
    private static final long EVERY = 60 * 60_000L, MAX = 60_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView web;

    static void ensure(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(ID) != null) return;
        js.schedule(new JobInfo.Builder(ID, new ComponentName(c, SyncJob.class))
            .setPeriodic(EVERY)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build());
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        if (MainActivity.visible) return false; // con la app abierta ya se sincroniza sola
        Log.i(App.TAG, "revisando cambios");
        Runnable finish = () -> {
            if (web == null) return;
            Log.i(App.TAG, "revisión terminada");
            close();
            jobFinished(p, false);
        };
        web = Web.create(getApplicationContext(), new Bridge(getApplicationContext(), null, () -> handler.post(finish)));
        web.loadUrl(App.SITE);
        handler.postDelayed(finish, MAX);
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        close();
        return true;
    }

    private void close() {
        handler.removeCallbacksAndMessages(null);
        if (web != null) { web.destroy(); web = null; }
    }
}
