package io.github.discaapps.midia;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Store.arm(c);
        SyncJob.ensure(c);
    }
}
