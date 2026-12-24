package com.lgz.mwishell.engine;

/** A userscript menu command registered from the page via GM_registerMenuCommand. */
public final class MenuCommand {
    public final String id;
    public final String scriptId;
    public final String label;

    public MenuCommand(String id, String scriptId, String label) {
        this.id = id;
        this.scriptId = scriptId;
        this.label = label;
    }

    @Override
    public String toString() {
        return "MenuCommand{id='" + id + "', scriptId='" + scriptId + "', label='" + label + "'}";
    }
}
