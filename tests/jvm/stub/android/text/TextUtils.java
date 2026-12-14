package android.text;
// Test-only stand-in for Android's TextUtils, used by the MP4 reader on the JVM.
public class TextUtils {
    public static String join(CharSequence delimiter, Iterable<?> tokens) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Object t : tokens) { if (!first) sb.append(delimiter); sb.append(t); first = false; }
        return sb.toString();
    }
    public static String join(CharSequence delimiter, Object[] tokens) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.length; i++) { if (i > 0) sb.append(delimiter); sb.append(tokens[i]); }
        return sb.toString();
    }
    public static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; }
    public static boolean equals(CharSequence a, CharSequence b) { return a == null ? b == null : a.equals(b); }
}
