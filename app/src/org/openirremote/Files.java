package org.openirremote;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Reading and writing .ir code files chosen by the user. */
final class Files {
    private static final int MAX_BYTES = 1 << 20;

    private Files() {}

    static String displayName(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && cur.getString(0) != null) return cur.getString(0);
        } catch (Exception ignored) {}
        String p = uri.getLastPathSegment();
        return p == null ? "" : p.substring(p.lastIndexOf('/') + 1);
    }

    static String readText(Context c, Uri uri) throws Exception {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("could not open the file");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IllegalStateException("the file is larger than 1 MB");
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Adds every readable button in the file to the device. Returns a short report for the user. */
    static String importInto(Context c, Uri uri, Device d) {
        String text;
        try { text = readText(c, uri); }
        catch (Exception e) { return "Could not read the file: " + e.getMessage(); }
        List<FlipperFile.Entry> entries = FlipperFile.read(text);
        int added = 0;
        StringBuilder skipped = new StringBuilder();
        for (FlipperFile.Entry e : entries) {
            if (e.code != null) { d.addButton(e.name, e.code.toText()); added++; }
            else skipped.append("\n- ").append(e.name).append(": ").append(e.error);
        }
        if (entries.isEmpty()) return "No buttons found. Is this a Flipper Zero .ir file?";
        String r = "Added " + added + " button" + (added == 1 ? "" : "s") + ".";
        if (skipped.length() > 0) r += " Skipped:" + skipped;
        return r;
    }

    static void writeText(Context c, Uri uri, String text) throws Exception {
        try (OutputStream out = c.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("could not open the file");
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }
}
