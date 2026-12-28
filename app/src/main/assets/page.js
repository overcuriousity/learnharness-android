({ width, css }) => {
	// Demos inside the page are the page's own business.
	if (window.top !== window) return;

	const always = `
		/* The app has no microphone and no folder picker. */
		[data-testid="dictation-toggle"], [data-testid="side-dictation-toggle"],
		[role="menu"][aria-label="Extract files into the graph"] > [role="menuitem"]:nth-of-type(2) { display: none !important; }
		/* Starts whenever the page shows its Settings entry; see below. */
		@keyframes lh-app-entry { to { outline-offset: 0; } }
		html [data-testid="settings-entry"] { animation: lh-app-entry 1ms !important; }`;
	for (const text of [css, always]) {
		if (!text) continue;
		const sheet = new CSSStyleSheet();
		sheet.replaceSync(text);
		document.adoptedStyleSheets.push(sheet);
	}

	// ---- Page width. The page has more than one viewport tag, and the last one counts.

	const setWidth = () => {
		const content = `width=${width}`;
		for (const tag of document.querySelectorAll("meta[name=viewport]")) if (tag.content !== content) tag.content = content;
	};
	window.__lhApp = { setWidth(value) { width = value; setWidth(); } };

	// ---- The page's light colours are the ones that suit paper.

	const setLight = () => {
		const { classList } = document.documentElement;
		if (css && classList.contains("dark")) classList.replace("dark", "light");
	};

	// Watching only these two keeps the script idle while an answer comes in word by word.
	const onHead = new MutationObserver(setWidth);
	const onRoot = new MutationObserver(() => {
		setLight();
		if (!document.head) return;
		onHead.observe(document.head, { childList: true, subtree: true, attributes: true, attributeFilter: ["content"] });
		setWidth();
	});
	const start = () => {
		onRoot.observe(document.documentElement, { childList: true, attributes: true, attributeFilter: ["class"] });
		setLight();
	};
	if (document.documentElement) start();
	else new MutationObserver((_, observer) => { observer.disconnect(); start(); }).observe(document, { childList: true });

	// ---- "App settings" below the page's own Settings entry, whenever that is shown.

	// The page comes from the server as finished HTML that React then takes over, and React
	// throws it away if anything was added before. It leaves its mark on what it has taken over.
	const takenOver = (element) => Object.keys(element).some((key) => key.startsWith("__react"));
	document.addEventListener("animationstart", ({ animationName, target }) => {
		if (animationName === "lh-app-entry") addEntry(target, 50);
	});
	const addEntry = (target, tries) => {
		if (!target.isConnected || target.nextElementSibling?.hasAttribute("data-lh-app")) return;
		if (tries && !takenOver(target)) return void setTimeout(addEntry, 100, target, tries - 1);
		const entry = target.cloneNode(true);
		entry.removeAttribute("data-testid");
		entry.setAttribute("data-lh-app", "");
		const label = [...entry.childNodes].findLast((node) => node.nodeType === Node.TEXT_NODE);
		if (label) label.data = "App settings";
		else entry.textContent = "App settings";
		entry.addEventListener("click", () => window.lhApp?.postMessage(JSON.stringify({ type: "settings" })));
		target.after(entry);
	};

	// ---- The server refuses some or all requests if it doesn't expect this address. The page
	// itself loads all the same, so ask. The second address doesn't exist and changes nothing.

	const refused = async (address, options) => (await fetch(address, { cache: "no-store", ...options })).status === 403;
	const checkAddress = async () => {
		if ((await refused("/api/chats")) || (await refused("/api/app-address-check", { method: "POST" })))
			window.lhApp?.postMessage(JSON.stringify({ type: "refused" }));
	};
	addEventListener("load", () => checkAddress().catch(() => {}), { once: true });

	if (!css) return;

	// ---- What styling can't reach: scripted movement, and text painted on a canvas.

	const matchMedia = window.matchMedia.bind(window);
	window.matchMedia = (query) => matchMedia(/prefers-reduced-motion:\s*reduce/.test(query) ? "all" : query);

	for (const type of [window.CanvasRenderingContext2D, window.OffscreenCanvasRenderingContext2D]) {
		if (!type) continue;
		const { fillText } = type.prototype;
		type.prototype.fillText = function (...text) {
			const colour = this.fillStyle;
			this.fillStyle = "#000";
			fillText.apply(this, text);
			this.fillStyle = colour;
		};
	}
}
