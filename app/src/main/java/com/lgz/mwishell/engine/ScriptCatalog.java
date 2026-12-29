package com.lgz.mwishell.engine;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The six userscript sources.
 *
 * <p>Since 1.2.0 the actual script bodies are bundled in the APK
 * ({@code assets/scripts/<id>.user.js} plus {@code assets/scripts/require-map.txt} for the
 * {@code @require} bodies) and seeded into the store by {@link BuiltinSeeder}. This
 * catalog keeps the display metadata and the source {@code @updateURL} /
 * {@code @downloadURL} values (exposed to scripts through GM_info and shown as the
 * script source); order here is the execution order passed to the page bootstrap and
 * the display order in the UI.</p>
 */
public final class ScriptCatalog {

    /** @run-at default when a script metadata block omits it. */
    public static final String DEFAULT_RUN_AT = "document-idle";

    public static final class Source {
        public final String id;
        public final String name;
        public final String updateUrl;
        public final String downloadUrl;
        public final String notice;

        Source(String id, String name, String updateUrl, String downloadUrl, String notice) {
            this.id = id;
            this.name = name;
            this.updateUrl = updateUrl;
            this.downloadUrl = downloadUrl;
            this.notice = notice;
        }
    }

    public static final String RANGED_NOTICE =
            "Ranged Way Idle 头部声明与 MWITools >= 26.4 存在已知兼容问题（作者暂不修复）。默认保持启用，可在脚本管理中自行停用其一。";

    public static final List<Source> SOURCES = Collections.unmodifiableList(Arrays.asList(
            new Source("edible", "[银河奶牛]食用工具",
                    "https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/499963/%5B%E9%93%B6%E6%B2%B3%E5%A5%B6%E7%89%9B%5D%E9%A3%9F%E7%94%A8%E5%B7%A5%E5%85%B7.meta.js",
                    "https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/499963/%5B%E9%93%B6%E6%B2%B3%E5%A5%B6%E7%89%9B%5D%E9%A3%9F%E7%94%A8%E5%B7%A5%E5%85%B7.user.js",
                    null),
            new Source("labyrinth", "迷宫胜率计算器",
                    "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/566829/%E8%BF%B7%E5%AE%AB%E8%83%9C%E7%8E%87%E8%AE%A1%E7%AE%97%E5%99%A8.meta.js",
                    "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/566829/%E8%BF%B7%E5%AE%AB%E8%83%9C%E7%8E%87%E8%AE%A1%E7%AE%97%E5%99%A8.user.js",
                    null),
            new Source("combat-bridge", "新战斗模拟数据助手",
                    "https://mwisim.org/scripts/combat-data-bridge.user.js",
                    "https://mwisim.org/scripts/combat-data-bridge.user.js",
                    null),
            new Source("mwitools", "MWITools",
                    "https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/494467/MWITools.meta.js",
                    "https://js.nainai.eu.org/proxy/https://update.greasyfork.org/scripts/494467/MWITools.user.js",
                    null),
            new Source("ranged", "Ranged Way Idle",
                    "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.meta.js",
                    "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.user.js",
                    RANGED_NOTICE),
            new Source("sunny", "Sunny's MWI 增强",
                    "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/577171/Sunny%27s%20MWI%20%E5%A2%9E%E5%BC%BA.meta.js",
                    "https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/577171/Sunny%27s%20MWI%20%E5%A2%9E%E5%BC%BA.user.js",
                    null)
    ));

    private ScriptCatalog() {
    }

    public static Source byId(String id) {
        if (id == null) {
            return null;
        }
        for (Source s : SOURCES) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return null;
    }

    public static List<String> ids() {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (Source s : SOURCES) {
            out.add(s.id);
        }
        return out;
    }
}
