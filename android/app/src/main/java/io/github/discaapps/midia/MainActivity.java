package io.github.discaapps.midia;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.view.WindowManager;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final String ALERT = "io.github.discaapps.midia.ALERT";
    private static final int REQ_MIC = 2, REQ_PICK = 3, REQ_SAVE = 4;

    static volatile boolean visible;
    static MainActivity current;

    private WebView web;
    private boolean pageReady;      // la web ya cargó y puede recibir mensajes
    private String pendingAlert = "";
    private SpeechRecognizer recognizer;
    private ValueCallback<Uri[]> fileCallback;
    private String fileToSave;

    static Intent alertIntent(Context c, String key, String stage) {
        return new Intent(c, MainActivity.class).setAction(ALERT).putExtra("key", key).putExtra("stage", stage)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        current = this;
        web = Web.create(this, new Bridge(getApplicationContext(), this, null));
        web.setWebChromeClient(new Chrome());
        setContentView(web);
        // Al volver desde "recientes" Android repite el último aviso, que ya pasó
        boolean old = b != null || (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        String hash = old ? "" : onIntent(getIntent());
        web.loadUrl(App.SITE + hash);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        String hash = onIntent(i);
        if (!hash.isEmpty()) web.evaluateJavascript("location.hash='" + hash + "'", null);
    }

    /** Atiende un aviso o un link de invitación. Devuelve el "#unir=..." si corresponde. */
    private String onIntent(Intent i) {
        if (ALERT.equals(i.getAction()) && i.getStringExtra("key") != null && !i.getStringExtra("key").isEmpty()) {
            showOverLock(true);
            try {
                String json = new JSONObject().put("key", i.getStringExtra("key")).put("stage", i.getStringExtra("stage")).toString();
                synchronized (this) {
                    if (pageReady) event("alert", json); else pendingAlert = json;
                }
            } catch (JSONException e) { Log.e(App.TAG, "aviso", e); }
        } else if (i.getData() != null && "midia".equals(i.getData().getScheme())) {
            String code = i.getData().getLastPathSegment();
            if (code != null && code.matches("[A-Za-z0-9-]{16,19}")) return "#unir=" + code;
        }
        return "";
    }

    /** La web pregunta al arrancar si se abrió por un aviso; desde ahí ya recibe mensajes. */
    synchronized String takePending() {
        pageReady = true;
        String p = pendingAlert;
        pendingAlert = "";
        return p;
    }

    private void showOverLock(boolean on) {
        setShowWhenLocked(on);
        setTurnScreenOn(on);
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    static void endAlert() {
        MainActivity a = current;
        if (a != null) a.runOnUiThread(() -> a.showOverLock(false));
    }

    /** Manda un mensaje a la web. "json" ya tiene que ser JSON válido. */
    private void event(String type, String json) {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.nativeEvent&&nativeEvent('" + type + "'," + json + ")", null); });
    }

    void eval(String js) { runOnUiThread(() -> web.evaluateJavascript(js, r -> Log.i(App.TAG, "eval: " + r))); }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (pageReady) event("resume", "{}");
    }

    @Override protected void onPause() {
        visible = false;
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (recognizer != null) recognizer.destroy();
        if (current == this) current = null;
        WebView w = web;
        web = null;
        w.destroy();
        super.onDestroy();
    }

    /** "Atrás" no cierra la app: la manda al fondo, así vuelve al instante. */
    @Override public void onBackPressed() { moveTaskToBack(true); }

    /* ---------- Escuchar ---------- */
    void listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { listenEnd("unavailable"); return; }
        if (!Perms.hasMic(this)) { requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC); return; }
        if (recognizer != null) recognizer.destroy();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            private void heard(Bundle r) {
                ArrayList<String> t = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (t == null || t.isEmpty() || t.get(0).isEmpty()) return;
                event("heard", "{\"text\":" + JSONObject.quote(t.get(0)) + "}");
            }
            @Override public void onPartialResults(Bundle r) { heard(r); }
            @Override public void onResults(Bundle r) { heard(r); listenEnd(""); }
            @Override public void onError(int e) {
                Log.i(App.TAG, "escuchar: error " + e);
                listenEnd(e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "permission"
                    : e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ? "network" : "");
            }
            @Override public void onReadyForSpeech(Bundle p) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float v) {}
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onEvent(int t, Bundle p) {}
        });
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-AR")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1));
    }

    void stopListening() { if (recognizer != null) recognizer.stopListening(); }

    private void listenEnd(String error) { event("listenEnd", "{\"error\":\"" + error + "\"}"); }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (req != REQ_MIC) return; // los demás se ven al volver a la app
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) listen(); else listenEnd("permission");
    }

    /* ---------- Archivos ---------- */
    void saveFile(String name, String text) {
        fileToSave = text;
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, name), REQ_SAVE);
        } catch (ActivityNotFoundException e) { Log.e(App.TAG, "guardar", e); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_PICK && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCallback = null;
        } else if (req == REQ_SAVE && res == RESULT_OK && data != null && data.getData() != null && fileToSave != null) {
            try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                out.write(fileToSave.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) { Log.e(App.TAG, "guardar", e); }
            fileToSave = null;
        }
    }

    private final class Chrome extends WebChromeClient {
        @Override
        public boolean onJsConfirm(WebView v, String url, String msg, JsResult r) {
            new AlertDialog.Builder(MainActivity.this).setMessage(msg)
                .setPositiveButton("Aceptar", (d, w) -> r.confirm())
                .setNegativeButton("Cancelar", (d, w) -> r.cancel())
                .setOnCancelListener(d -> r.cancel()).show();
            return true;
        }

        @Override
        public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = cb;
            try { startActivityForResult(p.createIntent(), REQ_PICK); }
            catch (ActivityNotFoundException e) { fileCallback = null; return false; }
            return true;
        }
    }
}
