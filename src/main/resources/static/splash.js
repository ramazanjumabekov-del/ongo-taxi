(() => {
    const splash = document.getElementById("ongo-splash");
    if (!splash) return;

    window.setTimeout(() => {
        splash.classList.add("is-leaving");
        splash.setAttribute("aria-hidden", "true");
        window.setTimeout(() => splash.remove(), 320);
    }, 900);
})();
