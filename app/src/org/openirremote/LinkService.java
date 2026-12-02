package org.openirremote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.format.DateFormat;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Sends IR for shortcuts, and (when switched on) keeps a connection to Sinric Pro so that
 * "Hey Google, turn on the TV" fires the matching device's IR code.
 */
public class LinkService extends Service {
    static final String TAG = Store.TAG;
    static final String CH = "link";
    static final String ACTION_FIRE = "org.openirremote.FIRE";
    static final String ACTION_RESTART = "org.openirremote.RESTART";
    static volatile String status = "Off";
    static volatile String lastCommand = "-";

    private volatile boolean running;
    private Thread worker;
    private volatile WsClient ws;
    private final ExecutorService irExec = Executors.newSingleThreadExecutor();
    private ConnectivityManager.NetworkCallback netCb;
    private final Handler main = new Handler(Looper.getMainLooper());

    static void start(Context c) {
        c.startForegroundService(new Intent(c, LinkService.class));
    }

    /** Reconnects the voice link, if it is switched on, so it picks up new keys or device IDs. */
    static void restartIfOn(Context c) {
        if (Store.prefs(c).getBoolean("link", false))
            c.startForegroundService(new Intent(c, LinkService.class).setAction(ACTION_RESTART));
    }

    /** Sends a device's on or off code through the service, so it finishes even if the screen goes off. */
    static void fire(Context c, String deviceId, boolean on) {
        c.startForegroundService(new Intent(c, LinkService.class).setAction(ACTION_FIRE)
                .putExtra("device", deviceId).putExtra("on", on));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CH, "Voice control link", NotificationManager.IMPORTANCE_MIN));
    }

    private Notification notif(String text) {
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CH)
                .setSmallIcon(android.R.drawable.ic_menu_send)
                .setContentTitle("Open IR Remote")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void setStatus(String s) {
        status = s;
        Log.i(TAG, "status: " + s);
        try { getSystemService(NotificationManager.class).notify(1, notif(s)); } catch (Exception ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // The 3-argument form exists from Android 10; Android 8 and 9 take the 2-argument form.
        if (android.os.Build.VERSION.SDK_INT >= 29) startForeground(1, notif(status), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, notif(status));
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_RESTART.equals(action)) {
            WsClient w = ws; if (w != null) w.close();
            Thread t = worker; if (t != null) t.interrupt(); // ends a "Not set up" or reconnect wait at once
        }
        if (ACTION_FIRE.equals(action)) {
            Device d = Store.device(this, intent.getStringExtra("device"));
            if (d != null) fire(d, intent.getBooleanExtra("on", true));
            else feedback("That device no longer exists", new long[]{0, 400});
        }
        boolean link = Store.prefs(this).getBoolean("link", false);
        if (link && !running) {
            running = true;
            worker = new Thread(this::loop, "sinric");
            worker.start();
            registerNetwork();
        }
        if (!link && !running) {
            // No voice link: finish the IR job (if any), then stop so no notification stays behind.
            irExec.execute(this::stopSelf);
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private void registerNetwork() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        netCb = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) {
                // A new network: drop a dead socket so the loop reconnects at once.
                WsClient w = ws; if (w != null && !status.startsWith("Connected")) w.close();
                if (worker != null) worker.interrupt();
            }
        };
        try { cm.registerDefaultNetworkCallback(netCb); } catch (Exception e) { Log.w(TAG, e); }
    }

    private void loop() {
        long backoff = 2000;
        while (running) {
            if (!Store.linkConfigured(this)) {
                setStatus("Not set up: add your Sinric Pro keys and a device ID");
                sleep(30000);
                continue;
            }
            SharedPreferences p = Store.prefs(this);
            String appKey = p.getString("appKey", "").trim();
            String secret = p.getString("appSecret", "").trim();
            StringBuilder ids = new StringBuilder();
            for (Device d : Store.devices(this)) {
                if (d.sinricId.isEmpty()) continue;
                if (ids.length() > 0) ids.append(';');
                ids.append(d.sinricId);
            }
            WsClient c = new WsClient();
            Thread pinger = null;
            try {
                setStatus("Connecting");
                Map<String, String> h = new LinkedHashMap<>();
                h.put("appkey", appKey);
                h.put("deviceids", ids.toString());
                h.put("platform", "Android");
                h.put("SDKVersion", "1.0.0");
                h.put("restoredevicestates", "false");
                c.connect("ws.sinric.pro", 443, "/", h, 200000);
                ws = c;
                setStatus("Connected");
                backoff = 2000;
                final WsClient fc = c;
                pinger = new Thread(() -> {
                    while (true) {
                        try { Thread.sleep(60000); fc.sendPing(); } catch (Exception e) { return; }
                    }
                }, "ping");
                pinger.start();
                c.readLoop(text -> handle(fc, secret, text));
            } catch (Exception e) {
                Log.w(TAG, "connection ended: " + e);
                if (running) setStatus("Reconnecting (" + e.getMessage() + ")");
            } finally {
                if (pinger != null) pinger.interrupt();
                c.close();
                ws = null;
            }
            if (!running) break;
            sleep(backoff);
            backoff = Math.min(backoff * 2, 60000);
        }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    static String hmac(String secret, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] d = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        return android.util.Base64.encodeToString(d, android.util.Base64.NO_WRAP);
    }

    private void handle(WsClient c, String secret, String raw) {
        try {
            JSONObject msg = new JSONObject(raw);
            if (msg.has("timestamp")) return;
            JSONObject payload = msg.optJSONObject("payload");
            if (payload == null || !"request".equals(payload.optString("type"))) return;

            // Only act on requests signed with this account's App Secret.
            int b = raw.indexOf("\"payload\":");
            int e = raw.indexOf(",\"signature\"", b);
            String got = msg.optJSONObject("signature") != null ? msg.getJSONObject("signature").optString("HMAC") : "";
            if (b < 0 || e < 0 || !MessageDigest.isEqual(hmac(secret, raw.substring(b + 10, e)).getBytes(StandardCharsets.UTF_8),
                    got.getBytes(StandardCharsets.UTF_8))) {
                Log.w(TAG, "bad signature, ignoring");
                reply(c, secret, payload, false, new JSONObject(), "Signature is invalid");
                return;
            }

            String action = payload.optString("action");
            String devId = payload.optString("deviceId");
            JSONObject value = payload.optJSONObject("value");
            if (value == null) value = new JSONObject();
            Device target = null;
            for (Device d : Store.devices(this)) if (!d.sinricId.isEmpty() && d.sinricId.equals(devId)) target = d;

            if ("setPowerState".equals(action) && target != null) {
                String state = value.optString("state", "On");
                boolean on = !"Off".equalsIgnoreCase(state);
                if (target.buttonFor(on) == null) {
                    reply(c, secret, payload, false, new JSONObject(), "No power button chosen for " + target.name);
                    return;
                }
                reply(c, secret, payload, true, new JSONObject().put("state", state), null);
                fire(target, on);
            } else {
                reply(c, secret, payload, false, new JSONObject(), "Unsupported");
            }
        } catch (Exception ex) {
            Log.e(TAG, "handle failed", ex);
        }
    }

    private void feedback(String text, long[] buzz) {
        main.post(() -> {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
            try {
                Vibrator v = getSystemService(Vibrator.class);
                if (v != null) v.vibrate(VibrationEffect.createWaveform(buzz, -1));
            } catch (Exception ignored) {}
        });
    }

    private void fire(Device d, boolean on) {
        String button = d.buttonFor(on);
        if (button == null) {
            feedback(d.name + ": no power button chosen", new long[]{0, 400});
            return;
        }
        feedback(d.name + ": sending " + button, new long[]{0, 60});
        irExec.execute(() -> {
            PowerManager.WakeLock wl = getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "openir:send");
            wl.acquire(60000);
            try {
                Sender.send(this, d, button);
                lastCommand = d.name + " " + button + " at " + DateFormat.format("HH:mm:ss", System.currentTimeMillis());
                feedback(d.name + ": sent", new long[]{0, 60, 120, 60});
                if (running) try { getSystemService(NotificationManager.class).notify(1, notif("Last: " + lastCommand)); } catch (Exception ignored) {}
            } catch (Exception e) {
                feedback(d.name + ": failed (" + e.getMessage() + ")", new long[]{0, 400});
            } finally {
                if (wl.isHeld()) wl.release();
            }
        });
    }

    private void reply(WsClient c, String secret, JSONObject req, boolean ok, JSONObject value, String err) throws Exception {
        JSONObject pl = new JSONObject();
        pl.put("action", req.optString("action"));
        pl.put("clientId", req.optString("clientId"));
        pl.put("createdAt", System.currentTimeMillis() / 1000);
        pl.put("deviceId", req.optString("deviceId"));
        pl.put("message", err != null ? err : (ok ? "OK" : "Request failed"));
        pl.put("replyToken", req.optString("replyToken"));
        pl.put("scope", "device");
        pl.put("success", ok);
        pl.put("type", "response");
        pl.put("value", value);
        if (req.has("instanceId")) pl.put("instanceId", req.optString("instanceId"));
        String ps = pl.toString();
        String out = "{\"header\":{\"payloadVersion\":2,\"signatureVersion\":1},\"payload\":" + ps
                + ",\"signature\":{\"HMAC\":\"" + hmac(secret, ps) + "\"}}";
        c.sendText(out);
    }

    @Override
    public void onDestroy() {
        running = false;
        WsClient w = ws; if (w != null) w.close();
        if (worker != null) worker.interrupt();
        try { getSystemService(ConnectivityManager.class).unregisterNetworkCallback(netCb); } catch (Exception ignored) {}
        irExec.shutdown();
        super.onDestroy();
    }
}
