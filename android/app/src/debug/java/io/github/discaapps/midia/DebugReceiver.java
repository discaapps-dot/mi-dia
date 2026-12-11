package io.github.discaapps.midia;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Base64;
import java.nio.charset.StandardCharsets;

/** Existe solo en la versión de prueba (src/debug), nunca en la que se instala. */
public class DebugReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String js = new String(Base64.decode(i.getStringExtra("js"), Base64.DEFAULT), StandardCharsets.UTF_8);
        if (MainActivity.current != null) MainActivity.current.eval(js);
    }
}
