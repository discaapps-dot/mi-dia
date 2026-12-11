package io.github.discaapps.midia;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import org.json.JSONException;
import org.json.JSONObject;

/** Permisos que hacen falta para avisar bien, y cómo pedir cada uno. */
final class Perms {
    private Perms() {}

    static JSONObject status(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        try {
            return new JSONObject()
                .put("notifications", nm.areNotificationsEnabled())
                .put("alarms", Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms())
                .put("fullScreen", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent())
                .put("overlay", Settings.canDrawOverlays(c))
                .put("battery", c.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(c.getPackageName()))
                .put("mic", hasMic(c))
                .put("version", BuildConfig.VERSION_NAME);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static boolean hasMic(Context c) {
        return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    static void ask(Activity a, String what) {
        Uri pkg = Uri.parse("package:" + a.getPackageName());
        Intent i = null;
        switch (what) {
            case "notifications":
                if (Build.VERSION.SDK_INT >= 33 && canAsk(a, Manifest.permission.POST_NOTIFICATIONS)) return;
                i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName());
                break;
            case "mic":
                if (canAsk(a, Manifest.permission.RECORD_AUDIO)) return;
                i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg);
                break;
            case "alarms":
                if (Build.VERSION.SDK_INT >= 31) i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg);
                break;
            case "fullScreen":
                if (Build.VERSION.SDK_INT >= 34) i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg);
                break;
            case "overlay":
                i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg);
                break;
            case "battery":
                i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg);
                break;
            default:
        }
        if (i == null) return;
        try { a.startActivity(i); }
        catch (ActivityNotFoundException e) { a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)); }
    }

    /** Muestra el cartel de Android si todavía se puede; después de dos rechazos solo queda Ajustes. */
    private static boolean canAsk(Activity a, String perm) {
        SharedPreferences p = a.getSharedPreferences("permisos", Context.MODE_PRIVATE);
        if (p.getBoolean(perm, false) && !a.shouldShowRequestPermissionRationale(perm)) return false;
        p.edit().putBoolean(perm, true).apply();
        a.requestPermissions(new String[]{perm}, 1);
        return true;
    }
}
