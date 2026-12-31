"use strict";

/* Donino Plus — storefront interactions (plan finder, comparison, route lab, FAQ, navigation). */

(() => {
  const get = id => document.getElementById(id);
  const root = document.documentElement;
  const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)");

  /* ---------- Header, mobile navigation ---------- */
  const header = get("site-header");
  const toggle = get("menu-toggle");
  const mobile = get("mobile-menu");
  const syncHeader = () => {
    if (header) header.classList.toggle("is-scrolled", window.scrollY > 10);
  };
  if (header) {
    syncHeader();
    window.addEventListener("scroll", syncHeader, { passive: true });
  }
  const closeMenu = () => {
    if (!toggle || !mobile) return;
    mobile.hidden = true;
    toggle.setAttribute("aria-expanded", "false");
    toggle.setAttribute("aria-label", "باز کردن منو");
    document.body.classList.remove("menu-open");
  };
  if (toggle && mobile) {
    toggle.addEventListener("click", () => {
      const open = toggle.getAttribute("aria-expanded") !== "true";
      mobile.hidden = !open;
      toggle.setAttribute("aria-expanded", String(open));
      toggle.setAttribute("aria-label", open ? "بستن منو" : "باز کردن منو");
      document.body.classList.toggle("menu-open", open);
    });
    mobile.addEventListener("click", event => {
      if (event.target.closest("a")) closeMenu();
    });
    document.addEventListener("keydown", event => {
      if (event.key === "Escape" && !mobile.hidden) {
        closeMenu();
        toggle.focus();
      }
    });
    window.addEventListener("resize", () => {
      if (window.innerWidth > 1020) closeMenu();
    });
  }

  /* ---------- Scroll reveal (progressive enhancement) ---------- */
  const revealTargets = [...document.querySelectorAll("[data-reveal]")];
  if (revealTargets.length) {
    if (reduceMotion.matches || typeof IntersectionObserver !== "function") {
      revealTargets.forEach(node => node.classList.add("is-inview"));
    } else {
      root.classList.add("js-reveal");
      const observer = new IntersectionObserver(entries => {
        for (const entry of entries) {
          if (!entry.isIntersecting) continue;
          entry.target.classList.add("is-inview");
          observer.unobserve(entry.target);
        }
      }, { threshold: 0.1, rootMargin: "0px 0px -6% 0px" });
      revealTargets.forEach(node => observer.observe(node));
    }
  }

  /* ---------- FAQ search ---------- */
  const faqSearch = get("faq-search");
  const faqList = get("faq-list");
  const faqEmpty = get("faq-empty");
  if (faqSearch && faqList) {
    const items = [...faqList.querySelectorAll("details")];
    const clean = text => text.toLowerCase()
      .replace(/[۰-۹٠-٩]/g, c => String(c.charCodeAt(0) & 15))
      .replace(/ك/g, "ک").replace(/ي/g, "ی").replace(/\u200c/g, " ").trim();
    faqSearch.addEventListener("input", () => {
      const words = clean(faqSearch.value).split(/\s+/).filter(Boolean);
      let shown = 0;
      for (const item of items) {
        const match = words.every(word => clean(item.textContent).includes(word));
        item.hidden = !match;
        if (match) shown++;
      }
      if (faqEmpty) faqEmpty.hidden = shown > 0 || !items.length;
      if (!items.length && faqList.childElementCount === 0) faqList.hidden = true;
    });
  }
})();

(() => {
  const get = id => document.getElementById(id);
  const plans = get("plans");
  if (!plans) return;
  const grid = plans.querySelector(".grid");
  if (!grid || !grid.querySelector("article")) return;

  const number = new Intl.NumberFormat("fa-IR", { maximumFractionDigits: 1 });
  const ends = new Intl.DateTimeFormat("fa-IR", { timeZone: "Asia/Tehran", dateStyle: "medium", timeStyle: "short" });
  const money = n => number.format(n) + " تومان";
  const normalize = s => String(s).toLowerCase().replace(/[۰-۹٠-٩]/g, c => String(c.charCodeAt(0) & 15))
    .replace(/ك/g, "ک").replace(/ي/g, "ی").replace(/[,،٬]/g, "").replace(/\u200c/g, " ").trim();
  const element = (tag, text, cls) => {
    const node = document.createElement(tag);
    if (text !== undefined && text !== null && text !== "") node.textContent = text;
    if (cls) node.className = cls;
    return node;
  };
  const showCompare = plans.dataset.compare === "1" && typeof get("comparison")?.showModal === "function";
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
    const oldPrice = Number(d.old);
    const saving = Math.max(0, oldPrice - price);
    const value = {
      card, index, id, price, days, gb,
      devices: Number(d.devices),
      saving,
      discount: oldPrice > 0 ? saving / oldPrice : 0,
      title: card.querySelector("h3")?.textContent || id,
      text: normalize([
        card.innerText, id, gb ? gb + " گیگ " : "نامحدود", days ? days + " روز" : "نامحدود",
        d.devices ? d.devices + " دستگاه" : "",
      ].join(" ")),
      buy: card.querySelector("a"),
      features: [...card.querySelectorAll("li")].map(li => li.textContent),
    };
    const meta = element("div", "", "offer-meta");
    if (saving) {
      meta.append(element("b", number.format(value.discount * 100) + "٪ تخفیف · " + money(saving) + " کمتر"));
    }
    if (units && gb) meta.append(element("span", "هر گیگابایت " + money(Math.round(price / gb))));
    if (Number(d.end)) meta.append(element("span", "تا " + ends.format(Number(d.end)) + " به وقت تهران"));
    if (meta.childElementCount) card.querySelector(".price").before(meta);

    const tools = element("div", "", "tools card-tools");
    const save = element("button");
    save.type = "button";
    save.className = "chip-mini";
    const mark = () => {
      save.textContent = saved.has(id) ? "★ نشان‌شده" : "☆ نشان کردن";
      save.setAttribute("aria-pressed", String(saved.has(id)));
    };
    mark();
    save.onclick = () => {
      if (saved.has(id)) saved.delete(id); else saved.add(id);
      try { localStorage.setItem(key, JSON.stringify([...saved])); } catch { /* ignore quota / privacy errors */ }
      mark();
      if (pressed("saved")) filter();
    };
    tools.append(save);
    if (showCompare) {
      value.compare = element("button", "＋ مقایسه");
      value.compare.type = "button";
      value.compare.className = "chip-mini";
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
    const bar = get("compare-bar");
    if (!bar) return;
    bar.hidden = !selected.size;
    get("compare-count").textContent = number.format(selected.size) + " از ۳ بسته" +
      (selected.size === 1 ? " · یک بستهٔ دیگر انتخاب کن" : selected.size === 2 ? " · آمادهٔ مقایسه" : "");
    get("compare-open").disabled = selected.size < 2;
    for (const card of cards) {
      if (!card.compare) continue;
      const included = selected.has(card);
      card.compare.disabled = !included && selected.size === 3;
      card.compare.textContent = included ? "✓ در مقایسه" : "＋ مقایسه";
      card.compare.setAttribute("aria-pressed", String(included));
      card.card.classList.toggle("is-compared", included);
    }
  }

  if (showCompare) {
    updateCompare();
    get("compare-clear").onclick = () => { selected.clear(); updateCompare(); };
    get("compare-close").onclick = () => get("comparison").close();
    get("comparison").addEventListener("click", event => {
      if (event.target === get("comparison")) get("comparison").close();
    });
    get("compare-open").onclick = () => {
      const table = element("table", "", "compare-table");
      table.setAttribute("aria-label", "جدول مقایسه بسته‌ها");
      const head = table.createTHead().insertRow();
      const corner = element("th", "ویژگی");
      corner.scope = "col";
      head.append(corner);
      for (const c of selected) {
        const th = element("th", c.title);
        th.scope = "col";
        head.append(th);
      }
      const body = table.createTBody();
      const row = (label, render) => {
        const tr = body.insertRow();
        const th = element("th", label);
        th.scope = "row";
        tr.append(th);
        for (const c of selected) {
          const td = tr.insertCell();
          const content = render(c);
          td.append(content instanceof Node ? content : element("span", content));
        }
      };
      row("قیمت", c => element("strong", money(c.price), "cmp-price"));
      row("تخفیف", c => c.saving ? money(c.saving) : "—");
      row("حجم", c => c.gb ? number.format(c.gb) + " گیگابایت" : "نامحدود");
      row("مدت", c => c.days ? number.format(c.days) + " روز" : "نامحدود");
      row("دستگاه", c => c.devices ? number.format(c.devices) : "ذکر نشده");
      if (units) {
        row("هر گیگابایت", c => c.gb ? money(Math.round(c.price / c.gb)) : "—");
        row("هر روز", c => c.days ? money(Math.round(c.price / c.days)) : "—");
      }
      row("امکانات", c => c.features.join(" · ") || "—");
      row("خرید", c => {
        const link = c.buy.cloneNode(true);
        link.removeAttribute("id");
        return link;
      });
      get("compare-body").replaceChildren(table);
      get("comparison").showModal();
    };
  }

  /* ---------- Finder: devices, chips, sorting, filtering ---------- */
  const deviceOptions = [...new Set(cards.map(c => c.devices).filter(Boolean))].sort((a, b) => a - b);
  if (!deviceOptions.length) get("devices").parentElement.hidden = true;
  for (const n of deviceOptions) get("devices").add(new Option("حداقل " + number.format(n), n));
  const pressed = id => get(id).getAttribute("aria-pressed") === "true";
  const has = n => n ? n : Infinity;
  const sorting = {
    default: (a, b) => a.index - b.index,
    price: (a, b) => a.price - b.price || a.index - b.index,
    discount: (a, b) => b.discount - a.discount || a.index - b.index,
    volume: (a, b) => {
      const av = has(a.gb), bv = has(b.gb);
      return av === bv ? a.index - b.index : bv > av ? 1 : -1;
    },
    duration: (a, b) => {
      const av = has(a.days), bv = has(b.days);
      return av === bv ? a.index - b.index : bv > av ? 1 : -1;
    },
  };
  let order = "default";
  function filter() {
    const words = normalize(get("search").value).split(/\s+/).filter(Boolean);
    const digits = normalize(get("budget").value).replace(/\D/g, "");
    const cap = digits ? Number(digits) : Infinity;
    const minDevices = Number(get("devices").value) || 0;
    let count = 0;
    for (const c of cards) {
      const match = words.every(w => c.text.includes(w)) && c.price <= cap && c.devices >= minDevices &&
        (!pressed("special") || c.saving > 0) && (!pressed("saved") || saved.has(c.id));
      c.card.hidden = !match;
      if (match) count++;
    }
    const nextOrder = get("sort").value in sorting ? get("sort").value : "default";
    if (order !== nextOrder) {
      order = nextOrder;
      grid.replaceChildren(...[...cards].sort(sorting[order]).map(c => c.card));
    }
    get("results").textContent = number.format(count) + " از " + number.format(cards.length) + " بسته";
    get("no-plans").hidden = count > 0;
  }
  for (const id of ["search", "budget", "sort", "devices"]) get(id).addEventListener("input", filter);
  for (const id of ["special", "saved"]) get(id).onclick = () => {
    get(id).setAttribute("aria-pressed", String(!pressed(id)));
    filter();
  };
  get("reset").onclick = () => {
    get("search").value = "";
    get("budget").value = "";
    get("devices").selectedIndex = 0;
    get("sort").selectedIndex = 0;
    for (const id of ["special", "saved"]) get(id).setAttribute("aria-pressed", "false");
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
    plus: { label: "مسیر دونینو", latency: 48 },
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
