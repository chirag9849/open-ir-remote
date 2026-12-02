import org.openirremote.Code;
import org.openirremote.FlipperFile;
import org.openirremote.PowerNames;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks the IR encoders and parsers against well-known real codes. Plain Java, no Android.
 * Run with tools/run_tests.sh (or see that script for the two commands).
 */
public class CodeTest {
    static int passed = 0, failed = 0;

    public static void main(String[] a) {
        test("NEC: LG TV power (0x04, 0x08) sends 0x20DF10EF", () -> {
            int[] p = Code.parse("NEC 0x04 0x08").pattern(false);
            eq(67, p.length, "length");
            eq(9000, p[0], "header mark");
            eq(4500, p[1], "header space");
            eq("00100000110111110001000011101111", pulseBits(p, 2, 32, 1000), "bits");
        });
        test("Samsung32: Samsung TV power (0x07, 0x02) sends 0xE0E040BF", () -> {
            int[] p = Code.parse("Samsung32 0x07 0x02").pattern(false);
            eq(4500, p[0], "header mark");
            eq(4500, p[1], "header space");
            eq(bin(0xE0E040BFL, 32), pulseBits(p, 2, 32, 1000), "bits");
        });
        test("NECext: Flipper bytes EE 87 00 00 mean address 0x87EE, sent low byte first", () -> {
            Code c = Code.parse("type: parsed\nprotocol: NECext\naddress: EE 87 00 00\ncommand: 5D A0 00 00");
            eq(0x87EEL, c.address, "address");
            eq(0xA05DL, c.command, "command");
            int[] p = c.pattern(false);
            eq(bin(0xEE, 8) + bin(0x87, 8) + bin(0x5D, 8) + bin(0xA0, 8), reverseBytes(pulseBits(p, 2, 32, 1000)), "bits");
        });
        test("SIRC: Sony TV power (cmd 0x15, addr 0x01) sends 0xA90, 3 frames 45 ms apart", () -> {
            int[] p = Code.parse("SIRC 0x01 0x15").pattern(false);
            eq(40000, Code.parse("SIRC 1 21").carrier(), "carrier");
            eq(2400, p[0], "header");
            eq("101010010000", sonyBits(p, 0, 12), "frame 1 bits");
            int f2 = 2 + 12 * 2; // header + 12 bit marks/spaces in frame 1
            int start2 = 0;
            for (int i = 0; i < f2; i++) start2 += p[i];
            eq(45000, start2, "frame 2 starts 45 ms after frame 1");
            eq("101010010000", sonyBits(p, f2, 12), "frame 2 bits");
            eq(3 * 26 - 1, p.length, "3 frames, ends on a mark");
        });
        test("SIRC20 accepts a 13-bit address", () -> {
            int[] p = Code.parse("SIRC20 0x1A5A 0x15").pattern(false);
            eq(bin(0x15, 7, true) + bin(0x1A5A, 13, true), sonyBits(p, 0, 20), "bits");
        });
        test("RC5: address 0, command 12 (TV power) Manchester-decodes back", () -> {
            Code c = Code.parse("RC5 0 12");
            eq(36000, c.carrier(), "carrier");
            eq("11" + "0" + "00000" + "001100", manchester(c.pattern(false), 889, 14, true, 0), "bits, toggle 0");
            eq("11" + "1" + "00000" + "001100", manchester(c.pattern(true), 889, 14, true, 0), "bits, toggle 1");
        });
        test("RC5X: command bit 6 goes into the second start bit, inverted", () -> {
            eq("10" + "0" + "00101" + "000001", manchester(Code.parse("RC5X 5 65").pattern(false), 889, 14, true, 0), "bits");
        });
        test("RC6 mode 0: leader then start, mode, toggle, address, command decode back", () -> {
            int[] p = Code.parse("RC6 0x00 0x0C").pattern(false);
            eq(6 * 444, p[0], "leader mark");
            List<Integer> u = units(p, 444);
            // after leader (6 mark + 2 space units): start bit, 3 mode bits, toggle (2+2), 16 data bits
            StringBuilder b = new StringBuilder();
            int i = 8;
            for (int k = 0; k < 4; k++) { b.append(u.get(i) == 1 ? '1' : '0'); i += 2; }
            b.append(u.get(i) == 1 ? '1' : '0'); i += 4; // toggle
            for (int k = 0; k < 16; k++) { b.append(i < u.size() && u.get(i) == 1 ? '1' : '0'); i += 2; }
            eq("1000" + "0" + bin(0x00, 8) + bin(0x0C, 8), b.toString(), "bits");
        });
        test("RAW text keeps the timings and drops a trailing space", () -> {
            Code c = Code.parse("RAW 38000 9000 4500 560 560");
            eq("RAW 38000 9000 4500 560", c.toText(), "text");
            eq(38000, c.carrier(), "carrier");
        });
        test("Pronto hex converts to timings at the right carrier", () -> {
            Code c = Code.parse("0000 006D 0002 0000 0156 00AB 0015 0040");
            eq(38029, c.carrier(), "carrier");
            int[] p = c.pattern(false);
            eq(3, p.length, "ends on a mark");
            near(9000, p[0], 15, "mark");
            near(4500, p[1], 10, "space");
            near(552, p[2], 5, "bit mark");
        });
        test("Text forms round-trip through toText()", () -> {
            for (String s : new String[]{"NEC 0x04 0x08", "NECext 0x87EE 0xA05D", "SIRC 0x01 0x15", "RC6 0x00 0x0C", "RAW 38000 900 450 560"})
                eq(s, Code.parse(s).toText(), s);
            eq("NEC 0x04 0x08", Code.parse("nec 4 8").toText(), "decimal, any case");
            eq("NEC 0x04 0x08", Code.parse("NEC 04h 08h").toText(), "h suffix");
        });
        test("Bad input gives a plain message, never a crash", () -> {
            for (String s : new String[]{"", "hello", "NEC 0x100 0x01", "NEC 1", "RAW 38000", "Kaseikyo 1 2",
                    "0000 006D 0005 0000 0156", "type: parsed\nprotocol: RCA\naddress: 01 00 00 00\ncommand: 01 00 00 00"}) {
                try { Code.parse(s); throw new AssertionError("accepted: " + s); }
                catch (IllegalArgumentException e) { if (e.getMessage() == null || e.getMessage().isEmpty()) throw new AssertionError("no message for: " + s); }
            }
        });
        test("An unknown protocol name lists the supported ones", () -> {
            try { Code.parse("Samsung 0x07 0x02"); throw new AssertionError("accepted"); }
            catch (IllegalArgumentException e) {
                if (!e.getMessage().contains("Samsung32") || !e.getMessage().contains("SIRC"))
                    throw new AssertionError("message lacks the list: " + e.getMessage());
            }
        });
        test("Flipper file: reads parsed and raw buttons, reports unsupported ones", () -> {
            String f = "Filetype: IR signals file\nVersion: 1\n# Comment\n#\nname: Power\ntype: parsed\nprotocol: NEC\n"
                    + "address: 04 00 00 00\ncommand: 08 00 00 00\n#\nname: Vol_up\ntype: raw\nfrequency: 38000\n"
                    + "duty_cycle: 0.330000\ndata: 9000 4500 560 1690 560\n#\nname: Odd\ntype: parsed\nprotocol: Kaseikyo\n"
                    + "address: 41 54 32 00\ncommand: 05 00 00 00\n";
            List<FlipperFile.Entry> e = FlipperFile.read(f);
            eq(3, e.size(), "entries");
            eq("Power", e.get(0).name, "name 1");
            eq("NEC 0x04 0x08", e.get(0).code.toText(), "code 1");
            eq("RAW 38000 9000 4500 560 1690 560", e.get(1).code.toText(), "code 2");
            eq(null, e.get(2).code, "code 3 unsupported");
            if (!e.get(2).error.contains("Kaseikyo")) throw new AssertionError("error should name the protocol: " + e.get(2).error);
        });
        test("Flipper file: what the app writes, it reads back the same", () -> {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("Power", "NECext 0x87EE 0xA05D");
            m.put("Input", "RAW 38000 9000 4500 560");
            m.put("Mute", "RC5 0x00 0x0D");
            List<FlipperFile.Entry> e = FlipperFile.read(FlipperFile.write(m));
            eq(3, e.size(), "entries");
            int i = 0;
            for (Map.Entry<String, String> x : m.entrySet()) {
                eq(x.getKey(), e.get(i).name, "name");
                eq(x.getValue(), e.get(i).code.toText(), "code");
                i++;
            }
        });
        test("Every protocol produces a valid pattern (positive, odd length, under 2 s)", () -> {
            for (String p : Code.PROTOCOLS) {
                for (boolean t : new boolean[]{false, true}) {
                    int[] x = Code.parse(p + " 1 1").pattern(t);
                    if (x.length % 2 == 0) throw new AssertionError(p + ": even length");
                    long sum = 0;
                    for (int v : x) { if (v <= 0) throw new AssertionError(p + ": non-positive time"); sum += v; }
                    if (sum > 2000000) throw new AssertionError(p + ": too long");
                }
            }
        });
        test("Odd typed input gives a plain message, never a crash (the dialog only catches IllegalArgumentException)", () -> {
            for (String s : new String[]{",", ",,", " , ", ",\n,", "\u00a0,", ":", "name: Power"}) {
                try { Code.parse(s); throw new AssertionError("accepted: " + s); }
                catch (IllegalArgumentException e) { if (e.getMessage() == null || e.getMessage().isEmpty()) throw new AssertionError("no message for: " + s); }
            }
        });
        test("Codes pasted from web pages: no-break spaces, a leading comma, a colon after the protocol", () -> {
            eq("NEC 0x04 0x08", Code.parse("NEC\u00a00x04\u00a00x08").toText(), "no-break spaces");
            eq("NEC 0x04 0x08", Code.parse(", NEC 0x04 0x08").toText(), "leading comma");
            eq("NEC 0x04 0x08", Code.parse("NEC: 0x04 0x08").toText(), "colon");
        });
        test("Every code that is accepted reads back from the text the app stores", () -> {
            for (String s : new String[]{"RAW 38000 9000 4500 560", "RAW 38000 9000 4500 560 560", "0000 006D 0002 0000 0156 00AB 0015 0040",
                    "type: raw\nfrequency: 38000\ndata: 9000 4500 560 1690", "NEC 0x04 0x08", "RC5X 5 65"}) {
                String stored = Code.parse(s).toText();
                eq(stored, Code.parse(stored).toText(), s);
            }
            // A mark and a space only (seen in a real Flipper-IRDB file) used to be saved as one time that
            // could not be read back, so every press failed. It must be refused when it is added instead.
            for (String s : new String[]{"RAW 38000 9000 4500", "type: raw\nfrequency: 38000\ndata: 264 792", "0000 006D 0001 0000 0156 00AB"}) {
                try { Code.parse(s); throw new AssertionError("accepted: " + s); }
                catch (IllegalArgumentException e) { if (!e.getMessage().contains("three")) throw new AssertionError("unclear message: " + e.getMessage()); }
            }
        });
        test("Huge raw numbers are refused, not wrapped round into valid ones", () -> {
            StringBuilder longCode = new StringBuilder("RAW 38000");
            for (int i = 0; i < 2148; i++) longCode.append(" 1000000"); // 35 minutes: the int total used to overflow
            for (String s : new String[]{longCode.toString(), "RAW 38000 9000 4294968296 560", "RAW 4295005296 9000 4500 560",
                    "type: raw\nfrequency: 38000\ndata: 9000 4294968296 560", "0000 006D -001 0002 0156 00AB"}) {
                try { Code c = Code.parse(s); throw new AssertionError("accepted as " + c.toText().substring(0, Math.min(40, c.toText().length())) + ": " + s.substring(0, Math.min(40, s.length()))); }
                catch (IllegalArgumentException e) { if (e.getMessage() == null) throw new AssertionError("no message"); }
            }
        });
        test("Flipper file saved with a byte-order mark and no header still reads its first button", () -> {
            List<FlipperFile.Entry> e = FlipperFile.read("\uFEFFname: Power\ntype: parsed\nprotocol: NEC\naddress: 04 00 00 00\ncommand: 08 00 00 00\n");
            eq(1, e.size(), "entries");
            eq("Power", e.get(0).name, "name");
        });
        test("Power button guess: toggles, separate On and Off, and never an Off button for On", () -> {
            eq("Power,null", guess("Power", "Vol_up"), "Power");
            eq("Power_on,Power_off", guess("Power_off", "Power_on"), "pair");
            eq("On,Off", guess("Off", "On"), "On and Off");
            eq("On_off,null", guess("Speed", "On_off"), "On_off");
            eq("ON/OFF,null", guess("ON/OFF"), "ON/OFF");
            eq("Standby,null", guess("Standby", "Mute"), "Standby");
            eq("null,null", guess("Power_off", "Speed_Low"), "off only (Elmark fan file)");
            eq("null,null", guess("Off", "Cool_hi"), "AC off only");
            eq("null,null", guess("Timer_on", "Auto_off"), "not power buttons");
        });

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ------------------------------------------------------------ helpers

    static String guess(String... names) {
        String[] g = PowerNames.guess(java.util.Arrays.asList(names));
        return g[0] + "," + g[1];
    }

    interface Body { void run(); }

    static void test(String name, Body b) {
        try { b.run(); passed++; System.out.println("ok   " + name); }
        catch (Throwable t) { failed++; System.out.println("FAIL " + name + "\n     " + t.getMessage()); }
    }

    static void eq(Object want, Object got, String what) {
        if (want == null ? got != null : !want.equals(got))
            throw new AssertionError(what + ": expected " + want + " but got " + got);
    }

    static void near(int want, int got, int tol, String what) {
        if (Math.abs(want - got) > tol) throw new AssertionError(what + ": expected about " + want + " but got " + got);
    }

    /** Pulse-distance bits: read the space after each mark; long space = 1. */
    static String pulseBits(int[] p, int from, int n, int threshold) {
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < n; k++) b.append(p[from + 2 * k + 1] > threshold ? '1' : '0');
        return b.toString();
    }

    /** Sony pulse-width bits after the header at index from: long mark = 1. */
    static String sonyBits(int[] p, int from, int n) {
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < n; k++) b.append(p[from + 2 + 2 * k] > 900 ? '1' : '0');
        return b.toString();
    }

    static String bin(long v, int n) { return bin(v, n, false); }

    /** n bits of v, MSB first (or LSB first when lsbFirst). */
    static String bin(long v, int n, boolean lsbFirst) {
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < n; k++) b.append(((v >> (lsbFirst ? k : n - 1 - k)) & 1) == 1 ? '1' : '0');
        return b.toString();
    }

    /** Pulse bits arrive LSB first per byte; flip each byte to MSB-first for comparison. */
    static String reverseBytes(String bits) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < bits.length(); i += 8) b.append(new StringBuilder(bits.substring(i, i + 8)).reverse());
        return b.toString();
    }

    /** Expands a pattern into one entry per time unit: 1 = mark, 0 = space. */
    static List<Integer> units(int[] p, int t) {
        List<Integer> u = new ArrayList<>();
        for (int i = 0; i < p.length; i++) {
            int n = Math.round(p[i] / (float) t);
            for (int k = 0; k < n; k++) u.add(i % 2 == 0 ? 1 : 0);
        }
        return u;
    }

    /** RC5 decode: 1 = space then mark. The first space is not sent, so add it back. */
    static String manchester(int[] p, int t, int n, boolean firstIsOne, int unused) {
        List<Integer> u = units(p, t);
        if (firstIsOne) u.add(0, 0);
        while (u.size() < 2 * n) u.add(0);
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < n; k++) {
            int x = u.get(2 * k), y = u.get(2 * k + 1);
            if (x == y) throw new AssertionError("not Manchester at bit " + k);
            b.append(y == 1 ? '1' : '0');
        }
        return b.toString();
    }
}
