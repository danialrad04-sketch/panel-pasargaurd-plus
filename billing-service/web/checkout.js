"use strict";

const byId = (id) => document.getElementById(id);
const money = new Intl.NumberFormat("fa-IR");
const datetime = new Intl.DateTimeFormat("fa-IR", { dateStyle: "medium", timeStyle: "short" });
const statuses = {
  AWAITING_RECEIPT: ["در انتظار واریز", "مبلغ دقیق را تا پایان مهلت به کارت مقصد بفرستید. پس از شناسایی واریز، وضعیت خودکار به‌روز می‌شود."],
  PENDING_REVIEW: ["در انتظار بررسی", "رسید ثبت شد. پس از بررسی واریز، نتیجه اینجا نمایش داده می‌شود."],
  APPROVED: ["پرداخت تأیید شد", "واریز تأیید شد. اعمال پلن روی اشتراک از طریق پنل دونینو پلاس انجام می‌شود."],
  REJECTED: ["پرداخت رد شد", "واریز در بررسی دستی تأیید نشد."],
  EXPIRED: ["مهلت پایان یافت", "برای پرداخت، سفارش تازه‌ای ثبت کنید."],
};
const errors = {
  400: "تصویر رسید یا شمارهٔ پیگیری را بررسی کنید.",
  401: "لینک یا توکن اشتراک معتبر نیست. دوباره با اطلاعات اشتراک وارد شوید.",
  404: "سفارش یا پلن پیدا نشد.",
  409: "مهلت سفارش گذشته یا وضعیت آن تغییر کرده است. وضعیت را به‌روز کنید.",
  413: "حجم تصویر بیش از حد مجاز است. تصویر کوچک‌تری انتخاب کنید.",
  429: "درخواست‌های زیادی ثبت شده. کمی بعد دوباره امتحان کنید.",
};
const orderList = new Map();
const pendingKeys = new Map();
let token = "";
let selected = null;
let polling = null;
let busy = false;
const panelOrigin = location.pathname === "/subscription" && parent !== window
  ? document.querySelector('meta[name="panel-origin"]')?.content : null;

function statusText(order) {
  if (order.verification_state === "REVIEW") return ["نیازمند بررسی", "برای پیگیری، شناسهٔ سفارش را به پشتیبانی بدهید."];
  if (order.verification_state === "BANK_WAIT" && order.status === "AWAITING_RECEIPT") {
    return ["در انتظار واریز", "با دریافت پیام بانکی منطبق، پرداخت خودکار تأیید می‌شود."];
  }
  if (order.payment_method === "ONLINE_GATEWAY") {
    switch (order.status) {
      case "AWAITING_RECEIPT":
        return ["در انتظار پرداخت تتراپی", "برای پرداخت از همین سفارش استفاده کنید. اگر قبلاً پرداخت کرده‌اید، استعلام بگیرید."];
      case "PENDING_REVIEW":
        return ["در انتظار تأیید تتراپی", "اگر پرداخت کرده‌اید، دوباره پرداخت نکنید. برای پیگیری، استعلام بگیرید."];
      case "APPROVED":
        if (order.gateway_sandbox) return ["پرداخت آزمایشی تأیید شد", "این تراکنش در محیط آزمایشی ثبت شده و اشتراک را تمدید نمی‌کند."];
        if (order.activation_status === "READY") return ["تمدید شد", "پلن روی اشتراک شما اعمال شد."];
        return ["پرداخت تتراپی تأیید شد", "نتیجهٔ اعمال پلن را از تاریخچهٔ سفارش‌ها پیگیری کنید."];
      case "EXPIRED":
        return ["مهلت پرداخت پایان یافت", "اگر مبلغ کسر شده، دوباره واریز نکنید و سفارش را با پشتیبانی پیگیری کنید."];
      case "REJECTED":
        return ["پرداخت تتراپی رد شد", "برای پیگیری، شناسهٔ سفارش را به پشتیبانی بدهید."];
    }
  }
  if (order.status === "APPROVED") {
    if (order.activation_status === "READY") return ["تمدید شد", "پلن روی اشتراک شما اعمال شد."];
    if (order.activation_status === "PENDING") return ["در حال تمدید", "واریز تأیید شد. منتظر اعمال پلن بمانید و دوباره پرداخت نکنید."];
  }
  if (order.status === "REJECTED" && order.rejection_reason_fa) {
    return ["پرداخت رد شد", order.rejection_reason_fa];
  }
  return statuses[order.status] || ["در حال بررسی", ""];
}

function notice(message = "") {
  byId("notice").textContent = message;
  byId("notice").hidden = !message;
}

function subscriptionToken(value) {
  const input = value.trim();
  const match = /^https:\/\/[^\s]+$/i.test(input)
    ? new URL(input).pathname.match(/\/sub\/([^/]+)(?:\/|$)/)
    : null;
  const result = match ? decodeURIComponent(match[1]) : input;
  if (!/^[A-Za-z0-9_~.-]{4,1024}$/.test(result)) {
    throw new Error("لینک یا توکن اشتراک را بررسی کنید.");
  }
  return result;
}

async function request(path, { headers = {}, ...options } = {}) {
  const response = await fetch("/v1/billing/" + path, {
    ...options,
    headers: { ...headers, "X-Subscription-Token": token },
    cache: "no-store",
    credentials: "omit",
    redirect: "error",
    signal: AbortSignal.timeout(12000),
  });
  if (!response.ok) {
    if ([409, 503].includes(response.status)) {
      const problem = await response.json().catch(() => ({}));
      if (problem.detail === "RENEWAL_UNAVAILABLE") {
        throw new Error("در حال حاضر تمدید از پنل ممکن نیست. کمی بعد دوباره امتحان کنید.");
      }
      if (problem.detail === "SUBSCRIPTION_DISABLED") {
        throw new Error("اشتراک غیرفعال است. برای تمدید با پشتیبانی تماس بگیرید.");
      }
      if (problem.detail === "DESTINATION_CARD_NOT_CONFIGURED") {
        throw new Error("پرداخت کارت‌به‌کارت فعلاً در دسترس نیست.");
      }
      if (["PRICE_CHANGED", "OFFER_CHANGED"].includes(problem.detail)) {
        throw Object.assign(new Error("شرایط پلن تغییر کرده است."), { changed: true });
      }
      if (problem.detail === "GATEWAY_UNAVAILABLE") {
        throw new Error("درگاه در دسترس نیست. پیش از تلاش دوباره وضعیت سفارش را بررسی کنید.");
      }
    }
    throw Object.assign(new Error(errors[response.status] || "ارتباط با سرویس برقرار نشد. کمی بعد دوباره امتحان کنید."),
      { changed: response.status === 404 });
  }
  return response.json();
}

function renderHistory() {
  const list = byId("history");
  list.replaceChildren();
  byId("empty-history").hidden = orderList.size > 0;
  const orders = [...orderList.values()].sort((left, right) => right.created_at_ms - left.created_at_ms);
  for (const order of orders) {
    const row = document.createElement("li");
    const button = document.createElement("button");
    button.type = "button";
    button.className = "secondary";
    const label = statusText(order)[0];
    const name = document.createElement("span");
    name.textContent = order.plan_title_fa;
    const timestamp = document.createElement("small");
    timestamp.textContent = datetime.format(order.created_at_ms);
    name.append(timestamp);
    const state = document.createElement("span");
    state.className = "status";
    state.textContent = label;
    state.dataset.state = order.activation_status || order.status;
    button.append(name, state);
    button.setAttribute("aria-pressed", order.id === selected?.id);
    button.addEventListener("click", () => run(async () => {
      showOrder(await request("orders/" + encodeURIComponent(order.id)));
      byId("order-title").focus();
    }));
    row.append(button);
    list.append(row);
  }
}

const postGateway = path => request(path, { method: "POST" });

function showOrder(order) {
  if (selected?.id !== order.id) {
    byId("receipt-form").reset();
    byId("receipt-form").closest("details").open = false;
  }
  if (panelOrigin && selected?.id === order.id && selected.activation_status !== "READY" &&
      order.status === "APPROVED" && order.activation_status === "READY") {
    parent.postMessage({ type: "pg-renewed" }, panelOrigin);
  }
  selected = order;
  orderList.set(order.id, order);
  const [label, description] = statusText(order);
  byId("order").hidden = false;
  if (byId("status").textContent !== label) byId("status").textContent = label;
  byId("status").dataset.state = order.activation_status || order.status;
  byId("plan-name").textContent = order.plan_title_fa;
  byId("status-description").textContent = description;
  byId("amount").textContent = money.format(order.final_price_toman) + " تومان";
  byId("order-id").textContent = order.id;
  const gateway = order.payment_method === "ONLINE_GATEWAY";
  const awaiting = order.status === "AWAITING_RECEIPT";
  const cardPayment = (order.payment_method ?? "CARD_TO_CARD") === "CARD_TO_CARD";
  const awaitingCard = awaiting && cardPayment;
  byId("amount-label").textContent = gateway ? "قیمت پلن" : "مبلغ دقیق";
  WebGateway.controls(byId("renew-gateway"), order, run, postGateway, refreshOrder);
  byId("gateway-method-row").hidden = !gateway;
  byId("gateway-method").textContent = order.gateway_sandbox ? "تتراپی آزمایشی" : "درگاه تتراپی";
  byId("deadline-row").hidden = !awaiting;
  byId("deadline").textContent = datetime.format(order.expires_at_ms);
  byId("payment-details").hidden = !awaitingCard;
  byId("receipt-panel").hidden = !cardPayment || order.has_receipt_image ||
    !["AWAITING_RECEIPT", "PENDING_REVIEW", "APPROVED"].includes(order.status);
  byId("tracking").disabled = !awaitingCard;
  byId("tracking").hidden = !awaitingCard;
  document.querySelector('label[for="tracking"]').hidden = !awaitingCard;
  byId("receipt-panel").querySelector("summary").textContent =
    awaitingCard ? "ارسال تصویر رسید یا شمارهٔ پیگیری" : "پیوست تصویر رسید";
  if (awaitingCard) {
    const card = order.destination_card;
    byId("card-number").textContent = card.card_number.replace(/(.{4})(?=.)/g, "$1 ");
    byId("card-owner").textContent = [card.holder_name_fa, card.bank_name_fa].filter(Boolean).join(" · ");
  }
  const list = [...byId("history").querySelectorAll("button")];
  // Preserve focus on a history entry while updating its accessible selection.
  const focusIndex = list.indexOf(document.activeElement);
  renderHistory();
  if (focusIndex >= 0) byId("history").querySelectorAll("button")[focusIndex]?.focus();
}

async function refreshOrder() {
  if (selected) showOrder(await request("orders/" + encodeURIComponent(selected.id)));
}

async function run(action, { background = false } = {}) {
  if (busy) return;
  busy = true;
  if (!background) document.querySelector("main").setAttribute("aria-busy", "true");
  window.clearTimeout(polling);
  if (!background) notice();
  try {
    await action();
  } catch (error) {
    const text = error.name === "TypeError" || error.name === "TimeoutError" || error.name === "AbortError"
      ? "ارتباط با سرویس برقرار نشد. دوباره امتحان کنید."
      : error.message;
    if (!background || byId("notice").hidden) notice(text);
  } finally {
    document.querySelector("main").removeAttribute("aria-busy");
    busy = false;
    if (["AWAITING_RECEIPT", "PENDING_REVIEW"].includes(selected?.status) || selected?.activation_status === "PENDING") {
      polling = window.setTimeout(() => run(refreshOrder, { background: true }), 10000);
    }
  }
}

async function signIn(value) {
  try {
    token = subscriptionToken(value);
    notice("در حال دریافت پلن‌ها و سفارش‌ها…");
    const [catalog, history] = await Promise.all([request("plans"), request("orders")]);
    const plans = catalog.plans.map((plan, index) => {
      const row = document.createElement("label");
      const radio = document.createElement("input");
      radio.type = "radio";
      radio.name = "plan";
      radio.value = plan.id;
      radio.dataset.price = plan.price_toman;
      radio.dataset.revision = plan.offer_revision;
      radio.checked = index === 0;
      const title = document.createElement("span");
      title.textContent = plan.title_fa;
      const features = document.createElement("small");
      features.textContent = [plan.duration_days && money.format(plan.duration_days) + " روز",
        plan.max_devices && money.format(plan.max_devices) + " دستگاه"].filter(Boolean).join(" · ");
      title.append(features);
      const price = document.createElement("strong");
      price.textContent = money.format(plan.price_toman);
      const unit = document.createElement("small");
      unit.textContent = "تومان";
      price.append(unit);
      row.append(radio, title, price);
      return row;
    });
    const webCheckout = WebGateway.methods(byId("renew-method"), catalog);
    updateMethod();
    byId("choices").replaceChildren(...plans);
    byId("plan-form").hidden = !webCheckout;
    byId("card-checkout-help").hidden = !webCheckout;
    byId("web-checkout-help").hidden = webCheckout;
    byId("plan-form").querySelector("button").disabled = !webCheckout || !plans.length;
    for (const order of history.orders) orderList.set(order.id, order);
    byId("signin-form").reset();
    byId("signin").hidden = true;
    byId("account").hidden = false;
    notice(plans.length ? "" : "در حال حاضر پلنی برای تمدید عرضه نشده است.");
    if (history.orders.length) showOrder(history.orders[0]);
    else renderHistory();
    if (!panelOrigin) {
      if (webCheckout) byId("choices").querySelector("input")?.focus();
      else byId("signout").focus();
    }
  } catch (error) {
    token = "";
    if (panelOrigin) byId("retry").hidden = false;
    throw error;
  }
}

byId("signin-form").addEventListener("submit", (event) => {
  event.preventDefault();
  run(() => signIn(byId("subscription").value));
});

if (panelOrigin) {
  document.body.classList.add("embedded");
  byId("retry").addEventListener("click", () => location.reload());
  byId("signin").hidden = true;
  notice("در حال اتصال به اشتراک…");
  const handshakeTimeout = window.setTimeout(() => {
    notice("لینک از پنل دریافت نشد. پنجرهٔ پرداخت را ببندید و از صفحهٔ اشتراک دوباره باز کنید.");
    byId("retry").hidden = false;
  }, 8000);
  function receiveLogin(event) {
    if (event.source !== parent || event.origin !== panelOrigin ||
        event.data?.type !== "pg-login" || typeof event.data.token !== "string") return;
    window.clearTimeout(handshakeTimeout);
    byId("retry").hidden = true;
    window.removeEventListener("message", receiveLogin);
    run(() => signIn(event.data.token));
  }
  window.addEventListener("message", receiveLogin);
  parent.postMessage({ type: "pg-ready" }, panelOrigin);
}

byId("signout").addEventListener("click", () => run(() => {
  token = "";
  selected = null;
  orderList.clear();
  pendingKeys.clear();
  WebGateway.reset();
  byId("renew-gateway").replaceChildren();
  byId("choices").replaceChildren();
  byId("history").replaceChildren();
  byId("receipt-form").reset();
  for (const id of ["status", "plan-name", "status-description", "amount", "order-id", "deadline", "card-number", "card-owner"]) {
    byId(id).textContent = "";
  }
  byId("order").hidden = true;
  byId("account").hidden = true;
  byId("signin").hidden = false;
  byId("subscription").focus();
}));

function updateMethod() {
  byId("renew-submit").textContent = byId("renew-method").value === "ONLINE_GATEWAY"
    ? "ثبت سفارش و دریافت لینک پرداخت" : "دریافت مبلغ و شماره کارت";
}
byId("renew-method").onchange = updateMethod;

byId("plan-form").addEventListener("submit", (event) => {
  event.preventDefault();
  run(async () => {
    const plan = byId("choices").querySelector(":checked");
    if (!plan || byId("plan-form").hidden) return;
    notice("در حال ثبت سفارش…");
    const body = JSON.stringify({ plan_id: plan.value, payment_method: byId("renew-method").value,
      expected_price_toman: Number(plan.dataset.price), expected_offer_revision: plan.dataset.revision });
    if (!pendingKeys.has(body)) pendingKeys.set(body, crypto.randomUUID());
    let order;
    try {
      order = await request("orders", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Idempotency-Key": pendingKeys.get(body) },
        body,
      });
    } catch (error) {
      if (!error.changed) throw error;
      pendingKeys.delete(body);
      await signIn(token);
      const updated = [...byId("choices").querySelectorAll("input")].find(input => input.value === plan.value);
      if (updated) updated.checked = true;
      else for (const input of byId("choices").querySelectorAll("input")) input.checked = false;
      notice("پلن یا شرایط آن تغییر کرده است. قیمت و مشخصات تازه را دوباره بررسی کنید.");
      return;
    }
    pendingKeys.delete(body);
    notice();
    showOrder(order);
    byId("order-title").focus();
    if (order.payment_method === "ONLINE_GATEWAY" && order.status === "AWAITING_RECEIPT") {
      await WebGateway.prepare(order, postGateway);
      await refreshOrder();
    }
  });
});

async function compressReceipt(file) {
  if (file.size > 12 * 1024 * 1024 || !["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
    throw new Error("تصویر JPG، PNG یا WebP تا ۱۲ مگابایت انتخاب کنید.");
  }
  const image = await createImageBitmap(file).catch(() => {
    throw new Error("تصویر خوانده نشد. تصویر دیگری انتخاب کنید.");
  });
  try {
    const canvas = document.createElement("canvas");
    for (const limit of [1600, 1200, 900, 640]) {
      const ratio = Math.min(1, limit / Math.max(image.width, image.height));
      canvas.width = Math.max(1, Math.round(image.width * ratio));
      canvas.height = Math.max(1, Math.round(image.height * ratio));
      const ctx = canvas.getContext("2d");
      ctx.fillStyle = "white";
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      ctx.drawImage(image, 0, 0, canvas.width, canvas.height);
      const blob = await new Promise(resolve => canvas.toBlob(resolve, "image/jpeg", 0.82));
      if (blob && blob.size <= 350 * 1024) return blob;
    }
    throw new Error(errors[413]);
  } finally {
    image.close();
  }
}

byId("receipt-form").addEventListener("submit", (event) => {
  event.preventDefault();
  run(async () => {
    if (!selected || byId("receipt-panel").hidden) return;
    const body = new FormData();
    const file = byId("photo").files[0];
    const tracking = byId("tracking").disabled ? "" : byId("tracking").value.trim();
    if (!file && !tracking) throw new Error("تصویر رسید یا شمارهٔ پیگیری را وارد کنید.");
    if (tracking) body.append("tracking_number", tracking);
    notice("در حال ارسال رسید…");
    if (file) body.append("receipt_image", await compressReceipt(file), "receipt.jpg");
    const order = await request("orders/" + encodeURIComponent(selected.id) + "/receipt", { method: "POST", body });
    byId("receipt-form").reset();
    byId("receipt-panel").open = false;
    showOrder(order);
    notice("رسید ثبت شد.");
  });
});

byId("refresh").addEventListener("click", () => run(refreshOrder));
byId("copy").addEventListener("click", () => run(async () => {
  if (!selected || byId("payment-details").hidden) return;
  await navigator.clipboard.writeText(selected.destination_card.card_number);
  notice("شمارهٔ کارت کپی شد.");
}));

byId("copy-amount").addEventListener("click", () => run(async () => {
  if (!selected || byId("payment-details").hidden) return;
  await navigator.clipboard.writeText(String(selected.final_price_toman));
  notice("مبلغ به تومان کپی شد.");
}));

byId("help").addEventListener("click", () => byId("guide").showModal());
byId("close-help").addEventListener("click", () => byId("guide").close());
byId("paste").addEventListener("click", async () => {
  const input = byId("subscription");
  input.focus();
  try {
    const value = (await navigator.clipboard.readText()).trim();
    if (!value || value.length > input.maxLength) throw new Error();
    if (!byId("signin").hidden) return;
    input.value = value;
    notice();
  } catch {
    notice("لینک را کپی کنید و در کادر اشتراک بچسبانید.");
  }
});

const tips = [
  ["پلن مناسب را انتخاب کنید", "مدت، حجم و قیمت پلن‌ها را با هم مقایسه کنید."],
  ["مبلغ دقیق را واریز کنید", "مبلغ سفارش را بدون گرد کردن کارت‌به‌کارت کنید."],
  ["تمدید را پیگیری کنید", "وضعیت سفارش را از همین لینک دنبال کنید."],
];
let step = 0;
const dots = document.querySelectorAll(".dots button");
function showTip(index) {
  step = index;
  byId("step").textContent = "گام " + money.format(index + 1) + " از ۳";
  byId("tip-title").textContent = tips[index][0];
  byId("tip-text").textContent = tips[index][1];
  dots.forEach((dot, i) => dot.setAttribute("aria-pressed", i === index));
}
dots.forEach((dot, index) => dot.addEventListener("click", () => showTip(index)));
byId("next-tip").addEventListener("click", () => showTip((step + 1) % tips.length));
showTip(0);
