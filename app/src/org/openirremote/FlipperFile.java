package org.openirremote;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads Flipper Zero ".ir" files, the format used by large free code libraries such as Flipper-IRDB.
 * A file holds named signal blocks separated by "#" lines. Plain Java, so it can be tested anywhere.
 */
public final class FlipperFile {
    private FlipperFile() {}

    /** One button from a file: its name, and either a code or the reason it could not be read. */
    public static final class Entry {
        public final String name;
        public final Code code;
        public final String error;

        Entry(String name, Code code, String error) { this.name = name; this.code = code; this.error = error; }
    }

    /** Splits "key: value" lines into a map (keys in lower case). Later keys win. */
    static Map<String, String> fields(String block) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String line : block.split("\\r?\\n")) {
            int c = line.indexOf(':');
            if (c <= 0 || line.trim().startsWith("#")) continue;
            m.put(line.substring(0, c).trim().toLowerCase(java.util.Locale.ROOT), line.substring(c + 1).trim());
        }
        return m;
    }

    /** Reads every signal in a file. Blocks that cannot be read come back with an error message. */
    public static List<Entry> read(String text) {
        List<Entry> out = new ArrayList<>();
        StringBuilder block = new StringBuilder();
        if (text.startsWith("\uFEFF")) text = text.substring(1); // byte-order mark from some Windows editors
        for (String line : (text + "\n#").split("\\r?\\n")) {
            String t = line.trim();
            boolean startsNew = t.toLowerCase(java.util.Locale.ROOT).startsWith("name:");
            if (t.startsWith("#") || startsNew) {
                addBlock(out, block.toString());
                block.setLength(0);
            }
            if (!t.startsWith("#")) block.append(line).append('\n');
        }
        return out;
    }

    private static void addBlock(List<Entry> out, String block) {
        Map<String, String> f = fields(block);
        String name = f.get("name");
        if (name == null || name.isEmpty()) return; // file header or empty block
        try {
            out.add(new Entry(name, Code.fromFlipperFields(f), null));
        } catch (IllegalArgumentException e) {
            out.add(new Entry(name, null, e.getMessage()));
        }
    }

    /** Writes buttons back out as a Flipper ".ir" file, so people can share what works for them. */
    public static String write(Map<String, String> buttons) {
        StringBuilder b = new StringBuilder("Filetype: IR signals file\nVersion: 1\n");
        for (Map.Entry<String, String> e : buttons.entrySet()) {
            Code c;
            try { c = Code.parse(e.getValue()); } catch (IllegalArgumentException ex) { continue; }
            b.append("#\nname: ").append(e.getKey().replace('\n', ' ')).append('\n');
            if (c.protocol != null) {
                b.append("type: parsed\nprotocol: ").append(c.protocol).append('\n');
                b.append("address: ").append(bytes(c.address)).append('\n');
                b.append("command: ").append(bytes(c.command)).append('\n');
            } else {
                b.append("type: raw\nfrequency: ").append(c.frequency).append("\nduty_cycle: 0.330000\ndata:");
                for (int t : c.raw) b.append(' ').append(t);
                b.append('\n');
            }
        }
        return b.toString();
    }

    private static String bytes(long v) {
        return String.format(java.util.Locale.ROOT, "%02X %02X %02X %02X",
                v & 0xFF, (v >> 8) & 0xFF, (v >> 16) & 0xFF, (v >> 24) & 0xFF);
    }
}
