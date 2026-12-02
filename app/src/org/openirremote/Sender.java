package org.openirremote;

import android.content.Context;
import android.hardware.ConsumerIrManager;
import android.util.Log;

import java.util.ArrayList;

/** Sends codes through the phone's IR blaster. One send at a time, so signals never overlap. */
final class Sender {
    private static final Object LOCK = new Object();
    private static boolean toggle;

    private Sender() {}

    static boolean hasBlaster(Context c) {
        ConsumerIrManager ir = (ConsumerIrManager) c.getSystemService(Context.CONSUMER_IR_SERVICE);
        return ir != null && ir.hasIrEmitter();
    }

    /** Sends one button of a device, repeated as the device's settings say. Blocks until done. */
    static void send(Context c, Device d, String button) {
        String text = d.buttons.get(button);
        if (text == null) throw new IllegalArgumentException("No button called " + button);
        send(c, Code.parse(text), d.times, d.gapMs);
    }

    /**
     * Sends a code "times" times with "gapMs" between them. Short gaps go out as one transmission,
     * which keeps the timing exact; long gaps are separate transmissions with a pause.
     */
    static void send(Context c, Code code, int times, int gapMs) {
        ConsumerIrManager ir = (ConsumerIrManager) c.getSystemService(Context.CONSUMER_IR_SERVICE);
        if (ir == null || !ir.hasIrEmitter()) throw new IllegalStateException("This phone has no IR blaster");
        synchronized (LOCK) {
            toggle = !toggle; // RC5/RC6 devices use this to tell a new press from a held button
            int[] one = code.pattern(toggle);
            int n = Math.max(1, times);
            boolean together = gapMs <= 300;
            ArrayList<Integer> p = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (!together && i > 0) {
                    transmit(ir, code.carrier(), p);
                    p.clear();
                    sleep(gapMs);
                }
                if (together && i > 0) {
                    if (duration(p) + Math.max(20, gapMs) * 1000L + duration(one) > 1900000L) {
                        transmit(ir, code.carrier(), p); // stay under the 2-second limit of many phones
                        p.clear();
                        sleep(Math.max(20, gapMs));
                    } else {
                        p.add(Math.max(20, gapMs) * 1000);
                    }
                }
                for (int x : one) p.add(x);
            }
            transmit(ir, code.carrier(), p);
            Log.i(Store.TAG, "sent " + code + " x" + n);
        }
    }

    private static long duration(ArrayList<Integer> p) {
        long s = 0;
        for (int x : p) s += x;
        return s;
    }

    private static long duration(int[] p) {
        long s = 0;
        for (int x : p) s += x;
        return s;
    }

    private static void transmit(ConsumerIrManager ir, int freq, ArrayList<Integer> p) {
        if (p.isEmpty()) return;
        int[] a = new int[p.size()];
        for (int i = 0; i < a.length; i++) a[i] = p.get(i);
        ir.transmit(freq, a);
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }
}
