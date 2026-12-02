package org.openirremote;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** One thing the phone controls (a TV, a projector, a fan): its buttons and its voice-control settings. */
final class Device {
    String id = UUID.randomUUID().toString();
    String name = "";
    /** Sinric Pro device ID, so "Hey Google, turn on ..." reaches this device. Empty = no voice control. */
    String sinricId = "";
    /** Button sent for "turn on". Empty = none. */
    String onButton = "";
    /** Button sent for "turn off". Empty = same as onButton (one power button that toggles). */
    String offButton = "";
    /** How many times each press is sent, and the pause between them. Some devices need 2 or 3. */
    int times = 1;
    int gapMs = 100;
    /** Button name to code text (see Code.parse), in the order they were added. */
    final LinkedHashMap<String, String> buttons = new LinkedHashMap<>();

    /** The button for a voice command: on = true, off = false. Null when none is set. */
    String buttonFor(boolean on) {
        String b = on || offButton.isEmpty() ? onButton : offButton;
        if (b.isEmpty() && buttons.size() == 1) b = buttons.keySet().iterator().next();
        return buttons.containsKey(b) ? b : null;
    }

    /** Picks a sensible power button when none is chosen yet (a button called "Power", "On" or similar). */
    void guessPowerButtons() {
        if (!onButton.isEmpty()) return;
        String on = null, off = null, power = null;
        for (String n : buttons.keySet()) {
            String k = n.toLowerCase(java.util.Locale.ROOT).replace('_', ' ').trim();
            if (power == null && (k.equals("power") || k.startsWith("power ") || k.equals("pwr"))) power = n;
            if (on == null && (k.equals("on") || k.equals("power on"))) on = n;
            if (off == null && (k.equals("off") || k.equals("power off"))) off = n;
        }
        if (on != null) { onButton = on; offButton = off != null ? off : ""; }
        else if (power != null) { onButton = power; offButton = ""; }
    }

    /** Adds a button, renaming it "Name 2", "Name 3" ... if the name is taken. Returns the name used. */
    String addButton(String name, String code) {
        String base = name.trim().isEmpty() ? "Button" : name.trim();
        String n = base;
        for (int i = 2; buttons.containsKey(n); i++) n = base + " " + i;
        buttons.put(n, code);
        return n;
    }

    /** Renames a button in place, keeping its position and the power-button choices. */
    void renameButton(String from, String to, String code) {
        LinkedHashMap<String, String> copy = new LinkedHashMap<>(buttons);
        buttons.clear();
        for (Map.Entry<String, String> e : copy.entrySet()) {
            if (e.getKey().equals(from)) buttons.put(to, code);
            else buttons.put(e.getKey(), e.getValue());
        }
        if (onButton.equals(from)) onButton = to;
        if (offButton.equals(from)) offButton = to;
    }

    void removeButton(String name) {
        buttons.remove(name);
        if (onButton.equals(name)) onButton = "";
        if (offButton.equals(name)) offButton = "";
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id).put("name", name).put("sinricId", sinricId)
                .put("onButton", onButton).put("offButton", offButton)
                .put("times", times).put("gapMs", gapMs);
        JSONArray b = new JSONArray();
        for (Map.Entry<String, String> e : buttons.entrySet())
            b.put(new JSONObject().put("name", e.getKey()).put("code", e.getValue()));
        o.put("buttons", b);
        return o;
    }

    static Device fromJson(JSONObject o) {
        Device d = new Device();
        d.id = o.optString("id", d.id);
        d.name = o.optString("name");
        d.sinricId = o.optString("sinricId");
        d.onButton = o.optString("onButton");
        d.offButton = o.optString("offButton");
        d.times = Math.max(1, Math.min(10, o.optInt("times", 1)));
        d.gapMs = Math.max(0, Math.min(5000, o.optInt("gapMs", 100)));
        JSONArray b = o.optJSONArray("buttons");
        if (b != null) for (int i = 0; i < b.length(); i++) {
            JSONObject x = b.optJSONObject(i);
            if (x != null) d.buttons.put(x.optString("name"), x.optString("code"));
        }
        return d;
    }
}
