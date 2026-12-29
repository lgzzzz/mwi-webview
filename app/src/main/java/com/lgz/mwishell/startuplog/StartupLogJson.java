package com.lgz.mwishell.startuplog;

import com.lgz.mwishell.StartupTrace;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Pure-JVM JSON serializer for one startup-log event.
 *
 * <p>The server rejects unknown fields, oversized strings and bodies over 64 KiB,
 * so every string is bounded here and the whole payload is checked against the
 * same byte limit. No Android or org.json dependency is used, which keeps this
 * class covered by plain JUnit tests.</p>
 */
final class StartupLogJson {

    static final int SCHEMA_VERSION = 1;
    static final int MAX_EVENT_BYTES = 64 * 1024;
    static final int MAX_STEPS = 64;
    static final int MAX_STEP_ID_LENGTH = 64;
    static final int MAX_STEP_LABEL_LENGTH = 160;
    static final int MAX_STEP_DETAIL_LENGTH = 256;
    static final int MAX_TEXT_LENGTH = 64;

    private static final int FALLBACK_MAX_STEPS = 32;
    private static final int FALLBACK_MAX_LABEL_LENGTH = 64;
    private static final int FALLBACK_MAX_DETAIL_LENGTH = 64;

    private StartupLogJson() {
    }

    static String buildEvent(String sessionId, long seq, String kind, String reason,
                             long sentAtEpochMs, long startedAtEpochMs,
                             String versionName, int versionCode,
                             String manufacturer, String model, String androidRelease, int sdkInt,
                             StartupTrace.Snapshot snapshot) {
        String event = buildEvent(sessionId, seq, kind, reason, sentAtEpochMs, startedAtEpochMs,
                versionName, versionCode, manufacturer, model, androidRelease, sdkInt, snapshot,
                MAX_STEPS, MAX_STEP_LABEL_LENGTH, MAX_STEP_DETAIL_LENGTH);
        if (utf8Length(event) <= MAX_EVENT_BYTES) {
            return event;
        }
        // Pathological traces with many long step details can exceed the server
        // limit even after field-level truncation; keep the event valid and small.
        return buildEvent(sessionId, seq, kind, reason, sentAtEpochMs, startedAtEpochMs,
                versionName, versionCode, manufacturer, model, androidRelease, sdkInt, snapshot,
                FALLBACK_MAX_STEPS, FALLBACK_MAX_LABEL_LENGTH, FALLBACK_MAX_DETAIL_LENGTH);
    }

    private static String buildEvent(String sessionId, long seq, String kind, String reason,
                                     long sentAtEpochMs, long startedAtEpochMs,
                                     String versionName, int versionCode,
                                     String manufacturer, String model, String androidRelease, int sdkInt,
                                     StartupTrace.Snapshot snapshot,
                                     int maxSteps, int maxLabelLength, int maxDetailLength) {
        StringBuilder out = new StringBuilder(1024);
        out.append("{\"schemaVersion\":").append(SCHEMA_VERSION)
                .append(",\"sessionId\":").append(quote(limit(sessionId, MAX_TEXT_LENGTH)))
                .append(",\"seq\":").append(seq)
                .append(",\"kind\":").append(quote(limit(kind, 16)))
                .append(",\"sentAtEpochMs\":").append(sentAtEpochMs)
                .append(",\"reason\":").append(quote(limit(reason, 32)))
                .append(",\"app\":{\"versionName\":")
                .append(quote(metaText(versionName)))
                .append(",\"versionCode\":").append(clamp(versionCode, 1, 2147483647)).append('}')
                .append(",\"device\":{\"manufacturer\":")
                .append(quote(metaText(manufacturer)))
                .append(",\"model\":").append(quote(metaText(model)))
                .append(",\"androidRelease\":")
                .append(quote(metaText(androidRelease)))
                .append(",\"sdkInt\":").append(clamp(sdkInt, 1, 1000)).append('}')
                .append(",\"trace\":{\"startedAtEpochMs\":").append(startedAtEpochMs)
                .append(",\"startedAtMs\":").append(snapshot.startedAtMs)
                .append(",\"finishedAtMs\":").append(snapshot.finishedAtMs)
                .append(",\"completed\":").append(snapshot.completed)
                .append(",\"totalMs\":").append(snapshot.totalMs)
                .append(",\"steps\":[");
        if (snapshot.steps != null) {
            List<StartupTrace.Step> steps = snapshot.steps;
            int count = Math.min(steps.size(), maxSteps);
            for (int i = 0; i < count; i++) {
                StartupTrace.Step step = steps.get(i);
                if (step == null) {
                    continue;
                }
                if (out.charAt(out.length() - 1) != '[') {
                    out.append(',');
                }
                String id = stepId(step.id);
                String label = safeText(step.label, maxLabelLength);
                if (isBlankText(label)) {
                    label = id;
                }
                String detail = safeText(step.detail, maxDetailLength);
                String status = step.status == null ? StartupTrace.Status.PENDING.name()
                        : step.status.name();
                out.append("{\"id\":").append(quote(id))
                        .append(",\"label\":").append(quote(label))
                        .append(",\"background\":").append(step.background)
                        .append(",\"status\":").append(quote(status))
                        .append(",\"startedAtMs\":").append(step.startedAtMs)
                        .append(",\"endedAtMs\":").append(step.endedAtMs)
                        .append(",\"detail\":")
                        .append(quote(detail))
                        .append('}');
            }
        }
        out.append("]}}");
        return out.toString();
    }

    /** Bounds a string to a maximum of Unicode code points, appending an ellipsis on truncation. */
    static String limit(String value, int maxCodePoints) {
        if (value == null) {
            return "";
        }
        if (maxCodePoints <= 0) {
            return "";
        }
        int count = value.codePointCount(0, value.length());
        if (count <= maxCodePoints) {
            return value;
        }
        int end = value.offsetByCodePoints(0, maxCodePoints - 1);
        return value.substring(0, end) + "…";
    }

    /** Replaces control characters with spaces and unpaired surrogates with U+FFFD. */
    private static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        int index = 0;
        while (index < value.length()) {
            int codePoint = value.codePointAt(index);
            index += Character.charCount(codePoint);
            if (codePoint < 0x20 || codePoint == 0x7F) {
                out.append(' ');
            } else if (codePoint >= 0xD800 && codePoint <= 0xDFFF) {
                out.append('\uFFFD');
            } else {
                out.appendCodePoint(codePoint);
            }
        }
        return out.toString();
    }

    private static String safeText(String value, int maxCodePoints) {
        return limit(sanitize(value), maxCodePoints);
    }

    /** Server metadata fields must be non-blank; unknown values use a visible fallback. */
    private static String metaText(String value) {
        String clean = limit(sanitize(value), MAX_TEXT_LENGTH);
        if (isBlankText(clean)) {
            return "unknown";
        }
        return clean.trim();
    }

    /**
     * Server step ids are restricted to [A-Za-z0-9_.:-] and at most 64 characters.
     * Real ids are unchanged; unexpected characters are replaced with '_'.
     */
    private static String stepId(String value) {
        if (value == null) {
            return "step";
        }
        StringBuilder out = new StringBuilder(MAX_STEP_ID_LENGTH);
        int index = 0;
        while (index < value.length() && out.length() < MAX_STEP_ID_LENGTH) {
            int codePoint = value.codePointAt(index);
            index += Character.charCount(codePoint);
            boolean allowed = (codePoint >= 'A' && codePoint <= 'Z')
                    || (codePoint >= 'a' && codePoint <= 'z')
                    || (codePoint >= '0' && codePoint <= '9')
                    || codePoint == '_' || codePoint == '.' || codePoint == ':'
                    || codePoint == '-';
            out.append(allowed ? (char) codePoint : '_');
        }
        return out.length() == 0 ? "step" : out.toString();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Matches the server's Unicode-aware "must contain non-whitespace" rule. */
    private static boolean isBlankText(String value) {
        if (value == null) {
            return true;
        }
        int index = 0;
        while (index < value.length()) {
            int codePoint = value.codePointAt(index);
            index += Character.charCount(codePoint);
            if (!(Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)
                    || codePoint == 0x85)) {
                return false;
            }
        }
        return true;
    }

    /** Quotes a string as a JSON string; unpaired surrogates become U+FFFD. */
    static String quote(String value) {
        if (value == null) {
            return "\"\"";
        }
        StringBuilder out = new StringBuilder(value.length() + 2);
        out.append('"');
        int index = 0;
        while (index < value.length()) {
            int codePoint = value.codePointAt(index);
            index += Character.charCount(codePoint);
            switch (codePoint) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\b':
                    out.append("\\b");
                    break;
                case '\f':
                    out.append("\\f");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (codePoint >= 0xD800 && codePoint <= 0xDFFF) {
                        out.append('\uFFFD');
                    } else if (codePoint < 0x20 || codePoint == 0x2028 || codePoint == 0x2029) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", codePoint));
                    } else {
                        out.appendCodePoint(codePoint);
                    }
                    break;
            }
        }
        out.append('"');
        return out.toString();
    }

    private static int utf8Length(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length;
    }
}
