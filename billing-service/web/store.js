"use strict";

(() => {
  const get = id => document.getElementById(id);
  const plans = get("plans");
  const grid = plans.querySelector(".grid");
  if (!grid.querySelector("article")) return;
  const number = new Intl.NumberFormat("fa-IR", { maximumFractionDigits: 1 });
  const ends = new Intl.DateTimeFormat("fa-IR", { timeZone:"Asia/Tehran", dateStyle:"medium", timeStyle:"short" });
  const money = n => number.format(n) + " تومان";
  const normalize = s => s.toLowerCase().replace(/[۰-۹٠-٩]/g, c => String(c.charCodeAt(0) & 15))
    .replace(/ك/g,"ک").replace(/ي/g,"ی").replace(/[,،٬]/g,"").replace(/\u200c/g," ").trim();
  const element = (tag, text, cls) => {
    const node = document.createElement(tag);
    if (text) node.textContent = text;
    if (cls) node.className = cls;
    return node;
  };
  const showCompare = plans.dataset.compare === "1" && typeof get("comparison").showModal === "function";
  const units = plans.dataset.unit === "1";
  const key = "pg.store.saved.v1";
  const saved = new Set();
  try {
    const ids = JSON.parse(localStorage.getItem(key));
    if (Array.isArray(ids)) ids.filter(id => typeof id === "string").forEach(id => saved.add(id));
  } catch { /* Saving still works in this tab when storage is disabled. */ }
  const selected = new Set();
  const cards = [...grid.querySelectorAll("article")].map((card, index) => {
    const d = card.dataset;
    const id = d.plan, price = Number(d.price), gb = Number(d.gb), days = Number(d.days);
    const saving = Math.max(0, Number(d.old) - price);
    const value = { card, index, id, price, days, gb, devices:Number(d.devices), saving,
      discount:saving / Number(d.old), title:card.querySelector("h3").textContent,
      text:normalize(card.innerText + " " + id + " " + gb + " گیگ " + days + " روز"),
      buy:card.querySelector("a"), features:[...card.querySelectorAll("li")].map(li => li.textContent) };
    const meta = element("div", "", "offer-meta");
    if (saving) meta.append(element("b", number.format(value.discount * 100) + "٪ تخفیف · " + money(saving) + " کمتر"));
    if (units && gb) meta.append(element("span", "هر گیگابایت " + money(Math.round(price / gb))));
    if (Number(d.end)) meta.append(element("span", "تا " + ends.format(Number(d.end)) + " به وقت تهران"));
    if (meta.childElementCount) card.querySelector(".price").before(meta);
    const tools = element("div", "", "tools card-tools");
    const save = element("button");
    const mark = () => {
      save.textContent = saved.has(id) ? "★ نشان‌شده" : "☆ نشان کردن";
      save.setAttribute("aria-pressed", saved.has(id));
    };
    mark();
    save.onclick = () => {
      if (saved.has(id)) saved.delete(id); else saved.add(id);
      try { localStorage.setItem(key, JSON.stringify([...saved])); } catch {}
      mark();
      if (pressed("saved")) filter();
    };
    tools.append(save);
    if (showCompare) {
      value.compare = element("button", "＋ مقایسه");
      value.compare.onclick = () => {
        if (selected.has(value)) selected.delete(value);
        else if (selected.size < 3) selected.add(value);
        updateCompare();
      };
      tools.append(value.compare);
    }
    card.append(tools);
    return value;
  });

  function updateCompare() {
    get("compare-bar").hidden = !selected.size;
    get("compare-count").textContent = number.format(selected.size) + " از ۳ بسته" + (selected.size === 1 ? " · یک بستهٔ دیگر انتخاب کن" : "");
    get("compare-open").disabled = selected.size < 2;
    for (const card of cards) {
      const included = selected.has(card);
      card.compare.disabled = !included && selected.size === 3;
      card.compare.textContent = included ? "✓ در مقایسه" : "＋ مقایسه";
      card.compare.setAttribute("aria-pressed", included);
    }
  }

  get("compare-clear").onclick = () => { selected.clear(); updateCompare(); };
  get("compare-close").onclick = () => get("comparison").close();
  get("compare-open").onclick = () => {
    const table = element("table");
    const row = (label, render) => {
      const tr = table.insertRow();
      const head = element("th", label);
      head.scope = "row";
      tr.append(head);
      for (const c of selected) tr.insertCell().append(render(c));
    };
    row("بسته", c => element("b", c.title));
    row("قیمت", c => money(c.price));
    row("تخفیف", c => c.saving ? money(c.saving) : "—");
    row("حجم", c => c.gb ? number.format(c.gb) + " گیگابایت" : "نامحدود");
    row("مدت", c => c.days ? number.format(c.days) + " روز" : "نامحدود");
    row("دستگاه", c => c.devices ? number.format(c.devices) : "ذکر نشده");
    if (units) {
      row("هر گیگابایت", c => c.gb ? money(Math.round(c.price / c.gb)) : "—");
      row("هر روز", c => c.days ? money(Math.round(c.price / c.days)) : "—");
    }
    row("امکانات", c => c.features.join(" · ") || "—");
    row("خرید", c => c.buy.cloneNode(true));
    get("compare-body").replaceChildren(table);
    get("comparison").showModal();
  };
  if (showCompare) updateCompare();
  const deviceOptions = [...new Set(cards.map(c => c.devices).filter(Boolean))].sort((a,b) => a-b);
  if (!deviceOptions.length) get("devices").parentElement.hidden = true;
  for (const n of deviceOptions) get("devices").add(new Option("حداقل " + number.format(n), n));
  const pressed = id => get(id).getAttribute("aria-pressed") === "true";
  const sorting = {
    default:(a,b) => a.index - b.index, price:(a,b) => a.price - b.price,
    discount:(a,b) => b.discount - a.discount,
    volume:(a,b) => (b.gb || Infinity) - (a.gb || Infinity),
    duration:(a,b) => (b.days || Infinity) - (a.days || Infinity)
  };
  let order = "default";
  function filter() {
    const words = normalize(get("search").value).split(/\s+/);
    const digits = normalize(get("budget").value).replace(/\D/g,"");
    const cap = digits ? Number(digits) : Infinity;
    const minDevices = Number(get("devices").value);
    let count = 0;
    for (const c of cards) {
      c.card.hidden = !(words.every(w => c.text.includes(w)) && c.price <= cap && c.devices >= minDevices &&
        (!pressed("special") || c.saving) && (!pressed("saved") || saved.has(c.id)));
      if (!c.card.hidden) count++;
    }
    if (order !== get("sort").value) {
      order = get("sort").value;
      grid.replaceChildren(...[...cards].sort(sorting[order]).map(c => c.card));
    }
    get("results").textContent = number.format(count) + " از " + number.format(cards.length) + " بسته";
    get("no-plans").hidden = count > 0;
  }
  for (const id of ["search","budget","sort","devices"]) get(id).oninput = filter;
  for (const id of ["special","saved"]) get(id).onclick = () => {
    get(id).setAttribute("aria-pressed", !pressed(id));
    filter();
  };
  get("reset").onclick = () => {
    get("search").value = get("budget").value = "";
    get("devices").selectedIndex = get("sort").selectedIndex = 0;
    for (const id of ["special","saved"]) get(id).setAttribute("aria-pressed", "false");
    filter();
  };
  get("finder").hidden = false;
  filter();
})();

(() => {
  const art = document.querySelector(".hero-art");
  const bar = document.getElementById("route-switch");
  if (!art || !bar) return;
  const routes = {
    direct: { label: "مسیر مستقیم", latency: 134 },
    plus: { label: "مسیر پاسارگارد", latency: 48 },
  };
  const number = new Intl.NumberFormat("fa-IR", { maximumFractionDigits: 0 });
  const buttons = [...bar.querySelectorAll("[data-route-btn]")];
  const latency = art.querySelector("[data-latency]");
  const label = art.querySelector("[data-route-name]");
  const calm = window.matchMedia("(prefers-reduced-motion: reduce)");

  function showRoute(key, animate) {
    if (!routes[key]) return;
    art.dataset.route = key;
    for (const button of buttons) button.setAttribute("aria-pressed", String(button.dataset.routeBtn === key));
    if (latency) {
      latency.textContent = number.format(routes[key].latency);
      if (animate && !calm.matches) {
        latency.classList.remove("is-flash");
        void latency.offsetWidth;
        latency.classList.add("is-flash");
      }
    }
    if (label) label.textContent = routes[key].label;
  }

  bar.hidden = false;
  bar.addEventListener("click", event => {
    const button = event.target.closest("[data-route-btn]");
    if (!button || !bar.contains(button) || button.dataset.routeBtn === art.dataset.route) return;
    showRoute(button.dataset.routeBtn, true);
  });
  showRoute(art.dataset.route in routes ? art.dataset.route : "plus", false);
})();
