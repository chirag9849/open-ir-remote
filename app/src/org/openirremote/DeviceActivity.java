package org.openirremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One device: its buttons, which button is power, and its voice-control ID. */
public class DeviceActivity extends Activity {
    private static final int PICK_IR_FILE = 1;
    private static final int SAVE_IR_FILE = 2;
    private static final String NONE = "(none)";
    private static final String SAME = "(same as On: one power button)";

    private Device d;
    private EditText name, sinricId, times, gap;
    private Spinner onPick, offPick;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = Store.device(this, getIntent().getStringExtra("device"));
        if (d == null) { finish(); return; }
        build();
        String report = getIntent().getStringExtra("report");
        if (b == null && report != null)
            new AlertDialog.Builder(this).setTitle("Imported").setMessage(report).setPositiveButton("OK", null).show();
    }

    private void build() {
        setTitle(d.name);
        LinearLayout l = Ui.page(this);

        Ui.heading(this, l, "Buttons");
        if (d.buttons.isEmpty()) Ui.text(this, l, "No buttons yet. Add them from a .ir code file, or type a code.");
        Ui.text(this, l, "Tap a button to send it. Hold it to edit or delete it.");
        LinearLayout row = null;
        int i = 0;
        for (String bn : d.buttons.keySet()) {
            if (i++ % 3 == 0) row = Ui.row(this, l);
            Button btn = Ui.rowButton(this, row, bn, v -> test(bn));
            btn.setOnLongClickListener(v -> { editButton(bn); return true; });
        }
        if (row != null) while (i++ % 3 != 0) Ui.rowButton(this, row, "", null).setVisibility(android.view.View.INVISIBLE);
        LinearLayout add = Ui.row(this, l);
        Ui.rowButton(this, add, "Type a code", v -> editButton(null));
        Ui.rowButton(this, add, "Add from .ir file", v -> pick());

        Ui.heading(this, l, "Device");
        name = Ui.field(this, l, "Name", d.name, false);

        Ui.text(this, l, "Power button (used by the home screen and by voice control)");
        List<String> names = new ArrayList<>(d.buttons.keySet());
        List<String> onChoices = new ArrayList<>();
        onChoices.add(NONE);
        onChoices.addAll(names);
        onPick = spinner(l, onChoices, d.onButton.isEmpty() ? NONE : d.onButton);
        Ui.text(this, l, "Off button");
        List<String> offChoices = new ArrayList<>();
        offChoices.add(SAME);
        offChoices.addAll(names);
        offPick = spinner(l, offChoices, d.offButton.isEmpty() ? SAME : d.offButton);

        times = Ui.numberField(this, l, "Send each press this many times (1 to 10; try 2 or 3 if the device misses it)", d.times);
        gap = Ui.numberField(this, l, "Pause between repeats, in milliseconds (0 to 5000)", d.gapMs);

        Ui.heading(this, l, "Voice control");
        sinricId = Ui.field(this, l, "Sinric Pro device ID (leave empty for no voice control)", d.sinricId, false);
        sinricId.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);

        Ui.button(this, l, "Save", v -> { save(); Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show(); finish(); });

        Ui.heading(this, l, "More");
        Ui.button(this, l, "Add a power shortcut to the home screen", v -> { save(); pinShortcut(); });
        Ui.button(this, l, "Share these buttons as a .ir file", v -> { save(); export(); });
        Ui.button(this, l, "Delete this device", v -> new AlertDialog.Builder(this)
                .setMessage("Delete " + d.name + " and all its buttons?")
                .setPositiveButton("Delete", (x, y) -> { deleteDevice(); finish(); })
                .setNegativeButton("Cancel", null)
                .show());
    }

    /** Deletes the device, greys out its home-screen shortcut, and drops its voice-control ID from the link. */
    private void deleteDevice() {
        Store.delete(this, d.id);
        try {
            ShortcutManager sm = getSystemService(ShortcutManager.class);
            if (sm != null) sm.disableShortcuts(Collections.singletonList("power-" + d.id), d.name + " was deleted");
        } catch (Exception ignored) {}
        if (!d.sinricId.isEmpty()) LinkService.restartIfOn(this);
    }

    private Spinner spinner(LinearLayout l, List<String> items, String selected) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        int idx = items.indexOf(selected);
        s.setSelection(Math.max(0, idx));
        l.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return s;
    }

    /** Copies the form into the device and saves it. */
    private void save() {
        if (name == null) return;
        String n = name.getText().toString().trim();
        String oldName = d.name;
        d.name = n.isEmpty() ? "Device" : n;
        String oldSinric = d.sinricId;
        d.sinricId = sinricId.getText().toString().trim();
        String on = (String) onPick.getSelectedItem();
        String off = (String) offPick.getSelectedItem();
        d.onButton = on == null || on.equals(NONE) ? "" : on;
        d.offButton = off == null || off.equals(SAME) ? "" : off;
        d.times = Ui.number(times, 1, 10, 1);
        d.gapMs = Ui.number(gap, 0, 5000, 100);
        Store.save(this, d);
        if (!d.name.equals(oldName)) renamed();
        // The voice link sends its list of device IDs when it connects, so reconnect after a change.
        if (!d.sinricId.equals(oldSinric == null ? "" : oldSinric)) {
            for (Device o : Store.devices(this))
                if (!o.id.equals(d.id) && !d.sinricId.isEmpty() && o.sinricId.equals(d.sinricId))
                    Toast.makeText(this, o.name + " already uses this Sinric Pro device ID. Voice commands reach only one "
                            + "device per ID, so give each device its own.", Toast.LENGTH_LONG).show();
            LinkService.restartIfOn(this);
        }
    }

    /**
     * Changes the buttons. The form is read into the device first, so the change (and the power-button
     * guess after it) is not overwritten by the old menu choices; then the screen is redrawn.
     */
    private void changeButtons(Runnable change) {
        save();
        change.run();
        d.guessPowerButtons();
        Store.save(this, d);
        build();
    }

    private void test(String button) {
        int t = Ui.number(times, 1, 10, d.times), g = Ui.number(gap, 0, 5000, d.gapMs);
        String code = d.buttons.get(button);
        new Thread(() -> {
            try { Sender.send(this, Code.parse(code), t, g); }
            catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, button + ": " + e.getMessage(), Toast.LENGTH_LONG).show()); }
        }).start();
    }

    /** Add (old == null) or edit a button: a name and a code, with a Test button that does not close the dialog. */
    private void editButton(String old) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        l.setPadding(pad, pad / 2, pad, 0);
        EditText bn = Ui.field(this, l, "Button name", old == null ? "" : old, false);
        bn.setHint("For example: Power");
        Ui.text(this, l, "Code: \"NEC 0x04 0x08\", RAW timings, Pronto hex, or a pasted Flipper block");
        EditText code = new EditText(this);
        code.setMinLines(3);
        code.setText(old == null ? "" : d.buttons.get(old));
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        l.addView(code, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder ab = new AlertDialog.Builder(this)
                .setTitle(old == null ? "Add a button" : "Edit " + old)
                .setView(l)
                .setPositiveButton("Save", null)
                .setNeutralButton("Test", null);
        if (old != null) ab.setNegativeButton("Delete", (x, y) -> changeButtons(() -> d.removeButton(old)));
        else ab.setNegativeButton("Cancel", null);
        AlertDialog dlg = ab.create();
        dlg.setOnShowListener(x -> {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                Code c = parseOrWarn(code.getText().toString());
                if (c == null) return;
                int t = Ui.number(times, 1, 10, d.times), g = Ui.number(gap, 0, 5000, d.gapMs);
                new Thread(() -> {
                    try { Sender.send(this, c, t, g); }
                    catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show()); }
                }).start();
            });
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                Code c = parseOrWarn(code.getText().toString());
                if (c == null) return;
                String n = bn.getText().toString().trim();
                if (n.isEmpty()) { Toast.makeText(this, "Give the button a name", Toast.LENGTH_SHORT).show(); return; }
                if (old != null && !n.equals(old) && d.buttons.containsKey(n)) { Toast.makeText(this, "There is already a button called " + n, Toast.LENGTH_SHORT).show(); return; }
                dlg.dismiss();
                changeButtons(() -> {
                    if (old == null) d.addButton(n, c.toText());
                    else d.renameButton(old, n, c.toText());
                });
            });
        });
        dlg.show();
    }

    private Code parseOrWarn(String text) {
        try { return Code.parse(text); }
        catch (RuntimeException e) {
            new AlertDialog.Builder(this).setTitle("Cannot read this code").setMessage(e.getMessage()).setPositiveButton("OK", null).show();
            return null;
        }
    }

    private void pick() {
        save();
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try { startActivityForResult(i, PICK_IR_FILE); }
        catch (Exception e) { Toast.makeText(this, "No file picker on this phone", Toast.LENGTH_LONG).show(); }
    }

    private void export() {
        if (d.buttons.isEmpty()) { Toast.makeText(this, "No buttons to share yet", Toast.LENGTH_SHORT).show(); return; }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream")
                .putExtra(Intent.EXTRA_TITLE, d.name.replaceAll("[^\\p{L}\\p{M}\\p{N}._-]+", "_") + ".ir"); // keeps letters in any language
        try { startActivityForResult(i, SAVE_IR_FILE); }
        catch (Exception e) { Toast.makeText(this, "No file picker on this phone", Toast.LENGTH_LONG).show(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == PICK_IR_FILE) {
            String report = Files.importInto(this, data.getData(), d);
            d.guessPowerButtons();
            Store.save(this, d);
            build();
            new AlertDialog.Builder(this).setMessage(report).setPositiveButton("OK", null).show();
        } else if (req == SAVE_IR_FILE) {
            try {
                Files.writeText(this, data.getData(), FlipperFile.write(d.buttons));
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    /** After a rename: the title bar and a pinned home-screen shortcut show the new name. */
    private void renamed() {
        setTitle(d.name);
        try {
            ShortcutManager sm = getSystemService(ShortcutManager.class);
            // Updates the shortcut only if it is pinned; does nothing otherwise.
            if (sm != null) sm.updateShortcuts(Collections.singletonList(
                    new ShortcutInfo.Builder(this, "power-" + d.id).setShortLabel(d.name).build()));
        } catch (Exception ignored) {}
    }

    private void pinShortcut() {
        if (d.buttonFor(true) == null) { Toast.makeText(this, "Choose a power button first", Toast.LENGTH_LONG).show(); return; }
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            Toast.makeText(this, "Your home screen does not support shortcuts", Toast.LENGTH_LONG).show();
            return;
        }
        Intent fire = new Intent(this, FireActivity.class).setAction(LinkService.ACTION_FIRE)
                .putExtra("device", d.id).putExtra("on", true);
        ShortcutInfo si = new ShortcutInfo.Builder(this, "power-" + d.id)
                .setShortLabel(d.name)
                .setIcon(Icon.createWithResource(this, android.R.drawable.ic_lock_power_off))
                .setIntent(fire)
                .build();
        sm.requestPinShortcut(si, null);
    }

    @Override
    protected void onPause() {
        if (d != null && Store.device(this, d.id) != null) save();
        super.onPause();
    }
}
