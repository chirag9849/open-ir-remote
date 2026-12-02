package org.openirremote;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Sinric Pro message signatures: HMAC-SHA256 of the payload text with the App Secret, in Base64. */
final class Signature {
    private Signature() {}

    static String hmac(String secret, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] d = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        return android.util.Base64.encodeToString(d, android.util.Base64.NO_WRAP);
    }

    /**
     * True when GOT is the signature of the payload in the raw message RAW. The payload is signed as
     * the server sent it, so it is cut out of the raw text: from after "payload": up to ,"signature".
     * Compared in constant time.
     */
    static boolean valid(String secret, String raw, String got) throws Exception {
        int b = raw.indexOf("\"payload\":");
        int e = raw.indexOf(",\"signature\"", b);
        if (b < 0 || e < 0) return false;
        return MessageDigest.isEqual(hmac(secret, raw.substring(b + 10, e)).getBytes(StandardCharsets.UTF_8),
                got.getBytes(StandardCharsets.UTF_8));
    }
}
