"use strict";

// Keep the subscription token and the user's session in the originating tab.
// A second, explicit click opens the hosted payment even inside the panel iframe.
const WebGateway = (() => {
  const links = new Map();
  let returning = null;
  const label = sandbox => sandbox ? "تتراپی آزمایشی" : "درگاه تتراپی";
  const active = order => order?.payment_method === "ONLINE_GATEWAY" &&
    ["AWAITING_RECEIPT", "PENDING_REVIEW"].includes(order.status);
  const path = order => "orders/" + encodeURIComponent(order.id) + "/gateway";

  function methods(select, catalog, wallet = false) {
    const allowed = catalog.payment_methods ?? ["CARD_TO_CARD"];
    const options = [];
    if (allowed.includes("ONLINE_GATEWAY")) options.push(new Option(label(catalog.gateway_sandbox), "ONLINE_GATEWAY"));
    if (allowed.includes("CARD_TO_CARD")) options.push(new Option("کارت‌به‌کارت", "CARD_TO_CARD"));
    if (wallet && (catalog.wallet_enabled ?? (options.length > 0))) options.push(new Option("کیف پول", "WALLET"));
    select.replaceChildren(...options);
    return options.length > 0;
  }

  async function prepare(order, post) {
    const { payment_url: url } = await post(path(order));
    const host = order.gateway_sandbox ? "sandbox.tetra98.com" : "tetrapay.online";
    if (typeof url !== "string" || !url.startsWith("https://" + host + "/") ||
        /[\\\s#]/.test(url) || new URL(url).origin !== "https://" + host) {
      throw new Error("آدرس درگاه معتبر نیست. سفارش جدید نسازید و با پشتیبانی تماس بگیرید.");
    }
    links.set(order.id, url);
  }

  function controls(box, order, run, post, reload) {
    box.replaceChildren();
    box.hidden = !active(order);
    if (box.hidden) {
      if (order) links.delete(order.id);
      return;
    }
    const note = document.createElement("p");
    note.textContent = order.gateway_sandbox
      ? "پرداخت آزمایشی است و اشتراک واقعی فعال نمی‌شود."
      : "مبلغ نهایی با احتساب کارمزد احتمالی در درگاه نمایش داده می‌شود. پس از پرداخت برای پیگیری به همین صفحه برگردید.";
    box.append(note);
    const hint = {
      GATEWAY_WAIT: "پیگیری خودکار این سفارش فعال است.",
      GATEWAY_RETRY: "پاسخ قطعی نرسیده است. استعلام خودکار تکرار می‌شود. دوباره پرداخت نکنید.",
      REVIEW: "این پرداخت به بررسی نیاز دارد. مبلغ را دوباره واریز نکنید. شناسهٔ سفارش را به پشتیبانی بدهید.",
    }[order.verification_state];
    if (hint) box.append(document.createTextNode(hint));
    if (order.status === "PENDING_REVIEW" && !["REVIEW","GATEWAY_RETRY"].includes(order.verification_state)) {
      box.append(document.createTextNode("اگر مبلغ کسر شده، دوباره پرداخت نکنید. برای استعلام بعدی ۱۰ ثانیه صبر کنید."));
    }
    if (order.verification_state !== "REVIEW" && order.expires_at_ms > Date.now()) {
      const url = links.get(order.id);
      if (url) {
        const link = document.createElement("a");
        link.href = url;
        link.target = "_blank";
        link.rel = "noopener noreferrer";
        link.textContent = "ورود به " + label(order.gateway_sandbox) + " ↗";
        link.onclick = () => { returning = order.id; };
        box.append(link);
      } else {
        const resume = document.createElement("button");
        resume.type = "button";
        resume.textContent = "ادامهٔ پرداخت همین سفارش";
        resume.onclick = () => run(async () => {
          await prepare(order, post);
          controls(box, order, run, post, reload);
          box.querySelector("a")?.focus();
        });
        box.append(resume);
      }
    }
    const check = document.createElement("button");
    check.type = "button";
    check.className = "secondary";
    check.textContent = "استعلام از تتراپی";
    check.onclick = () => run(async () => {
      returning = null;
      await post(path(order) + "/verify");
      await reload();
    });
    box.append(check);
    box.dataset.order = order.id;
  }

  document.addEventListener("visibilitychange", () => {
    if (document.hidden || !returning) return;
    const box = [...document.querySelectorAll(".payment-gateway:not([hidden])")]
      .find(node => node.dataset.order === returning);
    box?.querySelector(".secondary")?.click();
  });
  return { methods, prepare, controls, reset() { links.clear(); returning = null; } };
})();
