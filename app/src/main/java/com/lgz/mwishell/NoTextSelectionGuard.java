package com.lgz.mwishell;

/**
 * Runtime-owned page guard that disables long-press text selection / copy and
 * the link/image context menu on the game page (1.1.6).
 *
 * <p>Injected by the main WebView's {@code onPageCommitVisible} and
 * {@code onPageFinished} callbacks. It adds one idempotent {@code <style>}
 * (user-select / touch-callout none on every element that is not an input,
 * textarea or contenteditable region) and capture-phase {@code selectstart},
 * {@code contextmenu} and {@code dragstart} listeners that call
 * preventDefault for non-editable targets only. Inputs, textareas and
 * contenteditable areas therefore keep the system selection / paste UI.</p>
 *
 * <p>The injected script is self-contained and does not touch the engine,
 * {@code __mwiShellHost}, {@code __mwiShellRuntime} or the at-top probe. Its
 * globals are prefixed with {@code __mwiShell}. It is safe to inject more than
 * once (the style is checked by id and the listeners are installed once per
 * document).</p>
 */
final class NoTextSelectionGuard {

    private NoTextSelectionGuard() {
    }

    static final String INJECTION_JS = """
            (function(){
            if(window!==window.top)return;
            var w=window,d=document;
            try{
            var CSS='*:not(input):not(textarea):not([contenteditable]){-webkit-user-select:none!important;user-select:none!important;-webkit-touch-callout:none!important;}'+
            'input,textarea,[contenteditable]:not([contenteditable=false]){-webkit-user-select:text!important;user-select:text!important;-webkit-touch-callout:default!important;}'+
            '[contenteditable]:not([contenteditable=false]) *{-webkit-user-select:text!important;user-select:text!important;-webkit-touch-callout:default!important;}';
            function ensureStyle(){
            try{
            if(d.getElementById('mwi-shell-no-select-style'))return;
            var st=d.createElement('style');
            st.id='mwi-shell-no-select-style';
            st.textContent=CSS;
            var parent=d.head||d.documentElement;
            if(!parent)return;
            parent.appendChild(st);
            }catch(e){}
            }
            ensureStyle();
            if(w.__mwiShellLongPressGuardInstalled)return;
            w.__mwiShellLongPressGuardInstalled=true;
            function isEditable(t){
            var el=t;
            try{
            if(el&&el.nodeType!==1)el=el.parentElement;
            while(el&&el.nodeType===1){
            var tag=el.tagName?el.tagName.toLowerCase():'';
            if(tag==='input'||tag==='textarea')return true;
            if(el.isContentEditable)return true;
            var ce=el.getAttribute?el.getAttribute('contenteditable'):null;
            if(ce!==null&&ce!=='false')return true;
            el=el.parentElement;
            }
            }catch(e){}
            return false;
            }
            function guard(e){
            try{
            if(isEditable(e.target))return;
            if(e.cancelable!==false)e.preventDefault();
            }catch(err){}
            }
            d.addEventListener('selectstart',guard,true);
            d.addEventListener('contextmenu',guard,true);
            d.addEventListener('dragstart',guard,true);
            w.addEventListener('pageshow',function(){ensureStyle();});
            }catch(e){}
            })();
            """;
}
