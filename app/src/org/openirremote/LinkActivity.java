package org.openirremote;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Voice control settings: the Sinric Pro keys and the switch that keeps the link running. */
public class LinkActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView statusView;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Voice control");
        LinearLayout l = Ui.page(this);
        Ui.text(this, l, "This links the app to Google Home through Sinric Pro, a free smart-home service "
                + "(3 devices free). The full steps, with help if it stops working, are in the Google Home guide (button at the bottom).\n\n"
                + "1. Make a free account at sinric.pro.\n"
                + "2. In the Sinric Pro portal, add a device of type Switch for each thing you want to control, and copy its device ID into that device's page in this app.\n"
                + "3. Copy your App Key and App Secret from the portal into the boxes below.\n"
                + "4. Switch on \"Stay connected\".\n"
                + "5. In the Google Home app: Add, Set up device, Works with Google Home, search for Sinric Pro, and sign in.");
        statusView = Ui.text(this, l, "");

        EditText key = Ui.field(this, l, "Sinric Pro App Key", Store.prefs(this).getString("appKey", ""), false);
        EditText secret = Ui.field(this, l, "Sinric Pro App Secret", Store.prefs(this).getString("appSecret", ""), true);
        Ui.button(this, l, "Save keys", v -> {
            Store.prefs(this).edit()
                    .putString("appKey", key.getText().toString().trim())
                    .putString("appSecret", secret.getText().toString().trim())
                    .apply();
            LinkService.restartIfOn(this);
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        });

        Switch link = new Switch(this);
        link.setText("Stay connected, so voice commands work any time");
        link.setChecked(Store.prefs(this).getBoolean("link", false));
        link.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        link.setOnCheckedChangeListener((v, on) -> {
            Store.prefs(this).edit().putBoolean("link", on).apply();
            if (on) {
                askNotificationPermission();
                LinkService.start(this);
            } else {
                stopService(new Intent(this, LinkService.class));
                LinkService.status = "Off";
            }
        });
        l.addView(link);

        Ui.text(this, l, "Some phones stop background apps to save battery. If voice commands stop working after a while, "
                + "allow this app to run in the background:");
        Ui.button(this, l, "Open battery settings", v -> {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Exception e) { Toast.makeText(this, "Open Settings, Apps, Open IR Remote, Battery", Toast.LENGTH_LONG).show(); }
        });
        Ui.button(this, l, "Open the Google Home guide", v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(MainActivity.VOICE_GUIDE_URL))); }
            catch (Exception e) { Toast.makeText(this, MainActivity.VOICE_GUIDE_URL, Toast.LENGTH_LONG).show(); }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        tick();
    }

    @Override
    protected void onPause() {
        h.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    private void tick() {
        int withId = 0, total = 0;
        for (Device d : Store.devices(this)) { total++; if (!d.sinricId.isEmpty()) withId++; }
        statusView.setText("Status: " + (Store.prefs(this).getBoolean("link", false) ? LinkService.status : "Off")
                + "\nDevices with a Sinric Pro ID: " + withId + " of " + total);
        h.postDelayed(this::tick, 1000);
    }
}
