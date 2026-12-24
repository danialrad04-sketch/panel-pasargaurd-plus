"use strict";

const get = (id) => document.getElementById(id);
const fa = new Intl.NumberFormat("fa-IR");
const compact = new Intl.NumberFormat("fa-IR", { notation: "compact", maximumFractionDigits: 1 });
const fullDate = new Intl.DateTimeFormat("fa-IR", { timeZone: "Asia/Tehran", dateStyle: "medium", timeStyle: "short" });
const dayLabel = new Intl.DateTimeFormat("fa-IR", { timeZone: "Asia/Tehran", month: "numeric", day: "numeric" });
const localClock = new Intl.DateTimeFormat("fa-IR", { timeZone: "Asia/Tehran", timeStyle: "short" });
const today = new Intl.DateTimeFormat("fa-IR", { timeZone: "Asia/Tehran", dateStyle: "full" });
const titles = { studio:"استودیوی دونینو", verification: "تأیید هوشمند", promotions: "فروش و تخفیف", tetrapay: "درگاه تتراپی", operations: "عملیات و پشتیبانی", overview: "نمای کلی", orders: "سفارش‌ها", receipts: "صف فیش‌ها", deposits: "واریزی‌ها", activity: "فعالیت‌ها", catalog: "پلن‌ها", settings: "تنظیمات" };
const statusLabels = {
  AWAITING_RECEIPT: "در انتظار واریز", PENDING_REVIEW: "در انتظار بررسی",
  APPROVED: "تأییدشده", REJECTED: "ردشده", EXPIRED: "منقضی",
  matched: "دارای سفارش", unmatched: "بدون سفارش",
};
const decisionLabels = { TETRAPAY_PAID: "تأیید پرداخت از تتراپی", TETRAPAY_TEST_PAID: "تأیید آزمایشی از تتراپی", ADMIN_MATCHED: "تطبیق دستی واریز و تأیید پرداخت", ADMIN_EXPEDITED: "تسریع فعال‌سازی توسط مدیر", ADMIN_CANCEL: "لغو سفارش پرداخت‌نشده توسط مدیر", SMS_APPROVED: "تأیید خودکار با پیامک بانک", ADMIN_APPROVED: "تأیید دستی مدیر", ADMIN_REJECTED: "رد دستی مدیر" };
const activityLabels = {
  CHECKS_ENABLED: "فعال‌سازی استعلام خودکار", CHECKS_PAUSED: "توقف استعلام خودکار",
  PROMO_CREATED: "ثبت تخفیف زمان‌دار", PROMO_CANCELLED: "لغو تخفیف زمان‌دار",
  TETRAPAY_SETTINGS: "تنظیم درگاه تتراپی",
  ...decisionLabels, SUPPORT_REPLY: "پاسخ پشتیبان", SUPPORT_TRIAGE: "ارجاع و اولویت گفت‌وگو", SUPPORT_NOTE: "یادداشت داخلی", SUPPORT_STATUS: "تغییر وضعیت گفت‌وگو", SERVICE_INCIDENT: "انتشار اطلاعیه", LOGIN: "ورود به پنل", LOGOUT: "خروج از پنل",
  RELEASE_UPDATED: "تغییر نسخهٔ برنامه", WALLET_PAID: "پرداخت از کیف پول", CUSTOMER_CANCELLED: "لغو اشتراک و ثبت اعتبار کیف پول", CATALOG_UPDATED: "تغییر پلن فروش", ANDROID_STOREFRONT_UPDATED: "تغییر فروشگاه اندروید", CARD_UPDATED: "تغییر کارت مقصد", PROVISIONING_UPDATED: "تغییر تنظیمات ساخت اشتراک",
};
const date = (value) => value ? fullDate.format(value) : "—";
const money = (value) => fa.format(value) + " تومان";
let active = null;
let activeLoad = null;
let orderPage = 1;
let receiptPage = 1;
let receiptFilter = "";
let depositPage = 1;
let activityPage = 1;
let detailVersion = 0;
let detailController;
let detailTrigger;
let reviewInProgress = false;
let saving = false;
let chosenGroups = [];
let releases = {};
let uploadedAPKs = [];
let chartSeries = [];
let showingCount = false;
let chartTotals;

function node(tag, text, className) {
  const element = document.createElement(tag);
  if (text != null) element.textContent = text;
  if (className) element.className = className;
  return element;
}

function button(text, action, style = "subtle") {
  const element = node("button", text, "button " + style);
  element.type = "button";
  element.addEventListener("click", action);
  return element;
}

function setNotice(text = "", error = false, target = get("notice")) {
  target.textContent = text;
  target.hidden = !text;
  target.toggleAttribute("data-error", error);
}

async function request(path, options = {}) {
  const { headers = {}, signal, raw = false, ...rest } = options;
  let response;
  try {
    const timeout = AbortSignal.timeout(12000);
    response = await fetch("/admin" + path, {
      ...rest, headers: { ...headers, Accept: "application/json" }, cache: "no-store",
      credentials: "same-origin", signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
    });
  } catch (error) {
    if (error.name === "AbortError") throw error;
    throw new Error("ارتباط با سرویس برقرار نشد. دوباره امتحان کنید.");
  }
  if (response.status === 401) {
    location.replace("/admin/login");
    throw new Error("نشست شما پایان یافته است. دوباره وارد شوید.");
  }
  if (!response.ok) {
    if (path === "/api/releases/android" && response.status === 409) {
      throw new Error("مخزن GitHub برای به‌روزرسانی خودکار پیکربندی نشده است.");
    }
    if (raw && response.status === 422) {
      throw new Error("برای دریافت CSV با کمتر از ۱۰ هزار سفارش، فیلترهای دقیق‌تری انتخاب کنید.");
    }
    const detail = (await response.json().catch(() => null))?.detail;
    const messages = {
      INCIDENT_CHANGED: "این پیام ویرایش شده است. فهرست را تازه کنید و آخرین نسخه را باز کنید.",
      SERVER_SCOPE_REQUIRES_CONNECTION: "انتخاب سرور فقط در بخش اتصال مجاز است.",
      CHECK_CLOSED: "سفارش باز نیست یا لینک پرداختی ندارد.",
      CHECK_WAIT: "برای استعلام مجدد ۱۰ ثانیه صبر کنید.",
      GATEWAY_UNAVAILABLE: "ارتباط با درگاه برقرار نشد. وضعیت کلیدها و اتصال را بررسی کنید.",
      GATEWAY_INVALID_RESULT: "پاسخ درگاه معتبر نیست. سفارش را بررسی کنید.",
      GATEWAY_PAYMENT_MISMATCH: "اطلاعات تراکنش مغایرت دارد. پرداخت را از پنل پذیرنده پیگیری کنید.",
      PROMO_PLAN_CHANGED: "پلن تغییر کرده است. صفحه را تازه کنید.",
      PROMO_TERMS: "قیمت ویژه و بازهٔ زمانی حداکثر ۹۰ روز را بررسی کنید.",
      PROMO_OVERLAP: "در این بازه برای همین پلن پیشنهاد دیگری وجود دارد.",
      PROMO_ENDED: "این پیشنهاد قبلاً تمام یا لغو شده است.",
      GATEWAY_OPEN_ORDERS: "ابتدا سفارش‌های واقعی باز را تعیین تکلیف کنید.",
      GATEWAY_INVALID_SETTINGS: "کلید API با tp_live_ و کلید وب‌هوک با whsec_ شروع می‌شود. هر دو را بررسی کنید.",
      GATEWAY_KEY_UNAVAILABLE: "کلید رمزگذاری سرور تغییر کرده است. مقدار قبلی BILLING_KEY را بازیابی کنید.",
      APK_METADATA_MISMATCH: "نام بسته، نسخه، شمارهٔ ساخت یا معماری با اطلاعات فایل APK هماهنگ نیست.",
      INVALID_APK: "اطلاعات فایل APK معتبر یا قابل خواندن نیست.",
      STOREFRONT_PLAN_NOT_OFFERED: "پلن پیشنهادی دیگر قابل خرید نیست. پلن دیگری یا انتخاب خودکار را برگزینید.",
      MATCH_UNAVAILABLE: "این واریز یا سفارش دیگر برای تطبیق در دسترس نیست.",
      DEPOSIT_BELOW_PLAN_PRICE: "مبلغ واریزی کمتر از قیمت پلن است.",
      DEPOSIT_ALREADY_ACCOUNTED: "سفارشی با مبلغ این واریز قبلاً تأیید شده است.",
      MATCH_REASON_REQUIRED: "دلیل تطبیق را وارد کنید.",
      PANEL_UPDATER_UNAVAILABLE: "سرویس آپدیت روی میزبان در دسترس نیست.",
      RECEIPT_CHANGED: "رسید یا جزئیات پرداخت تغییر کرده است. نسخهٔ تازه را دوباره بررسی کنید.",
    };
    if (typeof detail === "string" && Object.hasOwn(messages, detail)) throw Object.assign(new Error(messages[detail]), { code: detail });
    const errors = {
      403: "این درخواست از دامنهٔ فعلی پذیرفته نشد.",
      404: "این سفارش پیدا نشد.",
      409: "سفارش قبلاً بررسی شده است. وضعیت را دوباره بارگیری کنید.",
      422: "اطلاعات واردشده را بررسی کنید.",
    };
    throw new Error(errors[response.status] || "سرویس پاسخ نداد. دوباره تلاش کنید.");
  }
  if (raw) return response;
  return response.status === 204 ? null : response.json();
}

function status(value) {
  const element = node("span", statusLabels[value] || "نامشخص", "tag");
  element.dataset.state = value;
  return element;
}

function isGateway(order) {
  return order.payment_method === "ONLINE_GATEWAY";
}

function methodLabel(order) {
  if (isGateway(order)) return order.gateway_sandbox ? "تتراپی آزمایشی" : "درگاه تتراپی";
  return order.payment_method === "WALLET" ? "کیف پول" : "کارت‌به‌کارت";
}

function orderStatus(order) {
  const badge = status(order.status);
  if (isGateway(order)) {
    const labels = {
      AWAITING_RECEIPT: "در انتظار پرداخت تتراپی",
      PENDING_REVIEW: "در انتظار تأیید تتراپی",
      APPROVED: order.gateway_sandbox ? "تأیید آزمایشی" : "تأیید تتراپی",
    };
    badge.textContent = labels[order.status] || badge.textContent;
  }
  return badge;
}

function table(target, columns, rows, empty) {
  if (!rows.length) {
    target.replaceChildren(node("p", empty, "empty"));
    return;
  }
  const element = node("table", null, "reui-table");
  const header = element.createTHead().insertRow();
  columns.forEach(([label, className]) => {
    const cell = node("th", label, className);
    cell.scope = "col";
    header.append(cell);
  });
  const body = element.createTBody();
  for (const values of rows) {
    const row = body.insertRow();
    values.forEach((value, index) => {
      const cell = row.insertCell();
      cell.dataset.label = columns[index][0];
      if (columns[index][1]) cell.className = columns[index][1];
      if (value instanceof Node) cell.append(value);
      else cell.textContent = value ?? "—";
    });
  }
  target.replaceChildren(element);
}

function ordersTable(target, orders, empty = "سفارشی در این فهرست پیدا نشد.") {
  table(target, [["اشتراک و پلن"], ["مبلغ"], ["وضعیت"], ["زمان ثبت", "optional"], ["جزئیات"]], orders.map((order) => {
    const customer = node("div", null, "order-identity");
    customer.append(node("strong", order.subscriber || "—"), node("p", order.plan_title_fa));
    if (target.id === "orders-table") {
      const identifier = node("bdi", order.id.slice(-8).toUpperCase(), "order-reference");
      identifier.title = "بخش پایانی شناسهٔ سفارش";
      customer.append(identifier);
    }
    if (isGateway(order)) customer.append(node("span", methodLabel(order), "receipt-flag"));
    else if (order.has_receipt_image) customer.append(node("span", "عکس فیش", "receipt-flag"));
    const review = !isGateway(order) && order.status === "PENDING_REVIEW";
    return [
      customer, node("strong", money(order.final_price_toman), "order-value"),
      orderStatus(order), date(order.created_at_ms),
      button(review ? "بررسی فیش" : "جزئیات", () => showOrder(order.id), review ? "subtle" : "text-button"),
    ];
  }), empty);
}

function pages(target, total, size, current, change) {
  const pageCount = Math.max(1, Math.ceil(total / size));
  const actions = node("div");
  const previous = button("قبلی", () => change(current - 1));
  const next = button("بعدی", () => change(current + 1));
  previous.disabled = current <= 1;
  next.disabled = current >= pageCount;
  actions.append(previous, next);
  const info = node("span", fa.format(total) + " مورد · صفحهٔ " + fa.format(current) + " از " + fa.format(pageCount));
  target.replaceChildren(info, actions);
}

function renderChart() {
  const series = chartSeries;
  const diagram = get("chart");
  diagram.classList.toggle("dense", series.length > 7);
  const metric = showingCount ? "count" : "amount";
  get("chart-title").textContent = showingCount ? "تعداد سفارش‌های تأییدشده" : "مبلغ تأییدشده";
  get("chart-unit").textContent = showingCount ? "سفارش" : "تومان";
  if (chartTotals) get("revenue").textContent = fa.format(chartTotals[metric]);
  const peak = Math.max(0, ...series.map((point) => point[metric]));
  const targetStep = Math.max(1, peak / 4);
  const magnitude = 10 ** Math.floor(Math.log10(targetStep));
  const step = [1, 2, 2.5, 5, 10].map((factor) => factor * magnitude)
    .find((value) => value >= targetStep && (!showingCount || Number.isInteger(value)));
  const axis = get("chart-axis");
  axis.replaceChildren(...(peak ? [4, 3, 2, 1, 0] : [0]).map((tick) =>
    node("span", (showingCount ? fa : compact).format(tick * step))));
  const tip = get("chart-tip");
  tip.textContent = peak ? "برای دیدن جزئیات، یک روز را انتخاب کنید." :
    series.length ? "در این بازه سفارش تأییدشده‌ای ثبت نشده است." : "";
  diagram.setAttribute("aria-label", showingCount ? "روند روزانهٔ تعداد سفارش‌های تأییدشده" :
    "روند روزانهٔ مبلغ تأییدشده");
  diagram.replaceChildren(...series.map((point) => {
    const description = dayLabel.format(point.start) + "، " + money(point.amount) + " · " + fa.format(point.count) + " سفارش";
    const wrap = node("button", null, "bar-wrap");
    wrap.type = "button";
    wrap.title = description;
    wrap.setAttribute("aria-label", description);
    wrap.addEventListener("click", () => { tip.textContent = description; });
    const bar = node("progress");
    bar.max = step * 4;
    bar.value = point[metric];
    bar.setAttribute("aria-hidden", "true");
    wrap.append(bar, node("time", dayLabel.format(point.start)));
    return wrap;
  }));
}

function renderReviewQueue(orders) {
  const queue = get("review-queue");
  orders = orders.filter(order => !isGateway(order));
  if (!orders.length) {
    queue.replaceChildren(node("p", "رسیدی در صف بررسی نیست.", "empty"));
    return;
  }
  queue.replaceChildren(...orders.map((order) => {
    const item = node("div", null, "review-item");
    const identity = node("div");
    identity.append(node("h3", order.subscriber || "اشتراک جدید"), node("p", order.plan_title_fa));
    if (order.has_receipt_image) identity.append(node("span", "عکس فیش", "receipt-flag"));
    const actions = node("div", null, "review-side");
    actions.append(node("strong", money(order.final_price_toman)),
      button("بررسی", () => showOrder(order.id), "text-button"));
    item.append(identity, actions);
    return item;
  }));
}

async function overview(signal) {
  const data = await request("/api/overview?days=" + get("period").value, { signal });
  if (signal.aborted) return;
  chartTotals = { amount: data.approved_amount, count: data.approved_count };
  get("hero-amount").textContent = fa.format(data.approved_amount);
  get("average-order").textContent = data.approved_count ? money(Math.round(data.approved_amount / data.approved_count)) : "—";
  const peak = data.series.reduce((best, day) => day.amount > (best?.amount || 0) ? day : best, null);
  get("peak-day").textContent = peak ? dayLabel.format(peak.start) + " · " + money(peak.amount) : "—";
  get("activation-count").textContent = fa.format(data.activating_count ?? 0);
  get("oldest-activation").textContent = data.oldest_activation_ms ?
    "قدیمی‌ترین تأیید منتظر فعال‌سازی " + date(data.oldest_activation_ms) : "";
  get("paid-metric").textContent = fa.format(data.approved_count);
  get("awaiting-metric").textContent = fa.format(data.awaiting_count);
  get("review-metric").textContent = fa.format(data.pending_count);
  const oldestReview = get("oldest-review");
  oldestReview.hidden = !data.oldest_pending_ms;
  oldestReview.textContent = data.oldest_pending_ms ? "ثبت قدیمی‌ترین سفارش صف " + date(data.oldest_pending_ms) : "";
  get("approved").textContent = fa.format(data.approved_count);
  get("automatic").textContent = fa.format(data.automatic_count);
  get("manual").textContent = fa.format(data.approved_count - data.automatic_count);
  get("pending").textContent = fa.format(data.pending_count);
  get("unmatched").textContent = fa.format(data.unmatched_count);
  get("bank-name").textContent = data.bank || "کارت مقصد فعال نشده";
  get("card-preview").textContent = data.card_last4 ? "•••• •••• •••• " + data.card_last4 : "—";
  const accountMode = data.sms_account_configured ? "شناسهٔ حساب" : "شناسهٔ حساب ثبت نشده";
  get("sms-mode").textContent = data.sms_format === "blu" ? "بلو" : accountMode;
  ordersTable(get("recent"), data.orders);
  renderReviewQueue(data.review_queue);
  chartSeries = data.series;
  renderChart();
  if (data.analyst) {
    for (const link of document.querySelectorAll('a[href^="#"]:not([href="#overview"])')) link.hidden=true;
    get("recent-deposits").textContent="دسترسی تحلیلگر فقط به گزارش کلی است.";
    get("global-search-form").hidden=true;
  } else await recentDeposits(signal);
}

async function recentDeposits(signal) {
  const target = get("recent-deposits");
  try {
    const data = await request("/api/deposits?page=1", { signal });
    if (!signal.aborted) depositsTable(target, data.deposits.slice(0, 4));
  } catch (error) {
    if (!signal.aborted) target.replaceChildren(node("p", error.message, "empty"));
  }
}

function orderFilters() {
  return new URLSearchParams({
    q: get("search").value.trim(), status: get("order-status").value,
    receipt: get("receipt-filter").value, activation: get("activation-filter").value,
    payment_method: get("order-method").value, sort: get("order-sort").value,
  });
}

async function orderList(signal) {
  const query = orderFilters();
  query.set("page", orderPage);
  const data = await request("/api/orders?" + query, { signal });
  if (signal.aborted) return;
  const last = Math.max(1, Math.ceil(data.total / data.page_size));
  if (orderPage > last) {
    orderPage = last;
    return orderList(signal);
  }
  get("order-result-count").textContent = fa.format(data.total) + " سفارش";
  ordersTable(get("orders-table"), data.orders);
  pages(get("orders-pages"), data.total, data.page_size, orderPage, (page) => { orderPage = page; load(); });
}

async function receiptList(signal) {
  const query = new URLSearchParams({
    status: "PENDING_REVIEW", payment_method: "CARD_TO_CARD", receipt: receiptFilter, page: receiptPage,
  });
  const data = await request("/api/orders?" + query, { signal });
  if (signal.aborted) return;
  const last = Math.max(1, Math.ceil(data.total / data.page_size));
  if (receiptPage > last) {
    receiptPage = last;
    return receiptList(signal);
  }
  get("receipt-count").textContent = fa.format(data.total);
  ordersTable(get("receipts-table"), data.orders, receiptFilter ? "فیش تصویری در صف نیست." : "در حال حاضر فیشی برای بررسی در صف نیست.");
  pages(get("receipts-pages"), data.total, data.page_size, receiptPage, (page) => { receiptPage = page; load(); });
}

function depositsTable(target, deposits) {
  table(target, [["مبلغ"], ["زمان دریافت"], ["وضعیت تطبیق"], ["سفارش"]], deposits.map((deposit) => [
    money(deposit.amount), date(deposit.received), status(deposit.order_id ? "matched" : "unmatched"),
    deposit.order_id ? button("مشاهدهٔ سفارش", () => showOrder(deposit.order_id), "text-button") :
      button("تطبیق دستی", () => openDepositMatch(deposit), "text-button"),
  ]), "واریزی در این فهرست پیدا نشد.");
}

async function depositList(signal) {
  const query = new URLSearchParams({ page: depositPage, match: get("deposit-match").value });
  const data = await request("/api/deposits?" + query, { signal });
  if (signal.aborted) return;
  depositsTable(get("deposits-table"), data.deposits);
  pages(get("deposits-pages"), data.total, data.page_size, depositPage, (page) => { depositPage = page; load(); });
}

async function catalogList(signal) {
  const data = await request("/api/catalog", { signal });
  if (signal.aborted) return;
  get("display-limit").value = data.maximum;
  const offered = new Set(data.offered);
  const prices = new Map(Object.entries(data.current_prices || {}));
  const reasons = { hidden: "مخفی", category: "نوع پلن قابل فروش نیست", limit: "خارج از سقف نمایش" };
  function renderPreview() {
    get("preview-title").textContent = get("preview-mode").value === "new" ? "خرید اشتراک" : "تمدید اشتراک";
    const cards = data.offered.map(id => {
      const plan = data.plans.find(item => item.id === id);
      const card = node("article", null, "preview-plan");
      card.append(node("strong", plan.title_fa), node("span", money(prices.get(id) ?? plan.price_toman)),
        node("span", fa.format(plan.duration_days) + " روز · " +
          (plan.data_limit_gb == null ? "نامحدود" : fa.format(plan.data_limit_gb) + " گیگابایت")),
        button("ویرایش پلن", () => editPlan(plan), "text-button"));
      return card;
    });
    get("preview-plans").replaceChildren(...(cards.length ? cards : [node("p", "پلن قابل خرید وجود ندارد.")]));
  }
  get("preview-mode").onchange = renderPreview;
  renderPreview();
  function renderPlans() {
    const query = get("plan-search").value.trim().toLocaleLowerCase();
    const plans = data.plans.filter(plan => [plan.title_fa, plan.title_en, plan.id].join(" ").toLocaleLowerCase().includes(query));
    const shelf = get("catalog-table");
    shelf.replaceChildren(...plans.map(plan => {
      const card = node("article", null, "surface plan-tile");
      const heading = node("div", null, "section-head");
      heading.append(node("h2", plan.title_fa), node("small", offered.has(plan.id) ? "در حال فروش" : (reasons[data.excluded[plan.id]] || "خارج از فهرست فروش")));
      const facts = node("dl", null, "details-list");
      for (const [label, value] of [["حجم", plan.data_limit_gb == null ? "نامحدود" : fa.format(plan.data_limit_gb) + " گیگابایت"],
        ["مدت", fa.format(plan.duration_days) + " روز"], ["ترتیب نمایش", fa.format(plan.sort_order)]]) {
        const line = node("div");
        line.append(node("dt", label), node("dd", value));
        facts.append(line);
      }
      card.append(heading, node("strong", money(plan.price_toman), "plan-price"), facts, button("ویرایش پلن", () => editPlan(plan), "subtle full"));
      const currentPrice = prices.get(plan.id) ?? plan.price_toman;
      if (currentPrice !== plan.price_toman) card.append(node("b", "قیمت ویژهٔ فروش " + money(currentPrice)));
      if (offered.has(plan.id) && data.amount_capacity?.[currentPrice] != null) {
        card.append(node("p", fa.format(data.amount_capacity[currentPrice]) + " مبلغ قابل رزرو برای قیمت فروش", "text-muted"));
      }
      card.append(button("ساخت پلن مشابه", () => editPlan({...plan, id: "", title_fa: plan.title_fa + " (کپی)", visible: false}), "text-button"));
      return card;
    }));
    if (!plans.length) shelf.append(node("p", "پلنی پیدا نشد.", "empty"));
  }
  get("plan-search").oninput = renderPlans;
  renderPlans();
}

for (const control of document.querySelectorAll("[data-settings]")) {
  control.addEventListener("click", () => {
    if (control.getAttribute("aria-pressed") === "true") return;
    const needsOwnLoad = ["android-storefront"];
    const wasSeparate = needsOwnLoad.some(key => !get("setting-" + key).hidden);
    for (const item of document.querySelectorAll("[data-settings]")) {
      const active = item === control;
      item.setAttribute("aria-pressed", String(active));
      get(item.getAttribute("aria-controls")).hidden = !active;
    }
    if (wasSeparate || needsOwnLoad.includes(control.dataset.settings)) load();
  });
}

const panelUpdatePath = "/api/panel-updates";
const panelUpdatePhases = {
  idle: "آماده",
  installing: "در حال دریافت و نصب نسخه…",
  installed: "نسخهٔ جدید نصب شد.",
  install_failed: "نصب کامل نشد. جزئیات را در لاگ سرویس بررسی کنید.",
  rolled_back: "نصب موفق نبود و سرویس با نسخهٔ قبلی بالا آمد.",
  check_failed: "ارتباط با GitHub برقرار نشد.",
};
let panelUpdateBusy = false;
let panelUpdatePending = false;
const updatePanelVisible = () => active === "settings" && !get("setting-panel-updates").hidden;

function panelVersionNewer(candidate, installed) {
  if (!candidate || candidate === installed) return false;
  const nums = value => (value || "billing-v0.0.0").slice(9).split(".").map(Number);
  const old = nums(installed);
  const diff = nums(candidate).map((part, i) => part - old[i]).find(Boolean);
  return diff > 0;
}

async function refreshPanelUpdates() {
  if (panelUpdateBusy) return;
  try {
    const state = await request(panelUpdatePath);
    panelUpdatePending = state.pending || state.phase === "installing";
    const busy = panelUpdatePending || !state.configured;
    get("panel-update-installed").textContent = state.installed || "نصب اولیه";
    get("panel-update-available").textContent = state.available || "—";
    get("panel-update-checked").textContent = date(state.checked_at * 1000);
    get("panel-update-automatic").checked = state.automatic === true;
    get("panel-update-automatic").disabled = busy;
    get("panel-update-check").disabled = busy;
    get("panel-update-install").disabled = busy || !panelVersionNewer(state.available, state.installed);
    get("panel-update-status").textContent = !state.configured
      ? "مدیریت آپدیت روی میزبان راه‌اندازی نشده است."
      : state.phase === "installing" ? panelUpdatePhases.installing
      : panelUpdatePending && !state.online ? "درخواست ثبت شد. سرویس میزبان هنوز پاسخ نداده است."
      : panelUpdatePending ? "درخواست در صف اجرا است."
      : !state.online ? "منتظر پاسخ سرویس میزبان…"
      : panelUpdatePhases[state.phase] || panelUpdatePhases.idle;
  } catch (error) {
    get("panel-update-status").textContent = panelUpdatePending ? "در حال اتصال دوباره به پنل…" : error.message;
  }
}

async function queuePanelUpdate(action, enabled = false) {
  if (panelUpdateBusy || panelUpdatePending) return;
  panelUpdateBusy = true;
  for (const id of ["panel-update-check", "panel-update-install", "panel-update-automatic"]) get(id).disabled = true;
  try {
    await request(panelUpdatePath, {
      method: "POST", headers: {"Content-Type": "application/json"}, body: JSON.stringify({action, enabled}),
    });
    panelUpdatePending = true;
    get("panel-update-status").textContent = "درخواست در صف اجرا است.";
  } catch (error) {
    get("panel-update-status").textContent = error.message;
  } finally {
    panelUpdateBusy = false;
  }
}

document.querySelector('[data-settings="panel-updates"]').addEventListener("click", refreshPanelUpdates);
get("panel-update-check").addEventListener("click", () => queuePanelUpdate("check"));
get("panel-update-install").addEventListener("click", () => queuePanelUpdate("install"));
get("panel-update-automatic").addEventListener("change", event => queuePanelUpdate("automatic", event.target.checked));
setInterval(() => { if (updatePanelVisible()) refreshPanelUpdates(); }, 5000);

get("display-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  try {
    await request("/api/catalog-display", {method: "POST", body: new URLSearchParams({maximum: get("display-limit").value})});
    await load();
    setNotice("تعداد پلن‌های قابل نمایش ذخیره شد.");
  } catch (error) { setNotice(error.message, true); }
});

function editPlan(plan = {category: "RENEW", visible: true, sort_order: 100}) {
  const form = get("plan-form");
  form.reset();
  for (const control of form.elements) {
    const value = plan[control.name];
    if (!control.name) continue;
    if (control.type === "checkbox") control.checked = Boolean(value);
    else control.value = Array.isArray(value) ? value.join("\n") : value ?? "";
  }
  form.elements.namedItem("id").readOnly = Boolean(plan.id);
  get("plan-dialog-title").textContent = plan.id ? "ویرایش پلن" : "پلن جدید";
  setNotice("", false, get("plan-notice"));
  get("plan-dialog").showModal();
}

async function activityList(signal) {
  const query = new URLSearchParams({ page: activityPage, kind: get("activity-kind").value });
  const data = await request("/api/activity?" + query, { signal });
  if (signal.aborted) return;
  table(get("activity-table"), [["فعالیت"], ["زمان"], ["سفارش"]], data.events.map((event) => [
    activityLabels[event.action] || "فعالیت پنل", date(event.timestamp),
    event.order_id ? button("مشاهده", () => showOrder(event.order_id), "text-button") : "—",
  ]), "فعالیتی برای این فیلتر ثبت نشده است.");
  pages(get("activity-pages"), data.total, data.page_size, activityPage, (page) => { activityPage = page; load(); });
}

function last4(value) {
  if (!value) return node("span", "—");
  const element = node("span", "•••• " + value, "mono");
  element.dir = "ltr";
  return element;
}

const storefrontPath = "/api/android-storefront";
const storefrontForm = get("storefront-form");
const storefrontEditor = get("storefront-editor");
const storefrontFaq = get("storefront-faq");
const storefrontAddFaq = get("storefront-add-faq");
const storefrontNotice = get("storefront-notice");
const storefrontFeatured = get("storefront-featured");
const storefrontTextFields = [
  "title_fa", "title_en", "subtitle_fa", "subtitle_en",
  "banner_title_fa", "banner_title_en", "banner_body_fa", "banner_body_en",
];
const faqLimit = 8;
let storefrontSaving = false;

function syncFaqControls() {
  const rows = [...storefrontFaq.children];
  for (const [index, row] of rows.entries()) {
    row.querySelector("legend").textContent = "پرسش " + fa.format(index + 1);
    row.querySelector("[data-faq-up]").disabled = index === 0;
    row.querySelector("[data-faq-down]").disabled = index === rows.length - 1;
  }
  storefrontAddFaq.disabled = rows.length >= faqLimit;
  get("storefront-faq-count").textContent = fa.format(rows.length) + " پرسش از " + fa.format(faqLimit) + " پرسش مجاز. برای هر پرسش، هر دو زبان را وارد کنید.";
}

function createFaqRow(values = {}) {
  const row = node("fieldset", null, "storefront-group storefront-faq-item");
  row.append(node("legend"));
  for (const [part, title] of [["question", "پرسش"], ["answer", "پاسخ"]]) {
    const pair = node("div", null, "field-pair");
    for (const [lang, language] of [["fa", "فارسی"], ["en", "انگلیسی"]]) {
      const field = node("label", title + " " + language, "field");
      const control = node(part === "answer" ? "textarea" : "input");
      const name = part + "_" + lang;
      control.dataset.faqField = name;
      control.lang = lang;
      control.dir = lang === "en" ? "ltr" : "rtl";
      control.required = true;
      control.maxLength = part === "answer" ? 500 : 120;
      if (part === "answer") control.rows = 2;
      control.value = values[name] ?? "";
      control.addEventListener("input", () => control.setCustomValidity(""));
      field.append(control);
      pair.append(field);
    }
    row.append(pair);
  }

  const actions = node("div", null, "storefront-actions");
  const up = button("انتقال به بالا", () => {
    const previous = row.previousElementSibling;
    if (!previous) return;
    previous.before(row);
    syncFaqControls();
    (up.disabled ? down : up).focus();
  });
  const down = button("انتقال به پایین", () => {
    const next = row.nextElementSibling;
    if (!next) return;
    next.after(row);
    syncFaqControls();
    (down.disabled ? up : down).focus();
  });
  up.dataset.faqUp = "";
  down.dataset.faqDown = "";
  actions.append(up, down, button("حذف پرسش", () => {
    const neighbor = row.nextElementSibling || row.previousElementSibling;
    row.remove();
    syncFaqControls();
    (neighbor?.querySelector("input") || storefrontAddFaq).focus();
  }, "text-button"));
  row.append(actions);
  return row;
}

function fillFeaturedChoices(catalog, selected) {
  const offered = new Set(catalog.offered);
  storefrontFeatured.replaceChildren(new Option("انتخاب خودکار برنامه", ""));
  for (const plan of catalog.plans) {
    if (offered.has(plan.id)) storefrontFeatured.add(new Option(plan.title_fa + " · " + money(plan.price_toman), plan.id));
  }
  const stale = Boolean(selected && !offered.has(selected));
  if (stale) {
    const unavailable = new Option("پلن فعلی قابل خرید نیست (" + selected + ")", selected);
    unavailable.disabled = true;
    storefrontFeatured.add(unavailable);
  }
  storefrontFeatured.value = selected ?? "";
  get("storefront-featured-help").textContent = stale
    ? "پلن پیشنهادی قبلی از فهرست فروش خارج شده است. پلن دیگری یا انتخاب خودکار را برگزینید."
    : "از میان پلن‌های قابل خرید انتخاب کنید. قیمت، حجم، مدت و ترتیب نمایش را در بخش پلن‌ها ویرایش کنید.";
}

async function loadStorefront(signal) {
  if (storefrontSaving) return;
  storefrontEditor.disabled = true;
  setNotice("در حال دریافت تنظیمات فروشگاه…", false, storefrontNotice);
  try {
    const [config, catalog] = await Promise.all([
      request(storefrontPath, { signal }), request("/api/catalog", { signal }),
    ]);
    if (signal.aborted) return;
    for (const name of storefrontTextFields) storefrontForm.elements.namedItem(name).value = config[name] ?? "";
    storefrontForm.elements.namedItem("layout").value = config.layout;
    for (const name of ["show_unit_prices", "show_compare"]) storefrontForm.elements.namedItem(name).checked = config[name];
    fillFeaturedChoices(catalog, config.featured_plan_id);
    storefrontFaq.replaceChildren(...config.faq.map(createFaqRow));
    syncFaqControls();
    storefrontEditor.disabled = false;
    setNotice("", false, storefrontNotice);
  } catch (error) {
    if (!signal.aborted) {
      setNotice("دریافت تنظیمات فروشگاه ممکن نشد. دوباره بارگیری کنید.", true, storefrontNotice);
      throw error;
    }
  }
}

storefrontAddFaq.addEventListener("click", () => {
  if (storefrontFaq.children.length >= faqLimit) return;
  const row = createFaqRow();
  storefrontFaq.append(row);
  syncFaqControls();
  row.querySelector("input").focus();
});

storefrontForm.addEventListener("submit", async event => {
  event.preventDefault();
  if (storefrontEditor.disabled) return;
  if (storefrontFeatured.selectedOptions[0]?.disabled) {
    setNotice("برای ذخیره، یک پلن قابل خرید یا انتخاب خودکار را برگزینید.", true, storefrontNotice);
    storefrontFeatured.focus();
    return;
  }
  const faq = [];
  for (const row of storefrontFaq.children) {
    const fields = {};
    for (const control of row.querySelectorAll("[data-faq-field]")) {
      const value = control.value.trim();
      if (!value) {
        control.setCustomValidity("این قسمت را تکمیل کنید.");
        control.reportValidity();
        return;
      }
      fields[control.dataset.faqField] = value;
    }
    faq.push(fields);
  }
  const formData = new FormData(storefrontForm);
  const data = Object.fromEntries(storefrontTextFields.map(name => [name, formData.get(name).trim()]));
  Object.assign(data, {
    layout: formData.get("layout"),
    featured_plan_id: formData.get("featured_plan_id") || null,
    show_unit_prices: formData.has("show_unit_prices"),
    show_compare: formData.has("show_compare"),
    faq,
  });
  storefrontSaving = true;
  storefrontEditor.disabled = true;
  setNotice("در حال ذخیرهٔ تنظیمات…", false, storefrontNotice);
  try {
    await request(storefrontPath, {
      method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(data),
    });
    setNotice("ذخیره شد. کاربران با باز کردن دوبارهٔ فروشگاه در نسخهٔ سازگار برنامه، تغییرات را می‌بینند.", false, storefrontNotice);
  } catch (error) {
    if (error.code === "STOREFRONT_PLAN_NOT_OFFERED") {
      const catalog = await request("/api/catalog").catch(() => null);
      if (catalog) fillFeaturedChoices(catalog, data.featured_plan_id);
    }
    setNotice(error.message, true, storefrontNotice);
  } finally {
    storefrontSaving = false;
    storefrontEditor.disabled = false;
  }
});

const tetraForm = get("tetra-form");
const tetraMessage = get("tetra-notice");
let gatewayState;
let savingGateway = false;
function gatewayControls() {
  const live = get("tetra-env").value === "live";
  const enabled = gatewayState?.enabled;
  const button = get("tetra-activate");
  const mode = live ? "واقعی" : "آزمایشی";
  const unchanged = enabled && gatewayState.mode === get("tetra-env").value;
  button.textContent = unchanged ? "ذخیرهٔ تغییرات درگاه فعال" : "ذخیره و فعال‌سازی " + mode;
  get("tetra-save").hidden = !!enabled;
  get("tetra-disable").hidden = !enabled;
  for (const id of ["tetra-activate", "tetra-save", "tetra-disable", "tetra-api", "tetra-secret", "tetra-env"]) {
    get(id).disabled = savingGateway || !gatewayState;
  }
  get("tetra-warning").textContent = live
    ? "در حالت واقعی، پس از تأیید پرداخت کامل، سفارش برای فعال‌سازی اشتراک ارسال می‌شود."
    : "سندباکس را در تتراپی هم روشن کنید. با فعال‌سازی آزمایشی، همهٔ کاربران اندروید و وب گزینهٔ آزمایشی می‌بینند و اشتراک واقعی تحویل نمی‌گیرند.";
}
get("tetra-env").onchange = gatewayControls;

function displayGateway(data) {
  gatewayState = data;
  get("tetra-env").value = data.mode || "sandbox";
  get("tetra-api").required = get("tetra-secret").required = !data.configured;
  get("tetra-keys").textContent = data.configured
    ? "هر دو کلید ذخیره شده‌اند. برای حفظ آن‌ها فیلدها را خالی بگذارید."
    : "در اولین ثبت، هر دو کلید لازم است. پیشوند کلیدها را حذف نکنید.";
  get("tetra-summary").textContent = data.enabled
    ? (data.mode === "live" ? "درگاه واقعی برای سفارش‌های جدید فعال است." : "درگاه آزمایشی فعال است. اشتراک واقعی تحویل داده نمی‌شود.")
    : (data.configured ? "کلیدها ذخیره شده‌اند. برای نمایش درگاه در برنامه، آن را فعال کنید." : "برای اضافه کردن درگاه، کلیدهای پذیرنده را وارد کنید.");
  get("tetrapay-enabled").toggleAttribute("data-live", data.enabled && data.mode === "live");
  get("tetra-addresses").replaceChildren();
  for (const [label, url] of [["وب‌سایت", data.website], ["بازگشت (Callback)", data.callback_url], ["وب‌هوک (Webhook)", data.webhook_url]]) {
    const field = node("label", label, "field");
    const input = document.createElement("input");
    input.dir = "ltr";
    input.readOnly = true;
    input.value = url;
    field.append(input);
    const copy = node("button", "کپی", "button subtle");
    copy.type = "button";
    copy.onclick = async () => {
      try {
        await navigator.clipboard.writeText(url);
        setNotice("آدرس " + label + " کپی شد.", false, tetraMessage);
      } catch {
        input.select();
        setNotice("آدرس انتخاب شد. آن را کپی کنید.", false, tetraMessage);
      }
    };
    get("tetra-addresses").append(field, copy);
  }
  gatewayControls();
}

async function changeGateway(action) {
  if (!gatewayState || savingGateway) return;
  const stop = action === "disable";
  const mode = stop ? gatewayState.mode : get("tetra-env").value;
  const enabled = action === "activate";
  if (enabled && mode === "live" && !confirm("پرداخت واقعی برای کاربران اندروید و وب فعال شود؟")) return;
  if (stop && !confirm("پذیرش سفارش جدید متوقف شود؟ کلیدها و پیگیری پرداخت‌های قبلی حفظ می‌شوند.")) return;
  const body = {mode, enabled, api_key: stop ? "" : get("tetra-api").value,
    webhook_secret: stop ? "" : get("tetra-secret").value};
  savingGateway = true;
  gatewayControls();
  setNotice("در حال ثبت…", false, tetraMessage);
  try {
    await request("/api/tetrapay/settings", {
      method: "PUT", headers: {"Content-Type": "application/json"}, body: JSON.stringify(body),
    });
    tetraForm.reset();
    if (active !== "tetrapay") return;
    await load();
    if (!gatewayState || gatewayState.enabled !== enabled || gatewayState.mode !== mode) {
      setNotice("وضعیت جدید تأیید نشد. صفحه را تازه‌سازی کنید.", true, tetraMessage);
      return;
    }
    const message = stop ? "درگاه غیرفعال شد. سفارش‌های قبلی همچنان قابل پیگیری هستند."
      : enabled ? "فعال‌سازی ثبت شد. صفحهٔ خرید را در اپ دوباره باز کنید." : "کلیدها ذخیره شدند. درگاه هنوز غیرفعال است.";
    setNotice(message, false, tetraMessage);
  } catch (error) {
    setNotice(error.message, true, tetraMessage);
  } finally {
    savingGateway = false;
    gatewayControls();
  }
}

tetraForm.onsubmit = event => {
  event.preventDefault();
  changeGateway(event.submitter?.id === "tetra-activate" ? "activate" : "save");
};
get("tetra-disable").onclick = () => changeGateway("disable");

async function loadTetrapayStatus(signal) {
  gatewayState = null;
  tetraForm.reset();
  gatewayControls();
  get("tetra-summary").textContent = "در حال دریافت وضعیت…";
  setNotice("", false, tetraMessage);
  get("tetrapay-configured").textContent = "در حال دریافت…";
  get("tetrapay-enabled").textContent = "—";
  get("tetrapay-mode").textContent = "—";
  try {
    const data = await request("/api/tetrapay/status", { signal });
    if (signal.aborted) return;
    displayGateway(data);
    get("tetrapay-configured").textContent = data.configured ? "تنظیم شده" : "تنظیم نشده";
    get("tetrapay-enabled").textContent = data.enabled ? "فعال" : "غیرفعال";
    get("tetrapay-mode").textContent = data.mode === "live" ? "واقعی" : data.mode === "sandbox" ? "آزمایشی (سندباکس)" : "—";
  } catch (error) {
    if (!signal.aborted) get("tetrapay-configured").textContent = "وضعیت در دسترس نیست";
    throw error;
  }
}

async function settings(signal) {
  if (!get("setting-android-storefront").hidden) return loadStorefront(signal);
  const [data, provision, appReleases, library] = await Promise.all([
    request("/api/card", { signal }), request("/api/provisioning", { signal }),
    request("/api/releases", { signal }), request("/api/apk", { signal }),
  ]);
  if (signal.aborted) return;
  releases = appReleases;
  uploadedAPKs = library.files;
  fillApkLibrary();
  fillReleaseEditor();
  chosenGroups = provision.selected_group_ids;
  get("provision-state").textContent = provision.configured
    ? "اتصال ثبت شده است. برای تغییر گروه‌ها، فهرست را دریافت کنید."
    : "کلید دارای دسترسی دیدن گروه‌ها و ساخت اشتراک را وارد کنید.";
  get("provision-key").value = "";
  get("provision-key").placeholder = provision.configured ? "خالی بگذارید تا کلید فعلی استفاده شود" : "";
  resetGroupOptions();
  const cards = get("saved-cards");
  cards.replaceChildren(new Option("کارت جاری",""),...(data.saved || []).map((c,i)=>new Option(c.bank + " · " + c.number.slice(-4),i)));
  cards.onchange = () => {
    const card = cards.value === "" ? data.card : data.saved[Number(cards.value)];
    get("card-number").value = card.number;
    get("card-holder").value = card.holder;
    get("card-bank").value = card.bank;
    get("same-account").checked = false;
  };
  get("card-number").value = data.card.number.replace(/(.{4})(?=.)/g, "$1 ");
  get("card-holder").value = data.card.holder;
  get("card-bank").value = data.card.bank;
  get("same-account").checked = false;
  table(get("card-history"), [["زمان تغییر"], ["کارت قبلی"], ["کارت جدید"]], data.history.map((change) => [
    date(change.timestamp), last4(change.previous_last4), last4(change.current_last4),
  ]), "هنوز تغییری از طریق پنل ثبت نشده است.");
}

function fillReleaseEditor() {
  const platform = get("release-platform").value;
  const ios = platform === "ios";
  const form = get("release-form").elements;
  const release = releases[platform] ?? {};
  get("release-ios-field").hidden = !ios;
  get("release-android-field").hidden = ios;
  get("release-upload").hidden = ios;
  get("release-github").hidden = ios || !releases.android;
  form.namedItem("latest_version").value = release.latest_version ?? "";
  form.namedItem("latest_version_code").value = release.latest_version_code ?? "";
  form.namedItem("package_name").value = release.package_name ?? (ios ? "com.pasarguard.vpn.ios" : "com.pasarguard.vpn");
  form.namedItem("store_url").value = release.store_url ?? "";
  form.namedItem("assets").value = (release.assets ?? []).map(item => [item.abi, item.download_url, item.sha256].join(" ")).join("\n");
  form.namedItem("changelog").value = release.changelog ?? "";
  form.namedItem("visible").checked = Boolean(release.visible);
}

function fillApkLibrary() {
  const picker = get("apk-library");
  picker.replaceChildren(new Option("انتخاب فایل", ""));
  for (const file of uploadedAPKs) {
    const label = (file.latest_version ? file.latest_version + " · " + file.abi + " · " : "") + date(file.timestamp) + " · " + fa.format(Math.ceil(file.size / 1048576)) + " مگابایت · " + file.sha256.slice(0, 8);
    picker.append(new Option(label, file.sha256));
  }
}

function selectApk(file, abi) {
  const form = get("release-form").elements;
  const field = form.namedItem("assets");
  if (file.latest_version) {
    if (field.value.trim() && (
      form.namedItem("package_name").value !== file.package_name ||
      Number(form.namedItem("latest_version_code").value) !== file.latest_version_code ||
      form.namedItem("latest_version").value !== file.latest_version
    )) field.value = "";
    abi = file.abi;
    form.namedItem("latest_version").value = file.latest_version;
    form.namedItem("latest_version_code").value = file.latest_version_code;
    form.namedItem("package_name").value = file.package_name;
    get("apk-abi").value = abi;
  }
  const rows = field.value.split("\n").filter(line => line.trim() && line.trim().split(/\s+/)[0] !== abi);
  field.value = [...rows, [abi, file.download_url, file.sha256].join(" ")].join("\n");
  const link = get("apk-link");
  link.href = file.download_url;
  link.hidden = false;
  get("apk-copy").hidden = false;
}

get("apk-library").addEventListener("change", (event) => {
  const file = uploadedAPKs.find(item => item.sha256 === event.target.value);
  if (file) selectApk(file, get("apk-abi").value);
});

get("apk-copy").addEventListener("click", async () => {
  try {
    await navigator.clipboard.writeText(get("apk-link").href);
    setNotice("لینک عمومی کپی شد.");
  } catch {
    setNotice("لینک را از دکمهٔ باز کردن دانلود کپی کنید.", true);
  }
});

get("apk-upload").addEventListener("click", async (event) => {
  const file = get("apk-file").files[0];
  const trigger = event.currentTarget;
  const progress = get("apk-progress");
  const picker = get("release-platform");
  const link = get("apk-link");
  if (!file || !file.name.toLowerCase().endsWith(".apk") || file.size > 150 * 1024 * 1024) {
    setNotice("فایل APK تا ۱۵۰ مگابایت را انتخاب کنید.", true);
    return;
  }
  const id = crypto.randomUUID().replaceAll("-", "");
  const abi = get("apk-abi").value;
  const endpoint = "/api/apk/" + id;
  trigger.disabled = true;
  picker.disabled = true;
  progress.hidden = false;
  progress.value = 0;
  link.hidden = true;
  get("apk-copy").hidden = true;
  try {
    const chunk = 512 * 1024;
    for (let offset = 0; offset < file.size; offset += chunk) {
      const end = Math.min(offset + chunk, file.size);
      await request(endpoint + "?offset=" + offset, { method: "PUT", body: file.slice(offset, end) });
      progress.value = 100 * end / file.size;
    }
    const result = await request(endpoint + "?size=" + file.size, { method: "POST" });
    const stored = { ...result, size: file.size, timestamp: Date.now() };
    uploadedAPKs = [stored, ...uploadedAPKs.filter(item => item.sha256 !== stored.sha256)].slice(0, 30);
    fillApkLibrary();
    get("apk-library").value = stored.sha256;
    selectApk(stored, abi);
    setNotice("فایل بارگذاری شد و اطلاعات نسخه از خود APK خوانده شد. برای انتشار، وضعیت نمایش نسخه را ذخیره کنید.");
  } catch (error) {
    setNotice(error.message, true);
  } finally {
    trigger.disabled = false;
    picker.disabled = false;
  }
});

get("release-platform").addEventListener("change", fillReleaseEditor);
get("release-github").addEventListener("click", async (event) => {
  const trigger = event.currentTarget;
  const dialog = get("source-dialog");
  dialog.returnValue = "";
  const answer = new Promise(resolve => dialog.addEventListener("close", () => resolve(dialog.returnValue), { once: true }));
  dialog.showModal();
  if (await answer !== "apply") return;
  trigger.disabled = true;
  try {
    await request("/api/releases/android", { method: "DELETE" });
    await load();
    setNotice("منبع نسخهٔ اندروید به GitHub تغییر کرد.");
  } catch (error) {
    setNotice(error.message, true);
  } finally {
    trigger.disabled = false;
  }
});
get("release-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  const form = event.currentTarget;
  const platform = get("release-platform").value;
  const submit = form.querySelector("button[type=submit]");
  if (submit.disabled) return;
  submit.disabled = true;
  const fields = new FormData(form);
  const assets = platform === "android" ? fields.get("assets").trim().split("\n").filter(Boolean).map(line => {
    const [abi, download_url, sha256] = line.trim().split(/\s+/);
    return { abi, download_url, sha256: sha256?.toLowerCase() };
  }) : [];
  try {
    await request("/api/releases/" + platform, {
      method: "PUT", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        latest_version: fields.get("latest_version").trim(), latest_version_code: Number(fields.get("latest_version_code")),
        package_name: fields.get("package_name").trim(), changelog: fields.get("changelog").trim(),
        visible: fields.has("visible"), store_url: platform === "ios" ? fields.get("store_url").trim() || null : null, assets,
      }),
    });
    await load();
    setNotice("تنظیمات نسخه ذخیره شد.");
  } catch (error) {
    setNotice(error.message, true);
  } finally {
    submit.disabled = false;
  }
});

function resetGroupOptions() {
  get("group-options").hidden = true;
  get("provision-groups").replaceChildren();
  get("save-provision").disabled = true;
}

function selectedGroups() {
  return Array.from(get("provision-groups").querySelectorAll("input:checked"), (input) => Number(input.value));
}

async function saveProvisionRequest(path, data) {
  return request(path, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(data) });
}

const operationKinds = {receipt: "رسید بررسی‌نشده", deposit: "واریز بدون تطبیق", activation: "فعال‌سازی معطل", support: "منتظر پاسخ"};
const supportStatuses = {waiting: "منتظر پاسخ", investigating: "در حال بررسی", resolved: "حل‌شده"};
const supportTeams = {unassigned: "بدون مسئول", technical: "فنی", billing: "مالی", general: "پشتیبانی"};
const supportPriorities = {normal: "عادی", urgent: "فوری"};
const supportCategories = {connection: "اتصال", payment: "پرداخت", subscription: "اشتراک", other: "سایر"};
const supportDrafts = new Map();
let supportPage = 1;
const incidentScopes = {news: "اخبار و پیشنهادها", connection: "اتصال", payment: "پرداخت", update: "به‌روزرسانی"};
let operationPage = 1;
let incidentEditing;
let supportVersion = 0;

async function operationsPage(signal) {
  const kind = get("operations-kind").value;
  const offset = (operationPage - 1) * 50;
  const threadQuery = new URLSearchParams({paginated: true, limit: 25, offset: (supportPage - 1) * 25,
    q: get("support-query").value, status: get("support-status").value, team: get("support-team").value});
  const [queue, threads, incidents] = await Promise.all([
    request("/api/operations?" + new URLSearchParams({kind, offset}), {signal}),
    request("/api/operations/support?" + threadQuery, {signal}),
    request("/api/operations/incidents", {signal}),
  ]);
  if (signal.aborted) return;
  get("operations-count").textContent = Object.entries(operationKinds)
    .map(([key, label]) => label + " " + fa.format(queue.counts[key] || 0)).join(" · ");
  const total = kind ? queue.counts[kind] || 0 : Object.values(queue.counts).reduce((sum, count) => sum + count, 0);
  table(get("operations-list"), [["نوع"], ["شناسه یا موضوع"], ["زمان انتظار"], ["اقدام"]], queue.items.map(item => [
    operationKinds[item.kind],
    item.subject ? [item.urgent ? "فوری" : "", supportTeams[item.team], item.subject].filter(Boolean).join(" · ") : item.id,
    fa.format(Math.max(0, Math.floor((Date.now() - item.created) / 60000))) + " دقیقه",
    button("بررسی", () => {
      if (item.kind === "support") showSupport(item.id);
      else if (item.kind === "deposit") openDepositMatch({id:item.id, amount:item.amount, received:item.created});
      else showOrder(item.id);
    }),
  ]), "موردی در این صف نیست.");
  pages(get("operations-pages"), total, 50, operationPage, page => { operationPage = page; load(); });
  table(get("support-threads"), [["موضوع و کاربر"], ["وضعیت"], ["تیم و اولویت"], ["آخرین تغییر"], ["اقدام"]],
    threads.items.map(thread => [
      thread.subject + " · " + thread.customer_email,
      supportStatuses[thread.status],
      supportTeams[thread.team] + " · " + supportPriorities[thread.priority],
      date(thread.updated),
      button("باز کردن گفت‌وگو", () => showSupport(thread.id)),
    ]), "گفت‌وگویی با این فیلتر پیدا نشد.");
  pages(get("support-pages"), threads.total, 25, supportPage, page => { supportPage = page; load(); });
  pushConfigured = queue.push_configured === true;
  get("dispatch-fcm").textContent = pushConfigured
    ? "پوش تنظیم شده است. پذیرش در FCM به معنی مشاهدهٔ پیام توسط کاربر نیست."
    : "برای ارسال اعلان اندروید، مسیر فایل حساب سرویس Firebase را در FCM_SERVICE_ACCOUNT_FILE سرور تنظیم کنید. پیام‌ها داخل برنامه قابل دریافت‌اند.";
  get("incidents-list").replaceChildren(...(incidents.length
    ? incidents.map(incidentItem) : [node("p", "هنوز اطلاعیه‌ای ثبت نشده است.", "empty")]));
  if (get("incident-dialog").open) previewIncident();
}

async function showSupport(id) {
  const version = ++supportVersion;
  const dialog = get("support-dialog");
  const content = get("support-content");
  const path = "/api/operations/support/" + encodeURIComponent(id);
  content.replaceChildren(node("p", "در حال دریافت گفت‌وگو…"));
  if (!dialog.open) dialog.showModal();
  try {
    const thread = await request(path);
    if (version !== supportVersion || !dialog.open) return;
    get("support-title").textContent = thread.subject;
    const status = node("select");
    status.setAttribute("aria-label", "وضعیت گفت‌وگو");
    for (const [value, label] of Object.entries(supportStatuses)) {
      const option = node("option", label);
      option.value = value;
      status.append(option);
    }
    status.value = thread.status;
    let savedStatus = thread.status;
    const notice = node("p", "", "notice");
    notice.hidden = true;
    const report = error => setNotice(error.message, true, notice);
    status.onchange = async () => {
      status.disabled = true;
      try { await operationWrite(path + "/status", "PUT", {status:status.value}); savedStatus = status.value; load(); }
      catch (error) { status.value = savedStatus; report(error); }
      finally { status.disabled = false; }
    };
    const triage = node("div", null, "filters");
    const select = (label, options, value) => {
      const field = node("label", label, "field");
      const input = node("select");
      for (const [key, text] of Object.entries(options)) {
        const option = node("option", text);
        option.value = key;
        input.append(option);
      }
      input.value = value;
      field.append(input);
      return [field, input];
    };
    const [teamField, team] = select("تیم رسیدگی", supportTeams, thread.triage.team);
    const [priorityField, priority] = select("اولویت", supportPriorities, thread.triage.priority);
    const saveTriage = button("ذخیرهٔ ارجاع و اولویت", async () => {
      saveTriage.disabled = team.disabled = priority.disabled = true;
      try {
        const result = await operationWrite(path + "/triage", "PUT", {
          team: team.value, priority: priority.value, expected_revision: thread.triage.revision,
        });
        thread.triage.revision = result.revision;
        setNotice("ارجاع و اولویت ذخیره شد.", false, notice);
        load();
      } catch (error) { report(error); }
      finally { saveTriage.disabled = team.disabled = priority.disabled = false; }
    });
    triage.append(teamField, priorityField, saveTriage);
    const transcript = node("div", null, "switcher");
    const renderMessage = message => {
      const row = node("article", null, "panel");
      row.append(node("strong", (message.sender === "staff" ? "پشتیبان" : "کاربر") + " · " + date(message.created)),
        node("p", message.body));
      if (message.has_image) {
        const link=node("a","مشاهدهٔ تصویر پیوست","button subtle");
        link.href="/admin"+path+"/image/"+message.sequence;
        link.target="_blank";link.rel="noopener noreferrer";row.append(link);
      }
      if (message.diagnostic) row.append(node("p", Object.values(message.diagnostic).join(" · ")));
      return row;
    };
    transcript.append(...thread.messages.map(renderMessage));
    let cursor = thread.messages[0]?.sequence;
    const older = button("پیام‌های قدیمی‌تر", async () => {
      older.disabled = true;
      try {
        const page = await request(path + "?" + new URLSearchParams({before:cursor}));
        transcript.prepend(...page.messages.map(renderMessage));
        cursor = page.messages[0]?.sequence ?? cursor;
        older.hidden = !page.has_more;
      } catch (error) { report(error); }
      finally { older.disabled = false; }
    });
    older.hidden = !thread.has_more;
    const makeComposer = (kind, label, action) => {
      const input = node("textarea");
      input.maxLength = 4000;
      input.placeholder = label;
      input.setAttribute("aria-label", label);
      const draftKey = id + ":" + kind;
      let draft = supportDrafts.get(draftKey) ?? {request_id: crypto.randomUUID(), body: ""};
      input.value = draft.body;
      input.oninput = () => {
        draft = {...draft, body: input.value};
        supportDrafts.set(draftKey, draft);
      };
      const send = button(action, async () => {
        if (!input.value.trim() || send.disabled) return;
        input.disabled = send.disabled = true;
        try {
          await operationWrite(path + "/" + kind, "POST", {...draft, body: input.value.trim()});
          supportDrafts.delete(draftKey);
          if (version === supportVersion && dialog.open) await showSupport(id);
          if (active === "operations") load();
        } catch (error) { report(error); }
        finally { input.disabled = send.disabled = false; }
      }, kind === "messages" ? "primary" : "subtle");
      if (kind === "messages") {
        const canned = node("select");
        canned.setAttribute("aria-label","پاسخ‌های آماده");
        canned.add(new Option("پاسخ آماده…",""));
        for (const [title,value] of [
          ["تأخیر پرداخت","سلام، وضعیت سفارش شما را بررسی می‌کنیم. لطفاً تا مشخص شدن نتیجه، دوباره پرداخت نکنید."],
          ["عیب‌یابی","لطفاً زمان بروز مشکل و نوع اینترنت را بفرستید. نیازی به ارسال لینک اشتراک یا رمز عبور نیست."],
          ["به‌روزرسانی","از تنظیمات برنامه، بررسی به‌روزرسانی را بزنید و نتیجه را همین‌جا اطلاع دهید."],
          ["پایان بررسی","بررسی انجام شد. لطفاً یک بار دیگر امتحان کنید و اگر مشکل ادامه داشت همین گفتگو را باز کنید."]
        ]) canned.add(new Option(title,value));
        canned.onchange=()=>{ if (canned.value) {
          input.value=(input.value+" "+canned.value).trim().slice(0,4000); input.oninput(); input.focus(); canned.value="";
        } };
        return [canned,input,send];
      }
      return [input, send];
    };
    const notes = node("details");
    notes.append(node("summary", "یادداشت‌های داخلی تیم"));
    for (const note of thread.notes) notes.append(node("p", date(note.created) + " · " + note.body));
    notes.append(...makeComposer("notes", "متن یادداشت داخلی", "ثبت یادداشت داخلی"));
    const statusField = node("label", "وضعیت گفت‌وگو", "field");
    statusField.append(status);
    const contentRows = [node("p", thread.customer_email + " · " + supportCategories[thread.category]),
      statusField, triage, older, transcript, ...makeComposer("messages", "پاسخ پشتیبان", "ارسال پاسخ"), notes, notice];
    if (thread.order_id) contentRows.unshift(button("باز کردن سفارش", () => { dialog.close(); showOrder(thread.order_id); }));
    content.replaceChildren(...contentRows);
  } catch (error) {
    if (version === supportVersion) content.replaceChildren(node("p", error.message));
  }
}

function operationWrite(path, method, data) {
  return request(path, {method, headers: {"Content-Type": "application/json"}, body: JSON.stringify(data)});
}

const incidentForm = get("incident-form");
const incidentField = name => incidentForm.elements.namedItem(name);
const incidentPriorities = { normal: "عادی", important: "مهم", urgent: "فوری" };
const incidentPresets = {
  hourly: { scope: "news", priority: "normal", action: "none", title: "سرورهای ساعتی به‌زودی اضافه می‌شوند",
    body: "به‌زودی مسیرهای تازه‌ای به بخش «سرورها» اضافه می‌کنیم که در بازه‌های مشخص برای سرعت بهتر بهینه شده‌اند. ساعت‌های دسترسی را پس از فعال‌شدن اعلام می‌کنیم.", guidance: "بعد از فعال‌شدن، در ساعت اعلام‌شده وارد بخش «سرورها» شوید و یکی از مسیرهای ساعتی را انتخاب کنید." },
  hourlyLive: { scope: "news", priority: "normal", action: "servers", title: "سرورهای ساعتی فعال شدند",
    body: "اکنون می‌توانید مسیرهای ساعتی را در بخش «سرورها» ببینید. این مسیرها در بازه‌های اعلام‌شده برای سرعت بهتر بهینه شده‌اند.", guidance: "در ساعت اعلام‌شده، یکی از سرورهای ساعتی را انتخاب کنید." },
  maintenance: { scope: "connection", priority: "important", action: "servers", title: "تعمیرات برنامه‌ریزی‌شدهٔ سرورها",
    body: "در بازهٔ اعلام‌شده ممکن است اتصال به سرورهای در حال تعمیر برای مدتی قطع شود.", guidance: "در این بازه می‌توانید از مسیر دیگری استفاده کنید." },
  outage: { scope: "connection", priority: "urgent", action: "servers", title: "اختلال در اتصال به برخی سرورها",
    body: "تیم فنی در حال بررسی اختلال است. نتیجه را از همین بخش اعلام می‌کنیم.", guidance: "تا رفع مشکل، یک سرور دیگر انتخاب کنید." },
  recovery: { scope: "news", priority: "normal", action: "servers", title: "اتصال به سرورها برقرار شد",
    body: "اختلال اعلام‌شده برطرف شده و مسیرها دوباره در دسترس هستند.", guidance: "اگر همچنان مشکل اتصال دارید، سرور را دوباره انتخاب کنید." },
  update: { scope: "news", priority: "important", action: "update", title: "نسخهٔ جدید برنامه منتشر شد",
    body: "نسخهٔ تازه برای دریافت آماده است.", guidance: "برای دریافت نسخهٔ جدید، بخش به‌روزرسانی را باز کنید." },
  promo: { scope: "news", priority: "normal", action: "renew", title: "پیشنهاد ویژهٔ تمدید",
    body: "بسته‌های ویژهٔ تمدید را در فروشگاه ببینید و قیمت و حجم آن‌ها را مقایسه کنید.", guidance: "" },
  renewal: { scope: "news", priority: "normal", action: "renew", title: "یادآوری تمدید اشتراک",
    body: "اگر زمان اشتراکتان رو به پایان است، می‌توانید پلن‌های تمدید را در برنامه بررسی کنید.", guidance: "برای دیدن اعتبار باقی‌مانده، صفحهٔ اشتراک خود را باز کنید." },
  payment: { scope: "payment", priority: "important", action: "support", title: "اختلال موقت در پرداخت",
    body: "ممکن است ثبت پرداخت با تأخیر انجام شود. اگر از حساب شما مبلغی کسر شده، ابتدا وضعیت همان سفارش را بررسی کنید.", guidance: "اگر وضعیت سفارش تغییر نکرد، شناسهٔ سفارش را برای پشتیبانی بفرستید." },
  newPlans: { scope: "news", priority: "normal", action: "renew", title: "پلن‌های تازه در فروشگاه",
    body: "بسته‌های تازه به فروشگاه اضافه شده‌اند. اکنون می‌توانید مدت، حجم و قیمت پلن‌ها را کنار هم مقایسه کنید.", guidance: "" },
};
const incidentLabels = { عنوان: "title", متن: "body", پیام: "body", راهنما: "guidance", بخش: "scope", اولویت: "priority", دکمه: "action" };
const incidentChoices = {
  scope: { news: "خبر|اخبار|اخبار و پیشنهادها", connection: "اتصال|شبکه", payment: "پرداخت", update: "به روزرسانی|به روز رسانی" },
  priority: { normal: "عادی", important: "مهم", urgent: "فوری" },
  action: { none: "هیچ|بدون دکمه", servers: "سرورها|انتخاب سرور", update: "به روزرسانی|به روز رسانی", renew: "تمدید|تمدید اشتراک", support: "پشتیبانی" },
};
const normalizeNotice = value => value.replaceAll("ي", "ی").replaceAll("ك", "ک").replaceAll("\u200c", " ").trim().replace(/\s+/g, " ");
function parseIncidentText(raw) {
  const fields = {};
  const sections = { body: [] };
  let current = "body";
  for (const line of raw.trim().split(/\r?\n/)) {
    const header = /^\s*(?:[-•]\s+)?(?:\*\*)?(عنوان|متن|پیام|راهنما|بخش|اولویت|دکمه)(?:\*\*)?\s*[:：](?:\*\*)?\s*(.*)$/.exec(line);
    if (header) {
      current = incidentLabels[header[1]];
      if (current in fields) throw new Error("«" + header[1] + "» باید یک بار در متن بیاید.");
      fields[current] = true;
      sections[current] ??= [];
      sections[current].push(header[2]);
    } else {
      sections[current].push(line);
    }
  }
  const data = Object.fromEntries(Object.entries(sections).map(([key, lines]) => [key, lines.join("\n").trim()]));
  if (!Object.keys(fields).length) {
    const [opening, ...rest] = sections.body;
    const first = opening.trim().replace(/^#{1,6}\s+/, "");
    if (first.length <= 90 && !/[.!؟?؛،]$/.test(first) && rest.join("").trim()) {
      data.title = first;
      data.body = rest.join("\n").trim();
    }
  }
  if (!data.body) throw new Error("متن پیام را وارد کنید. برای متن برچسب‌دار، بدنه را با «متن:» شروع کنید.");
  const words = normalizeNotice((data.title || "") + " " + data.body);
  const purpose = /ساعتی|بازه های (دسترسی|مشخص)/.test(words)
    ? (/فعال (شدند|شده اند)|در دسترس قرار گرفتند/.test(words) ? "hourlyLive" : "hourly")
    : /تعمیرات|نگهداری برنامه/.test(words) ? "maintenance"
    : /اختلال.{0,28}پرداخت|پرداخت.{0,28}(خطا|اختلال)/.test(words) ? "payment"
    : /رفع اختلال|اختلال.{0,28}(رفع|برطرف)|اتصال.{0,28}برقرار شد/.test(words) ? "recovery"
    : /اختلال|قطعی|کندی/.test(words) ? "outage"
    : /نسخه[ٔی]?\s*(جدید|تازه)|به روزرسانی/.test(words) ? "update"
    : /تخفیف|پیشنهاد ویژه/.test(words) ? "promo"
    : /تمدید/.test(words) ? "renewal" : null;
  const suggestion = incidentPresets[purpose];
  for (const [name, options] of Object.entries(incidentChoices)) {
    const value = normalizeNotice(data[name] || "");
    if (!value) {
      data[name] = name === "priority" ? "normal" : suggestion?.[name] || (name === "scope" ? "news" : "none");
      continue;
    }
    const match = Object.keys(options).find(key => key === value || options[key].split("|").includes(value));
    if (!match) throw new Error("مقدار «" + value + "» در بخش، اولویت یا دکمه شناخته نشد.");
    data[name] = match;
  }
  const topicTitles = { hourly: "خبر سرورهای ساعتی", hourlyLive: "خبر سرورهای ساعتی", maintenance: "تعمیرات سرورها",
    payment: "اطلاعیهٔ پرداخت", recovery: "وضعیت اتصال", outage: "وضعیت اتصال", update: "به‌روزرسانی برنامه",
    promo: "پیشنهاد ویژه", renewal: "تمدید اشتراک" };
  data.title ||= topicTitles[purpose] || "اطلاعیهٔ سرویس";
  data.guidance ||= "";
  for (const name of ["title", "body", "guidance"]) {
    if (data[name].length > incidentField(name).maxLength) {
      throw new Error("عنوان، متن و راهنما به‌ترتیب حداکثر ۱۴۰، ۲۰۰۰ و ۵۰۰ نویسه دارند.");
    }
  }
  return data;
}
let pushConfigured = false;
// datetime-local has no offset. Use Tehran's fixed UTC+03:30 since 2023, independently of browser timezone.
const incidentTime = ms => ms ? new Date(ms + 12600000).toISOString().slice(0, 16) : "";
function incidentState(item) {
  const news = item.scope === "news";
  if (item.status === "resolved") return news ? "پایان‌یافته" : "رفع‌شده";
  if (item.end_ms && item.end_ms <= Date.now()) return "منقضی";
  if (item.start_ms > Date.now()) return "زمان‌بندی‌شده";
  return news ? "منتشرشده" : "در حال بررسی";
}
function incidentPeriod(item) {
  return (item.start_ms ? date(item.start_ms) : "شروع فوری") + " تا " + (item.end_ms ? date(item.end_ms) : "بدون محدودیت");
}
function incidentItem(item) {
  const row = node("article", null, "dispatch-item");
  const content = node("div");
  const header = node("div", null, "dispatch-tools");
  header.append(node("strong", item.title), node("span", incidentState(item), "dispatch-tag"));
  content.append(header, node("p", [incidentScopes[item.scope], incidentPriorities[item.priority || "normal"], incidentPeriod(item)].join(" · "), "dispatch-hint"));
  const counts = node("div", null, "dispatch-tools dispatch-counts");
  for (const [key,label] of [["queued","در صف"],["sent","پذیرش در FCM"],["failed","ناموفق"]]) {
    counts.append(node("span", label + " " + fa.format(item[key] || 0)));
  }
  if (item.push === false || item.push === 0) counts.append(node("span", "بدون پوش"));
  content.append(counts);
  row.append(content, button("ویرایش", () => editIncident(item)));
  return row;
}
function readIncident() {
  const data = Object.fromEntries(new FormData(incidentForm));
  for (const name of ["title","body","guidance"]) data[name] = data[name].trim();
  data.push = incidentField("push").checked;
  data.server_ids = data.scope === "connection" ? data.server_ids.split(/[,،]/).map(value => value.trim()).filter(Boolean) : [];
  for (const name of ["start_ms","end_ms"]) {
    const original = incidentEditing?.[name] || 0;
    data[name] = data[name] === incidentTime(original) ? original : promoTime(data[name]);
  }
  data.expected_revision = incidentEditing?.revision || 0;
  return data;
}
function previewIncident() {
  const data = readIncident();
  const status = incidentField("status");
  const news = data.scope === "news";
  status.options[0].textContent = news ? "انتشار" : "در حال بررسی";
  status.options[1].textContent = news ? "پایان انتشار" : "رفع‌شده";
  get("dispatch-servers").hidden = data.scope !== "connection";
  get("dispatch-state").textContent = incidentState(data);
  get("dispatch-title").textContent = data.title || "عنوان اطلاعیه";
  get("dispatch-body").textContent = data.body || "پیش‌نمایش متن پیام اینجا نمایش داده می‌شود.";
  get("dispatch-guidance").textContent = data.guidance;
  get("dispatch-guidance").hidden = !data.guidance;
  get("dispatch-action").textContent = incidentField("action").selectedOptions[0].text;
  get("dispatch-action").hidden = data.action === "none";
  get("dispatch-scope").textContent = incidentScopes[data.scope];
  get("dispatch-priority").textContent = incidentPriorities[data.priority];
  get("dispatch-priority").dataset.level = data.priority;
  get("dispatch-period").textContent = incidentPeriod(data);
  get("dispatch-audience").textContent = data.server_ids.length
    ? "محدود به " + fa.format(data.server_ids.length) + " سرور انتخابی" : "بدون محدودیت سرور";
  get("dispatch-delivery").textContent = !data.push ? "فقط داخل برنامه نمایش داده می‌شود."
    : pushConfigured ? "پوش برای دستگاه‌های ثبت‌شده و واجد شرایط درخواست می‌شود."
      : "اتصال FCM تنظیم نشده است. ارسال پوش به تنظیم حساب سرویس Firebase روی سرور نیاز دارد.";
  get("dispatch-save").textContent = data.status === "resolved" ? "ذخیرهٔ پایان اطلاعیه"
    : data.start_ms > Date.now() ? "ذخیره و زمان‌بندی" : "ذخیره و انتشار";
}
incidentForm.addEventListener("input", previewIncident);
incidentForm.addEventListener("change", previewIncident);
function applyIncidentDraft(draft) {
  if (["title", "body", "guidance"].some(key => incidentField(key).value) &&
      !confirm("عنوان، متن، راهنما، بخش، اولویت و دکمهٔ فعلی جایگزین شوند؟")) return false;
  for (const [key, value] of Object.entries(draft)) incidentField(key).value = value;
  previewIncident();
  incidentField("title").focus();
  return true;
}
get("dispatch-preset").addEventListener("change", event => {
  get("dispatch-use-preset").disabled = !event.target.value;
});
get("dispatch-use-preset").addEventListener("click", () => {
  applyIncidentDraft(incidentPresets[get("dispatch-preset").value]);
});
get("dispatch-import-apply").addEventListener("click", () => {
  const status = get("dispatch-import-status");
  status.textContent = "";
  try {
    if (applyIncidentDraft(parseIncidentText(get("dispatch-source").value))) {
      status.textContent = "فرم تکمیل شد. متن و تنظیمات پیشنهادی قابل ویرایش‌اند.";
    }
  } catch (error) {
    status.textContent = error.message;
  }
});
function editIncident(incident = null) {
  incidentEditing = incident;
  incidentForm.reset();
  get("dispatch-import").open = false;
  get("dispatch-import-status").textContent = "";
  get("dispatch-use-preset").disabled = true;
  if (incident) {
    for (const name of ["title","body","guidance","scope","status","priority","action"]) {
      if (incident[name] != null) incidentField(name).value = incident[name];
    }
    incidentField("server_ids").value = incident.server_ids.join(", ");
    incidentField("push").checked = incident.push ?? true;
    for (const name of ["start_ms","end_ms"]) incidentField(name).value = incidentTime(incident[name]);
  }
  setNotice("", false, get("incident-notice"));
  previewIncident();
  get("incident-dialog").showModal();
}

get("support-filters").addEventListener("submit", event => { event.preventDefault(); supportPage = 1; load(); });
for (const id of ["support-status", "support-team"]) get(id).addEventListener("change", () => { supportPage = 1; load(); });
get("operations-kind").addEventListener("change", () => { operationPage = 1; load(); });
get("new-incident").addEventListener("click", () => editIncident());
incidentForm.addEventListener("submit", async event => {
  event.preventDefault();
  const submit = get("dispatch-save");
  if (submit.disabled) return;
  const data = readIncident();
  const invalid = message => setNotice(message, true, get("incident-notice"));
  if (!data.title || !data.body) return invalid("عنوان و متن پیام را وارد کنید.");
  if (data.server_ids.length > 40) return invalid("حداکثر ۴۰ نشانی سرور مجاز است.");
  if (data.end_ms && data.end_ms <= data.start_ms) return invalid("زمان پایان باید بعد از شروع باشد.");
  if (data.status !== "resolved" && data.end_ms && data.end_ms <= Date.now()) return invalid("زمان پایان انتشار گذشته است.");
  submit.disabled = true;
  const id = incidentEditing?.id || crypto.randomUUID().replaceAll("-", "");
  try {
    await operationWrite("/api/operations/incidents/" + id, "PUT", data);
    get("incident-dialog").close();
    load();
  } catch (error) { setNotice(error.message, true, get("incident-notice")); }
  finally { if (submit) submit.disabled = false; }
});

const promoStatus = { active: "فعال", scheduled: "زمان‌بندی شده", cancelled: "لغو شده", ended: "پایان یافته", suspended: "معلق · مشخصات پلن تغییر کرده" };
const promoColumns = ["پلن", "پیشنهاد", "پرداخت", "سفارش", "موفق", "برگشتی", "ارزش فروش (تومان)", "تخفیف (تومان)"];
let promoData, promoRows = [];
const promoPlan = () => promoData?.plans.find(p => p.id === get("promo-plan").value);
const promoTime = value => value ? Date.parse(value + "+03:30") : 0;

function previewPromotion() {
  const plan = promoPlan();
  const price = get("promo-price");
  price.max = plan ? plan.price - 1 : "";
  const value = Number(price.value);
  const fraction = plan ? (plan.price - value) / plan.price : 0;
  get("promo-preview").textContent = !plan ? "ابتدا یک پلن قابل فروش بسازید." :
    !price.validity.valid ? "قیمت پایه " + money(plan.price) + " · قیمت پایین‌تری وارد کنید." :
    money(plan.price) + " ← " + money(value) + " · " + fa.format(Math.round(fraction * 1000) / 10) + "٪ تخفیف";
}
get("promo-price").oninput = previewPromotion;
get("promo-plan").onchange = () => { get("promo-price").value = ""; previewPromotion(); };
for (const pct of [10, 15, 20, 30]) {
  get("promo-presets").append(button(fa.format(pct) + "٪", () => {
    const plan = promoPlan();
    if (plan) get("promo-price").value = Math.round(plan.price * (100 - pct) / 100);
    previewPromotion();
  }));
}

function promoReport() {
  const method = get("promo-method").value;
  const rows = promoData.sales.filter(row => !method || row.method === method);
  const campaigns = new Map(promoData.campaigns.map(c => [c.id, c.title_fa]));
  promoRows = rows.map(r => [r.title || r.plan, r.promo ? (campaigns.get(r.promo) || "ویژه") + " · " + r.promo.slice(0, 6) : "عادی",
    methodLabel({payment_method:r.method}), r.orders, r.paid, r.refunded, r.value_toman, r.savings_toman]);
  const stats = get("promo-stats");
  stats.replaceChildren();
  for (const [label, field] of [["کل سفارش‌ها","orders"], ["فروش موفق","paid"], ["ارزش فروش · تومان","value_toman"], ["تخفیف · تومان","savings_toman"]]) {
    const metric = node("div", null, "metric");
    metric.append(node("span", label), node("strong", fa.format(rows.reduce((sum, r) => sum + r[field], 0))));
    stats.append(metric);
  }
  const table = node("table");
  const heading = table.createTHead().insertRow();
  for (const title of promoColumns) heading.append(node("th", title));
  const body = table.createTBody();
  for (const values of promoRows) {
    const row = body.insertRow();
    for (const v of values) row.append(node("td", typeof v === "number" ? fa.format(v) : v));
  }
  get("promo-report").replaceChildren(rows.length ? table : node("p", "در این بازه سفارشی با این روش ثبت نشده است.", "empty"));
  get("promo-export").disabled = !rows.length;
  get("promo-period").textContent = "از " + date(promoData.since_ms) + " تا " + date(promoData.now_ms);
}

get("promo-window").onchange = load;
get("promo-method").onchange = () => { if (promoData) promoReport(); };
get("promo-export").onclick = () => {
  const cell = v => {
    const s = String(v);
    const safe = /^[\s\u0000-\u001f\ufeff]*[=+@-]/.test(s) ? "'" + s : s;
    return '"' + safe.replaceAll('"', '""') + '"';
  };
  const csv = [promoColumns, ...promoRows].map(row => row.map(cell).join(",")).join("\r\n");
  const a = node("a");
  a.href = URL.createObjectURL(new Blob(["\ufeff", csv], {type:"text/csv;charset=utf-8"}));
  a.download = "sales-" + promoData.now_ms + ".csv";
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 5000);
};

get("reward-random").onclick = () => {
  get("reward-code").value = Array.from(crypto.getRandomValues(new Uint8Array(8)),
    n => n.toString(16).padStart(2, "0")).join("").toUpperCase();
};

async function writeReward(path, button, body) {
  button.disabled = true;
  try {
    await request("/api/rewards" + path, { method: "POST", headers: {"Content-Type":"application/json"},
      body: JSON.stringify(body) });
    if (body) get("reward-form").reset();
    if (active === "promotions") await load();
    setNotice(body ? "کد ثبت شد." : "کد متوقف شد.", false, get("reward-notice"));
  } catch (e) {
    setNotice("تغییر ثبت نشد. اتصال و تکراری نبودن کد را بررسی کنید.", true, get("reward-notice"));
  } finally { button.disabled = false; }
}

get("reward-form").onsubmit = event => {
  event.preventDefault();
  writeReward("", event.currentTarget.querySelector(".primary"), {
    code:get("reward-code").value.toUpperCase(), percent:Number(get("reward-percent").value),
    min_orders:Number(get("reward-min").value), max_uses:Number(get("reward-cap").value)
  });
};

function renderRewards(rules) {
  const box = get("reward-list");
  box.replaceChildren();
  if (!rules.length) box.append(node("small","هنوز کدی نساخته‌اید."));
  for (const rule of rules) {
    const row = node("div", "", "section-head");
    const stop = node("button", "توقف", "button subtle");
    stop.onclick = () => {
      if (confirm("کد " + rule.code + " برای سفارش‌های جدید غیرفعال شود؟")) {
        writeReward("/" + rule.code + "/stop", stop);
      }
    };
    row.append(node("bdi", rule.code), node("small", fa.format(rule.percent) + "٪ · سقف " +
      fa.format(rule.max_uses) + " · حداقل خرید قبلی " + fa.format(rule.min_orders)), stop);
    box.append(row);
  }
}

async function loadPromotions(signal) {
  const rules = await request("/api/rewards", {signal});
  if (!signal.aborted) renderRewards(rules);
  get("promo-submit").disabled = get("promo-export").disabled = true;
  const data = await request("/api/promotions?days=" + get("promo-window").value, {signal});
  if (signal.aborted) return;
  const previous = promoPlan();
  promoData = data;
  const plans = get("promo-plan");
  plans.replaceChildren(...data.plans.map(p => new Option(p.title + " · " + money(p.price), p.id)));
  if (previous && data.plans.some(p => p.id === previous.id && p.revision === previous.revision)) {
    plans.value = previous.id;
  } else get("promo-price").value = "";
  get("promo-submit").disabled = !data.plans.length;
  if (!get("promo-until").value) {
    get("promo-until").value = new Date(data.now_ms + (24 + 3.5) * 3600000).toISOString().slice(0,16);
  }
  previewPromotion();
  const titles = new Map(data.plans.map(p => [p.id, p.title]));
  get("promo-count").textContent = fa.format(data.campaigns.filter(c => c.status === "active").length) + " فعال";
  const list = get("promo-list");
  list.replaceChildren();
  if (!data.campaigns.length) list.append(node("p", "هنوز پیشنهادی ثبت نکرده‌اید.", "empty"));
  for (const c of data.campaigns) {
    const row = node("article");
    row.dataset.status = c.status;
    const heading = node("div", null, "promo-actions");
    heading.append(node("strong", c.title_fa + " · " + c.id.slice(0,6)), node("small", promoStatus[c.status]));
    row.append(heading, node("span", titles.get(c.plan_id) || c.plan_id),
      node("b", money(c.original) + " ← " + money(c.price_toman)), node("small", date(c.start_ms) + " تا " + date(c.end_ms)));
    if (!["ended", "cancelled"].includes(c.status)) {
      const cancel = button("لغو پیشنهاد", async () => {
        if (!confirm("پیشنهاد «" + c.title_fa + "» برای " + (titles.get(c.plan_id) || c.plan_id) + " لغو شود؟")) return;
        cancel.disabled = true;
        try {
          await request("/api/promotions/" + encodeURIComponent(c.id) + "/cancel", {method:"POST"});
          if (active === "promotions") { await load(); setNotice("پیشنهاد لغو شد.", false, get("promo-notice")); }
        } catch (e) { cancel.disabled = false; setNotice(e.message, true, get("promo-notice")); }
      });
      row.append(cancel);
    }
    list.append(row);
  }
  promoReport();
}

get("promo-form").onsubmit = async event => {
  event.preventDefault();
  const plan = promoPlan();
  if (!plan) return;
  const body = { plan_id:plan.id, revision:plan.revision, title_fa:get("promo-fa").value, title_en:get("promo-en").value,
    price_toman:Number(get("promo-price").value), start_ms:promoTime(get("promo-from").value), end_ms:promoTime(get("promo-until").value) };
  get("promo-submit").disabled = true;
  try {
    await request("/api/promotions", {method:"POST", headers:{"Content-Type":"application/json"}, body:JSON.stringify(body)});
    get("promo-price").value = "";
    if (active === "promotions") {
      await load();
      setNotice("پیشنهاد ثبت شد.", false, get("promo-notice"));
    }
  } catch (e) {
    get("promo-submit").disabled = false;
    setNotice(e.message, true, get("promo-notice"));
  }
};

const checksPath = "/api/verification";
let checks;
const checkLabels = {WAIT:"در انتظار پاسخ", RETRY:"تلاش دوباره", REVIEW:"نیازمند بررسی"};
function drawChecks() {
  const box = get("check-items");
  box.replaceChildren();
  for (const item of checks.queue) {
    if (get("check-only").checked && item.state !== "REVIEW") continue;
    const row = node("article", null, "check-item");
    row.dataset.state = item.state;
    const info = node("div");
    const id = node("bdi", item.order_id, "check-id");
    id.dir = "ltr";
    info.append(node("strong", checkLabels[item.state] + " · " + money(item.amount) +
      (item.mode === "sandbox" ? " · آزمایشی" : "")), id);
    const times = node("div");
    times.append(node("small", fa.format(item.attempts) + " استعلام · آخرین تلاش " + date(item.last_ms)));
    if (item.state !== "REVIEW" && checks.enabled) {
      times.append(node("small", "نوبت بعدی " + date(item.next_ms)));
    }
    const actions = node("div", null, "promo-actions");
    const verify = button("استعلام", async () => {
      verify.disabled = true;
      try {
        await request(checksPath + "/" + encodeURIComponent(item.order_id) + "/check", {method:"POST"});
        if (active === "verification") await showOrder(item.order_id);
      } catch (e) { setNotice(e.message, true, get("check-notice")); }
      finally {
        if (active === "verification") await load();
        verify.disabled = false;
      }
    });
    actions.append(verify, button("جزئیات", () => showOrder(item.order_id), "subtle"));
    row.append(info, times, actions);
    box.append(row);
  }
  if (!box.childElementCount) box.append(node("p", "سفارشی برای نمایش وجود ندارد.", "empty"));
}
get("check-only").onchange = () => { if (checks) drawChecks(); };
get("check-toggle").onclick = async () => {
  get("check-toggle").disabled = true;
  try {
    await request(checksPath, {method:"PUT", headers:{"Content-Type":"application/json"},
      body:JSON.stringify({enabled:!checks.enabled})});
    if (active === "verification") {
      setNotice("", false, get("check-notice"));
      await load();
    }
  } catch (e) {
    setNotice(e.message, true, get("check-notice"));
    get("check-toggle").disabled = false;
  }
};
async function loadChecks(signal) {
  get("check-toggle").disabled = true;
  const data = await request(checksPath, {signal});
  if (signal.aborted) return;
  checks = data;
  get("check-toggle").disabled = false;
  get("check-toggle").textContent = data.enabled ? "توقف استعلام خودکار" : "فعال‌سازی استعلام خودکار";
  get("check-status").textContent = data.enabled
    ? "فعال · لینک‌های پرداخت صادرشده حتی پس از بستن برنامه پیگیری می‌شوند."
    : "متوقف · استعلام از سمت سرور به درخواست کاربر یا مدیر انجام می‌شود.";
  get("check-bank").textContent = fa.format(data.bank_approved);
  get("check-online").textContent = fa.format(data.online_approved);
  get("check-queue").textContent = fa.format(data.total - data.reviews);
  get("check-review").textContent = fa.format(data.reviews);
  get("check-sms").textContent = !data.bank_configured ? "دریافت پیام بانکی در سرور تنظیم نشده است." :
    data.bank_last_ms ? "آخرین پیام واریز دریافتی " + date(data.bank_last_ms) :
    "الگوی پیام تنظیم شده، ولی هنوز پیام واریز معتبری دریافت نشده است.";
  drawChecks();
}

const studioFlags = {autopay:"تمدید خودکار کیف پول",wheel:"گردونهٔ باشگاه", gifts:"خرید هدیه", planner:"بودجهٔ مصرف", radar:"رادار مسیرها", club:"باشگاه و دعوت", card:"کارت به کارت",
  gateway:"درگاه آنلاین", wallet:"کیف پول", pause_updates:"توقف پیشنهاد آپدیت", stop_sales:"توقف سفارش جدید"};
let studioData, studioDraft = [], noteRecipient, noteKey;
const studioField = key => get("studio-" + key);
for (const [key,label] of Object.entries(studioFlags)) {
  const box = node("input");
  box.type = "checkbox"; box.id = "studio-" + key;
  const line = node("label");
  line.append(box, label);
  studioField("flags").append(line);
}
function studioPreview() {
  studioField("preview").replaceChildren(...studioDraft.map(s => {
    const card = node("article",null,s.art);
    if(s.poster) {
      const poster=node("img");
      poster.alt=s.title;poster.src="/admin/api/studio/images/"+s.poster;card.append(poster);
    }
    card.append(node("strong",s.title),node("p",s.body),node("small",s.label));
    return card;
  }));
  if (!studioDraft.length) studioField("preview").append(node("small","خانه بدون داستان نمایش داده می‌شود."));
}
function studioEditors() {
  studioField("stories").replaceChildren(...studioDraft.map((story,i) => {
    const row = node("div");
    for (const [key,label,limit] of [["title","عنوان",70],["body","توضیح",240],["label","متن دکمه",26],
        ["action","مقصد",{store:"فروشگاه",servers:"سرورها",stats:"آمار",diagnostics:"عیب‌یابی"}],
        ["art","تصویر",{ocean:"اقیانوس",violet:"بنفش",sunset:"غروب"}],["until","پایان نمایش",0]]) {
      const field = node("label",label,"field");
      const input = node(typeof limit === "object" ? "select" : key==="body" ? "textarea" : "input");
      if (typeof limit === "object") for (const [k,v] of Object.entries(limit)) input.add(new Option(v,k));
      else if (limit) input.maxLength = limit;
      input.required = key !== "until";
      if (key === "until") {
        input.type = "datetime-local";
        if (story.until) input.value = new Date(story.until-new Date(story.until).getTimezoneOffset()*60000).toISOString().slice(0,16);
      } else input.value = story[key];
      input.oninput = () => {
        story[key] = key==="until" ? (input.value ? new Date(input.value).getTime() : 0) : input.value;
        studioPreview();
      };
      field.append(input); row.append(field);
    }
    const media=node("label","پوستر عمومی اختیاری · JPEG، PNG یا WebP","field");
    const file=node("input");file.type="file";file.accept="image/png,image/webp,image/jpeg";
    file.onchange=async()=>{
      if (!file.files.length) return;
      file.disabled=true;
      studioField("save").disabled=true;
      try {
        const bitmap=await createImageBitmap(file.files[0]);
        const canvas=node("canvas");
        const scale=Math.min(1,1200/bitmap.width,800/bitmap.height);
        canvas.width=Math.max(1,Math.round(bitmap.width*scale)); canvas.height=Math.max(1,Math.round(bitmap.height*scale));
        canvas.getContext("2d").drawImage(bitmap,0,0,canvas.width,canvas.height);bitmap.close();
        const jpeg=await new Promise(resolve=>canvas.toBlob(resolve,"image/jpeg",.79));
        if(!jpeg || jpeg.size>512*1024) throw Error("حجم پوستر بالاست. تصویر کوچک‌تری انتخاب کنید.");
        const form=new FormData();form.append("image",jpeg,"poster.jpg");
        story.poster=(await request("/api/studio/images",{method:"POST",body:form})).poster;
        studioEditors();
      } catch(e){setNotice(e.message,true,studioField("feedback"));}
      finally {file.disabled=false;studioField("save").disabled=false;}
    };
    media.append(file);row.append(media);
    if(story.poster) row.append(button("بازگشت به منظرهٔ برنامه",()=>{story.poster="";studioEditors();}));
    const remove = node("button","حذف از پیش‌نویس","button subtle");
    remove.type="button"; remove.onclick=()=>{ studioDraft.splice(i,1); studioEditors(); };
    row.append(remove); return row;
  }));
  studioField("add").disabled = studioDraft.length>=6;
  studioPreview();
}
studioField("add").onclick = () => {
  studioDraft.push({title:"پیشنهاد ویژهٔ دونینو",body:"پلن‌های اشتراک را با هم مقایسه کنید.",label:"دیدن پلن‌ها",art:"ocean",action:"store",until:0});
  studioEditors();
};
function showProgram(p) {
  studioDraft = p.stories.map(s => ({...s}));
  for (const k of Object.keys(studioFlags)) studioField(k).checked = p[k];
  for (const k of ["cost","percent","maintenance","minimum","rollout","palette","milestone","bonus_gb","expiry_discount"]) studioField(k).value=p[k];
  studioField("order").value=p.order.join(", ");
  studioEditors();
}
async function studioProfile(customer) {
  const box=studioField("profile");
  box.replaceChildren();
  const url="/api/studio/customer/"+encodeURIComponent(customer.id);
  try {
    const data=await request(url);
    if(noteRecipient!==customer) return;
    const history=node("div");
    table(history,[["زمان"],["پلن"],["مبلغ"],["وضعیت"]],data.orders.map(order=>[
      date(order.created),order.title,money(order.price),status(order.status)]),"بدون خرید");
    box.append(history);
    for(const entry of data.messages) box.append(node("p",date(entry.created)+" · "+entry.message+
        " · "+fa.format(entry.bonus)+" امتیاز · "+money(entry.credit)));
    for(const rule of data.rules) box.append(node("p",rule.original.slice(0,8)+" · "+(rule.expires ? "انقضا "+date(rule.expires)+" · " : "")+
        (rule.mode==="wallet" ? "تمدید خودکار "+money(rule.price) : "فقط یادآوری")));
    for(const expiry of data.sessions) box.append(node("p","اعتبار نشست تا "+date(expiry)));
    box.append(button("خروج همهٔ دستگاه‌های این کاربر",async()=>{
      if (!confirm("همهٔ نشست‌های "+customer.email+" بسته شود؟")) return;
      try {await operationWrite(url+"/revoke","POST",{});await studioProfile(customer);}
      catch(e){setNotice(e.message,true);}
    }));
  }catch(e){setNotice(e.message,true);}
}
studioField("campaign").onsubmit=async e=>{
  e.preventDefault();
  const body={days:Number(studioField("days").value),message:studioField("return").value,preview:true};
  const url="/api/studio/campaign";
  try {
    const result=await operationWrite(url,"POST",body);
    if(!result.audience || result.audience>500) return setNotice("گروه باید بین ۱ تا ۵۰۰ نفر باشد.",true);
    if(confirm("ثبت پیام در حساب "+fa.format(result.audience)+" عضو؟\n"+body.message)){
      await operationWrite(url,"POST",{...body,preview:false,signature:result.signature});
      setNotice("پیام در حساب اعضا ثبت شد.");
    }
  }catch(e){setNotice(e.message,true);}
};
function studioClients(data) {
  table(studioField("clients"),[["حساب"],["خرید"],["ارزش پلن‌ها"],["دعوت موفق"],["امتیاز"],["آخرین خرید"],["نشست"],["اقدام"]],
    data.clients.map(c=>{
      const btn = node("button","پیام و هدیه","button subtle");
      btn.onclick=()=>{
        noteRecipient=c; noteKey=crypto.randomUUID(); studioProfile(c);
        studioField("note").reset(); studioField("note").hidden=false;
        studioField("target").textContent=c.email; studioField("message").focus();
      };
      return [c.email,fa.format(c.paid),money(c.total),fa.format(c.invited),fa.format(c.points),c.activity ? date(c.activity) : "—",fa.format(c.sessions),btn];
    }),"حسابی پیدا نشد.");
}
async function loadStudio(signal) {
  const data = await request("/api/studio?q="+encodeURIComponent(studioField("query").value),{signal});
  if (signal.aborted) return;
  studioData=data;
  studioField("builds").textContent="نسخه‌های گزارش‌شده با رضایت کاربران · " +
      (Object.entries(data.builds).map(([v,n])=>"ساخت "+v+" ("+fa.format(n)+")").join("  /  ") || "بدون گزارش");
  studioField("numbers").replaceChildren(...[["حساب‌ها",fa.format(data.customers)],["خرید ۳۰ روز",fa.format(data.sales)],
      ["ارزش پلن‌ها · ۳۰ روز",money(data.revenue)],["اشتراک پایش‌شده · ۲ ساعت",fa.format(data.tracked)],["تا ۳ روز مانده",fa.format(data.expiring)],
      ["منقضی در پایش",fa.format(data.expired)],["خریداران باشگاه",data.visitors ? fa.format(100*data.buyers/data.visitors)+"٪" : "—"],
      ["برآورد ۷ روز با میانگین ۳۰ روز",money(Math.round(data.revenue*7/30))],["نشست مدیریت",fa.format(data.sessions)]].map(([label,v])=>{
        const tile=node("div",label,"surface");tile.append(node("b",v));return tile;
      }));
  studioField("history").replaceChildren(new Option("نسخهٔ جاری",""), ...data.versions.map((v,i)=>new Option(date(v.created)+" · "+v.revision,i)));
  showProgram(data.program); studioClients(data); studioField("save").disabled=false;
}
studioField("history").onchange = e => showProgram(e.target.value==="" ? studioData.program : studioData.versions[Number(e.target.value)].program);
studioField("form").onsubmit = async e => {
  e.preventDefault();
  const program = {palette:studioField("palette").value,stories:studioDraft,maintenance:studioField("maintenance").value,
    order:studioField("order").value.split(/[,،]/).map(s=>s.trim()).filter(Boolean)};
  for(const key of Object.keys(studioFlags)) program[key]=studioField(key).checked;
  for(const key of ["cost","percent","minimum","rollout","milestone","bonus_gb","expiry_discount"]) program[key]=Number(studioField(key).value);
  if(studioData.program.autopay && !program.autopay &&
     !confirm("تمدیدهای خودکار کاربران لغو می‌شوند. فعال‌سازی مجدد به رضایت تازه نیاز دارد. ادامه می‌دهید؟")) return;
  if (!confirm(program.stop_sales ? "ثبت سفارش جدید متوقف شود؟" : "تنظیمات برای کاربران منتشر شود؟")) return;
  studioField("save").disabled=true;
  try {
    await operationWrite("/api/studio","POST",{revision:studioData.revision,program});
    await load(); setNotice("تنظیمات منتشر شد.",false,studioField("feedback"));
  } catch(e) {setNotice(e.message,true,studioField("feedback"));}
  finally {studioField("save").disabled=false;}
};
studioField("search").onsubmit = async e => {
  e.preventDefault();
  try {studioClients(await request("/api/studio?q="+encodeURIComponent(studioField("query").value)));}
  catch(e) {setNotice(e.message,true);}
};
studioField("note").onsubmit = async e => {
  e.preventDefault();
  const form=e.currentTarget, btn=e.submitter || form.querySelector("button");
  if (!noteRecipient || !confirm("ارسال به "+noteRecipient.email+" با اعتبار "+money(Number(studioField("credit").value))+"؟")) return;
  btn.disabled=true;
  try {
    await operationWrite("/api/studio/note","POST",{customer:noteRecipient.id,message:studioField("message").value,
      credit:Number(studioField("credit").value),bonus:Number(studioField("bonus").value),key:noteKey});
    form.hidden=true; studioField("search").requestSubmit();setNotice("پیام در حساب مشتری ثبت شد.");
  } catch(e) {setNotice(e.message,true);}
  finally {btn.disabled=false;}
};
studioField("end").onclick=async()=>{
  if (!confirm("همهٔ نشست‌های دیگر مدیریت بسته شوند؟")) return;
  try {await operationWrite("/api/studio/signout","POST",{});await load();}
  catch(e) {setNotice(e.message,true);}
};

const loaders = { studio:loadStudio, verification: loadChecks, promotions: loadPromotions, tetrapay: loadTetrapayStatus, operations: operationsPage, overview, orders: orderList, receipts: receiptList, deposits: depositList, activity: activityList, catalog: catalogList, settings };

async function load() {
  activeLoad?.abort();
  const controller = new AbortController();
  activeLoad = controller;
  get("refresh").disabled = true;
  get("sync-state").dataset.sync = "loading";
  get("sync-time").textContent = "همگام‌سازی…";
  get(active).setAttribute("aria-busy", "true");
  setNotice();
  try {
    await loaders[active](controller.signal);
    if (!controller.signal.aborted) {
      get("updated").textContent = "آخرین به‌روزرسانی " + date(Date.now());
      get("sync-state").dataset.sync = "ready";
      get("sync-time").textContent = localClock.format(Date.now());
    }
  } catch (error) {
    if (!controller.signal.aborted) {
      get("sync-state").dataset.sync = "error";
      get("sync-time").textContent = "خطای ارتباط";
      setNotice(error.message, true);
    }
  } finally {
    if (activeLoad === controller) {
      get("refresh").disabled = false;
      get(active).removeAttribute("aria-busy");
    }
  }
}

function navigate() {
  const hash = location.hash.slice(1);
  const tab = Object.hasOwn(titles, hash) ? hash : "overview";
  if (active === tab) return;
  if (active === "tetrapay") tetraForm.reset();
  active = tab;
  get("title").textContent = titles[tab];
  window.scrollTo(0, 0);
  for (const view of document.querySelectorAll("[data-view]")) {
    view.hidden = view.id !== tab;
    view.removeAttribute("aria-busy");
  }
  for (const link of document.querySelectorAll("[data-tab]")) {
    if (link.dataset.tab === tab) link.setAttribute("aria-current", "page");
    else link.removeAttribute("aria-current");
  }
  if (tab === "orders") syncOrderTabs();
  load();
}

function detailList(order) {
  const list = node("dl", null, "details-list");
  const fields = [
    ["وضعیت", orderStatus(order)], ["روش پرداخت", methodLabel(order)], ["اشتراک", order.subscriber],
    ...(order.new_subscription ? [["ساخت اشتراک", order.activation_status === "READY" ? "آماده" :
      order.activation_status === "PENDING" ? "در صف فعال‌سازی" : "پس از تأیید پرداخت"]] : []),
    ["پلن", order.plan_title_fa],
    ...(!isGateway(order) ? [
      ["شماره پیگیری", order.tracking_number], ["چهار رقم کارت پرداخت‌کننده", order.payer_card_last4],
      ["کارت مقصد هنگام ثبت", order.destination_card?.card_number ? last4(order.destination_card.card_number.slice(-4)) : "—"],
      ["دلیل تطبیق دستی", order.reconciliation_reason],
      ["زمان ثبت رسید", order.submitted_at_ms ? date(order.submitted_at_ms) : "—"],
    ] : []),
    ["زمان تصمیم", order.reviewed_at_ms ? date(order.reviewed_at_ms) : "—"],
    ["آماده‌شدن اشتراک", order.activation_ready_at_ms ? date(order.activation_ready_at_ms) : "—"],
    ["زمان ثبت", date(order.created_at_ms)], ["مهلت پرداخت", date(order.expires_at_ms)],
  ];
  for (const [title, value] of fields) {
    const row = node("div");
    const description = node("dd");
    if (value instanceof Node) description.append(value);
    else description.textContent = value ?? "—";
    row.append(node("dt", title), description);
    list.append(row);
  }
  return list;
}

async function showOrder(orderId, message = "") {
  const version = ++detailVersion;
  detailController?.abort();
  const controller = new AbortController();
  detailController = controller;
  const dialog = get("order-dialog");
  const content = get("detail-content");
  get("detail-id").textContent = orderId;
  const loading = node("p", "در حال دریافت سفارش…", "empty");
  loading.role = "status";
  content.replaceChildren(loading);
  if (!dialog.open) {
    detailTrigger = document.activeElement;
    dialog.showModal();
  }
  try {
    const data = await request("/api/orders/" + encodeURIComponent(orderId), { signal: controller.signal });
    if (version !== detailVersion || !dialog.open) return;
    const errorNotice = node("p", "", "notice");
    errorNotice.role = "status";
    errorNotice.hidden = true;
    if (message) setNotice(message, true, errorNotice);
    const activity = node("ul", null, "activity");
    for (const event of data.decisions) {
      const entry = node("li", (decisionLabels[event.decision] || "بررسی سفارش") + " · " + date(event.timestamp));
      if (event.reason) entry.append(node("p", event.reason));
      activity.append(entry);
    }
    const detail = node("div", null, "detail-main");
    const facts = node("section", null, "detail-facts");
    const amount = node("div", null, "detail-amount");
    amount.append(node("span", "مبلغ سفارش"), node("strong", money(data.order.final_price_toman)));
    facts.append(amount, detailList(data.order));
    const receiptArea = node("section", null, "receipt-preview");
    const gateway = isGateway(data.order);
    receiptArea.append(node("h3", gateway ? "تأیید درگاه" : "رسید پرداخت"));
    let approve;
    let viewedReceipt = !data.order.has_receipt_image;
    if (gateway) {
      const guidance = data.order.gateway_sandbox
        ? "سفارش آزمایشی در تتراپی است و اشتراک را فعال نمی‌کند."
        : "وضعیت این سفارش با پاسخ درگاه تتراپی به‌روز می‌شود.";
      receiptArea.append(node("p", guidance, "text-muted"));
    } else if (data.order.has_receipt_image) {
      const receipt = node("a");
      const revision = data.order.receipt_revision;
      const params = Number.isInteger(revision) ? "?" + new URLSearchParams({ revision }) : "";
      receipt.href = "/admin/api/orders/" + encodeURIComponent(orderId) + "/receipt" + params;
      receipt.target = "_blank";
      receipt.rel = "noopener noreferrer";
      const image = node("img");
      image.alt = "عکس فیش پرداخت";
      image.referrerPolicy = "no-referrer";
      image.addEventListener("load", () => {
        viewedReceipt = true;
        if (approve) approve.disabled = false;
      });
      image.addEventListener("error", () => {
        receipt.replaceWith(node("p", "تصویر فیش بارگیری نشد.", "text-muted"),
          button("بارگیری دوباره", () => showOrder(orderId)));
      });
      image.src = receipt.href;
      receipt.append(image, node("span", "باز کردن تصویر کامل"));
      receiptArea.append(receipt);
    } else {
      const guidance = data.order.status === "PENDING_REVIEW"
        ? "عکس فیش ثبت نشده است. شمارهٔ پیگیری را با گردش حساب تطبیق دهید."
        : "عکس فیش برای این سفارش ثبت نشده است.";
      receiptArea.append(node("p", guidance, "text-muted"));
    }
    detail.append(facts, receiptArea);
    content.replaceChildren(errorNotice, detail, node("h3", "سابقهٔ بررسی"),
      data.decisions.length ? activity : node("p", "هنوز تصمیمی ثبت نشده است.", "text-muted"));
    if (data.activation && !data.activation.ready) {
      const job = data.activation;
      const inFlight = job.lease_until > Date.now();
      const elapsed = Math.max(0, Math.floor((Date.now() - (data.order.reviewed_at_ms || data.order.created_at_ms)) / 60000));
      const panel = node("section", null, "confirmation");
      const timing = inFlight ? "در حال اجرا" : job.next_run <= Date.now() ? "در صف اجرا" : "تلاش بعدی " + date(job.next_run);
      panel.append(node("h3", "فعال‌سازی"), node("p", timing + " · " + fa.format(job.attempts) +
        " تلاش · " + fa.format(elapsed) + " دقیقه انتظار"));
      if (job.last_error) panel.append(node("p", "تلاش قبلی با خطای ارتباط یا پاسخ پنل روبه‌رو شد."));
      const reason = node("textarea");
      reason.rows = 2;
      reason.maxLength = 300;
      const label = node("label", "دلیل تسریع", "field");
      label.append(reason);
      const expedite = button("تسریع فعال‌سازی", async () => {
        expedite.disabled = true;
        try {
          await request("/api/orders/" + encodeURIComponent(orderId) + "/expedite", {
            method: "POST", body: new URLSearchParams({reason: reason.value.trim()}),
          });
          if (dialog.open && version === detailVersion) await showOrder(orderId);
        } catch (error) {
          setNotice(error.message, true, errorNotice);
          expedite.disabled = false;
        }
      }, "subtle");
      const canExpedite = !inFlight && job.next_run > Date.now();
      if (canExpedite) {
        expedite.disabled = true;
        reason.addEventListener("input", () => { expedite.disabled = reason.value.trim().length < 5; });
        panel.append(label, expedite);
      }
      content.append(panel);
    }
    if (!gateway && ["PENDING_REVIEW", "AWAITING_RECEIPT"].includes(data.order.status)) {
      const actionTray = node("section", null, "order-decisions");
      actionTray.setAttribute("aria-label", "ثبت تصمیم");
      const actions = node("div", null, "dialog-actions");
      const confirmation = node("div", null, "confirmation");
      confirmation.hidden = true;
      const question = node("p");
      const reason = node("textarea");
      reason.maxLength = 300;
      reason.rows = 2;
      const reasonField = node("label", "", "field");
      const reasonCaption = node("span");
      reasonField.append(reasonCaption, reason);
      const choices = node("div", null, "dialog-actions");
      let decision;
      let trigger;
      const confirm = button("ثبت تصمیم", async () => {
        if (decision !== "APPROVED" && reason.value.trim().length < 5) {
          setNotice("دلیل را در دست‌کم پنج نویسه بنویسید.", true, errorNotice);
          reason.focus();
          return;
        }
        reviewInProgress = true;
        get("close-order").disabled = true;
        confirm.disabled = true;
        cancel.disabled = true;
        setNotice("", false, errorNotice);
        try {
          const payload = new URLSearchParams({ decision, reason: reasonField.hidden ? "" : reason.value.trim() });
          if (Number.isInteger(data.order.receipt_revision)) payload.set("receipt_revision", data.order.receipt_revision);
          await request("/orders/" + encodeURIComponent(orderId), { method: "POST", body: payload });
          if (version === detailVersion && dialog.open) {
            await showOrder(orderId);
            dialog.querySelector("button").focus();
          }
          await load();
          setNotice("نتیجهٔ بررسی ثبت شد.");
        } catch (error) {
          if (error.code === "RECEIPT_CHANGED" && dialog.open && version === detailVersion) {
            await showOrder(orderId, error.message);
            await load();
          } else {
            setNotice(error.message, true, errorNotice);
            errorNotice.scrollIntoView({ block: "nearest" });
          }
          confirm.disabled = false;
          cancel.disabled = false;
        } finally {
          reviewInProgress = false;
          get("close-order").disabled = false;
          if (!content.contains(confirm) && dialog.open) get("close-order").focus();
        }
      }, "primary");
      const cancel = button("انصراف", () => {
        confirmation.hidden = true;
        actions.hidden = false;
        trigger.focus();
      });
      function ask(event, value, text) {
        trigger = event.currentTarget;
        decision = value;
        question.textContent = text;
        reason.value = "";
        reasonField.hidden = value === "APPROVED";
        reasonCaption.textContent = value === "REJECTED" ? "دلیل قابل نمایش به مشتری" : "دلیل داخلی لغو";
        confirm.className = value === "APPROVED" ? "button success" : "button danger";
        actions.hidden = true;
        confirmation.hidden = false;
        cancel.focus();
      }
      if (data.order.status === "AWAITING_RECEIPT") {
        actions.append(button("لغو سفارش پرداخت‌نشده", event => ask(event, "CANCEL", "این سفارش بسته شود؟ پس از لغو، ارسال رسید برای آن ممکن نیست."), "danger"));
      } else {
        approve = button("تأیید واریز", (event) => ask(event, "APPROVED", "واریز را با گردش حساب بانک تطبیق داده‌اید؟"), "success");
        approve.disabled = !viewedReceipt;
        actions.append(button("رد رسید", (event) => ask(event, "REJECTED", "رسید این سفارش رد شود؟"), "danger"), approve);
      }
      choices.append(confirm, cancel);
      confirmation.append(question, reasonField, choices);
      actionTray.append(actions, confirmation);
      content.append(actionTray);
    }
  } catch (error) {
    if (version === detailVersion && dialog.open && !controller.signal.aborted) {
      content.replaceChildren(node("p", error.message, "empty"), button("تلاش دوباره", () => showOrder(orderId)));
    }
  }
}

get("order-dialog").addEventListener("cancel", (event) => {
  if (reviewInProgress) event.preventDefault();
});
get("order-dialog").addEventListener("close", () => {
  detailController?.abort();
  detailVersion++;
  get("detail-content").replaceChildren();
  if (detailTrigger instanceof HTMLElement && detailTrigger.isConnected) detailTrigger.focus();
  else if (active) {
    const heading = get(active).querySelector("h1");
    if (heading) {
      heading.tabIndex = -1;
      heading.focus();
    }
  }
});
window.addEventListener("hashchange", navigate);
document.querySelector(".skip").addEventListener("click", (event) => {
  event.preventDefault();
  get("main").focus();
  get("main").scrollIntoView();
});
get("today").textContent = today.format(Date.now());
get("refresh").addEventListener("click", () => load());
get("period").addEventListener("change", () => load());
function syncOrderTabs() {
  const selected = get("order-status").value;
  document.querySelectorAll("[data-order-status]").forEach((tab) => tab.setAttribute("aria-pressed", String(tab.dataset.orderStatus === selected)));
}
for (const tab of document.querySelectorAll("[data-order-status]")) {
  tab.addEventListener("click", () => {
    get("order-status").value = tab.dataset.orderStatus;
    syncOrderTabs();
    orderPage = 1;
    load();
  });
}
for (const tab of document.querySelectorAll("[data-receipt-filter]")) {
  tab.addEventListener("click", () => {
    receiptFilter = tab.dataset.receiptFilter;
    receiptPage = 1;
    document.querySelectorAll("[data-receipt-filter]").forEach((item) => item.setAttribute("aria-pressed", String(item === tab)));
    load();
  });
}
get("order-filters").addEventListener("submit", (event) => { event.preventDefault(); orderPage = 1; load(); });
for (const id of ["order-status", "receipt-filter", "activation-filter", "order-method", "order-sort"]) {
  get(id).addEventListener("change", () => { syncOrderTabs(); orderPage = 1; load(); });
}
get("global-search-form").addEventListener("submit", (event) => {
  event.preventDefault();
  get("search").value = get("global-search").value.trim();
  get("order-status").value = "";
  get("receipt-filter").value = "";
  get("activation-filter").value = "";
  get("order-method").value = "";
  get("order-sort").value = "";
  orderPage = 1;
  if (active === "orders") { syncOrderTabs(); load(); }
  else location.hash = "orders";
});
get("chart-count-toggle").addEventListener("click", (event) => {
  showingCount = !showingCount;
  event.currentTarget.setAttribute("aria-pressed", String(showingCount));
  event.currentTarget.textContent = showingCount ? "نمایش مبلغ" : "نمایش تعداد";
  renderChart();
});
const themePreference = window.matchMedia("(prefers-color-scheme: dark)");
let savedTheme;
try { savedTheme = localStorage.getItem("billing-theme"); } catch {}
function setTheme(dark) {
  document.documentElement.dataset.theme = dark ? "dark" : "light";
  get("theme").setAttribute("aria-pressed", String(dark));
}
setTheme(savedTheme ? savedTheme === "dark" : themePreference.matches);
themePreference.addEventListener("change", (event) => {
  if (!savedTheme) setTheme(event.matches);
});
get("theme").addEventListener("click", () => {
  const dark = document.documentElement.dataset.theme !== "dark";
  savedTheme = dark ? "dark" : "light";
  setTheme(dark);
  try { localStorage.setItem("billing-theme", savedTheme); } catch {}
});
get("deposit-match").addEventListener("change", () => { depositPage = 1; load(); });
get("activity-kind").addEventListener("change", () => { activityPage = 1; load(); });
function applyStatus(status) {
  get("search").value = "";
  get("order-status").value = status;
  get("receipt-filter").value = "";
  get("activation-filter").value = "";
  get("order-method").value = "";
  get("order-sort").value = "";
  orderPage = 1;
  syncOrderTabs();
}
for (const id of ["pending-link", "review-metric-link"]) {
  get(id).addEventListener("click", () => {
    receiptFilter = "";
    receiptPage = 1;
    document.querySelectorAll("[data-receipt-filter]").forEach((item) => item.setAttribute("aria-pressed", String(!item.dataset.receiptFilter)));
  });
}
get("paid-link").addEventListener("click", () => applyStatus("APPROVED"));
get("awaiting-link").addEventListener("click", () => applyStatus("AWAITING_RECEIPT"));
for (const kind of ["csv","xlsx"]) get(kind==="csv" ? "export-orders" : "export-xlsx").addEventListener("click", async (event) => {
  const trigger = event.currentTarget;
  trigger.disabled = true;
  setNotice();
  try {
    const response = await request("/api/exports/orders?kind="+kind+"&" + orderFilters(), { raw: true });
    const download = node("a");
    const url = URL.createObjectURL(await response.blob());
    download.href = url;
    download.download = "pasarguard-orders."+kind;
    document.body.append(download);
    download.click();
    download.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  } catch (error) {
    setNotice(error.message, true);
  } finally {
    trigger.disabled = false;
  }
});
get("unmatched-link").addEventListener("click", () => { get("deposit-match").value = "unmatched"; depositPage = 1; });

get("card-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  if (saving) return;
  saving = true;
  const submit = event.currentTarget.querySelector("button");
  submit.disabled = true;
  try {
    const payload = { number: get("card-number").value, holder: get("card-holder").value,
      bank: get("card-bank").value, same_account: get("same-account").checked };
    await request("/api/card", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(payload) });
    await load();
    setNotice("کارت مقصد سفارش‌های جدید ذخیره شد.");
  } catch (error) {
    setNotice(error.message, true);
  } finally {
    saving = false;
    submit.disabled = false;
  }
});

get("provision-key").addEventListener("input", resetGroupOptions);
get("load-groups").addEventListener("click", async () => {
  const button = get("load-groups");
  const api_key = get("provision-key").value;
  button.disabled = true;
  resetGroupOptions();
  setNotice();
  try {
    const result = await saveProvisionRequest("/api/provisioning/groups", { api_key });
    if (api_key !== get("provision-key").value || active !== "settings") return;
    if (!result.groups.length) { setNotice("کلید API به هیچ گروه سروری دسترسی ندارد.", true); return; }
    for (const group of result.groups) {
      const label = node("label", null, "check");
      const input = node("input");
      input.type = "checkbox";
      input.value = group.id;
      input.checked = chosenGroups.includes(group.id) || result.groups.length === 1;
      input.addEventListener("change", () => { get("save-provision").disabled = !selectedGroups().length; });
      label.append(input, document.createTextNode(group.name));
      get("provision-groups").append(label);
    }
    get("group-options").hidden = false;
    get("save-provision").disabled = !selectedGroups().length;
  } catch {
    setNotice("دریافت گروه‌ها ممکن نشد. کلید API و دسترسی مشاهدهٔ گروه‌ها را بررسی کنید.", true);
  } finally {
    button.disabled = false;
  }
});
get("provision-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  const submit = get("save-provision");
  if (submit.disabled) return;
  const group_ids = selectedGroups();
  if (!group_ids.length) return;
  submit.disabled = true;
  try {
    await saveProvisionRequest("/api/provisioning", { api_key: get("provision-key").value, group_ids });
    await load();
    setNotice("اتصال ثبت شد. سفارش‌های جدید پس از تأیید پرداخت فعال می‌شوند.");
  } catch (error) {
    setNotice(error.message, true);
    submit.disabled = false;
  }
});

get("new-plan").addEventListener("click", () => editPlan());
get("close-plan").addEventListener("click", () => get("plan-dialog").close());
get("plan-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  const form = event.currentTarget;
  const submit = form.querySelector("button[type=submit]");
  if (submit.disabled) return;
  const fields = new FormData(form);
  const id = fields.get("id").trim();
  fields.delete("id");
  const data = Object.fromEntries(fields);
  for (const name of ["price_toman", "old_price_toman", "duration_days", "data_limit_gb", "max_devices", "sort_order"]) {
    data[name] = data[name] === "" ? null : Number(data[name]);
  }
  for (const name of ["visible", "is_popular", "is_best_value"]) data[name] = fields.has(name);
  for (const name of ["features_fa", "features_en"]) data[name] = data[name].split("\n").map(line => line.trim()).filter(Boolean);
  submit.disabled = true;
  try {
    await request("/api/catalog/" + encodeURIComponent(id), {
      method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(data),
    });
    get("plan-dialog").close();
    await load();
    setNotice("پلن ذخیره شد.");
  } catch (error) {
    setNotice(error.message, true, get("plan-notice"));
  } finally {
    submit.disabled = false;
  }
});

navigate();

const sectionsDialog = get("sections-dialog");
const sectionQuery = get("section-query");
function filterSections() {
  const links = [...get("section-links").children];
  for (const link of links) link.hidden = !link.textContent.includes(sectionQuery.value.trim());
  get("no-section").hidden = links.some(link => !link.hidden);
}
function openSections() {
  sectionQuery.value = "";
  filterSections();
  get("section-links").querySelectorAll('a[href^="#"]').forEach((link) => {
    if (link.hash.slice(1) === active) link.setAttribute("aria-current", "page");
    else link.removeAttribute("aria-current");
  });
  sectionsDialog.showModal();
  sectionQuery.focus();
}
for (const source of document.querySelectorAll(".navigation a, .sidebar-footer > a")) {
  const link = source.cloneNode(true);
  link.removeAttribute("data-tab");
  link.removeAttribute("aria-current");
  link.addEventListener("click", () => sectionsDialog.close());
  get("section-links").append(link);
}
sectionQuery.addEventListener("input", filterSections);
get("open-sections").addEventListener("click", openSections);
document.addEventListener("keydown", event => {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k" && !document.querySelector("dialog[open]")) {
    event.preventDefault();
    openSections();
  }
});

get("clear-order-filters").addEventListener("click", () => {
  get("order-filters").reset();
  get("order-filters").requestSubmit();
});

get("activation-link").addEventListener("click", () => {
  applyStatus("APPROVED");
  get("activation-filter").value = "pending";
});


const depositDialog = get("deposit-dialog");
const matchForm = get("deposit-match-form");
const matchId = matchForm.elements.namedItem("order_id");
const matchNotice = get("deposit-match-notice");
const matchConfirm = get("confirm-deposit-match");
let selectedDeposit;
let matchBusy = false;

function openDepositMatch(deposit) {
  if (matchBusy) return;
  selectedDeposit = deposit;
  matchForm.reset();
  get("deposit-match-label").textContent = money(deposit.amount) + " · " + date(deposit.received);
  resetDepositPreview();
  depositDialog.showModal();
}

function resetDepositPreview() {
  get("deposit-order-detail").replaceChildren();
  matchConfirm.disabled = true;
  setNotice("", false, matchNotice);
}

matchId.addEventListener("input", resetDepositPreview);
get("deposit-order-preview").addEventListener("click", async () => {
  matchId.value = matchId.value.trim().toLowerCase();
  if (!matchId.reportValidity()) return;
  resetDepositPreview();
  const id = matchId.value;
  const deposit = selectedDeposit;
  try {
    const {order} = await request("/api/orders/" + encodeURIComponent(id));
    if (!depositDialog.open || selectedDeposit !== deposit || matchId.value !== id) return;
    get("deposit-order-detail").replaceChildren(detailList(order));
    if (order.payment_method === "CARD_TO_CARD" && ["AWAITING_RECEIPT", "PENDING_REVIEW", "EXPIRED"].includes(order.status)) {
      matchConfirm.disabled = false;
    } else {
      setNotice("این سفارش برای تطبیق دستی در دسترس نیست.", true, matchNotice);
    }
  } catch (error) {
    if (depositDialog.open && selectedDeposit === deposit) setNotice(error.message, true, matchNotice);
  }
});
matchForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (matchBusy || matchConfirm.disabled) return;
  matchBusy = true;
  matchId.readOnly = true;
  matchConfirm.disabled = true;
  const id = matchId.value;
  try {
    await request("/api/deposits/" + encodeURIComponent(selectedDeposit.id) + "/match", {
      method: "POST",
      headers: {"Content-Type": "application/json"},
      body: JSON.stringify({order_id: id, reason: matchForm.elements.namedItem("reason").value}),
    });
    depositDialog.close();
    await load();
    setNotice("واریز تطبیق داده شد و پرداخت تأیید شد.");
  } catch (error) {
    setNotice(error.message, true, matchNotice);
    matchConfirm.disabled = false;
  } finally {
    matchId.readOnly = false;
    matchBusy = false;
  }
});
