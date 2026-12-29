// Material styles sequence diagram arrowheads via `#arrowhead`, but recent mermaid 11 releases prefix this id with
// the diagram id. The arrowheads thus keep a fixed dark color, which is hardly visible in dark mode. Diagrams are
// rendered into a closed shadow root, so extra.css can not reach them. Instead, we extend the CSS passed to mermaid.
// Can be removed once the material theme matches the prefixed id.
(() => {
    const css = '[id$="-arrowhead"] path{fill:var(--md-mermaid-sequence-message-line-color)!important;stroke:none!important}';

    const patch = mermaid => {
        const initialize = mermaid.initialize.bind(mermaid);
        mermaid.initialize = config => initialize({...config, themeCSS: (config.themeCSS || "") + css});
        return mermaid;
    };

    if (window.mermaid?.initialize) {
        patch(window.mermaid);
        return;
    }

    // the theme loads mermaid on demand, so patch it upon assignment
    let instance;
    Object.defineProperty(window, "mermaid", {
        configurable: true,
        get: () => instance,
        set: value => { instance = value?.initialize ? patch(value) : value; }
    });
})();
