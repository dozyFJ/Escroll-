package app.escroll.browser;

import android.webkit.WebView;
import android.webkit.ValueCallback;

final class PageElements {
    private PageElements() {}

    static void pick(WebView web) {
        web.evaluateJavascript("""
                (() => {
                    const state = window.__escrollPageElements ||
                            (window.__escrollPageElements = { hidden: [], pick: null });
                    if (state.pick) window.removeEventListener('click', state.pick, true);
                    state.pick = (event) => {
                        window.removeEventListener('click', state.pick, true);
                        state.pick = null;
                        const target = event.target;
                        if (!(target instanceof Element) || target === document.body ||
                                target === document.documentElement) return;
                        event.preventDefault();
                        event.stopImmediatePropagation();
                        let selected = target.closest('dialog[open], [role="dialog"], [aria-modal="true"]');
                        if (!selected) {
                            for (let node = target; node && node !== document.body; node = node.parentElement) {
                                if (getComputedStyle(node).position === 'fixed') {
                                    selected = node;
                                    break;
                                }
                            }
                        }
                        if (!selected) selected = target;
                        if (selected === document.body || selected === document.documentElement ||
                                !selected.style) return;
                        state.hidden.push({
                            node: selected,
                            display: selected.style.getPropertyValue('display'),
                            priority: selected.style.getPropertyPriority('display')
                        });
                        selected.style.setProperty('display', 'none', 'important');
                    };
                    window.addEventListener('click', state.pick, true);
                })();
                """, null);
    }

    static void restoreLast(WebView web, ValueCallback<String> result) {
        web.evaluateJavascript("""
                (() => {
                    const state = window.__escrollPageElements;
                    if (!state) return false;
                    if (state.pick) window.removeEventListener('click', state.pick, true);
                    state.pick = null;
                    const entry = state.hidden.pop();
                    if (!entry || !entry.node.isConnected) return false;
                    if (entry.display) entry.node.style.setProperty('display', entry.display, entry.priority);
                    else entry.node.style.removeProperty('display');
                    return true;
                })();
                """, result);
    }
}
