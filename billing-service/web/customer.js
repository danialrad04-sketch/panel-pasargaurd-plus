"use strict";

const el = id => document.getElementById(id);
const money = n => n.toLocaleString("fa-IR") + " تومان";
const digits = s => s.trim().replace(/[۰-۹٠-٩]/g, c => String(c.charCodeAt(0) & 15));
const attempts = new Map();
const errors = {
  INSUFFICIENT_WALLET: "موجودی کیف پول کافی نیست.",
  OFFER_CHANGED: "شرایط پلن تغییر کرده است. قیمت و مشخصات تازه را دوباره بررسی کنید.",
  GATEWAY_UNAVAILABLE: "ارتباط با درگاه برقرار نشد. همان سفارش را دوباره باز کنید.",
  GATEWAY_LINK_CLOSED: "مهلت این سفارش تمام شده یا پرداخت بسته شده است. وضعیت را به‌روز کنید.",
  PRICE_CHANGED: "قیمت تغییر کرده است. صفحه را دوباره بارگیری کنید.",
  REFUND_QUOTE_CHANGED: "مبلغ بازگشت تغییر کرده یا مهلت تأیید گذشته است. دوباره استعلام بگیرید.",
  INVALID_VERIFICATION_CODE: "کد درست نیست یا زمان اعتبارش گذشته است.",
  INVALID_CUSTOMER_LOGIN: "جیمیل یا رمز درست نیست.",
  CUSTOMER_EMAIL_UNAVAILABLE: "سرویس ارسال کد در دسترس نیست.",
  GMAIL_REQUIRED: "نشانی جیمیل وارد کنید.",
  SUBSCRIPTION_DISABLED: "تمدید اشتراک غیرفعال ممکن نیست.",
  DESTINATION_CARD_NOT_CONFIGURED: "کارت مقصد هنوز تنظیم نشده است.",
};
let busy = false;

function notice(text) {
  el("notice").textContent = text;
  el("notice").hidden = !text;
}

async function run(action) {
  if (busy) return;
  busy = true;
  document.querySelector("main").inert = true;
  notice("در حال دریافت اطلاعات…");
  try {
    notice(await action() || "");
  } catch (error) {
    notice(error instanceof TypeError || error instanceof DOMException
      ? "ارتباط برقرار نشد. پیش از تلاش دوباره وضعیت سفارش را بررسی کنید." : error.message);
  } finally {
    document.querySelector("main").inert = false;
    busy = false;
  }
}

function confirmPayment(title, detail, amount, action, danger = false) {
  const dialog = el("decision");
  el("question").textContent = title;
  el("explanation").textContent = detail;
  el("decision-price").textContent = money(amount);
  el("proceed").textContent = action;
  el("proceed").classList.toggle("danger", danger);
  return new Promise(resolve => {
    dialog.returnValue = "";
    dialog.onclose = () => resolve(dialog.returnValue === "yes");
    el("dismiss").onclick = () => dialog.close();
    el("proceed").onclick = () => dialog.close("yes");
    dialog.showModal();
  });
}

async function api(path, body, headers = {}) {
  const json = body && !(body instanceof FormData);
  const response = await fetch("/v1/" + path, {
    method: body ? "POST" : "GET",
    headers: { "X-Require-Customer": "1", ...(json ? { "Content-Type": "application/json" } : {}), ...headers },
    body: json ? JSON.stringify(body) : body,
    credentials: "same-origin", cache: "no-store", redirect: "error", signal: AbortSignal.timeout(25000),
  });
  if (!response.ok) {
    const { detail } = await response.json().catch(() => ({}));
    if (response.status === 401 && !headers["X-Subscription-Token"] && !el("account").hidden) location.reload();
    const status = {
      400: "تصویر رسید یا شماره پیگیری را بررسی کنید.",
      401: "اعتبار حساب یا لینک اشتراک را بررسی کنید.",
      409: "این درخواست برای وضعیت فعلی سفارش امکان‌پذیر نیست. وضعیت را به‌روز کنید.",
      413: "تصویر رسید را کوچک‌تر کنید.",
      422: "اطلاعات واردشده را بررسی کنید.",
      429: "سفارش باز دارید یا تعداد درخواست‌ها زیاد است. کمی بعد دوباره تلاش کنید.",
    };
    const error = new Error(errors[detail] || status[response.status] || "انجام درخواست ممکن نشد. دوباره تلاش کنید.");
    error.status = response.status;
    error.detail = detail;
    throw error;
  }
  if (response.status !== 204 && response.status !== 202) return response.json();
}

function verification(enabled) {
  document.querySelector(".credentials h2").textContent = enabled ? "تأیید ایمیل" : "ورود به حساب";
  el("code-label").hidden = el("back").hidden = !enabled;
  el("code").required = enabled;
  el("email").readOnly = enabled;
  el("password").value = "";
  el("password").minLength = enabled ? 12 : 1;
  el("password").autocomplete = enabled ? "new-password" : "current-password";
  el("password-label").textContent = enabled ? "رمز جدید، حداقل ۱۲ نویسه" : "رمز عبور";
  el("submit-login").textContent = enabled ? "تأیید کد و ثبت رمز" : "ورود";
  el("send").textContent = enabled ? "ارسال دوباره کد" : "ثبت‌نام یا بازیابی رمز با کد ایمیل";
}

el("send").onclick = () => {
  if (!el("email").reportValidity()) return;
  run(async () => {
    await api("customer/code", { email: el("email").value });
    verification(true);
    return "کد تا ده دقیقه معتبر است. ثبت رمز جدید، نشست‌های قبلی را می‌بندد.";
  });
};
el("back").onclick = () => { verification(false); notice(""); };
el("login").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    const fields = { email: el("email").value, password: el("password").value };
    const verify = el("code").required;
    if (verify) fields.code = digits(el("code").value);
    await api(verify ? "customer/verify" : "customer/login", fields);
    el("login").reset();
    return load();
  });
};
el("logout").onclick = () => run(async () => {
  await api("customer/logout", {});
  location.replace("/customer");
});

function add(parent, tag, text) {
  const node = document.createElement(tag);
  node.textContent = text;
  parent.append(node);
  return node;
}

const postGateway = path => api("billing/" + path, {});

function renderOrder(order, refund) {
  const row = add(el("orders"), "article", "");
  row.id = "order-" + order.id;
  const id = encodeURIComponent(order.id);
  const path = "billing/orders/" + id;
  const cancel = "customer/orders/" + id + "/cancel";
  const ready = order.activation_status === "READY";
  const gateway = order.payment_method === "ONLINE_GATEWAY";
  const sandbox = gateway && order.gateway_sandbox;
  const labels = {
    AWAITING_RECEIPT: gateway ? "در انتظار پرداخت تتراپی" : "در انتظار واریز",
    PENDING_REVIEW: gateway ? "در انتظار تأیید تتراپی" : "در حال بررسی رسید",
    APPROVED: ready ? "فعال شد" : "پرداخت تأیید شد، در انتظار فعال‌سازی",
    EXPIRED: "پایان مهلت", REJECTED: "رد شد",
  };
  if (sandbox) labels.APPROVED = "پرداخت آزمایشی تأیید شد";
  if (order.verification_state === "REVIEW") labels[order.status] = "نیازمند بررسی";
  const heading = add(row, "div", "");
  heading.className = "order-title";
  add(heading, "h3", order.plan_title_fa);
  const state = add(heading, "span", labels[order.status] || "در حال بررسی");
  state.className = "state";
  if (ready && !refund) state.classList.add("ready");
  if (refund || ["EXPIRED", "REJECTED"].includes(order.status)) state.classList.add("closed");
  const invoice = add(row, "div", "");
  invoice.className = "invoice";
  add(invoice, "strong", money(order.final_price_toman));
  const method = gateway ? (sandbox ? "تتراپی آزمایشی" : "درگاه تتراپی") :
    order.payment_method === "WALLET" ? "کیف پول" : "کارت‌به‌کارت";
  add(invoice, "span", method);
  if (order.created_at_ms) add(invoice, "time", new Date(order.created_at_ms).toLocaleDateString("fa-IR"));
  add(row, "small", order.id).dir = "ltr";
  if (refund) {
    state.textContent = refund.finished ? "لغو شد" : "در حال لغو";
    add(row, "p", refund.finished ? "برگشت به کیف پول · " + money(refund.amount) : "در حال بررسی بازگشت وجه");
    return;
  }
  const verification = {
    BANK_WAIT: "با دریافت پیام بانکی منطبق، پرداخت خودکار تأیید می‌شود.",
    BANK_CONFIRMED: "واریز بانکی به‌صورت خودکار تطبیق داده شد.",
    GATEWAY_CONFIRMED: "تتراپی پرداخت را تأیید کرد.",
    ADMIN_CONFIRMED: "پرداخت توسط پشتیبانی تأیید شد.",
  }[order.verification_state];
  if (verification) add(row, "p", verification);
  if (gateway) {
    const box = add(row, "div", "");
    box.className = "payment-gateway";
    WebGateway.controls(box, order, run, postGateway, refresh);
  }
  if (sandbox && order.status === "APPROVED") {
    add(row, "p", "این تراکنش در محیط آزمایشی ثبت شده و اشتراک را فعال نمی‌کند.");
  }
  if (order.status === "AWAITING_RECEIPT" && (order.payment_method ?? "CARD_TO_CARD") === "CARD_TO_CARD") {
    const card = order.destination_card;
    add(row, "p", "مبلغ دقیق بالا را تا " + new Date(order.expires_at_ms).toLocaleString("fa-IR") + " واریز کنید.");
    const box = add(row, "div", "");
    box.className = "card";
    add(box, "strong", card.card_number.replace(/(.{4})(?=.)/g, "$1 ")).dir = "ltr";
    add(box, "span", card.holder_name_fa + " · " + card.bank_name_fa);
    add(box, "button", "کپی شماره کارت").onclick = () => run(async () => {
      await navigator.clipboard.writeText(card.card_number);
      return "شماره کارت کپی شد.";
    });
    const form = el("receipt").content.firstElementChild.cloneNode(true);
    const details = add(row, "details", "");
    add(details, "summary", "ثبت رسید و شماره پیگیری");
    details.append(form);
    form.onsubmit = event => {
      event.preventDefault();
      run(async () => {
        const tracking = digits(form.elements[0].value);
        const file = form.elements[1].files[0];
        if (!tracking && !file) return "شماره پیگیری یا تصویر رسید را وارد کنید.";
        if (file?.size > 512 * 1024) return "حجم تصویر نباید بیشتر از ۵۱۲ کیلوبایت باشد.";
        const body = new FormData();
        if (tracking) body.append("tracking_number", tracking);
        if (file) body.append("receipt_image", file, "receipt");
        await api(path + "/receipt", body);
        await refresh();
        return "رسید ثبت شد.";
      });
    };
  }
  if (!sandbox && ready && order.new_subscription && order.status === "APPROVED") {
    add(row, "button", "دریافت لینک").onclick = () => run(async () => {
      const { subscription_url } = await api(path + "/subscription");
      const link = row.querySelector("input") || add(row, "input", "");
      link.readOnly = true;
      link.dir = "ltr";
      link.setAttribute("aria-label", "لینک خصوصی اشتراک");
      link.value = subscription_url;
      return "لینک خصوصی است. آن را در برنامه اتصال وارد کنید.";
    });
    const button = add(row, "button", "برآورد مبلغ لغو");
    button.className = "cancel";
    button.onclick = () => run(async () => {
      const { amount, quote } = await api(cancel + "-preview");
      if (!await confirmPayment("لغو اشتراک", order.plan_title_fa + " غیرفعال می‌شود. مبلغ زیر به کیف پول شما برمی‌گردد.", amount, "تأیید لغو", true)) return;
      await api(cancel, { quote });
      await refresh();
      return "درخواست لغو ثبت شد.";
    });
  }
}

async function refresh() {
  const [wallet, history] = await Promise.all([api("customer/wallet"), api("billing/orders?limit=100")]);
  el("balance").textContent = money(wallet.balance_toman);
  el("orders").replaceChildren();
  el("empty").hidden = history.orders.length > 0;
  for (const order of history.orders) renderOrder(order, wallet.refunds.find(item => item.order_id === order.id));
}

async function load() {
  const account = await api("customer/me");
  el("identity").textContent = account.email;
  el("signin").hidden = true;
  el("account").hidden = false;
  await refresh();
  const catalog = await api("billing/plans");
  const { plans } = catalog;
  const webCheckout = WebGateway.methods(el("method"), catalog, true);
  el("purchase").hidden = !webCheckout;
  el("web-checkout-help").hidden = webCheckout;
  el("plan").replaceChildren(...plans.map(plan => {
    const option = new Option(plan.title_fa, plan.id);
    option.dataset.price = plan.price_toman;
    option.dataset.revision = plan.offer_revision;
    return option;
  }));
  const requested = new URLSearchParams(location.search).get("plan");
  if (requested) el("plan").value = requested;
  el("buy").disabled = !webCheckout || !plans.length;
  updatePurchase();
  if (!plans.length) return "فعلاً پلنی برای فروش وجود ندارد.";
  if (requested && !el("plan").value) return "بستهٔ انتخابی دیگر عرضه نمی‌شود. بستهٔ دیگری انتخاب کنید.";
}

function updatePurchase() {
  const plan = el("plan").selectedOptions[0];
  el("price").textContent = plan ? money(Number(plan.dataset.price)) : "—";
  el("buy").disabled = !plan || !el("method").value;
  el("buy").textContent = el("method").value === "ONLINE_GATEWAY" ? "ثبت سفارش و دریافت لینک پرداخت" :
    el("method").value === "WALLET" ? "بررسی و پرداخت" : "ثبت سفارش و دریافت شماره کارت";
}
el("plan").onchange = el("method").onchange = updatePurchase;
el("refresh").onclick = () => run(refresh);
el("kind").onchange = () => {
  const renewal = el("kind").value === "renew";
  el("link-label").hidden = !renewal;
  el("link").required = renewal;
  if (!renewal) el("link").value = "";
};
el("purchase").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    const plan = el("plan").selectedOptions[0];
    if (!plan || el("purchase").hidden) return;
    const body = { plan_id: plan.value, payment_method: el("method").value,
      expected_price_toman: Number(plan.dataset.price), expected_offer_revision: plan.dataset.revision };
    const headers = {};
    if (el("kind").value === "renew") {
      const match = el("link").value.trim().match(/^(?:https:\/\/[^/\s]+\/sub\/)?([\w~.-]{4,1024})\/?$/);
      if (!match) return "لینک یا توکن اشتراک معتبر نیست.";
      headers["X-Subscription-Token"] = match[1];
    }
    if (body.payment_method === "WALLET") {
      if (!await confirmPayment("پرداخت از کیف پول", el("kind").selectedOptions[0].text + " · " + plan.text, body.expected_price_toman, "تأیید پرداخت")) return;
    }
    const key = JSON.stringify([body, headers]);
    if (!attempts.has(key)) attempts.set(key, crypto.randomUUID());
    headers["Idempotency-Key"] = attempts.get(key);
    let order;
    try {
      order = await api("billing/orders", body, headers);
    } catch (error) {
      if (["PRICE_CHANGED", "OFFER_CHANGED"].includes(error.detail) || error.status === 404) {
        attempts.delete(key);
        await load();
        el("plan").value = plan.value;
        updatePurchase();
        return "پلن یا شرایط آن تغییر کرده است. پیش از ثبت مجدد، مشخصات و قیمت را بررسی کنید.";
      }
      throw error;
    }
    attempts.delete(key);
    el("link").value = "";
    if (order.payment_method === "ONLINE_GATEWAY" && order.status === "AWAITING_RECEIPT") {
      try {
        await WebGateway.prepare(order, postGateway);
      } finally {
        await refresh();
        el("order-" + order.id)?.scrollIntoView({ block: "start" });
      }
      return "سفارش ثبت شد. از دکمهٔ ورود به درگاه در همین سفارش پرداخت کنید.";
    }
    await refresh();
    el("order-" + order.id)?.scrollIntoView({ block: "start" });
    return "سفارش ثبت شد. وضعیت آن را در سفارش‌های حساب ببینید.";
  });
};
run(async () => {
  try {
    return await load();
  } catch (error) {
    if (!el("account").hidden) throw error;
    el("signin").hidden = false;
    if (error.status !== 401) throw error;
  }
});

window.addEventListener("pageshow", event => {
  if (event.persisted) location.reload();
});
