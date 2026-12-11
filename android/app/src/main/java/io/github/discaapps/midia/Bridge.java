package io.github.discaapps.midia;

import android.content.Context;
import android.webkit.JavascriptInterface;

/** Lo que la web puede pedirle al celular (window.MiDiaNative). Ver native.js. */
final class Bridge {
    private final Context ctx;
    private final MainActivity activity; // null cuando corre en segundo plano
    private final Runnable onDone;

    Bridge(Context ctx, MainActivity activity, Runnable onDone) {
        this.ctx = ctx;
        this.activity = activity;
        this.onDone = onDone;
    }

    @JavascriptInterface public boolean isBackground() { return activity == null; }
    @JavascriptInterface public void backgroundDone() { if (onDone != null) onDone.run(); }
    @JavascriptInterface public void schedule(String json) { Store.schedule(ctx, json); }
    @JavascriptInterface public void testAlert(String text) { Store.addTest(ctx, text); }

    @JavascriptInterface public void speak(String text, float rate) { if (activity != null) Voice.say(ctx, text, rate, false); }
    @JavascriptInterface public void stopSpeaking() { Voice.stop(); }

    @JavascriptInterface public String pendingAlert() { return activity == null ? "" : activity.takePending(); }
    @JavascriptInterface public void ack() { AlertService.ack(ctx); MainActivity.endAlert(); }

    @JavascriptInterface public void listen() { if (activity != null) activity.runOnUiThread(activity::listen); }
    @JavascriptInterface public void stopListening() { if (activity != null) activity.runOnUiThread(activity::stopListening); }

    @JavascriptInterface public String status() { return Perms.status(ctx).toString(); }
    @JavascriptInterface public void askPermission(String what) { if (activity != null) activity.runOnUiThread(() -> Perms.ask(activity, what)); }
    @JavascriptInterface public void saveFile(String name, String text) { if (activity != null) activity.runOnUiThread(() -> activity.saveFile(name, text)); }
}
