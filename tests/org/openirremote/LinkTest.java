package org.openirremote;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Checks the voice link's WebSocket frame reader and the Sinric Pro signature check, in plain Java.
 * A local server socket stands in for Sinric Pro: the tests write raw frames to it and watch what
 * WsClient does. No network, no TLS, no real keys. Run with tools/run_tests.sh.
 */
public class LinkTest {
    static int passed = 0, failed = 0;

    public static void main(String[] a) throws Exception {
        // ---- frames
        test("a short unmasked text frame is delivered", () -> {
            Pair p = pair();
            p.server(frame(true, 1, false, bytes("hello")));
            eq("[hello]", p.texts(1).toString(), "texts");
        });
        test("a masked text frame is unmasked", () -> {
            Pair p = pair();
            p.server(frame(true, 1, true, bytes("masked text")));
            eq("[masked text]", p.texts(1).toString(), "texts");
        });
        test("a 126 (16-bit) length frame is read whole", () -> {
            Pair p = pair();
            String s = "x".repeat(300);
            p.server(frame(true, 1, false, bytes(s)));
            eq(300, p.texts(1).get(0).length(), "length");
        });
        test("a 127 (64-bit) length frame is read whole", () -> {
            Pair p = pair();
            String s = "y".repeat(70000);
            p.server(frame(true, 1, false, bytes(s)));
            eq(70000, p.texts(1).get(0).length(), "length");
        });
        test("fragments are joined into one message, with a ping between them", () -> {
            Pair p = pair();
            p.server(frame(false, 1, false, bytes("one ")));
            p.server(frame(true, 9, false, bytes("p")));
            p.server(frame(false, 0, false, bytes("two ")));
            p.server(frame(true, 0, true, bytes("three")));
            eq("[one two three]", p.texts(1).toString(), "texts");
        });
        test("UTF-8 split across fragments comes out right", () -> {
            Pair p = pair();
            byte[] all = bytes("Télé ✓");
            p.server(frame(false, 1, false, java.util.Arrays.copyOfRange(all, 0, 2)));
            p.server(frame(true, 0, false, java.util.Arrays.copyOfRange(all, 2, all.length)));
            eq("[Télé ✓]", p.texts(1).toString(), "texts");
        });
        test("a ping is answered with a masked pong carrying the same data", () -> {
            Pair p = pair();
            p.server(frame(true, 9, false, bytes("abc")));
            Frame f = p.readClientFrame();
            eq(0xA, f.op, "opcode");
            eq(true, f.fin, "fin");
            eq(true, f.masked, "client frames are masked");
            eq("abc", new String(f.data, StandardCharsets.UTF_8), "data");
        });
        test("a pong from the server is ignored", () -> {
            Pair p = pair();
            p.server(frame(true, 0xA, false, bytes("x")));
            p.server(frame(true, 1, false, bytes("after")));
            eq("[after]", p.texts(1).toString(), "texts");
        });
        test("sendText writes a masked text frame", () -> {
            Pair p = pair();
            p.client.sendText("hi there");
            Frame f = p.readClientFrame();
            eq(1, f.op, "opcode");
            eq(true, f.masked, "masked");
            eq("hi there", new String(f.data, StandardCharsets.UTF_8), "data");
        });
        test("sendText of 70,000 bytes uses the 64-bit length", () -> {
            Pair p = pair();
            p.client.sendText("z".repeat(70000));
            Frame f = p.readClientFrame();
            eq(127, f.lenCode, "length code");
            eq(70000, f.data.length, "length");
        });
        test("a close frame ends the read loop with 'server closed connection'", () -> {
            Pair p = pair();
            p.server(frame(true, 8, false, new byte[] {0x03, (byte) 0xE8}));
            eq("server closed connection", p.error(), "error");
        });
        test("the connection dropping mid-frame ends the read loop", () -> {
            Pair p = pair();
            p.server(new byte[] {(byte) 0x81, 10, 'a', 'b'});
            p.serverSide.close();
            eq("connection closed", p.error(), "error");
        });
        test("a frame of exactly 1 MB is accepted", () -> {
            Pair p = pair();
            p.server(frame(true, 1, false, new byte[WsClient.MAX_MESSAGE]));
            eq(WsClient.MAX_MESSAGE, p.texts(1).get(0).length(), "length");
        });
        test("a frame one byte over 1 MB is refused before it is read", () -> {
            Pair p = pair();
            p.server(header(true, 1, false, WsClient.MAX_MESSAGE + 1));
            eq("message too large", p.error(), "error");
        });
        test("fragments that add up to over 1 MB are refused", () -> {
            Pair p = pair();
            p.server(frame(false, 1, false, new byte[WsClient.MAX_MESSAGE - 10]));
            p.server(header(false, 0, false, 11));
            eq("message too large", p.error(), "error");
        });
        test("a 64-bit length with the top bit set (negative) is refused", () -> {
            Pair p = pair();
            p.server(new byte[] {(byte) 0x81, 127, (byte) 0x80, 0, 0, 0, 0, 0, 0, 5});
            eq("message too large", p.error(), "error");
        });
        test("a huge 64-bit length (4 GB) is refused, nothing is allocated", () -> {
            Pair p = pair();
            p.server(new byte[] {(byte) 0x81, 127, 0, 0, 0, 1, 0, 0, 0, 0});
            eq("message too large", p.error(), "error");
        });
        test("a control frame is not counted into a fragmented message's size", () -> {
            Pair p = pair();
            p.server(frame(false, 1, false, new byte[WsClient.MAX_MESSAGE - 2]));
            p.server(frame(true, 9, false, bytes("ping")));
            p.server(frame(true, 0, false, bytes("ab")));
            eq(WsClient.MAX_MESSAGE, p.texts(1).get(0).length(), "length");
        });
        test("sending after close says 'not connected'", () -> {
            Pair p = pair();
            p.client.close();
            try { p.client.sendText("x"); throw new AssertionError("no error"); }
            catch (IOException e) { eq("not connected", e.getMessage(), "error"); }
        });

        // ---- signatures
        String secret = "made-up-secret";
        String payload = "{\"action\":\"setPowerState\",\"deviceId\":\"abc\",\"type\":\"request\",\"value\":{\"state\":\"On\"}}";
        test("HMAC-SHA256 matches the RFC 4231 test case 2", () ->
            eq("W9zBRr9gdU5qBCQmCJV1x1oAPwidJzmDnexYuWTsOEM=", Signature.hmac("Jefe", "what do ya want for nothing?"), "hmac"));
        test("a message signed with the secret is accepted", () -> {
            String raw = signed(secret, payload, Signature.hmac(secret, payload));
            eq(true, Signature.valid(secret, raw, Signature.hmac(secret, payload)), "valid");
        });
        test("a message signed with another secret is refused", () -> {
            String sig = Signature.hmac("other", payload);
            eq(false, Signature.valid(secret, signed(secret, payload, sig), sig), "valid");
        });
        test("a changed payload is refused", () -> {
            String sig = Signature.hmac(secret, payload);
            eq(false, Signature.valid(secret, signed(secret, payload.replace("On", "Off"), sig), sig), "valid");
        });
        test("an empty or missing signature is refused", () -> {
            eq(false, Signature.valid(secret, signed(secret, payload, ""), ""), "empty");
            eq(false, Signature.valid(secret, "{\"payload\":" + payload + "}", Signature.hmac(secret, payload)), "no signature key");
            eq(false, Signature.valid(secret, "{\"header\":{}}", ""), "no payload key");
        });
        test("the payload is signed byte for byte as sent (spaces count)", () -> {
            String spaced = payload.replace(",", ", ");
            String sig = Signature.hmac(secret, spaced);
            eq(true, Signature.valid(secret, signed(secret, spaced, sig), sig), "valid");
            eq(false, Signature.valid(secret, signed(secret, spaced, sig), Signature.hmac(secret, payload)), "compact sig");
        });
        test("a payload that holds the text ,\"signature\" is refused (a known limit that fails safe)", () -> {
            String trick = "{\"type\":\"request\",\"note\":{\"a\":1},\"signature\":2}";
            String sig = Signature.hmac(secret, trick);
            eq(false, Signature.valid(secret, signed(secret, trick, sig), sig), "valid");
            String fine = "{\"signature_note\":\"x\",\"type\":\"request\"}";
            String sig2 = Signature.hmac(secret, fine);
            eq(true, Signature.valid(secret, signed(secret, fine, sig2), sig2), "other keys with the word are fine");
        });

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static String signed(String secret, String payload, String sig) {
        return "{\"header\":{\"payloadVersion\":2,\"signatureVersion\":1},\"payload\":" + payload
                + ",\"signature\":{\"HMAC\":\"" + sig + "\"}}";
    }

    // ---------------------------------------------------------------- a client wired to a local socket

    static final class Pair {
        final WsClient client = new WsClient();
        Socket serverSide;
        OutputStream toClient;
        InputStream fromClient;
        final List<String> texts = new ArrayList<>();
        volatile String error;
        final Thread reader;

        Pair() throws Exception {
            try (ServerSocket ss = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                Socket c = new Socket(InetAddress.getLoopbackAddress(), ss.getLocalPort());
                serverSide = ss.accept();
                serverSide.setSoTimeout(5000);
                toClient = serverSide.getOutputStream();
                fromClient = serverSide.getInputStream();
                set("socket", c);
                set("in", c.getInputStream());
                set("out", c.getOutputStream());
            }
            reader = new Thread(() -> {
                try { client.readLoop(t -> { synchronized (texts) { texts.add(t); texts.notifyAll(); } }); }
                catch (Exception e) { error = e.getMessage(); } // LinkService catches every Exception here too
                synchronized (texts) { texts.notifyAll(); }
            });
            reader.setDaemon(true);
            reader.start();
        }

        void set(String name, Object v) throws Exception {
            Field f = WsClient.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(client, v);
        }

        void server(byte[] b) throws IOException { toClient.write(b); toClient.flush(); }

        List<String> texts(int n) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            synchronized (texts) {
                while (texts.size() < n && error == null && System.nanoTime() < end) texts.wait(200);
                if (texts.size() < n) throw new AssertionError("got " + texts.size() + " messages, error: " + error);
                return new ArrayList<>(texts);
            }
        }

        String error() throws Exception {
            reader.join(5000);
            if (reader.isAlive()) throw new AssertionError("the read loop is still running");
            return error;
        }

        Frame readClientFrame() throws IOException {
            DataIn d = new DataIn(fromClient);
            Frame f = new Frame();
            int b0 = d.u8(), b1 = d.u8();
            f.fin = (b0 & 0x80) != 0;
            f.op = b0 & 0x0F;
            f.masked = (b1 & 0x80) != 0;
            f.lenCode = b1 & 0x7F;
            long len = f.lenCode;
            if (len == 126) len = (d.u8() << 8) | d.u8();
            else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | d.u8(); }
            byte[] mask = f.masked ? d.bytes(4) : null;
            f.data = d.bytes((int) len);
            if (mask != null) for (int i = 0; i < f.data.length; i++) f.data[i] ^= mask[i & 3];
            return f;
        }
    }

    static final class Frame { boolean fin, masked; int op, lenCode; byte[] data; }

    static final class DataIn {
        final InputStream in;
        DataIn(InputStream in) { this.in = in; }
        int u8() throws IOException { int b = in.read(); if (b < 0) throw new IOException("eof"); return b; }
        byte[] bytes(int n) throws IOException {
            byte[] b = new byte[n]; int off = 0;
            while (off < n) { int r = in.read(b, off, n - off); if (r < 0) throw new IOException("eof"); off += r; }
            return b;
        }
    }

    static Pair pair() throws Exception { return new Pair(); }

    static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    /** A frame header only (no payload), for lengths the client must refuse before reading. */
    static byte[] header(boolean fin, int op, boolean masked, long len) {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write((fin ? 0x80 : 0) | op);
        int m = masked ? 0x80 : 0;
        if (len < 126) f.write(m | (int) len);
        else if (len < 65536) { f.write(m | 126); f.write((int) (len >> 8)); f.write((int) (len & 0xFF)); }
        else { f.write(m | 127); for (int i = 7; i >= 0; i--) f.write((int) ((len >> (8 * i)) & 0xFF)); }
        return f.toByteArray();
    }

    static byte[] frame(boolean fin, int op, boolean masked, byte[] data) {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        byte[] h = header(fin, op, masked, data.length);
        f.write(h, 0, h.length);
        byte[] mask = {0x12, 0x34, 0x56, 0x78};
        if (masked) f.write(mask, 0, 4);
        for (int i = 0; i < data.length; i++) f.write(masked ? data[i] ^ mask[i & 3] : data[i]);
        return f.toByteArray();
    }

    interface Body { void run() throws Exception; }

    static void test(String name, Body b) {
        try { b.run(); passed++; System.out.println("ok   " + name); }
        catch (Throwable t) { failed++; System.out.println("FAIL " + name + ": " + t); }
    }

    static void eq(Object want, Object got, String what) {
        if (!String.valueOf(want).equals(String.valueOf(got))) throw new AssertionError(what + ": want " + want + ", got " + got);
    }
}
