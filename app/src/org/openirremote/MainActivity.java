package org.openirremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Home screen: the device list, a power button for each, and the way into the settings. */
public class MainActivity extends Activity {
    static final String REPO_URL = "https://github.com/chirag9849/open-ir-remote";
    static final String GUIDE_URL = REPO_URL + "/blob/main/docs/SETUP.md";
    static final String VOICE_GUIDE_URL = REPO_URL + "/blob/main/docs/GOOGLE_HOME.md";
    private static final int PICK_IR_FILE = 1;

    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView statusView;

    @Override
    protected void onResume() {
        super.onResume();
        build();
        if (Store.prefs(this).getBoolean("link", false)) LinkService.start(this);
        tick();
    }

    @Override
    protected void onPause() {
        h.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private void build() {
        LinearLayout l = Ui.page(this);
        TextView title = Ui.text(this, l, "Open IR Remote");
        title.setTextSize(24);

        if (!Sender.hasBlaster(this)) {
            Ui.text(this, l, "This phone has no IR blaster, so it cannot send signals. "
                    + "Phones with one include many Xiaomi, Redmi, Poco and some OnePlus models.");
        }
        statusView = Ui.text(this, l, "");

        Ui.heading(this, l, "Devices");
        List<Device> devices = Store.devices(this);
        if (devices.isEmpty()) {
            Ui.text(this, l, "No devices yet. Tap \"Add a device\", then add its buttons from a code file or by typing a code.");
        }
        for (Device d : devices) {
            LinearLayout row = Ui.row(this, l);
            Ui.rowButton(this, row, d.name, v -> openDevice(d.id)).setTextSize(16);
            String on = d.buttonFor(true), off = d.buttonFor(false);
            if (on != null && off != null && !on.equals(off)) {
                Ui.rowButton(this, row, "On", v -> LinkService.fire(this, d.id, true));
                Ui.rowButton(this, row, "Off", v -> LinkService.fire(this, d.id, false));
            } else if (on != null) {
                Ui.rowButton(this, row, "Power", v -> LinkService.fire(this, d.id, true));
            }
        }

        Ui.button(this, l, "Add a device", v -> addDevice());
        Ui.button(this, l, "Add a device from a .ir code file", v -> pickFile());

        Ui.heading(this, l, "Voice control");
        Ui.text(this, l, "Link to Google Home through Sinric Pro (free for 3 devices), then say "
                + "\"Hey Google, turn on the TV\".");
        Ui.button(this, l, "Set up voice control", v -> startActivity(new Intent(this, LinkActivity.class)));

        Ui.heading(this, l, "Help");
        Ui.button(this, l, "Open the setup guide", v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GUIDE_URL))); }
            catch (Exception e) { Toast.makeText(this, GUIDE_URL, Toast.LENGTH_LONG).show(); }
        });
    }

    private void openDevice(String id) {
        startActivity(new Intent(this, DeviceActivity.class).putExtra("device", id));
    }

    private void addDevice() {
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("For example: Living room TV");
        new AlertDialog.Builder(this)
                .setTitle("Name the device")
                .setView(name)
                .setPositiveButton("Add", (x, y) -> {
                    Device d = new Device();
                    d.name = name.getText().toString().trim().isEmpty() ? "New device" : name.getText().toString().trim();
                    Store.save(this, d);
                    openDevice(d.id);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { startActivityForResult(i, PICK_IR_FILE); }
        catch (Exception e) { Toast.makeText(this, "No file picker on this phone", Toast.LENGTH_LONG).show(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_IR_FILE || res != RESULT_OK || data == null || data.getData() == null) return;
        Device d = new Device();
        String file = Files.displayName(this, data.getData());
        d.name = file.replaceAll("(?i)\\.ir$", "").replace('_', ' ').trim();
        if (d.name.isEmpty()) d.name = "New device";
        String report = Files.importInto(this, data.getData(), d);
        if (d.buttons.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Nothing added").setMessage(report).setPositiveButton("OK", null).show();
            return;
        }
        d.guessPowerButtons();
        Store.save(this, d);
        startActivity(new Intent(this, DeviceActivity.class).putExtra("device", d.id).putExtra("report", report));
    }

    private void tick() {
        if (statusView == null) return;
        boolean link = Store.prefs(this).getBoolean("link", false);
        statusView.setText("Voice control: " + (link ? LinkService.status : "off")
                + "\nLast command: " + LinkService.lastCommand);
        h.postDelayed(this::tick, 1000);
    }
}
