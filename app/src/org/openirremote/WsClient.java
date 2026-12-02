package org.openirremote;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** Minimal RFC 6455 WebSocket client over TLS (text frames, ping/pong, close). */
final class WsClient {
    interface Listener { void onText(String text); }

    /** Largest message accepted, all its fragments together. */
    static final int MAX_MESSAGE = 1 << 20;

    private final SecureRandom rnd = new SecureRandom();
    private Socket socket;
    private InputStream in;
    private OutputStream out;
    private final Object writeLock = new Object();

    void connect(String host, int port, String path, Map<String, String> headers, int readTimeoutMs) throws IOException {
        // Connect a plain socket first (for the timeout), then layer TLS on it with the host name,
        // so the server name is sent (SNI) and the certificate is checked against that name.
        Socket plain = new Socket();
        plain.connect(new InetSocketAddress(host, port), 15000);
        SSLSocket s = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
        SSLParameters p = s.getSSLParameters();
        p.setEndpointIdentificationAlgorithm("HTTPS");
        s.setSSLParameters(p);
        s.setSoTimeout(15000);
        s.startHandshake();
        if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s.getSession())) {
            s.close();
            throw new IOException("Server certificate does not match " + host);
        }
        socket = s;
        in = s.getInputStream();
        out = s.getOutputStream();

        byte[] keyBytes = new byte[16];
        rnd.nextBytes(keyBytes);
        String key = android.util.Base64.encodeToString(keyBytes, android.util.Base64.NO_WRAP);
        StringBuilder req = new StringBuilder();
        req.append("GET ").append(path).append(" HTTP/1.1\r\n");
        req.append("Host: ").append(host).append("\r\n");
        req.append("Upgrade: websocket\r\nConnection: Upgrade\r\n");
        req.append("Sec-WebSocket-Key: ").append(key).append("\r\n");
        req.append("Sec-WebSocket-Version: 13\r\n");
        for (Map.Entry<String, String> h : headers.entrySet()) {
            req.append(h.getKey()).append(": ").append(h.getValue()).append("\r\n");
        }
        req.append("\r\n");
        out.write(req.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();

        String status = readHttpHeaders();
        if (!status.startsWith("HTTP/1.1 101")) {
            close();
            throw new IOException("WebSocket upgrade refused: " + status);
        }
        s.setSoTimeout(readTimeoutMs);
    }

    private String readHttpHeaders() throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int state = 0;
        while (state < 4) {
            int b = in.read();
            if (b < 0) throw new IOException("closed during handshake");
            buf.write(b);
            if ((state == 0 || state == 2) && b == '\r') state++;
            else if ((state == 1 || state == 3) && b == '\n') state++;
            else state = (b == '\r') ? 1 : 0;
            if (buf.size() > 16384) throw new IOException("handshake too long");
        }
        String all = new String(buf.toByteArray(), StandardCharsets.UTF_8);
        int nl = all.indexOf("\r\n");
        return nl > 0 ? all.substring(0, nl) : all;
    }

    private void readFully(byte[] b) throws IOException {
        int off = 0;
        while (off < b.length) {
            int n = in.read(b, off, b.length - off);
            if (n < 0) throw new IOException("connection closed");
            off += n;
        }
    }

    /** Blocks reading frames until the connection ends (throws). */
    void readLoop(Listener l) throws IOException {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        byte[] h = new byte[2];
        while (true) {
            readFully(h);
            boolean fin = (h[0] & 0x80) != 0;
            int op = h[0] & 0x0F;
            boolean masked = (h[1] & 0x80) != 0;
            long len = h[1] & 0x7F;
            if (len == 126) { byte[] e = new byte[2]; readFully(e); len = ((e[0] & 0xFF) << 8) | (e[1] & 0xFF); }
            else if (len == 127) { byte[] e = new byte[8]; readFully(e); len = 0; for (byte x : e) len = (len << 8) | (x & 0xFF); }
            // A length with the top bit set is not allowed (RFC 6455, 5.2); 1 MB is plenty for Sinric Pro.
            if (len < 0 || len > MAX_MESSAGE || (op <= 1 && msg.size() + len > MAX_MESSAGE)) throw new IOException("message too large");
            byte[] mask = null;
            if (masked) { mask = new byte[4]; readFully(mask); }
            byte[] data = new byte[(int) len];
            readFully(data);
            if (mask != null) for (int i = 0; i < data.length; i++) data[i] ^= mask[i & 3];

            if (op == 0x8) { throw new IOException("server closed connection"); }
            if (op == 0x9) { sendFrame(0xA, data); continue; }
            if (op == 0xA) { continue; }
            if (op == 0x1 || op == 0x0) {
                msg.write(data, 0, data.length);
                if (fin) {
                    String text = new String(msg.toByteArray(), StandardCharsets.UTF_8);
                    msg.reset();
                    l.onText(text);
                }
            }
        }
    }

    void sendText(String s) throws IOException { sendFrame(0x1, s.getBytes(StandardCharsets.UTF_8)); }

    void sendPing() throws IOException { sendFrame(0x9, new byte[0]); }

    private void sendFrame(int op, byte[] data) throws IOException {
        synchronized (writeLock) {
            if (out == null) throw new IOException("not connected");
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(0x80 | op);
            int len = data.length;
            if (len < 126) f.write(0x80 | len);
            else if (len < 65536) { f.write(0x80 | 126); f.write(len >> 8); f.write(len & 0xFF); }
            else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write((int) (((long) len >> (8 * i)) & 0xFF)); }
            byte[] mask = new byte[4];
            rnd.nextBytes(mask);
            f.write(mask, 0, 4);
            for (int i = 0; i < len; i++) f.write(data[i] ^ mask[i & 3]);
            out.write(f.toByteArray());
            out.flush();
        }
    }

    void close() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
        socket = null;
        out = null;
        in = null;
    }
}
