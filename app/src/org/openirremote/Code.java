package org.openirremote;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One IR code: either a known protocol with an address and a command, or raw timings.
 * Plain Java (no Android classes), so it can be tested on any computer.
 *
 * Text forms accepted by {@link #parse(String)}:
 *   NEC 0x04 0x08                  protocol, address, command (0x hex or decimal)
 *   RAW 38000 9000 4500 560 ...    frequency in Hz, then mark/space times in microseconds
 *   0000 006D 0022 0002 ...        Pronto hex
 *   a Flipper Zero signal block    (type:, protocol:, address:, command:, or frequency:, data:)
 */
public final class Code {
    public static final String[] PROTOCOLS = {
            "NEC", "NECext", "Samsung32", "SIRC", "SIRC15", "SIRC20", "RC5", "RC5X", "RC6"};

    /** Protocol name from {@link #PROTOCOLS}, or null for raw timings. */
    public final String protocol;
    public final long address;
    public final long command;
    /** Raw codes only. */
    public final int frequency;
    public final int[] raw;

    private Code(String protocol, long address, long command, int frequency, int[] raw) {
        this.protocol = protocol;
        this.address = address;
        this.command = command;
        this.frequency = frequency;
        this.raw = raw;
    }

    public static Code parsed(String protocol, long address, long command) {
        String p = canonicalProtocol(protocol);
        if (p == null) throw new IllegalArgumentException("Protocol not supported: " + protocol
                + ". Supported: " + String.join(", ", PROTOCOLS) + ", or raw timings.");
        long[] max = maxAddressCommand(p);
        if (address < 0 || address > max[0]) throw new IllegalArgumentException(p + " address must be 0 to 0x" + Long.toHexString(max[0]).toUpperCase(Locale.ROOT));
        if (command < 0 || command > max[1]) throw new IllegalArgumentException(p + " command must be 0 to 0x" + Long.toHexString(max[1]).toUpperCase(Locale.ROOT));
        return new Code(p, address, command, 0, null);
    }

    public static Code raw(int frequency, int[] timings) {
        if (frequency < 10000 || frequency > 100000) throw new IllegalArgumentException("Frequency must be 10000 to 100000 Hz");
        // Three or more, so the code still has a mark, a space and a mark after a trailing space is dropped,
        // and toText() always gives text that parse() reads back.
        if (timings.length < 3) throw new IllegalArgumentException("Raw code needs at least three times: a mark, a space and a mark");
        long total = 0;
        for (int t : timings) {
            if (t <= 0 || t > 1000000) throw new IllegalArgumentException("Raw times must be 1 to 1000000 microseconds");
            total += t;
        }
        if (total > 2000000) throw new IllegalArgumentException("Raw code is longer than 2 seconds");
        int n = timings.length % 2 == 0 ? timings.length - 1 : timings.length; // end on a mark
        int[] a = new int[n];
        System.arraycopy(timings, 0, a, 0, n);
        return new Code(null, 0, 0, frequency, a);
    }

    static String canonicalProtocol(String name) {
        for (String p : PROTOCOLS) if (p.equalsIgnoreCase(name.trim())) return p;
        return null;
    }

    private static long[] maxAddressCommand(String p) {
        switch (p) {
            case "NEC": case "Samsung32": return new long[]{0xFF, 0xFF};
            case "NECext": return new long[]{0xFFFF, 0xFFFF};
            case "SIRC": return new long[]{0x1F, 0x7F};
            case "SIRC15": return new long[]{0xFF, 0x7F};
            case "SIRC20": return new long[]{0x1FFF, 0x7F};
            case "RC5": return new long[]{0x1F, 0x3F};
            case "RC5X": return new long[]{0x1F, 0x7F};
            case "RC6": return new long[]{0xFF, 0xFF};
            default: throw new IllegalArgumentException(p);
        }
    }

    /** The carrier frequency this code is sent at. */
    public int carrier() {
        if (protocol == null) return frequency;
        switch (protocol) {
            case "SIRC": case "SIRC15": case "SIRC20": return 40000;
            case "RC5": case "RC5X": case "RC6": return 36000;
            default: return 38000;
        }
    }

    /** Mark/space pattern in microseconds, starting and ending with a mark. */
    public int[] pattern(boolean toggle) {
        if (protocol == null) return raw.clone();
        Pattern p = new Pattern();
        switch (protocol) {
            case "NEC": nec(p, 9000, 4500, 560, 1690, address | ((~address & 0xFF) << 8), command | ((~command & 0xFF) << 8)); break;
            case "NECext": nec(p, 9000, 4500, 560, 1690, address, command); break;
            case "Samsung32": nec(p, 4500, 4500, 550, 1650, address | (address << 8), command | ((~command & 0xFF) << 8)); break;
            case "SIRC": sirc(p, 5); break;
            case "SIRC15": sirc(p, 8); break;
            case "SIRC20": sirc(p, 13); break;
            case "RC5": case "RC5X": rc5(p, toggle); break;
            case "RC6": rc6(p, toggle); break;
            default: throw new IllegalStateException(protocol);
        }
        return p.toArray();
    }

    /** NEC-style frame: header, 16 address bits and 16 command bits (LSB first), stop mark. */
    private static void nec(Pattern p, int hdrMark, int hdrSpace, int bit, int one, long addr16, long cmd16) {
        p.mark(hdrMark); p.space(hdrSpace);
        long v = (addr16 & 0xFFFF) | ((cmd16 & 0xFFFF) << 16);
        for (int k = 0; k < 32; k++) { p.mark(bit); p.space(((v >> k) & 1) == 1 ? one : bit); }
        p.mark(bit);
    }

    /** Sony SIRC: 7 command bits then the address bits, LSB first, sent 3 times 45 ms apart. */
    private void sirc(Pattern p, int addrBits) {
        for (int f = 0; f < 3; f++) {
            int start = p.total();
            p.mark(2400); p.space(600);
            long v = (command & 0x7F) | (address << 7);
            int n = 7 + addrBits;
            for (int k = 0; k < n; k++) {
                p.mark(((v >> k) & 1) == 1 ? 1200 : 600);
                if (k < n - 1 || f < 2) p.space(600);
            }
            if (f < 2) p.space(Math.max(600, 45000 - (p.total() - start)));
        }
    }

    /** Philips RC5 / RC5X: Manchester code, 889 us half-bits, 1 = space then mark. */
    private void rc5(Pattern p, boolean toggle) {
        int t = 889;
        boolean s2 = !"RC5X".equals(protocol) || ((command >> 6) & 1) == 0;
        List<Boolean> bits = new ArrayList<>();
        bits.add(true); bits.add(s2); bits.add(toggle);
        for (int k = 4; k >= 0; k--) bits.add(((address >> k) & 1) == 1);
        for (int k = 5; k >= 0; k--) bits.add(((command >> k) & 1) == 1);
        for (boolean b : bits) {
            if (b) { p.space(t); p.mark(t); } else { p.mark(t); p.space(t); }
        }
    }

    /** Philips RC6 mode 0: leader, start bit, mode 000, double-length toggle, 8+8 bits. 1 = mark then space. */
    private void rc6(Pattern p, boolean toggle) {
        int t = 444;
        p.mark(6 * t); p.space(2 * t);
        p.mark(t); p.space(t); // start bit (1)
        for (int k = 0; k < 3; k++) { p.space(t); p.mark(t); } // mode 0 = three 0 bits
        if (toggle) { p.mark(2 * t); p.space(2 * t); } else { p.space(2 * t); p.mark(2 * t); }
        long v = ((address & 0xFF) << 8) | (command & 0xFF);
        for (int k = 15; k >= 0; k--) {
            if (((v >> k) & 1) == 1) { p.mark(t); p.space(t); } else { p.space(t); p.mark(t); }
        }
    }

    /** The short text form stored by the app, e.g. "NEC 0x04 0x08" or "RAW 38000 9000 4500 ...". */
    public String toText() {
        if (protocol != null) return protocol + " 0x" + hex(address) + " 0x" + hex(command);
        StringBuilder b = new StringBuilder("RAW ").append(frequency);
        for (int t : raw) b.append(' ').append(t);
        return b.toString();
    }

    private static String hex(long v) {
        String s = Long.toHexString(v).toUpperCase(Locale.ROOT);
        return s.length() % 2 == 1 ? "0" + s : s;
    }

    @Override public String toString() { return toText(); }

    // ---------------------------------------------------------------- parsing

    /** Reads any of the accepted text forms. Throws IllegalArgumentException with a plain message. */
    public static Code parse(String text) {
        String s = text == null ? "" : text.trim();
        if (s.isEmpty()) throw new IllegalArgumentException("The code is empty");
        if (s.contains(":")) {
            java.util.Map<String, String> f = FlipperFile.fields(s);
            if (f.containsKey("type") || f.containsKey("protocol") || f.containsKey("frequency") || f.containsKey("data"))
                return fromFlipperFields(f);
            s = s.replace(':', ' '); // "NEC: 0x04 0x08" is not a Flipper block: read the colon as a space
        }
        // Commas and any kind of space (also the no-break space that web pages add) separate the words.
        String[] w = s.replaceFirst("^[\\s\\p{Z},]+", "").split("[\\s\\p{Z},]+");
        if (w[0].equalsIgnoreCase("RAW")) {
            if (w.length < 5) throw new IllegalArgumentException("RAW needs a frequency and at least three times");
            int[] t = new int[w.length - 2];
            for (int i = 2; i < w.length; i++) t[i - 2] = smallNumber(w[i]);
            return raw(smallNumber(w[1]), t);
        }
        if (w[0].equals("0000") && w.length >= 6) return pronto(w);
        if (canonicalProtocol(w[0]) != null) {
            if (w.length != 3) throw new IllegalArgumentException("Write it as: " + canonicalProtocol(w[0]) + " <address> <command>");
            return parsed(w[0], number(w[1], true), number(w[2], true));
        }
        if (w.length == 3 && w[0].matches("[A-Za-z][A-Za-z0-9]*"))
            throw new IllegalArgumentException("Unknown protocol \"" + w[0] + "\". Supported: " + String.join(", ", PROTOCOLS) + ".");
        throw new IllegalArgumentException("Not a code I can read. Use e.g. \"NEC 0x04 0x08\", RAW timings, Pronto hex or a Flipper .ir block.");
    }

    /** Reads 0x-hex or decimal. Hex is also accepted with an h suffix. */
    static long number(String w, boolean allowHexSuffix) {
        String s = w.trim();
        try {
            if (s.startsWith("0x") || s.startsWith("0X")) return Long.parseLong(s.substring(2), 16);
            if (allowHexSuffix && (s.endsWith("h") || s.endsWith("H"))) return Long.parseLong(s.substring(0, s.length() - 1), 16);
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a number: " + w);
        }
    }

    /** A decimal or 0x-hex number that fits in an int, so a huge value cannot wrap round into a valid one. */
    static int smallNumber(String w) {
        long v = number(w, false);
        if (v < Integer.MIN_VALUE || v > Integer.MAX_VALUE) throw new IllegalArgumentException("Number too large: " + w);
        return (int) v;
    }

    /** Pronto hex (learned format 0000 only). */
    static Code pronto(String[] w) {
        int[] v = new int[w.length];
        for (int i = 0; i < w.length; i++) {
            if (!w[i].matches("[0-9A-Fa-f]{4}")) throw new IllegalArgumentException("Pronto words must be 4-digit hex: " + w[i]);
            v[i] = Integer.parseInt(w[i], 16);
        }
        if (v[1] == 0) throw new IllegalArgumentException("Pronto frequency word is 0");
        int n1 = v[2], n2 = v[3];
        if (w.length != 4 + 2 * (n1 + n2)) throw new IllegalArgumentException("Pronto length does not match its header (" + w.length + " words, expected " + (4 + 2 * (n1 + n2)) + ")");
        double period = v[1] * 0.241246; // microseconds per carrier cycle
        int freq = (int) Math.round(1000000.0 / period);
        int from = 4, count = 2 * (n1 + n2);
        if (n1 == 0) { from = 4; count = 2 * n2; } // only the repeat part
        else if (n2 > 0) count = 2 * n1 + 2 * n2;   // once part, then the repeat part once
        int[] t = new int[count];
        for (int i = 0; i < count; i++) t[i] = Math.max(1, (int) Math.round(v[from + i] * period));
        return raw(freq, t);
    }

    static Code fromFlipperFields(java.util.Map<String, String> f) {
        String type = f.getOrDefault("type", f.containsKey("protocol") ? "parsed" : "raw").trim();
        if (type.equalsIgnoreCase("parsed")) {
            String proto = f.get("protocol");
            if (proto == null) throw new IllegalArgumentException("Flipper block has no protocol: line");
            if (canonicalProtocol(proto) == null) throw new IllegalArgumentException("Protocol not supported yet: " + proto.trim()
                    + ". Supported: " + String.join(", ", PROTOCOLS) + ", or raw timings.");
            return parsed(proto, flipperBytes(f.get("address"), "address"), flipperBytes(f.get("command"), "command"));
        }
        if (type.equalsIgnoreCase("raw")) {
            String fr = f.get("frequency"), d = f.get("data");
            if (fr == null || d == null) throw new IllegalArgumentException("Flipper raw block needs frequency: and data: lines");
            String[] w = d.trim().split("\\s+");
            int[] t = new int[w.length];
            for (int i = 0; i < w.length; i++) t[i] = smallNumber(w[i]);
            return raw(smallNumber(fr), t);
        }
        throw new IllegalArgumentException("Unknown Flipper signal type: " + type);
    }

    /** Flipper writes values as little-endian hex bytes, e.g. "04 00 00 00" = 0x04. */
    static long flipperBytes(String s, String what) {
        if (s == null) throw new IllegalArgumentException("Flipper block has no " + what + ": line");
        String[] w = s.trim().split("\\s+");
        long v = 0;
        for (int i = w.length - 1; i >= 0; i--) {
            try { v = (v << 8) | Integer.parseInt(w[i], 16); } catch (NumberFormatException e) { throw new IllegalArgumentException("Bad " + what + " byte: " + w[i]); }
        }
        return v;
    }

    /** Builds a mark/space list, merging neighbours of the same kind and dropping a leading space. */
    static final class Pattern {
        private final ArrayList<Integer> a = new ArrayList<>();
        private boolean lastMark = false;

        void mark(int us) { add(true, us); }
        void space(int us) { add(false, us); }

        private void add(boolean isMark, int us) {
            if (a.isEmpty()) {
                if (!isMark) return;
                a.add(us); lastMark = true; return;
            }
            if (isMark == lastMark) a.set(a.size() - 1, a.get(a.size() - 1) + us);
            else { a.add(us); lastMark = isMark; }
        }

        int total() { int s = 0; for (int x : a) s += x; return s; }

        int[] toArray() {
            int n = a.size() % 2 == 0 ? a.size() - 1 : a.size(); // end on a mark
            int[] r = new int[n];
            for (int i = 0; i < n; i++) r[i] = a.get(i);
            return r;
        }
    }
}
