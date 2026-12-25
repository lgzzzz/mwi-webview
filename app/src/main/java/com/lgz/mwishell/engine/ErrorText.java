package com.lgz.mwishell.engine;

/** Formats exceptions for {@link RefreshResult#errors} / seed diagnostics. */
final class ErrorText {

    private ErrorText() {
    }

    static String describe(Throwable t) {
        if (t == null) {
            return "unknown error";
        }
        String m = t.getMessage();
        String cls = t.getClass().getSimpleName();
        if (m == null || m.isEmpty()) {
            return cls;
        }
        if (t instanceof IllegalArgumentException) {
            return m;
        }
        return m + " (" + cls + ")";
    }
}
