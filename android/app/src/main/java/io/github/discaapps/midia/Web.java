package io.github.discaapps.midia;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** Crea el visor que muestra la web de Mi Día (a la vista o en segundo plano). */
final class Web {
    private static final String OFFLINE = "<meta name=viewport content='width=device-width'>"
        + "<body style='font:20px sans-serif;background:#FFF6EA;color:#1F2A33;text-align:center;padding:30vh 24px'>"
        + "<p>Para abrir Mi Día por primera vez hace falta internet.</p>"
        + "<p><a style='color:#1F7A6E;font-weight:bold' href='" + App.SITE + "'>Probar de nuevo</a></p>";

    private Web() {}

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface"})
    static WebView create(Context c, Bridge bridge) {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        WebView web = new WebView(c);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setTextZoom(100);
        web.setBackgroundColor(0xFFFFF6EA);
        web.addJavascriptInterface(bridge, "MiDiaNative");
        web.setWebViewClient(new WebViewClient() {
            // El puente da acceso a la voz y las alarmas: acá adentro solo entra la web de Mi Día
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("https".equals(u.getScheme()) && App.HOST.equals(u.getHost())) return false;
                try { c.startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (ActivityNotFoundException e) { /* nada para abrirlo */ }
                return true;
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) v.loadDataWithBaseURL(null, OFFLINE, "text/html", "utf-8", null);
            }
        });
        return web;
    }
}
