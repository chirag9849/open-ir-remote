package org.openirremote;

import java.util.Locale;

/**
 * Picks a device's power buttons from its button names, for example "Power", "On_off", "Power_on" and
 * "Power_off". Plain Java (no Android classes), so it can be tested on any computer.
 */
public final class PowerNames {
    private PowerNames() {}

    /**
     * Returns {on, off}. "on" is the button for "turn on" (a separate On button, else one power button
     * that toggles), or null when no name fits. "off" is a separate Off button, or null. A button that only
     * switches off is never returned as "on".
     */
    public static String[] guess(Iterable<String> names) {
        String on = null, off = null, power = null;
        for (String n : names) {
            String k = n.toLowerCase(Locale.ROOT).replaceAll("[\\s_/-]+", " ").trim();
            String words = " " + k + " ";
            boolean saysOff = words.contains(" off "), saysOn = words.contains(" on ");
            if (on == null && (k.equals("on") || k.equals("power on"))) on = n;
            if (off == null && (k.equals("off") || k.equals("power off"))) off = n;
            boolean toggle = k.equals("power") || k.startsWith("power ") || k.equals("pwr") || k.equals("standby")
                    || k.equals("on off") || k.equals("onoff");
            if (power == null && toggle && !(saysOff && !saysOn)) power = n;
        }
        if (on != null) return new String[]{on, off};
        return new String[]{power, null};
    }
}
