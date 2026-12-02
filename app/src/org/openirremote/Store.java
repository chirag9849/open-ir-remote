package org.openirremote;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** Saves the device list and the settings on the phone. Nothing leaves the phone except the Sinric Pro link. */
final class Store {
    static final String TAG = "OpenIR";

    private Store() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("openir", Context.MODE_PRIVATE);
    }

    static synchronized List<Device> devices(Context c) {
        List<Device> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("devices", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Device.fromJson(a.getJSONObject(i)));
        } catch (Exception e) {
            Log.e(TAG, "could not read devices", e);
        }
        return out;
    }

    static synchronized Device device(Context c, String id) {
        for (Device d : devices(c)) if (d.id.equals(id)) return d;
        return null;
    }

    /** Adds the device, or replaces the saved one with the same id. */
    static synchronized void save(Context c, Device d) {
        List<Device> all = devices(c);
        boolean found = false;
        for (int i = 0; i < all.size(); i++) if (all.get(i).id.equals(d.id)) { all.set(i, d); found = true; }
        if (!found) all.add(d);
        write(c, all);
    }

    static synchronized void delete(Context c, String id) {
        List<Device> all = devices(c);
        all.removeIf(d -> d.id.equals(id));
        write(c, all);
    }

    private static void write(Context c, List<Device> all) {
        try {
            JSONArray a = new JSONArray();
            for (Device d : all) a.put(d.toJson());
            prefs(c).edit().putString("devices", a.toString()).apply();
        } catch (Exception e) {
            Log.e(TAG, "could not save devices", e);
        }
    }

    /** True when the Sinric Pro keys are filled in and at least one device has a Sinric Pro ID. */
    static boolean linkConfigured(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getString("appKey", "").isEmpty() || p.getString("appSecret", "").isEmpty()) return false;
        for (Device d : devices(c)) if (!d.sinricId.isEmpty()) return true;
        return false;
    }
}
