package org.openirremote.emutest;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;

/** Puts the text from the "b64" extra (base64, UTF-8) on the clipboard, then closes. */
public class Clip extends Activity {
    private boolean done;

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Android 10 and newer only let the app in front with focus change the clipboard.
        if (!hasFocus || done) return;
        done = true;
        String b64 = getIntent().getStringExtra("b64");
        String text = b64 == null ? "" : new String(Base64.decode(b64, Base64.DEFAULT), StandardCharsets.UTF_8);
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("emutest", text));
        Log.i("EmuHelper", "clip set: " + text.length() + " chars");
        finish();
    }
}
