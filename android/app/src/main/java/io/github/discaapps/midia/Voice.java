package io.github.discaapps.midia;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import java.util.Locale;

/** La voz del celular, en español. */
final class Voice {
    private static TextToSpeech tts;
    private static boolean ready;
    private static Runnable pending;

    private Voice() {}

    static synchronized void say(Context c, String text, float rate, boolean alarm) {
        Runnable job = () -> {
            tts.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(alarm ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            tts.setSpeechRate(rate);
            int r = tts.speak(text, TextToSpeech.QUEUE_FLUSH, new Bundle(), "midia");
            Log.i(App.TAG, "habla (" + r + "): " + text);
        };
        if (ready) { job.run(); return; }
        pending = job;
        if (tts == null) tts = new TextToSpeech(c.getApplicationContext(), Voice::onInit);
    }

    private static synchronized void onInit(int status) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(App.TAG, "sin voz: " + status);
            tts = null;
            return;
        }
        for (String tag : new String[]{"es-AR", "es-US", "es-MX", "es-ES", "es"}) {
            if (tts.isLanguageAvailable(Locale.forLanguageTag(tag)) >= TextToSpeech.LANG_AVAILABLE) {
                tts.setLanguage(Locale.forLanguageTag(tag));
                Log.i(App.TAG, "voz: " + tag);
                break;
            }
        }
        ready = true;
        if (pending != null) pending.run();
        pending = null;
    }

    static synchronized void stop() {
        pending = null;
        if (ready) tts.stop();
    }
}
