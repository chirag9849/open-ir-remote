package android.util;

/** Test stand-in for Android's Base64, only what the app uses. Never packaged into the APK. */
public final class Base64 {
    public static final int NO_WRAP = 2;

    private Base64() {}

    public static String encodeToString(byte[] input, int flags) {
        return java.util.Base64.getEncoder().encodeToString(input);
    }
}
