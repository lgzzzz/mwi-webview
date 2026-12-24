package com.lgz.mwishell.engine;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compares two userscript version strings.
 *
 * <p>Versions are split into numeric and alphabetic tokens (".", "-", "_", "+" and
 * whitespace are separators). Numeric tokens are compared as integers, alphabetic tokens
 * case-insensitively. An alphabetic token after an equal numeric prefix marks a pre-release
 * (e.g. {@code 1.0.0-beta &lt; 1.0.0}); trailing zero numeric tokens are ignored so
 * {@code 1.0} equals {@code 1.0.0}. Build metadata after "+" is ignored.</p>
 *
 * <p>The six current sources use purely numeric versions ({@code 0.515}, {@code 26.4.25},
 * ...); the extra rules just keep the comparator well behaved for ordinary greasyfork
 * version schemes.</p>
 */
public final class VersionComparator {

    private VersionComparator() {
    }

    /**
     * @return negative if a &lt; b, zero if equal, positive if a &gt; b.
     */
    public static int compare(String a, String b) {
        String sa = normalize(a);
        String sb = normalize(b);
        if (sa.equals(sb)) {
            return 0;
        }
        List<String> ta = tokenize(sa);
        List<String> tb = tokenize(sb);
        int n = Math.max(ta.size(), tb.size());
        for (int i = 0; i < n; i++) {
            boolean hasA = i < ta.size();
            boolean hasB = i < tb.size();
            if (hasA && hasB) {
                String x = ta.get(i);
                String y = tb.get(i);
                boolean nx = isNumeric(x);
                boolean ny = isNumeric(y);
                if (nx && ny) {
                    int c = new BigInteger(x).compareTo(new BigInteger(y));
                    if (c != 0) {
                        return c < 0 ? -1 : 1;
                    }
                } else if (nx != ny) {
                    // A numeric token sorts after an alphabetic token.
                    return nx ? 1 : -1;
                } else {
                    int c = x.compareToIgnoreCase(y);
                    if (c != 0) {
                        return c < 0 ? -1 : 1;
                    }
                }
            } else if (hasA) {
                if (isAlphabetic(ta.get(i))) {
                    return -1; // "1.0.0-beta" is older than "1.0.0"
                }
                if (remainingAllZero(ta, i)) {
                    continue; // "1.0.0.0" == "1.0.0"
                }
                return 1;
            } else {
                if (isAlphabetic(tb.get(i))) {
                    return 1;
                }
                if (remainingAllZero(tb, i)) {
                    continue;
                }
                return -1;
            }
        }
        return 0;
    }

    public static boolean isNewer(String candidate, String installed) {
        return compare(candidate, installed) > 0;
    }

    private static String normalize(String v) {
        if (v == null) {
            return "0";
        }
        String s = v.trim();
        if (s.isEmpty()) {
            return "0";
        }
        // Drop semver build metadata.
        int plus = s.indexOf('+');
        if (plus >= 0) {
            s = s.substring(0, plus);
        }
        // Tolerate a leading "v".
        if (s.length() > 1 && (s.charAt(0) == 'v' || s.charAt(0) == 'V')
                && Character.isDigit(s.charAt(1))) {
            s = s.substring(1);
        }
        return s.toLowerCase(Locale.ROOT);
    }

    private static List<String> tokenize(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean curDigit = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                boolean digit = Character.isDigit(c);
                if (cur.length() > 0 && digit != curDigit) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                cur.append(c);
                curDigit = digit;
            } else {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }

    private static boolean isNumeric(String token) {
        return !token.isEmpty() && Character.isDigit(token.charAt(0));
    }

    private static boolean isAlphabetic(String token) {
        return !token.isEmpty() && Character.isLetter(token.charAt(0));
    }

    private static boolean remainingAllZero(List<String> tokens, int from) {
        for (int i = from; i < tokens.size(); i++) {
            String t = tokens.get(i);
            if (isAlphabetic(t)) {
                return false;
            }
            if (new BigInteger(t).signum() != 0) {
                return false;
            }
        }
        return true;
    }
}
