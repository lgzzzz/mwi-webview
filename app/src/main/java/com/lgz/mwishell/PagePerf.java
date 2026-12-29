package com.lgz.mwishell;

import android.util.Log;
import android.webkit.WebView;

import org.json.JSONArray;

/**
 * Read-only Navigation Timing / Resource Timing diagnostics for the main game page.
 *
 * <p>This never touches the page's scripts or the userscript bridge: it only evaluates a
 * small self-contained expression in the current document and logs the result. All work
 * is asynchronous on the WebView's JS/renderer threads; the Java callback runs on the UI
 * thread and only formats a log line.</p>
 */
final class PagePerf {

    private static final int MAX_LOG_CHARS = 4000;

    private static final String SCRIPT =
            "(function(){try{"
            + "var p=window.performance;"
            + "if(!p){return JSON.stringify({error:'no-performance'});}"
            + "if(!document){return JSON.stringify({error:'no-document'});}"
            + "function ms(v){v=Number(v);return isFinite(v)&&v>0?Math.round(v):0;}"
            + "var nav={};"
            + "try{"
            + "var list=p.getEntriesByType?p.getEntriesByType('navigation'):null;"
            + "var n=list&&list.length?list[0]:null;"
            + "if(n){"
            + "nav={responseStart:ms(n.responseStart),responseEnd:ms(n.responseEnd),"
            + "domInteractive:ms(n.domInteractive),dcl:ms(n.domContentLoadedEventEnd),"
            + "loadStart:ms(n.loadEventStart),loadEnd:ms(n.loadEventEnd),"
            + "transferSize:ms(n.transferSize)};"
            + "}else if(p.timing){"
            + "var t=p.timing;var s=t.navigationStart||0;"
            + "nav={responseStart:ms(t.responseStart-s),responseEnd:ms(t.responseEnd-s),"
            + "domInteractive:ms(t.domInteractive-s),dcl:ms(t.domContentLoadedEventEnd-s),"
            + "loadStart:ms(t.loadEventStart-s),loadEnd:ms(t.loadEventEnd-s),transferSize:0};"
            + "}"
            + "}catch(e){nav={};}"
            + "var r=[];"
            + "try{r=p.getEntriesByType?p.getEntriesByType('resource'):[];}catch(e2){r=[];}"
            + "var top=[];"
            + "try{"
            + "top=r.slice().sort(function(a,b){return (b.duration||0)-(a.duration||0);})"
            + ".slice(0,5).map(function(e){"
            + "var u=String(e.name||'');var q=u.indexOf('?');if(q>=0){u=u.slice(0,q);}"
            + "if(u.length>120){u=u.slice(0,120);}"
            + "return {u:u,t:Math.round(e.startTime||0),d:Math.round(e.duration||0),"
            + "i:String(e.initiatorType||'')};});"
            + "}catch(e3){top=[];}"
            + "var now=0;try{now=Math.round(p.now?p.now():0);}catch(e4){}"
            + "return JSON.stringify({readyState:String(document.readyState||''),now:now,"
            + "nav:nav,resCount:r.length,top:top});"
            + "}catch(e){return '{}';}})()";

    private PagePerf() {
    }

    /**
     * Evaluates the timing probe against {@code view} and logs
     * {@code [perf] <phase> <json>} under {@code tag}. Safe for null/destroyed views.
     */
    static void log(WebView view, String phase, String tag) {
        if (view == null) {
            return;
        }
        final String label = phase == null ? "" : phase;
        try {
            view.evaluateJavascript(SCRIPT, value -> {
                try {
                    String text = unquote(value);
                    if (text == null) {
                        text = "";
                    }
                    if (text.length() > MAX_LOG_CHARS) {
                        text = text.substring(0, MAX_LOG_CHARS) + "…";
                    }
                    Log.i(tag, "[perf] " + label + " " + text);
                } catch (Throwable ignored) {
                    // Diagnostics must never affect the page or the app.
                }
            });
        } catch (Throwable t) {
            try {
                Log.w(tag, "[perf] " + label + " evaluateJavascript failed", t);
            } catch (Throwable ignored) {
            }
        }
    }

    /** evaluateJavascript returns a JSON-encoded value; our script returns a JSON string. */
    private static String unquote(String raw) {
        if (raw == null) {
            return "";
        }
        try {
            JSONArray wrapper = new JSONArray("[" + raw + "]");
            return wrapper.optString(0, "");
        } catch (Throwable t) {
            return raw;
        }
    }
}
