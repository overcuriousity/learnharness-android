// Look check: opens a real LearnHarness in Chromium the way the app's web view
// does and checks what must hold on e-paper. Screenshots land in look/out.
//
//   node look/look.mjs <LearnHarness folder with a production build>
import { spawn } from "node:child_process";
import fs from "node:fs";
import { createRequire } from "node:module";
import os from "node:os";
import path from "node:path";

const { chromium } = createRequire(import.meta.url)("playwright");
const here = import.meta.dirname;
const learnHarness = path.resolve(process.argv[2] ?? "../learnharness");
const assets = path.join(here, "../app/src/main/assets");
const out = path.join(here, "out");
fs.mkdirSync(out, { recursive: true });

// The same as buildPageScript in the app.
const pageScript = (width, look) =>
	`(${fs.readFileSync(`${assets}/page.js`, "utf8")})(${JSON.stringify({ width, css: look ? fs.readFileSync(`${assets}/eink.css`, "utf8") : null })});`;

const problems = [];
const expect = (ok, text) => { if (!ok) { problems.push(text); console.log(`FAIL ${text}`); } };

// ---- LearnHarness with its own sample data, one open question and one wrong answer

const run = fs.mkdtempSync(path.join(os.tmpdir(), "look-"));
const data = `${run}/data`;
fs.cpSync(`${learnHarness}/tests/fixtures/golden-data`, data, { recursive: true });
const CHAT = "chat_mv27rrra_feff23b6";
const chat = JSON.parse(fs.readFileSync(`${data}/chats/${CHAT}.json`, "utf8"));
function saveChat(id, title, change) {
	const copy = structuredClone(chat);
	change(copy);
	fs.writeFileSync(`${data}/chats/${id}.json`, JSON.stringify({ ...copy, id, title }));
}
saveChat("chat_look_open", "Question open", (copy) => {
	const asked = copy.messages.find((m) => m.content?.some?.((part) => part.name === "ask_user_question"));
	copy.messages.push({
		...asked,
		timestamp: (copy.messages.at(-1).timestamp ?? Date.now()) + 1,
		content: asked.content.filter((part) => part.name === "ask_user_question").map((part) => ({ ...part, id: "call_look" })),
	});
});
saveChat("chat_look_answered", "Questions answered", (copy) => {
	const quizzes = copy.messages.filter((m) => m.role === "toolResult" && m.details?.kind === "quiz" && m.details.answers?.length);
	const { details } = quizzes[0];
	const wrong = details.options.find((option) => !details.correctIndices.includes(option.index));
	details.answers = [{ ...details.answers[0], index: wrong.index, label: wrong.label }];
	details.isCorrect = false;
});

const port = 3000 + Math.floor(Math.random() * 5000);
const origin = `http://127.0.0.1:${port}`;
const serve = (port, publicOrigin) => spawn(process.execPath, ["node_modules/next/dist/bin/next", "start", "--hostname", "127.0.0.1", "--port", String(port)], {
	cwd: learnHarness,
	stdio: "ignore",
	env: { ...process.env, NODE_ENV: "production", LH_DATA_DIR: data, LH_AUTH_FILE: `${run}/auth.json`, LH_PUBLIC_ORIGIN: publicOrigin, LH_LOGIN: "off", LH_IGNORE_ENV_KEYS: "1", NEXT_TELEMETRY_DISABLED: "1" },
});
const servers = [serve(port, origin), serve(port + 1, "https://another.example")];
const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

// ---- What runs in the page

/** Runs before the app's script: notes every frame's background, every canvas text, every message to the app. */
function record() {
	const seen = (window.__look = { backgrounds: [], texts: [], messages: [] });
	window.lhApp = { postMessage: (text) => seen.messages.push(text) };
	for (const type of [CanvasRenderingContext2D, window.OffscreenCanvasRenderingContext2D]) {
		if (!type) continue;
		const original = type.prototype.fillText;
		type.prototype.fillText = function (text, ...rest) {
			seen.texts.push({ text, color: this.fillStyle });
			return original.call(this, text, ...rest);
		};
	}
	const frame = () => {
		if (document.body) seen.backgrounds.push(getComputedStyle(document.body).backgroundColor, getComputedStyle(document.documentElement).backgroundColor);
		if (seen.backgrounds.length < 400) requestAnimationFrame(frame);
	};
	requestAnimationFrame(frame);
}

/** Everything on the page that e-paper can't show well. */
function inspect() {
	const canvas = new OffscreenCanvas(1, 1).getContext("2d", { willReadFrequently: true });
	const known = new Map();
	const rgba = (color) => {
		if (!known.has(color)) {
			canvas.clearRect(0, 0, 1, 1);
			canvas.fillStyle = color;
			canvas.fillRect(0, 0, 1, 1);
			const [r, g, b, a] = canvas.getImageData(0, 0, 1, 1).data;
			known.set(color, [r, g, b, a / 255]);
		}
		return known.get(color);
	};
	const over = ([r, g, b, a], [R, G, B]) => [r * a + R * (1 - a), g * a + G * (1 - a), b * a + B * (1 - a)];
	const light = (rgb) => {
		const [r, g, b] = rgb.map((v) => ((v /= 255) <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
		return 0.2126 * r + 0.7152 * g + 0.0722 * b;
	};
	const parents = (element) => { const list = []; for (let e = element; e; e = e.parentElement) list.unshift(e); return list; };
	/** The colours an element's text really has on the screen. */
	const painted = (element) => {
		let ground = [255, 255, 255];
		let opacity = 1;
		for (const e of parents(element)) {
			const style = getComputedStyle(e);
			opacity *= Number(style.opacity);
			const [r, g, b, a] = rgba(style.backgroundColor);
			ground = over([r, g, b, a * opacity], ground);
		}
		const [r, g, b, a] = rgba(getComputedStyle(element).color);
		return { ground, opacity, ink: over([r, g, b, a * opacity], ground) };
	};
	const name = (e) => `${e.tagName.toLowerCase()}${e.dataset?.testid ? `[${e.dataset.testid}]` : ""}.${String(e.className?.baseVal ?? e.className).slice(0, 90)}`;
	const shown = (e) => {
		const box = e.getBoundingClientRect();
		return box.width > 1 && box.height > 1 && e.checkVisibility({ opacityProperty: true, visibilityProperty: true });
	};
	const found = new Set();
	for (const e of document.querySelectorAll("body, body *")) {
		if (!shown(e)) continue;
		for (const pseudo of [undefined, "::before", "::after"]) {
			const style = getComputedStyle(e, pseudo);
			if (pseudo && style.content === "none") continue;
			// Tailwind writes "no shadow" as a list of invisible ones.
			const shadows = style.boxShadow === "none" ? [] : style.boxShadow.split(/,(?![^(]*\))/).filter((s) => rgba(s.match(/[a-z]+\([^)]*\)|^[a-z]+/)?.[0] ?? "#000")[3] > 0);
			if (shadows.length || style.textShadow !== "none") found.add(`shadow on ${name(e)}`);
			if (style.filter !== "none" || style.backdropFilter !== "none") found.add(`filter on ${name(e)}`);
			// The confidence bar is a gradient with hard edges, so it is a plain bar to look at.
			if (style.backgroundImage.includes("gradient") && e.dataset?.testid !== "confidence-rail") found.add(`gradient on ${name(e)}`);
			if (style.maskImage !== "none") found.add(`fading mask on ${name(e)}`);
			if (style.transitionDuration.split(",").some((t) => parseFloat(t) > 0) && style.transitionProperty !== "none") found.add(`transition on ${name(e)}`);
		}
		if (e.closest("svg, canvas, iframe")) continue;
		const text = [...e.childNodes].filter((n) => n.nodeType === Node.TEXT_NODE && n.data.trim()).map((n) => n.data.trim()).join(" ");
		const field = e.matches("input, textarea");
		if (!text && !field) continue;
		const { ground, ink } = painted(e);
		const [a, b] = [light(ink), light(ground)].sort((x, y) => y - x);
		const contrast = (a + 0.05) / (b + 0.05);
		if (contrast < 7) found.add(`contrast ${contrast.toFixed(1)} on "${(text || e.placeholder || "field").slice(0, 30)}" ${name(e)}`);
	}
	for (const animation of document.getAnimations()) if (animation.playState === "running") found.add(`animation ${animation.animationName ?? animation.id} on ${name(animation.effect.target)}`);
	return [...found];
}

// ---- The checks

const browser = await (async () => {
	for (let i = 0; i < 60; i++) {
		const up = (await Promise.all([port, port + 1].map((p) => fetch(`http://127.0.0.1:${p}/api/chats`).then((r) => r.ok, () => false)))).every(Boolean);
		if (up) break;
		await wait(250);
	}
	return chromium.launch();
})();

const PORTRAIT = { width: 702, height: 936, layout: 930, layoutHeight: 1240 };
const LANDSCAPE = { width: 936, height: 702, layout: 1240, layoutHeight: 930 };

async function open(name, url, { screen = PORTRAIT, look = true, before, from = origin } = {}) {
	const context = await browser.newContext({
		viewport: { width: screen.width, height: screen.height },
		screen: { width: screen.width, height: screen.height },
		deviceScaleFactor: 2,
		isMobile: true,
		hasTouch: true,
	});
	const page = await context.newPage();
	page.setDefaultTimeout(10_000);
	page.on("pageerror", (error) => expect(false, `${name}: page error ${error.message.slice(0, 200)}`));
	await page.addInitScript(record);
	if (before) await page.addInitScript(before);
	await page.addInitScript(pageScript(screen.layout, look));
	await page.goto(from + url);
	// React has taken the page over once the app's own entry is there, and the sidebar opens then.
	if (!before) {
		const docked = () => { const box = document.querySelector("[data-lh-app]")?.getBoundingClientRect(); return !!box && box.width > 0 && box.left >= 0 && !!document.elementFromPoint(box.left + 5, box.top + 5)?.closest("[data-lh-app]"); };
		await page.waitForFunction(docked, null, { timeout: 15_000 }).catch(() => expect(false, `${name}: the sidebar with App settings is not docked`));
	}
	await page.waitForLoadState("networkidle").catch(() => {});
	await wait(700);
	const size = await page.evaluate(() => [innerWidth, innerHeight]);
	expect(size[0] === screen.layout && Math.abs(size[1] - screen.layoutHeight) <= 1, `${name}: laid out ${size.join("×")}`);
	return page;
}

async function checkLook(name, page) {
	for (const problem of await page.evaluate(inspect)) expect(false, `${name}: ${problem}`);
	await page.screenshot({ path: `${out}/${name}.png` });
}

const isWhite = (color) => color === "rgb(255, 255, 255)" || color === "rgba(0, 0, 0, 0)";

const checks = {
	async chat() {
		const page = await open("chat", `/chat/${CHAT}`);
		const { backgrounds } = await page.evaluate(() => window.__look);
		expect(backgrounds.length > 0 && backgrounds.every(isWhite), `chat: a frame was not white: ${backgrounds.find((c) => !isWhite(c))}`);
		await checkLook("chat", page);

		await page.evaluate(() => { document.documentElement.className = document.documentElement.className.replace("light", "dark"); });
		await wait(100);
		const classes = await page.evaluate(() => [...document.documentElement.classList]);
		expect(classes.includes("light") && !classes.includes("dark"), `chat: html has the classes ${classes}`);

		const frames = await page.evaluate(() => {
			document.body.insertAdjacentHTML("beforeend", `<svg id="spin" viewBox="0 0 4 8" style="height:12px">${Array.from({ length: 10 }, (_, k) => `<g class="braille-frame" data-frame="${k}" style="animation-delay:${k * 80}ms"><circle r="1"/></g>`).join("")}</svg>`);
			return [...document.querySelectorAll("#spin g")].map((g) => getComputedStyle(g).opacity).join("");
		});
		expect(frames === "1000000000", `chat: the working sign shows the frames ${frames}`);

		const own = page.getByRole("button", { name: "App settings", exact: true });
		expect((await own.count()) === 1 && (await own.isVisible()), "chat: no App settings entry");
		await own.click();
		const messages = await page.evaluate(() => window.__look.messages);
		expect(!messages.includes('{"type":"refused"}'), "chat: the right address counts as refused");
		expect(messages.includes('{"type":"settings"}'), `chat: App settings sent ${messages}`);
		expect((await page.getByRole("dialog").count()) === 0, "chat: App settings opened the page's own settings");

		for (const testid of ["dictation-toggle", "side-dictation-toggle"]) {
			const visible = await page.evaluate((id) => {
				document.body.insertAdjacentHTML("beforeend", `<button data-testid="${id}" id="mic-${id}">mic</button>`);
				return document.getElementById(`mic-${id}`).checkVisibility();
			}, testid);
			expect(!visible, `chat: ${testid} is visible`);
		}

		// The width changes with the tablet's position, without a reload.
		await page.setViewportSize({ width: LANDSCAPE.width, height: LANDSCAPE.height });
		await page.evaluate((width) => window.__lhApp.setWidth(width), LANDSCAPE.layout);
		await wait(300);
		expect((await page.evaluate(() => innerWidth)) === LANDSCAPE.layout, "chat: turning does not change the layout");
	},
	async landscape() {
		await checkLook("landscape", await open("landscape", `/chat/${CHAT}`, { screen: LANDSCAPE }));
	},
	async question() {
		const page = await open("question", "/chat/chat_look_open");
		await checkLook("question", page);
	},
	async answered() {
		const page = await open("answered", "/chat/chat_look_answered");
		const cards = page.locator('[data-testid="answered-card"]');
		const wrong = page.locator('[data-testid="answered-card"]:has([data-mark="x"])').first();
		await (await wrong.count() ? wrong : cards.first()).scrollIntoViewIfNeeded();
		await wait(400);
		for (const kind of ["x", "check"]) {
			const mark = wrong.locator(`[data-mark="${kind}"] svg`).first();
			expect((await mark.count()) > 0 && (await mark.isVisible()), `answered: no ${kind} mark on a wrongly answered question`);
		}
		await checkLook("answered", page);
	},
	async home() {
		const page = await open("home", "/");
		await wait(1000);
		await checkLook("home", page);
		const texts = await page.evaluate(() => window.__look.texts);
		expect(texts.length > 0, "home: the graph drew no labels");
		const pale = texts.find(({ color }) => color !== "#000000");
		expect(!pale, `home: graph label "${pale?.text}" is ${pale?.color}`);
		await page.locator('[data-testid="import-notes"]').click();
		const files = page.getByRole("menuitem", { name: "Files", exact: true });
		expect(await files.isVisible(), "home: the import menu has no Files entry");
		expect(!(await page.getByRole("menuitem", { name: "Folder", exact: true }).isVisible()), "home: Folder is visible");
		await checkLook("home-menu", page);
	},
	async homeLandscape() {
		await checkLook("home-landscape", await open("home-landscape", "/", { screen: LANDSCAPE }));
	},
	async settings() {
		const page = await open("settings", "/");
		await page.locator('[data-testid="settings-entry"]').click();
		const dialog = page.locator('[data-testid="settings-dialog"]');
		await dialog.waitFor();
		await wait(400);
		const edges = await dialog.evaluate((e) => [e, e.closest('[role="dialog"]')].map((element) => getComputedStyle(element).border));
		expect(edges[0] === "2px solid rgb(0, 0, 0)", `settings: the dialog's edge is ${edges[0]}`);
		expect(edges[1].startsWith("0px"), `settings: the area around the dialog has the edge ${edges[1]}`);
		await checkLook("settings", page);
	},
	async lookOff() {
		const page = await open("look-off", `/chat/${CHAT}`, { look: false });
		const plain = await (await browser.newContext()).newPage();
		await plain.goto(`${origin}/chat/${CHAT}`);
		const colours = () => {
			const root = getComputedStyle(document.documentElement);
			return [document.documentElement.classList.contains("dark"), getComputedStyle(document.body).backgroundColor, ...["--background", "--foreground", "--border", "--lh-accent"].map((v) => root.getPropertyValue(v))].join(" ");
		};
		const [app, web] = [await page.evaluate(colours), await plain.evaluate(colours)];
		expect(app === web, `look-off: ${app} instead of ${web}`);
		expect((await page.getByRole("button", { name: "App settings", exact: true }).count()) === 1, "look-off: no App settings entry");
	},
	async wrongAddress() {
		const page = await open("wrong-address", "/", { from: `http://127.0.0.1:${port + 1}` });
		expect((await page.evaluate(() => window.__look.messages)).includes('{"type":"refused"}'), "wrong-address: not noticed");
	},
	/** An update of LearnHarness may drop or rename the entry the app hangs its own on. */
	async noSettingsEntry() {
		const page = await open("no-entry", `/chat/${CHAT}`, {
			before: () => new MutationObserver(() => document.querySelector('[data-testid="settings-entry"]')?.removeAttribute("data-testid")).observe(document, { childList: true, subtree: true }),
		});
		expect((await page.locator('[data-testid="composer"]').count()) > 0, "no-entry: the page did not come up");
	},
};

const wanted = process.argv.slice(3);
await Promise.all(Object.entries(checks).filter(([name]) => !wanted.length || wanted.includes(name)).map(([name, check]) => check().catch((error) => expect(false, `${name}: ${error.message.slice(0, 400)}`))));
await browser.close();
for (const server of servers) server.kill();
fs.rmSync(run, { recursive: true, force: true });
console.log(problems.length ? `${problems.length} problems` : "The look is right.");
process.exit(problems.length ? 1 : 0);
