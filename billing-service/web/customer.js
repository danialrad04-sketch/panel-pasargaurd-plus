"use strict";

/* ==========================================================================
   دونینو پلاس — حساب کاربری
   ورود / ثبت‌نام / بازیابی رمز، نمای کلی، سفارش‌ها، کیف پول، باشگاه، پشتیبانی
   ========================================================================== */

const el = id => document.getElementById(id);
const money = n => Number(n || 0).toLocaleString("fa-IR") + " تومان";
const faNum = n => Number(n || 0).toLocaleString("fa-IR");
const digits = s => String(s ?? "").trim().replace(/[۰-۹٠-٩]/g, c => String(c.charCodeAt(0) & 15));
const fmtDate = ms => ms ? new Date(ms).toLocaleDateString("fa-IR", { year: "numeric", month: "short", day: "numeric" }) : "—";
const fmtDateTime = ms => ms ? new Date(ms).toLocaleString("fa-IR", { month: "short", day: "numeric", hour: "2-digit", minute: "2-digit" }) : "—";

const attempts = new Map();
const giftAttempts = new Map();

const errors = {
  INSUFFICIENT_WALLET: "موجودی کیف پول کافی نیست.",
  OFFER_CHANGED: "شرایط پلن تغییر کرده است. قیمت و مشخصات تازه را دوباره بررسی کن.",
  GATEWAY_UNAVAILABLE: "ارتباط با درگاه برقرار نشد. همان سفارش را دوباره باز کن.",
  GATEWAY_LINK_CLOSED: "مهلت این سفارش تمام شده یا پرداخت بسته شده است. وضعیت را به‌روز کن.",
  PRICE_CHANGED: "قیمت تغییر کرده است. صفحه را دوباره بارگیری کن.",
  REFUND_QUOTE_CHANGED: "مبلغ بازگشت تغییر کرده یا مهلت تأیید گذشته است. دوباره استعلام بگیر.",
  INVALID_VERIFICATION_CODE: "کد درست نیست یا زمان اعتبارش گذشته است.",
  INVALID_CUSTOMER_LOGIN: "جیمیل یا رمز درست نیست.",
  CUSTOMER_EMAIL_UNAVAILABLE: "سرویس ارسال کد ایمیل در دسترس نیست.",
  GMAIL_REQUIRED: "فقط نشانی جیمیل پذیرفته می‌شود؛ نمونه: name@gmail.com",
  SUBSCRIPTION_DISABLED: "تمدید اشتراک غیرفعال ممکن نیست.",
  DESTINATION_CARD_NOT_CONFIGURED: "کارت مقصد هنوز تنظیم نشده است.",
  ACCOUNT_EXISTS: "این جیمیل قبلاً حساب دارد؛ از تب «ورود» وارد شو یا رمز را بازیابی کن.",
  INVALID_CURRENT_PASSWORD: "رمز فعلی درست نیست.",
  PASSWORD_CHANGED: "رمز حساب هم‌زمان تغییر کرده است؛ دوباره وارد شو.",
  CLUB_PAUSED: "باشگاه مشتریان فعلاً غیرفعال است.",
  INVITE_INVALID: "کد دعوت معتبر نیست یا برای این حساب قابل استفاده نیست.",
  REDEMPTION_UNAVAILABLE: "امتیاز کافی نداری یا کد تخفیف فعالی داری.",
  GIFT_UNAVAILABLE: "ارسال هدیه ممکن نشد؛ ممکن است قبلاً هدیه داده باشی یا پلن تغییر کرده باشد.",
  DISCOUNT_UNAVAILABLE: "کد تخفیف برای این پلن معتبر نیست یا قبلاً استفاده شده است.",
  RENEWAL_NOT_APPLICABLE: "این پلن برای تمدید اشتراک فعلی قابل اعمال نیست.",
  RECENT_RENEWAL: "به‌تازگی تمدید ثبت شده است؛ کمی بعد دوباره تلاش کن.",
  CONSENT_CHANGED: "شرایط تمدید خودکار تغییر کرده است؛ دوباره تنظیمات را باز کن.",
  SALES_PAUSED: "فروش موقتاً متوقف شده است.",
  REFUND_IN_PROGRESS: "درخواست بازگشت وجه این اشتراک در حال پردازش است.",
  SUBSCRIPTION_NOT_READY: "اشتراک هنوز آماده لغو نیست.",
  SUBSCRIPTION_EXPIRED: "اشتراک منقضی شده و قابل لغو با بازگشت وجه نیست.",
  RENEWAL_IN_PROGRESS: "برای این اشتراک تمدید در جریان است؛ بعد از تکمیل آن دوباره تلاش کن.",
  RENEWAL_OWNER_MISMATCH: "مالکیت تمدیدهای این اشتراک یکسان نیست؛ برای بررسی تیکت بزن.",
  PANEL_UNAVAILABLE: "ارتباط با پنل اشتراک برقرار نشد؛ کمی بعد دوباره تلاش کن.",
  SUBSCRIPTION_UNAVAILABLE: "لینک اشتراک موقتاً در دسترس نیست؛ کمی بعد دوباره تلاش کن.",
  SUBSCRIPTION_PENDING: "اشتراک هنوز در حال فعال‌سازی است.",
  SUBSCRIPTION_CANCELLED: "این اشتراک لغو شده است.",
  ORDER_NOT_FOUND: "این سفارش پیدا نشد.",
  ORDER_CLOSED: "مهلت این سفارش بسته شده است.",
  PAYMENT_WINDOW_EXPIRED: "مهلت پرداخت این سفارش تمام شده است.",
  RECEIPT_DETAILS_REQUIRED: "شماره پیگیری یا تصویر رسید را وارد کن.",
  RECEIPT_CONFLICT: "رسید قبلی ثبت شده و با این اطلاعات متفاوت است؛ برای تغییر با پشتیبانی تماس بگیر.",
  RECEIPT_ALREADY_USED: "این تصویر رسید قبلاً برای سفارش دیگری استفاده شده است.",
  RECEIPT_TOO_LARGE: "حجم تصویر رسید نباید بیشتر از ۵۱۲ کیلوبایت باشد.",
  INVALID_RECEIPT_IMAGE: "تصویر رسید باید JPEG، PNG یا WEBP باشد.",
  RECEIPT_NOT_APPLICABLE: "برای این سفارش نیازی به ثبت رسید نیست.",
  ORDER_IDEMPOTENCY_CONFLICT: "این درخواست تکراری با اطلاعات متفاوت ثبت شده است.",
  SUPPORT_THREAD_NOT_FOUND: "این درخواست پشتیبانی پیدا نشد.",
  SUPPORT_ALREADY_OPEN: "این درخواست هنوز باز است.",
  NEW_SUBSCRIPTIONS_UNAVAILABLE: "خرید اشتراک جدید موقتاً در دسترس نیست.",
  RENEWAL_UNAVAILABLE: "ارتباط با پنل برای بررسی اشتراک برقرار نشد؛ کمی بعد دوباره تلاش کن.",
  TRANSFER_EXPIRED: "لینک انتقال سفارش منقضی شده است.",
};

const statusErrors = {
  400: "اطلاعات یا تصویر ارسالی را بررسی کن.",
  401: "اعتبار حساب یا لینک اشتراک را بررسی کن.",
  403: "درخواست از مبدأ نامعتبر رد شد؛ صفحه را دوباره باز کن.",
  404: "موردی با این مشخصات پیدا نشد.",
  409: "این درخواست برای وضعیت فعلی امکان‌پذیر نیست؛ وضعیت را به‌روز کن.",
  413: "حجم تصویر را کوچک‌تر کن.",
  422: "اطلاعات واردشده را بررسی کن.",
  429: "تعداد درخواست‌ها زیاد است یا کد تازه‌ای ارسال شده؛ کمی بعد دوباره تلاش کن.",
  500: "خطای موقت سرور؛ کمی بعد دوباره تلاش کن.",
  502: "ارتباط با سرویس‌های بالادستی برقرار نشد؛ کمی بعد دوباره تلاش کن.",
  503: "سرویس موقتاً در دسترس نیست؛ کمی بعد دوباره تلاش کن.",
};

const state = {
  account: null,
  wallet: { balance_toman: 0, refunds: [], entries: [] },
  orders: [],
  catalog: null,
  plans: [],
  planById: new Map(),
  checkoutAvailable: false,
  discount: null,
  club: null,
  giftOptions: null,
  supportThreads: [],
  supportLoaded: false,
  activeThreadId: null,
  activeThread: null,
  view: "overview",
  orderFilter: "all",
  orderQuery: "",
  config: { email_verification: false, direct_signup: true },
  authMode: "login",
  authStage: "initial",
  authHint: "",
};

let queue = Promise.resolve();

/* ------------------------------------------------------------------ Helpers */

function notice(text, kind = "info") {
  const node = el("notice");
  node.textContent = text || "";
  node.hidden = !text;
  if (text) node.dataset.kind = kind;
  else delete node.dataset.kind;
}

function errorText(error) {
  if (error instanceof TypeError || error instanceof DOMException) {
    return "ارتباط برقرار نشد. اتصال اینترنت را بررسی کن و دوباره تلاش کن.";
  }
  return (error && error.message) || "انجام درخواست ممکن نشد. دوباره تلاش کن.";
}

function run(action) {
  const main = document.querySelector("main");
  const task = queue.then(async () => {
    notice("در حال انجام درخواست…", "info");
    if (main) main.inert = true;
    try {
      const result = await action();
      if (result && typeof result === "object") notice(result.text || "", result.kind || "success");
      else notice(result || "", "success");
      return result;
    } catch (error) {
      notice(errorText(error), "error");
      return undefined;
    } finally {
      if (main) main.inert = false;
    }
  });
  queue = task.catch(() => {});
  return task;
}

function add(parent, tag, text = "", className = "") {
  const node = document.createElement(tag);
  if (text !== "" && text !== null && text !== undefined) node.textContent = String(text);
  if (className) node.className = className;
  parent.append(node);
  return node;
}

function addIcon(parent, paths, className = "") {
  const ns = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(ns, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("fill", "none");
  svg.setAttribute("stroke", "currentColor");
  svg.setAttribute("stroke-width", "1.8");
  svg.setAttribute("stroke-linecap", "round");
  svg.setAttribute("stroke-linejoin", "round");
  svg.setAttribute("aria-hidden", "true");
  if (className) svg.setAttribute("class", className);
  for (const d of paths) {
    const path = document.createElementNS(ns, "path");
    path.setAttribute("d", d);
    svg.append(path);
  }
  parent.append(svg);
  return svg;
}

const copyText = async (text, message) => {
  try {
    await navigator.clipboard.writeText(text);
    return message;
  } catch {
    throw new Error("کپی خودکار ممکن نشد؛ متن را دستی انتخاب و کپی کن.");
  }
};

function confirmPayment(title, detail, amount, action, danger = false) {
  const dialog = el("decision");
  el("question").textContent = title;
  el("explanation").textContent = detail;
  el("decision-price").textContent = money(amount);
  el("proceed").textContent = action;
  el("proceed").classList.toggle("danger", danger);
  return new Promise(resolve => {
    if (dialog.open) dialog.close("no");
    dialog.returnValue = "";
    dialog.onclose = () => resolve(dialog.returnValue === "yes");
    el("dismiss").onclick = () => dialog.close("no");
    el("proceed").onclick = () => dialog.close("yes");
    dialog.showModal();
  });
}

async function api(path, body, headers = {}, options = {}) {
  const isForm = typeof FormData !== "undefined" && body instanceof FormData;
  const hasBody = body !== undefined;
  const json = hasBody && !isForm;
  const method = options.method || (hasBody ? "POST" : "GET");
  const requestHeaders = { "X-Require-Customer": "1", ...headers };
  if (json) requestHeaders["Content-Type"] = "application/json";
  const response = await fetch("/v1/" + path, {
    method,
    headers: requestHeaders,
    body: json ? JSON.stringify(body) : (hasBody ? body : undefined),
    credentials: "same-origin",
    cache: "no-store",
    redirect: "error",
    signal: AbortSignal.timeout(30000),
  });
  if (!response.ok) {
    const data = await response.json().catch(() => ({}));
    const detail = typeof data.detail === "string" ? data.detail : "";
    if (response.status === 401 && !headers["X-Subscription-Token"] && !options.noReload &&
        !el("account").hidden && detail !== "INVALID_CURRENT_PASSWORD") {
      location.reload();
    }
    const error = new Error(errors[detail] || statusErrors[response.status] || "انجام درخواست ممکن نشد. دوباره تلاش کن.");
    error.status = response.status;
    error.detail = detail;
    throw error;
  }
  if (response.status !== 204 && response.status !== 202) return response.json();
  return undefined;
}

/* ------------------------------------------------------------------ Auth */

function setField(labelId, inputId, visible, required) {
  const label = el(labelId);
  const input = el(inputId);
  label.hidden = !visible;
  input.disabled = !visible;
  input.required = !!(visible && required);
  if (!visible) input.value = "";
}

function setAuthMode(mode, { clearAll = false } = {}) {
  state.authMode = ["login", "signup", "reset"].includes(mode) ? mode : "login";
  state.authStage = "initial";
  state.authHint = "";
  if (clearAll) {
    el("login").reset();
    el("email").readOnly = false;
  }
  el("code").value = "";
  el("password").value = "";
  el("password-confirm").value = "";
  for (const tab of document.querySelectorAll(".ac-auth-tab")) {
    tab.setAttribute("aria-selected", tab.dataset.auth === state.authMode ? "true" : "false");
  }
  updateAuthUI();
  notice("");
}

function updateAuthUI() {
  const mode = state.authMode;
  const stage = state.authStage;
  const signup = mode === "signup";
  const reset = mode === "reset";
  const login = mode === "login";
  const codeStage = stage === "code";

  setField("email-field", "email", true, true);
  el("email").readOnly = codeStage;
  setField("code-label", "code", codeStage, true);

  const showPassword = login || signup || (reset && codeStage);
  const showConfirm = signup || (reset && codeStage);
  setField("password-field", "password", showPassword, true);
  setField("confirm-label", "password-confirm", showConfirm, true);

  el("password-label").textContent = login ? "رمز عبور" :
    reset ? (codeStage ? "رمز جدید (حداقل ۱۲ نویسه)" : "رمز جدید") : "رمز عبور (حداقل ۱۲ نویسه)";
  el("password").minLength = login ? 1 : 12;
  el("password").autocomplete = login ? "current-password" : "new-password";
  el("password").placeholder = login ? "••••••••" : "حداقل ۱۲ نویسه";
  el("password-confirm").minLength = 12;

  const hint = el("auth-hint");
  hint.textContent = state.authHint || "";
  hint.hidden = !state.authHint;

  let title = "ورود به حساب";
  let lead = "با جیمیل و رمز عبور وارد شو؛ همهٔ سفارش‌ها و کیف پولت همین‌جاست.";
  let submitLabel = "ورود به حساب";
  let showSend = false;
  let showBack = false;

  if (signup) {
    title = codeStage ? "تأیید ایمیل" : "ساخت حساب تازه";
    lead = codeStage
      ? "کد ۶ رقمی ارسال‌شده به جیمیلت را وارد کن تا حساب ساخته شود."
      : state.config.email_verification
        ? "جیمیلت را وارد کن؛ کد تأیید برایت ارسال می‌شود و رمز حداقل ۱۲ نویسه‌ای انتخاب کن."
        : "جیمیل و رمز حداقل ۱۲ نویسه‌ای انتخاب کن؛ حساب همین‌جا ساخته می‌شود و وارد می‌شوی.";
    submitLabel = codeStage ? "تأیید کد و ساخت حساب" : "ساخت حساب";
    showSend = codeStage;
    showBack = codeStage;
  } else if (reset) {
    title = codeStage ? "تعیین رمز جدید" : "بازیابی رمز عبور";
    lead = codeStage
      ? "کد ۶ رقمی را وارد کن و رمز جدید حداقل ۱۲ نویسه‌ای انتخاب کن."
      : "جیمیل حسابت را بنویس تا کد بازیابی رمز برایت ارسال شود.";
    submitLabel = codeStage ? "تغییر رمز و ورود" : "ارسال کد بازیابی";
    showSend = codeStage;
    showBack = true;
  }

  el("signin-title").textContent = title;
  el("auth-lead").textContent = lead;
  el("submit-login").textContent = submitLabel;
  el("send").hidden = !showSend;
  el("send").textContent = "ارسال دوباره کد";
  el("back").hidden = !showBack;
  el("back").textContent = reset && !codeStage ? "بازگشت به ورود" : "بازگشت";
}

function requireEmail() {
  const email = el("email").value.trim();
  if (!email) throw new Error("نشانی جیمیل را وارد کن.");
  return email;
}

function requireCode() {
  const code = digits(el("code").value);
  if (!/^[0-9]{6}$/.test(code)) throw new Error("کد شش‌رقمی را کامل وارد کن.");
  return code;
}

function requireNewPassword() {
  const password = el("password").value;
  if (password.length < 12) throw new Error("رمز عبور باید حداقل ۱۲ نویسه باشد.");
  if (el("password-confirm").value !== password) throw new Error("تکرار رمز با رمز واردشده یکسان نیست.");
  return password;
}

async function registerDirect(email, password, fallback = false) {
  try {
    await api("customer/register", { email, password });
  } catch (error) {
    if (error.detail === "ACCOUNT_EXISTS") {
      state.authHint = "این جیمیل قبلاً حساب دارد؛ از تب «ورود» وارد شو یا رمز را بازیابی کن.";
      updateAuthUI();
    }
    throw error;
  }
  el("login").reset();
  setAuthMode("login", { clearAll: true });
  const message = await load();
  if (message) return message;
  return fallback
    ? "سرویس ایمیل در دسترس نبود؛ ثبت‌نام مستقیم انجام شد و وارد شدی."
    : "حساب ساخته شد و وارد شدی. خوش آمدی!";
}

for (const tab of document.querySelectorAll(".ac-auth-tab")) {
  tab.addEventListener("click", () => setAuthMode(tab.dataset.auth));
}

el("send").onclick = () => {
  run(async () => {
    const email = requireEmail();
    await api("customer/code", { email });
    state.authHint = "کد تازه به جیمیلت ارسال شد. اگر پیدا نشد، پوشهٔ اسپم را هم ببین.";
    updateAuthUI();
    return "کد تازه ارسال شد.";
  });
};

el("back").onclick = () => {
  if (state.authMode === "reset" && state.authStage === "initial") {
    setAuthMode("login");
    return;
  }
  state.authStage = "initial";
  state.authHint = "";
  el("code").value = "";
  updateAuthUI();
  notice("");
};

el("login").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    const mode = state.authMode;
    if (mode === "login") {
      const email = requireEmail();
      const password = el("password").value;
      if (!password) throw new Error("رمز عبور را وارد کن.");
      await api("customer/login", { email, password });
      el("login").reset();
      setAuthMode("login", { clearAll: true });
      const message = await load();
      return message || "خوش آمدی!";
    }
    if (mode === "signup") {
      const email = requireEmail();
      const password = requireNewPassword();
      if (state.authStage === "code") {
        const code = requireCode();
        await api("customer/verify", { email, password, code });
        el("login").reset();
        setAuthMode("login", { clearAll: true });
        const message = await load();
        return message || "ایمیل تأیید شد و حساب ساخته شد. خوش آمدی!";
      }
      if (!state.config.email_verification) return await registerDirect(email, password);
      try {
        await api("customer/code", { email });
      } catch (error) {
        if (error.detail === "CUSTOMER_EMAIL_UNAVAILABLE") {
          state.config.email_verification = false;
          return await registerDirect(email, password, true);
        }
        throw error;
      }
      state.authStage = "code";
      state.authHint = "کد ۶ رقمی به جیمیلت ارسال شد. آن را وارد کن تا حساب ساخته شود.";
      updateAuthUI();
      return "کد تأیید به جیمیلت ارسال شد.";
    }
    if (mode === "reset") {
      const email = requireEmail();
      if (state.authStage === "initial") {
        try {
          await api("customer/code", { email });
        } catch (error) {
          if (error.detail === "CUSTOMER_EMAIL_UNAVAILABLE") {
            state.authHint = "سرویس ارسال کد ایمیل در دسترس نیست؛ فعلاً بازیابی رمز ممکن نیست.";
            updateAuthUI();
          }
          throw error;
        }
        state.authStage = "code";
        state.authHint = "کد بازیابی به جیمیلت ارسال شد. کد تا ۱۰ دقیقه معتبر است.";
        updateAuthUI();
        return "کد بازیابی ارسال شد.";
      }
      const password = requireNewPassword();
      const code = requireCode();
      await api("customer/verify", { email, password, code });
      el("login").reset();
      setAuthMode("login", { clearAll: true });
      const message = await load();
      return message || "رمز عبور تغییر کرد و وارد شدی.";
    }
  });
};

/* ------------------------------------------------------------------ Account load & navigation */

const VIEWS = ["overview", "orders", "wallet", "club", "support", "settings"];

function viewFromHash() {
  const view = location.hash.replace(/^#/, "");
  return VIEWS.includes(view) ? view : "overview";
}

function showSignin() {
  el("account").hidden = true;
  el("signin").hidden = false;
  setAuthMode("login", { clearAll: true });
}

async function refresh() {
  const [wallet, history] = await Promise.all([
    api("customer/wallet"),
    api("billing/orders?limit=100"),
  ]);
  state.wallet = {
    balance_toman: wallet.balance_toman ?? 0,
    refunds: Array.isArray(wallet.refunds) ? wallet.refunds : [],
    entries: Array.isArray(wallet.entries) ? wallet.entries : [],
  };
  state.orders = Array.isArray(history.orders) ? history.orders : [];
  renderWallet();
  renderStats();
  renderOrders();
  populateTicketOrders();
}

async function refreshClubState() {
  const club = await api("customer/club");
  state.club = club;
  if (club.gifts) {
    try {
      state.giftOptions = await api("customer/gifts");
    } catch {
      state.giftOptions = null;
    }
  } else {
    state.giftOptions = null;
  }
  renderClub();
  renderStats();
  renderSettings();
  return club;
}

async function loadSupportList() {
  const threads = await api("customer/support");
  state.supportThreads = Array.isArray(threads) ? threads : [];
  state.supportLoaded = true;
  renderSupportList();
  populateTicketOrders();
}

function applyClub(club) {
  state.club = club;
  renderClub();
  renderStats();
  renderSettings();
}

function populatePlans(catalog) {
  const plans = Array.isArray(catalog.plans) ? catalog.plans : [];
  state.plans = plans;
  state.planById = new Map(plans.map(plan => [plan.id, plan]));
  state.checkoutAvailable = WebGateway.methods(el("method"), catalog, true);
  el("purchase").hidden = !state.checkoutAvailable;
  el("web-checkout-help").hidden = state.checkoutAvailable;
  el("plan").replaceChildren(...plans.map(plan => {
    const option = new Option(plan.title_fa, plan.id);
    option.dataset.price = plan.price_toman;
    option.dataset.revision = plan.offer_revision;
    return option;
  }));
  const requested = new URLSearchParams(location.search).get("plan");
  if (requested) el("plan").value = requested;
  renderPurchase();
}

function renderPurchase() {
  const kind = el("kind").value;
  const renewKind = kind === "renew";
  el("discount-field").hidden = !renewKind;
  if (!renewKind) {
    state.discount = null;
    el("discount-code").value = "";
  }
  const plan = el("plan").selectedOptions[0];
  const info = plan ? state.planById.get(plan.value) : null;
  let price = plan ? Number(plan.dataset.price) : 0;
  const discountActive = !!(plan && state.discount && state.discount.planId === plan.value &&
    state.discount.kind === kind);
  if (discountActive) price = Math.max(0, price - Number(state.discount.amount || 0));
  el("price").textContent = plan ? money(price) : "—";

  const meta = el("plan-meta");
  if (info) {
    const parts = [];
    if (info.duration_days != null) parts.push(faNum(info.duration_days) + " روز");
    if (info.data_limit_gb != null) {
      parts.push(Number(info.data_limit_gb) > 0 ? faNum(info.data_limit_gb) + " گیگابایت" : "حجم نامحدود");
    }
    if (info.max_devices != null) parts.push(faNum(info.max_devices) + " دستگاه");
    meta.textContent = parts.join(" · ");
    meta.hidden = !parts.length;
  } else {
    meta.textContent = "";
    meta.hidden = true;
  }

  const discountMeta = el("discount-meta");
  if (discountActive) {
    discountMeta.textContent = "کد " + state.discount.code + " · " + faNum(state.discount.percent) +
      "٪ تخفیف · " + money(state.discount.amount) + " کاهش";
    discountMeta.hidden = false;
  } else {
    discountMeta.textContent = "";
    discountMeta.hidden = true;
  }

  const method = el("method").value;
  el("buy").disabled = !plan || !method || !state.plans.length || !state.checkoutAvailable;
  el("buy").textContent = method === "ONLINE_GATEWAY" ? "ثبت سفارش و دریافت لینک پرداخت" :
    method === "WALLET" ? "بررسی و پرداخت" : "ثبت سفارش و دریافت شماره کارت";
}

function showView(view) {
  if (!VIEWS.includes(view)) view = "overview";
  const changed = state.view !== view;
  state.view = view;
  for (const panel of document.querySelectorAll("[data-view-panel]")) {
    panel.hidden = panel.dataset.viewPanel !== view;
  }
  for (const item of document.querySelectorAll(".ac-nav-item")) {
    const active = item.dataset.view === view;
    item.classList.toggle("active", active);
    if (active) item.setAttribute("aria-current", "page");
    else item.removeAttribute("aria-current");
  }
  if (state.account) {
    if (view === "overview" || view === "orders") renderOrders();
    if (view === "support") syncSupportVisibility();
    if (changed) window.scrollTo(0, 0);
  }
}

async function load() {
  const account = await api("customer/me");
  const [wallet, history, catalog] = await Promise.all([
    api("customer/wallet"),
    api("billing/orders?limit=100"),
    api("billing/plans"),
  ]);
  state.account = account;
  state.wallet = {
    balance_toman: wallet.balance_toman ?? 0,
    refunds: Array.isArray(wallet.refunds) ? wallet.refunds : [],
    entries: Array.isArray(wallet.entries) ? wallet.entries : [],
  };
  state.orders = Array.isArray(history.orders) ? history.orders : [];
  state.catalog = catalog;
  state.planById = new Map();

  el("identity").textContent = account.email;
  el("identity-avatar").textContent = (account.email.trim()[0] || "د").toUpperCase();
  el("greeting-name").textContent = account.email.split("@")[0] || "دوست خوب";
  el("settings-email").textContent = account.email;

  state.view = viewFromHash();
  populatePlans(catalog);
  renderWallet();
  renderStats();
  renderOrders();
  renderSettings();

  el("signin").hidden = true;
  el("account").hidden = false;
  showView(state.view);
  window.scrollTo(0, 0);

  el("support-new").hidden = true;
  el("support-new-toggle").hidden = false;
  if (state.activeThreadId) {
    el("support-list-wrap").hidden = true;
    el("support-thread").hidden = false;
  } else {
    el("support-list-wrap").hidden = false;
    el("support-thread").hidden = true;
  }

  await Promise.allSettled([refreshClubState(), loadSupportList()]);

  const requested = new URLSearchParams(location.search).get("plan");
  if (!state.plans.length) return "فعلاً پلنی برای فروش وجود ندارد.";
  if (requested && el("plan").value !== requested) {
    return "بستهٔ انتخابی دیگر عرضه نمی‌شود. بستهٔ دیگری انتخاب کنید.";
  }
  return "";
}

async function boot() {
  const configPromise = api("customer/config")
    .then(config => {
      state.config = {
        email_verification: !!config.email_verification,
        direct_signup: config.direct_signup !== false,
      };
    })
    .catch(() => {});
  try {
    const message = await load();
    await configPromise;
    if (!el("signin").hidden && state.authMode === "signup") updateAuthUI();
    return message || "";
  } catch (error) {
    await configPromise;
    showSignin();
    if (error.status !== 401) throw error;
    return "";
  }
}

/* ------------------------------------------------------------------ Stats, wallet, orders */

function renderStats() {
  const refunded = new Set((state.wallet.refunds || []).map(item => item.order_id));
  const active = state.orders.filter(order => order.status === "APPROVED" &&
    order.activation_status === "READY" && order.new_subscription &&
    !order.gateway_sandbox && !refunded.has(order.id)).length;
  el("stat-active").textContent = faNum(active);
  el("stat-orders").textContent = faNum(state.orders.length);
  el("stat-points").textContent = state.club ? faNum(state.club.points) : "—";
  const badge = el("nav-order-count");
  badge.hidden = state.orders.length === 0;
  badge.textContent = faNum(state.orders.length);
}

function ledgerSource(source) {
  return { manual: "شارژ دستی", refund: "بازگشت وجه", order: "پرداخت سفارش" }[source] || "کیف پول";
}

function renderWallet() {
  const wallet = state.wallet || { balance_toman: 0, refunds: [], entries: [] };
  const balanceText = money(wallet.balance_toman);
  el("balance").textContent = balanceText;
  el("side-balance").textContent = balanceText;
  el("wallet-balance").textContent = balanceText;

  const entries = Array.isArray(wallet.entries) ? wallet.entries : [];
  const ledger = el("ledger");
  ledger.replaceChildren();
  el("ledger-empty").hidden = entries.length > 0;
  for (const entry of entries) {
    const debit = entry.kind === "debit";
    const row = add(ledger, "li", "", "ac-ledger-row" + (debit ? " debit" : ""));
    add(row, "span", debit ? "−" : "+", "ac-ledger-icon");
    const main = add(row, "div", "", "ac-ledger-main");
    add(main, "strong", entry.title || (debit ? "پرداخت از کیف پول" : "واریز به کیف پول"));
    const note = ledgerSource(entry.source) + (entry.created ? " · " + fmtDate(entry.created) : "");
    add(main, "small", note);
    add(row, "span", (debit ? "−" : "+") + money(entry.amount), "ac-ledger-amount");
  }

  const refunds = Array.isArray(wallet.refunds) ? wallet.refunds : [];
  const refundsList = el("refunds");
  refundsList.replaceChildren();
  el("refunds-empty").hidden = refunds.length > 0;
  const orderById = new Map(state.orders.map(order => [order.id, order]));
  for (const refund of refunds) {
    const li = add(refundsList, "li", "", "ac-refund-row");
    const main = add(li, "div", "", "ac-refund-main");
    const order = orderById.get(refund.order_id);
    add(main, "strong", order?.plan_title_fa || "سفارش " + String(refund.order_id || "").slice(0, 8));
    add(main, "small", "شناسه: " + String(refund.order_id || "").slice(0, 8) + " · " + fmtDate(refund.requested));
    add(li, "span", refund.finished ? "تسویه‌شده" : "در حال پردازش", "ac-pill " + (refund.finished ? "ok" : ""));
    add(li, "strong", refund.finished ? (refund.amount == null ? "—" : money(refund.amount)) : "در حال محاسبه", "ac-refund-amount");
  }
}

function orderPaymentLabel(order) {
  if (order.payment_method === "ONLINE_GATEWAY") {
    return order.gateway_sandbox ? "تتراپی آزمایشی" : "درگاه تتراپی";
  }
  return order.payment_method === "WALLET" ? "کیف پول" : "کارت‌به‌کارت";
}

function orderStatusLabel(order, refund) {
  if (refund) return refund.finished ? "لغو شد" : "در حال لغو";
  const gateway = order.payment_method === "ONLINE_GATEWAY";
  const sandbox = gateway && order.gateway_sandbox;
  const labels = {
    AWAITING_RECEIPT: gateway ? "در انتظار پرداخت تتراپی" : "در انتظار واریز",
    PENDING_REVIEW: gateway ? "در انتظار تأیید تتراپی" : "در حال بررسی رسید",
    APPROVED: order.activation_status === "READY" ? "فعال شد" : "پرداخت تأیید شد، در انتظار فعال‌سازی",
    EXPIRED: "پایان مهلت",
    REJECTED: "رد شد",
    CLOSED: "بسته‌شده",
  };
  if (sandbox) labels.APPROVED = "پرداخت آزمایشی تأیید شد";
  if (order.verification_state === "REVIEW") labels[order.status] = "نیازمند بررسی";
  return labels[order.status] || "در حال بررسی";
}

function renderOrderCard(parent, order, refund, withId) {
  const row = add(parent, "article", "", "ac-order");
  if (withId) row.id = "order-" + order.id;
  const id = encodeURIComponent(order.id);
  const path = "billing/orders/" + id;
  const cancel = "customer/orders/" + id + "/cancel";
  const gateway = order.payment_method === "ONLINE_GATEWAY";
  const sandbox = gateway && order.gateway_sandbox;
  const ready = order.activation_status === "READY";

  const head = add(row, "div", "", "ac-order-head");
  const titleWrap = add(head, "div", "", "ac-order-title");
  const icon = add(titleWrap, "span", "", "ac-order-icon");
  addIcon(icon, ["M6 2h12v20l-3-2-3 2-3-2-3 2Z", "M9 7h6M9 11h6M9 15h3"]);
  const titleText = add(titleWrap, "div", "");
  add(titleText, "h3", order.plan_title_fa || "سفارش اشتراک");
  const idText = add(titleText, "span", order.id, "ac-order-id");
  idText.dir = "ltr";

  let pillClass = "";
  if (refund || ["EXPIRED", "REJECTED", "CLOSED"].includes(order.status)) pillClass = "closed";
  else if (order.verification_state === "REVIEW") pillClass = "danger";
  else if (order.status === "APPROVED" && ready && !sandbox) pillClass = "ok";
  else if (order.status === "PENDING_REVIEW") pillClass = "info";
  add(head, "span", orderStatusLabel(order, refund), "ac-pill" + (pillClass ? " " + pillClass : ""));

  const meta = add(row, "div", "", "ac-order-meta");
  const metaItem = (label, value, ltr = false) => {
    const cell = add(meta, "div", "");
    add(cell, "span", label);
    const strong = add(cell, "strong", value);
    if (ltr) strong.dir = "ltr";
  };
  metaItem("مبلغ سفارش", money(order.final_price_toman));
  metaItem("روش پرداخت", orderPaymentLabel(order));
  metaItem("تاریخ ثبت", fmtDate(order.created_at_ms));

  if (refund) {
    add(row, "p", refund.finished
      ? "مبلغ " + money(refund.amount) + " به کیف پول برگشت."
      : "درخواست بازگشت وجه ثبت شده و در حال پردازش است.", "ac-order-note");
    return;
  }

  const verification = {
    BANK_WAIT: "با دریافت پیام بانکی منطبق، پرداخت خودکار تأیید می‌شود.",
    BANK_CONFIRMED: "واریز بانکی به‌صورت خودکار تطبیق داده شد.",
    GATEWAY_CONFIRMED: "تتراپی پرداخت را تأیید کرد.",
    ADMIN_CONFIRMED: "پرداخت توسط پشتیبانی تأیید شد.",
  }[order.verification_state];
  if (verification) add(row, "p", verification, "ac-order-note");

  if (order.status === "APPROVED" && !ready && !sandbox) {
    add(row, "p", "پرداخت تأیید شده و اشتراک در صف فعال‌سازی است؛ لینک اتصال پس از فعال شدن در همین کارت نمایش داده می‌شود.", "ac-order-note");
  }
  if (order.status === "AWAITING_RECEIPT" && order.payment_method !== "ONLINE_GATEWAY") {
    add(row, "p", "مهلت پرداخت: " + fmtDateTime(order.expires_at_ms), "ac-order-note");
  }
  if (order.tracking_number) {
    add(row, "p", "شماره پیگیری ثبت‌شده: " + order.tracking_number, "ac-order-note");
  }

  if (gateway) {
    const box = add(row, "div", "", "payment-gateway");
    WebGateway.controls(box, order, run, postGateway, refresh);
  }
  if (sandbox && order.status === "APPROVED") {
    add(row, "p", "این تراکنش در محیط آزمایشی ثبت شده و اشتراک را فعال نمی‌کند.", "ac-order-note");
  }

  if (order.status === "AWAITING_RECEIPT" && (order.payment_method ?? "CARD_TO_CARD") === "CARD_TO_CARD" &&
      order.destination_card && order.destination_card.card_number) {
    const card = order.destination_card;
    add(row, "p", "مبلغ دقیق بالا را تا " + fmtDateTime(order.expires_at_ms) + " واریز کنید.", "ac-order-note");
    const box = add(row, "div", "", "card");
    const number = add(box, "strong", String(card.card_number).replace(/(.{4})(?=.)/g, "$1 "));
    number.dir = "ltr";
    add(box, "span", card.holder_name_fa + " · " + card.bank_name_fa);
    const copyCard = add(box, "button", "کپی شماره کارت");
    copyCard.type = "button";
    copyCard.onclick = () => run(() => copyText(String(card.card_number), "شماره کارت کپی شد."));

    const form = el("receipt").content.firstElementChild.cloneNode(true);
    const details = add(row, "details");
    add(details, "summary", "ثبت رسید و شماره پیگیری");
    details.append(form);
    form.onsubmit = event => {
      event.preventDefault();
      run(async () => {
        const tracking = digits(form.elements[0].value);
        const file = form.elements[1].files[0];
        if (!tracking && !file) return "شماره پیگیری یا تصویر رسید را وارد کن.";
        if (tracking && !/^[0-9]{4,64}$/.test(tracking)) throw new Error("شماره پیگیری باید ۴ تا ۶۴ رقم باشد.");
        if (file && file.size > 512 * 1024) throw new Error("حجم تصویر رسید نباید بیشتر از ۵۱۲ کیلوبایت باشد.");
        const body = new FormData();
        if (tracking) body.append("tracking_number", tracking);
        if (file) body.append("receipt_image", file, "receipt");
        await api(path + "/receipt", body);
        await refresh();
        return "رسید ثبت شد و برای بررسی ارسال شد.";
      });
    };
  }

  if (!sandbox && ready && order.new_subscription && order.status === "APPROVED") {
    const actions = add(row, "div", "", "ac-order-actions");

    const linkButton = add(actions, "button", "دریافت لینک", "secondary");
    linkButton.type = "button";
    linkButton.onclick = () => run(async () => {
      const { subscription_url: subscriptionUrl } = await api(path + "/subscription");
      let box = row.querySelector(".ac-sub-link");
      if (!box) {
        box = add(row, "div", "", "ac-sub-link");
        const input = add(box, "input");
        input.readOnly = true;
        input.dir = "ltr";
        input.setAttribute("aria-label", "لینک خصوصی اشتراک");
        const copy = add(box, "button", "کپی لینک", "secondary");
        copy.type = "button";
        copy.onclick = () => run(() => copyText(input.value, "لینک اشتراک کپی شد."));
      }
      const input = box.querySelector("input");
      input.value = subscriptionUrl;
      return "لینک خصوصی است. آن را در برنامه اتصال وارد کن.";
    });

    const cancelButton = add(actions, "button", "برآورد مبلغ لغو", "secondary cancel");
    cancelButton.type = "button";
    cancelButton.onclick = () => run(async () => {
      const { amount, quote } = await api(cancel + "-preview");
      const confirmed = await confirmPayment(
        "لغو اشتراک",
        order.plan_title_fa + " غیرفعال می‌شود. مبلغ زیر به کیف پول شما برمی‌گردد.",
        amount,
        "تأیید لغو",
        true,
      );
      if (!confirmed) return "";
      await api(cancel, { quote });
      await refresh();
      return "درخواست لغو ثبت شد و مبلغ به کیف پول برمی‌گردد.";
    });

    const autopayButton = add(actions, "button", "تمدید خودکار", "secondary");
    autopayButton.type = "button";
    autopayButton.onclick = () => run(async () => {
      const options = await api("customer/renewals/" + id);
      renderRenewalPanel(row, order, options);
      return "تنظیمات تمدید خودکار را انتخاب و ذخیره کن.";
    });
  }
}

function renderRenewalPanel(row, order, options) {
  const old = row.querySelector(".ac-autopay-panel");
  if (old) old.remove();
  const panel = add(row, "div", "", "ac-autopay-panel");
  add(panel, "strong", "تمدید خودکار این اشتراک");
  add(panel, "p", options.wallet
    ? "می‌توانی قبل از پایان اشتراک یادآوری بگیری یا تمدید را خودکار از کیف پول پرداخت کنی."
    : "در حال حاضر پرداخت خودکار از کیف پول فعال نیست؛ می‌توانی فقط یادآوری بگیری.", "ac-mini-note");
  const form = add(panel, "div", "", "ac-autopay-form");
  const label = add(form, "label", "حالت تمدید خودکار");
  const select = add(label, "select");
  select.append(new Option("خاموش", "off"));
  select.append(new Option("یادآوری قبل از پایان", "reminder"));
  const walletOption = new Option(options.wallet
    ? "پرداخت خودکار از کیف پول · " + money(options.price)
    : "پرداخت خودکار از کیف پول (غیرفعال)", "wallet");
  walletOption.disabled = !options.wallet;
  select.append(walletOption);
  select.value = options.mode || "off";
  if (select.value !== (options.mode || "off")) select.value = "off";
  add(panel, "p", "مبلغ پلن تمدید: " + money(options.price) + " · " + (options.title || order.plan_title_fa || "پلن فعلی"), "ac-mini-note");

  const actions = add(panel, "div", "", "ac-order-actions");
  const save = add(actions, "button", "ذخیره تنظیمات", "primary");
  save.type = "button";
  save.onclick = () => run(async () => {
    const updated = await api("customer/renewals/" + encodeURIComponent(order.id), {
      mode: select.value,
      price: String(options.price || 0),
      revision: options.revision || "",
    });
    select.value = updated.mode || "off";
    if (updated.mode === "off") return "تمدید خودکار خاموش شد.";
    if (updated.mode === "reminder") return "یادآوری تمدید فعال شد.";
    return "پرداخت خودکار از کیف پول فعال شد.";
  });
  const close = add(actions, "button", "بستن", "secondary");
  close.type = "button";
  close.onclick = () => panel.remove();
}

function orderMatches(order) {
  const filter = state.orderFilter;
  if (filter !== "all") {
    const refunded = (state.wallet.refunds || []).some(item => item.order_id === order.id);
    if (filter === "CLOSED") {
      if (!(refunded || ["EXPIRED", "REJECTED", "CLOSED"].includes(order.status))) return false;
    } else if (filter === "APPROVED") {
      if (order.status !== "APPROVED" || refunded) return false;
    } else if (order.status !== filter) {
      return false;
    }
  }
  const query = state.orderQuery.trim().toLowerCase();
  if (query) {
    const haystack = [order.id, order.plan_title_fa, order.plan_title_en, order.plan_id]
      .filter(Boolean).join(" ").toLowerCase();
    if (!haystack.includes(query)) return false;
  }
  return true;
}

function renderOrders() {
  const refunds = new Map((state.wallet.refunds || []).map(item => [item.order_id, item]));
  const view = state.view || "overview";
  if (view === "overview") {
    el("orders-all").replaceChildren();
    const container = el("orders");
    container.replaceChildren();
    el("empty").hidden = state.orders.length > 0;
    for (const order of state.orders.slice(0, 5)) {
      renderOrderCard(container, order, refunds.get(order.id), true);
    }
  } else if (view === "orders") {
    el("orders").replaceChildren();
    const container = el("orders-all");
    container.replaceChildren();
    const filtered = state.orders.filter(orderMatches);
    el("empty-all").hidden = filtered.length > 0;
    for (const order of filtered) {
      renderOrderCard(container, order, refunds.get(order.id), false);
    }
  }
  const badge = el("nav-order-count");
  badge.hidden = state.orders.length === 0;
  badge.textContent = faNum(state.orders.length);
}

const postGateway = path => api("billing/" + path, {});

/* ------------------------------------------------------------------ Club */

function renderClub() {
  const club = state.club;
  if (!club) return;
  el("club-disabled").hidden = !!club.enabled;
  el("club-content").hidden = !club.enabled;
  const tierBadge = el("nav-club-tier");
  const tierFa = { Bronze: "برنزی", Silver: "نقره‌ای", Gold: "طلایی", Diamond: "الماسی" }[club.tier] || club.tier || "—";
  tierBadge.hidden = !club.enabled || !club.tier;
  tierBadge.textContent = tierFa;
  if (!club.enabled) return;

  el("club-tier").textContent = tierFa;
  const paid = Number(club.paid || 0);
  let progress = 100;
  let tierNote = "به بالاترین سطح باشگاه رسیده‌ای؛ از خریدهایت لذت ببر.";
  if (paid < 3) {
    progress = paid / 3 * 100;
    tierNote = faNum(3 - paid) + " خرید موفق دیگر تا سطح نقره‌ای";
  } else if (paid < 6) {
    progress = (paid - 3) / 3 * 100;
    tierNote = faNum(6 - paid) + " خرید موفق دیگر تا سطح طلایی";
  } else if (paid < 12) {
    progress = (paid - 6) / 6 * 100;
    tierNote = faNum(12 - paid) + " خرید موفق دیگر تا سطح الماسی";
  }
  el("club-tier-note").textContent = tierNote;
  el("club-progress").value = Math.max(0, Math.min(100, Math.round(progress)));
  el("club-paid").textContent = faNum(paid);
  el("club-invited").textContent = faNum(club.invited);
  el("club-points").textContent = faNum(club.points);
  el("club-invite").textContent = club.invite || "—";
  el("club-share").textContent = club.share || "";

  const joinForm = el("club-join");
  joinForm.hidden = !club.canJoin;
  const joinNote = el("club-join-note");
  joinNote.hidden = !!club.canJoin;
  if (!club.canJoin) joinNote.textContent = "کد دعوت فقط برای حساب‌هایی قابل ثبت است که هنوز خرید موفقی نداشته‌اند.";

  el("club-cost").textContent = faNum(club.cost);
  el("club-percent").textContent = faNum(club.percent);
  const codes = Array.isArray(club.codes) ? club.codes : [];
  const redeem = el("club-redeem");
  const redeemNote = el("club-redeem-note");
  if (codes.length) {
    redeem.disabled = true;
    redeemNote.textContent = "یک کد تخفیف فعال داری؛ پس از استفاده از آن می‌توانی دوباره امتیاز تبدیل کنی.";
    redeemNote.hidden = false;
  } else if (Number(club.points || 0) < Number(club.cost || 0)) {
    redeem.disabled = true;
    redeemNote.textContent = faNum(Number(club.cost || 0) - Number(club.points || 0)) + " امتیاز دیگر برای تبدیل لازم داری.";
    redeemNote.hidden = false;
  } else {
    redeem.disabled = false;
    redeemNote.textContent = "آماده‌ای! با تبدیل امتیاز، کد تخفیف " + faNum(club.percent) + "٪ بگیر.";
    redeemNote.hidden = false;
  }

  const codesList = el("club-codes");
  codesList.replaceChildren();
  for (const code of codes) {
    const li = add(codesList, "li");
    add(li, "code", code).dir = "ltr";
    const copy = add(li, "button", "کپی", "secondary");
    copy.type = "button";
    copy.onclick = () => run(() => copyText(code, "کد تخفیف کپی شد. در خرید تمدید از آن استفاده کن."));
  }

  const wheelCard = el("club-wheel-card");
  wheelCard.hidden = !club.wheel;
  if (club.wheel) {
    const milestone = Math.max(1, Number(club.milestone || 1));
    const totalSpins = Math.floor(paid / milestone);
    const spins = Number(club.spins || 0);
    const remaining = Math.max(0, totalSpins - spins);
    el("club-milestone").textContent = faNum(milestone);
    const spinButton = el("club-spin");
    spinButton.disabled = remaining <= 0;
    const spinNote = el("club-spin-note");
    if (remaining > 0) {
      spinNote.textContent = faNum(remaining) + " شانس آماده داری؛ گردونه را بچرخان.";
    } else {
      const nextThreshold = (Math.floor(paid / milestone) + 1) * milestone;
      spinNote.textContent = "برای شانس بعدی " + faNum(nextThreshold - paid) + " خرید موفق دیگر لازم است.";
    }
    spinNote.hidden = false;
    if (Number(club.prize || 0) > 0) {
      spinNote.textContent = "آخرین جایزه: " + faNum(club.prize) + " امتیاز · " + spinNote.textContent;
    }
  }

  const giftCard = el("club-gift-card");
  giftCard.hidden = !club.gifts;
  if (club.gifts) {
    const giftSelect = el("gift-plan");
    const previous = giftSelect.value;
    const offers = state.giftOptions && Array.isArray(state.giftOptions.offers) ? state.giftOptions.offers : null;
    giftSelect.replaceChildren();
    if (offers) {
      for (const offer of offers) {
        const option = new Option(offer.title + " · " + money(offer.price), offer.id);
        option.dataset.price = offer.price;
        option.dataset.revision = offer.revision;
        giftSelect.append(option);
      }
      if (previous && [...giftSelect.options].some(option => option.value === previous)) giftSelect.value = previous;
    } else {
      giftSelect.append(new Option("در حال دریافت پلن‌ها…", ""));
    }
    const giftNote = el("gift-note");
    const submit = el("gift-submit");
    if (offers && offers.length) {
      submit.disabled = false;
      giftNote.textContent = "موجودی قابل استفاده برای هدیه: " + money(state.giftOptions.balance);
      giftNote.hidden = false;
    } else if (offers) {
      submit.disabled = true;
      giftNote.textContent = "فعلاً پلنی برای هدیه‌دادن موجود نیست.";
      giftNote.hidden = false;
    } else {
      submit.disabled = true;
      giftNote.textContent = "گزینه‌های هدیه در دسترس نیستند؛ کمی بعد دوباره تلاش کن.";
      giftNote.hidden = false;
    }
  }

  const messagesList = el("club-messages");
  messagesList.replaceChildren();
  const messages = Array.isArray(club.messages) ? club.messages : [];
  el("club-messages-empty").hidden = messages.length > 0;
  for (const message of messages) add(messagesList, "li", message);
}

/* ------------------------------------------------------------------ Support */

const categoryLabels = {
  connection: "اتصال و سرعت",
  payment: "پرداخت و رسید",
  subscription: "اشتراک و تمدید",
  other: "سایر",
};

function supportStatusLabel(status) {
  return { waiting: "در انتظار پاسخ", investigating: "در حال بررسی", resolved: "بسته‌شده" }[status] || status;
}

function supportPillClass(status) {
  return status === "resolved" ? "closed" : status === "investigating" ? "info" : "";
}

function updateSupportUnread() {
  const unread = (state.supportThreads || []).reduce((sum, item) => sum + Number(item.unread || 0), 0);
  const badge = el("nav-support-unread");
  badge.hidden = unread <= 0;
  badge.textContent = faNum(unread);
}

function populateTicketOrders() {
  const select = el("ticket-order");
  const previous = select.value;
  select.replaceChildren(new Option("بدون سفارش خاص", ""));
  for (const order of state.orders.slice(0, 30)) {
    const title = order.plan_title_fa || "سفارش";
    const label = title + " · " + fmtDate(order.created_at_ms) + " · " + String(order.id).slice(0, 8);
    select.append(new Option(label, order.id));
  }
  if (previous && [...select.options].some(option => option.value === previous)) select.value = previous;
}

function renderSupportList() {
  const list = el("support-list");
  if (!state.supportLoaded) return;
  list.replaceChildren();
  const threads = state.supportThreads || [];
  el("support-empty").hidden = threads.length > 0;
  for (const thread of threads) {
    const button = add(list, "button", "", "ac-ticket");
    button.type = "button";
    const main = add(button, "span", "", "ac-ticket-main");
    add(main, "strong", thread.subject || "درخواست پشتیبانی");
    const metaParts = [];
    if (thread.category) metaParts.push(categoryLabels[thread.category] || thread.category);
    if (thread.updated) metaParts.push("آخرین به‌روزرسانی: " + fmtDateTime(thread.updated));
    if (thread.order_id) metaParts.push("سفارش " + String(thread.order_id).slice(0, 8));
    add(main, "small", metaParts.join(" · "));
    const side = add(button, "span", "", "ac-ticket-side");
    add(side, "span", supportStatusLabel(thread.status), "ac-pill " + supportPillClass(thread.status));
    if (Number(thread.unread || 0) > 0) add(side, "span", faNum(thread.unread), "ac-unread");
    button.onclick = () => run(async () => {
      await openThreadById(thread.id);
      return "";
    });
  }
  updateSupportUnread();
}

function renderThread(detail) {
  const summary = (state.supportThreads || []).find(item => item.id === detail.id);
  el("thread-subject").textContent = detail.subject || "درخواست پشتیبانی";
  const metaParts = [];
  if (summary?.category) metaParts.push(categoryLabels[summary.category] || summary.category);
  if (detail.order_id) metaParts.push("سفارش " + String(detail.order_id).slice(0, 8));
  if (summary?.updated) metaParts.push("آخرین به‌روزرسانی: " + fmtDateTime(summary.updated));
  el("thread-meta").textContent = metaParts.join(" · ");

  const statusPill = el("thread-status");
  statusPill.textContent = supportStatusLabel(detail.status);
  statusPill.className = "ac-pill " + supportPillClass(detail.status);

  const resolved = detail.status === "resolved";
  el("thread-toggle").textContent = resolved ? "بازگشایی درخواست" : "بستن درخواست";
  el("thread-hint").textContent = resolved
    ? "این درخواست بسته شده است؛ برای پیگیری دوباره بازش کن."
    : "اگر پاسخ بدهی، درخواست در وضعیت «در انتظار پاسخ» قرار می‌گیرد.";

  const container = el("thread-messages");
  container.replaceChildren();
  const messages = Array.isArray(detail.messages) ? detail.messages : [];
  if (!messages.length) {
    add(container, "p", "هنوز پیامی در این درخواست ثبت نشده است.", "ac-messages-empty");
  }
  for (const message of messages) {
    const staff = message.sender === "staff";
    const bubble = add(container, "div", "", "ac-msg " + (staff ? "staff" : "customer"));
    const head = add(bubble, "div", "", "ac-msg-head");
    add(head, "span", staff ? "پشتیبانی دونینو پلاس" : "شما");
    add(head, "time", fmtDateTime(message.created));
    add(bubble, "p", message.body, "ac-msg-body");
    if (message.diagnostic && typeof message.diagnostic === "object") {
      const d = message.diagnostic;
      const diag = [d.network, d.failure, d.version].filter(Boolean).join(" · ");
      if (diag) add(bubble, "span", "اطلاعات تشخیصی: " + diag, "ac-msg-image");
    }
    if (message.has_image) add(bubble, "span", "تصویر پیوست شد (در پنل پشتیبانی قابل مشاهده است).", "ac-msg-image");
  }
  container.scrollTop = container.scrollHeight;
}

function syncSupportVisibility() {
  const open = !!state.activeThreadId;
  el("support-list-wrap").hidden = open;
  el("support-thread").hidden = !open;
  el("support-new-toggle").hidden = !open ? false : true;
}

function showSupportList() {
  state.activeThreadId = null;
  state.activeThread = null;
  el("thread-reply").reset();
  el("thread-image-name").hidden = true;
  el("thread-image-name").textContent = "";
  syncSupportVisibility();
}

async function openThreadById(threadId, { markRead = true } = {}) {
  const detail = await api("customer/support/" + encodeURIComponent(threadId));
  state.activeThreadId = threadId;
  state.activeThread = detail;
  el("support-new").hidden = true;
  renderThread(detail);
  syncSupportVisibility();
  if (markRead && detail.messages && detail.messages.length) {
    const sequence = Math.max(...detail.messages.map(message => Number(message.sequence || 0)));
    if (sequence > 0) {
      try {
        await api("customer/support/" + encodeURIComponent(threadId) + "/read", { sequence });
      } catch {
        /* Reading receipts is best-effort; the thread is already visible. */
      }
    }
  }
  const summary = (state.supportThreads || []).find(item => item.id === threadId);
  if (summary) {
    summary.unread = 0;
    renderSupportList();
  }
}

async function reloadActiveThread() {
  if (!state.activeThreadId) return;
  const detail = await api("customer/support/" + encodeURIComponent(state.activeThreadId));
  state.activeThread = detail;
  renderThread(detail);
}

/* ------------------------------------------------------------------ Settings */

function renderSettings() {
  if (state.account) el("settings-email").textContent = state.account.email;
  const sessions = state.club ? state.club.sessions : null;
  el("settings-sessions").textContent = sessions == null ? "—" : faNum(sessions) + " نشست";
}

/* ------------------------------------------------------------------ Auth config / boot */

window.addEventListener("hashchange", () => {
  if (state.account) showView(viewFromHash());
});

el("logout").onclick = () => run(async () => {
  await api("customer/logout", {});
  location.replace("/customer");
});
el("logout-settings").onclick = () => run(async () => {
  await api("customer/logout", {});
  location.replace("/customer");
});

el("refresh").onclick = () => run(async () => {
  await refresh();
  await Promise.allSettled([refreshClubState(), loadSupportList()]);
  return "اطلاعات حساب به‌روزرسانی شد.";
});
el("refresh-orders").onclick = () => run(async () => {
  await refresh();
  return "فهرست سفارش‌ها به‌روزرسانی شد.";
});
el("refresh-wallet").onclick = () => run(async () => {
  await refresh();
  return "موجودی و گردش حساب به‌روزرسانی شد.";
});

el("kind").onchange = () => {
  const renewal = el("kind").value === "renew";
  el("link-label").hidden = !renewal;
  el("link").required = renewal;
  if (!renewal) el("link").value = "";
  state.discount = null;
  el("discount-code").value = "";
  renderPurchase();
};
el("plan").onchange = () => {
  state.discount = null;
  el("discount-code").value = "";
  renderPurchase();
};
el("method").onchange = () => renderPurchase();
el("discount-code").addEventListener("input", () => {
  const code = el("discount-code").value.trim().toUpperCase();
  if (state.discount && code !== state.discount.code) {
    state.discount = null;
    renderPurchase();
  }
});

el("apply-discount").onclick = () => run(async () => {
  const code = el("discount-code").value.trim().toUpperCase();
  if (!code) {
    state.discount = null;
    renderPurchase();
    throw new Error("کد تخفیف را وارد کن.");
  }
  const plan = el("plan").selectedOptions[0];
  if (!plan) throw new Error("اول پلن را انتخاب کن.");
  const quote = await api("billing/discounts/validate", { plan_id: plan.value, code });
  if (!quote.valid) {
    state.discount = null;
    renderPurchase();
    throw new Error("این کد تخفیف برای پلن انتخابی معتبر نیست یا قبلاً استفاده شده است.");
  }
  state.discount = {
    code: quote.code || code,
    amount: Number(quote.discount_amount_toman || 0),
    percent: Number(quote.discount_percent || 0),
    planId: plan.value,
    kind: el("kind").value,
  };
  renderPurchase();
  return "کد تخفیف " + faNum(state.discount.percent) + "٪ اعمال شد؛ " +
    money(state.discount.amount) + " از قیمت کم شد.";
});

el("purchase").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    const plan = el("plan").selectedOptions[0];
    if (!plan || el("purchase").hidden) return "ابتدا یک پلن را انتخاب کن.";
    const kind = el("kind").value;
    const method = el("method").value;
    if (!method) throw new Error("روش پرداخت در دسترس نیست.");
    let price = Number(plan.dataset.price);
    const discountCode = kind === "renew" ? el("discount-code").value.trim().toUpperCase() : "";
    if (discountCode) {
      let quote;
      if (state.discount && state.discount.planId === plan.value && state.discount.kind === kind &&
          state.discount.code === discountCode) {
        quote = { valid: true, ...state.discount };
      } else {
        quote = await api("billing/discounts/validate", { plan_id: plan.value, code: discountCode });
      }
      if (!quote.valid) throw new Error("کد تخفیف برای این پلن معتبر نیست یا قبلاً استفاده شده است.");
      const amount = Number(quote.discount_amount_toman ?? quote.amount ?? 0);
      price = Math.max(0, price - amount);
    }
    const body = {
      plan_id: plan.value,
      payment_method: method,
      expected_price_toman: price,
      expected_offer_revision: plan.dataset.revision,
    };
    if (discountCode) body.discount_code = discountCode;
    const headers = {};
    if (kind === "renew") {
      const match = el("link").value.trim().match(/^(?:https:\/\/[^/\s]+\/sub\/)?([\w~.-]{4,1024})\/?$/);
      if (!match) throw new Error("لینک یا توکن اشتراک معتبر نیست.");
      headers["X-Subscription-Token"] = match[1];
    }
    if (body.payment_method === "WALLET") {
      const ok = await confirmPayment(
        "پرداخت از کیف پول",
        el("kind").selectedOptions[0].text + " · " + plan.text,
        price,
        "تأیید پرداخت",
      );
      if (!ok) return "";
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
        state.discount = null;
        el("discount-code").value = "";
        await load();
        el("plan").value = plan.value;
        renderPurchase();
        return "پلن یا شرایط آن تغییر کرده است. پیش از ثبت مجدد، مشخصات و قیمت را بررسی کن.";
      }
      throw error;
    }
    attempts.delete(key);
    el("link").value = "";
    el("discount-code").value = "";
    state.discount = null;
    if (order.payment_method === "ONLINE_GATEWAY" && order.status === "AWAITING_RECEIPT") {
      try {
        await WebGateway.prepare(order, postGateway);
      } finally {
        await refresh();
        const node = el("order-" + order.id);
        if (node) node.scrollIntoView({ block: "start" });
      }
      return "سفارش ثبت شد. از دکمهٔ ورود به درگاه در همین سفارش پرداخت کن.";
    }
    await refresh();
    const node = el("order-" + order.id);
    if (node) node.scrollIntoView({ block: "start" });
    return "سفارش ثبت شد. وضعیت آن را در سفارش‌های حساب ببین.";
  });
};

for (const chip of document.querySelectorAll("[data-order-filter]")) {
  chip.addEventListener("click", () => {
    state.orderFilter = chip.dataset.orderFilter || "all";
    for (const other of document.querySelectorAll("[data-order-filter]")) {
      other.setAttribute("aria-pressed", other === chip ? "true" : "false");
    }
    renderOrders();
  });
}
el("order-search").addEventListener("input", () => {
  state.orderQuery = el("order-search").value || "";
  renderOrders();
});

el("copy-invite").onclick = () => run(() => {
  const club = state.club;
  if (!club) throw new Error("اطلاعات باشگاه در دسترس نیست.");
  return copyText(club.share || club.invite || "", "لینک دعوت کپی شد. برای دوستانت بفرست.");
});

el("club-join").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    const value = el("club-join-code").value.trim().toUpperCase();
    if (!value) throw new Error("کد دعوت دوستت را وارد کن.");
    const club = await api("customer/club", { action: "join", value });
    applyClub(club);
    el("club-join-code").value = "";
    return "کد دعوت ثبت شد و به باشگاه دوستت وصل شدی.";
  });
};

el("club-redeem").onclick = () => run(async () => {
  const club = await api("customer/club", { action: "redeem", value: "" });
  applyClub(club);
  const code = Array.isArray(club.codes) && club.codes.length ? club.codes[0] : "";
  return code ? "کد تخفیف " + faNum(club.percent) + "٪ ساخته شد: " + code :
    "کد تخفیف ساخته شد.";
});

el("club-spin").onclick = () => run(async () => {
  if (!state.club) throw new Error("اطلاعات باشگاه در دسترس نیست.");
  const result = await api("customer/club", { action: "spin", value: String(state.club.spins || 0) });
  applyClub(result);
  return Number(result.prize || 0) > 0
    ? "گردونه چرخید و " + faNum(result.prize) + " امتیاز جایزه گرفتی!"
    : "گردونه چرخید.";
});

el("gift-recipient").addEventListener("input", () => {
  const input = el("gift-recipient");
  const upper = input.value.toUpperCase();
  if (input.value !== upper) input.value = upper;
});

el("club-gift").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    if (!state.club || !state.club.gifts) throw new Error("ارسال هدیه در حال حاضر فعال نیست.");
    const recipient = el("gift-recipient").value.trim().toUpperCase();
    if (!/^[0-9A-F]{12}$/.test(recipient)) {
      throw new Error("کد دعوت دوستت باید ۱۲ نویسهٔ حرفی و عددی باشد.");
    }
    const option = el("gift-plan").selectedOptions[0];
    if (!option || !option.value) throw new Error("پلن هدیه را انتخاب کن.");
    const giftPayload = {
      recipient,
      plan: option.value,
      price: String(option.dataset.price),
      revision: option.dataset.revision,
    };
    const attemptKey = JSON.stringify(giftPayload);
    if (!giftAttempts.has(attemptKey)) giftAttempts.set(attemptKey, crypto.randomUUID());
    try {
      await api("customer/gifts", { ...giftPayload, key: giftAttempts.get(attemptKey) });
    } catch (error) {
      if (error.detail === "GIFT_UNAVAILABLE" || error.status === 404) giftAttempts.delete(attemptKey);
      throw error;
    }
    giftAttempts.delete(attemptKey);
    el("gift-recipient").value = "";
    await refresh();
    await refreshClubState();
    return "هدیه ارسال شد و اشتراک برای دوستت ثبت شد.";
  });
};

/* Support actions */

el("support-new-toggle").onclick = () => {
  if (state.activeThreadId) showSupportList();
  el("support-new").hidden = false;
  el("ticket-subject").focus();
};
el("support-new-close").onclick = () => {
  el("support-new").hidden = true;
};
el("ticket-subject"); // keep element lookup explicit for readability.
el("thread-back").onclick = () => {
  showSupportList();
  renderSupportList();
};

el("support-form").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    const subject = el("ticket-subject").value.trim();
    const body = el("ticket-body").value.trim();
    if (!subject) throw new Error("موضوع درخواست را بنویس.");
    if (!body) throw new Error("توضیح کامل مشکل یا سوالت را بنویس.");
    const payload = {
      request_id: crypto.randomUUID(),
      subject,
      category: el("ticket-category").value,
      body,
      order_id: el("ticket-order").value || null,
    };
    const result = await api("customer/support", payload);
    el("support-form").reset();
    el("support-new").hidden = true;
    await loadSupportList();
    await openThreadById(result.id);
    return "درخواست پشتیبانی ثبت شد؛ پاسخ‌ها را همین‌جا ببین.";
  });
};

el("thread-toggle").onclick = () => {
  run(async () => {
    if (!state.activeThreadId || !state.activeThread) throw new Error("درخواستی انتخاب نشده است.");
    const closing = state.activeThread.status !== "resolved";
    const target = closing ? "resolved" : "waiting";
    await api("customer/support/" + encodeURIComponent(state.activeThreadId) + "/status",
      { status: target }, {}, { method: "PUT" });
    await loadSupportList();
    await reloadActiveThread();
    return closing ? "درخواست پشتیبانی بسته شد." : "درخواست پشتیبانی دوباره باز شد.";
  });
};

el("thread-image").addEventListener("change", () => {
  const file = el("thread-image").files[0];
  const nameNode = el("thread-image-name");
  if (file) {
    nameNode.textContent = "تصویر انتخاب‌شده: " + file.name + " (" + Math.ceil(file.size / 1024) + " کیلوبایت)";
    nameNode.hidden = false;
  } else {
    nameNode.textContent = "";
    nameNode.hidden = true;
  }
});

el("thread-reply").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    if (!state.activeThreadId) throw new Error("درخواستی انتخاب نشده است.");
    const body = el("thread-body").value.trim();
    if (!body) throw new Error("متن پاسخ را بنویس.");
    const file = el("thread-image").files[0];
    const requestId = crypto.randomUUID();
    const base = "customer/support/" + encodeURIComponent(state.activeThreadId);
    if (file) {
      if (file.size > 512 * 1024) throw new Error("حجم تصویر نباید بیشتر از ۵۱۲ کیلوبایت باشد.");
      if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
        throw new Error("تصویر باید JPEG، PNG یا WEBP باشد.");
      }
      const form = new FormData();
      form.append("request_id", requestId);
      form.append("body", body);
      form.append("image", file, file.name || "attachment");
      await api(base + "/image", form);
    } else {
      await api(base + "/messages", { request_id: requestId, body });
    }
    el("thread-reply").reset();
    el("thread-image-name").hidden = true;
    el("thread-image-name").textContent = "";
    await loadSupportList();
    await reloadActiveThread();
    return file ? "پاسخ به همراه تصویر ارسال شد." : "پاسخ ارسال شد.";
  });
};

/* Settings actions */

el("password-form").onsubmit = event => {
  event.preventDefault();
  run(async () => {
    const current = el("current-password").value;
    if (!current) throw new Error("رمز فعلی را وارد کن.");
    const password = el("new-password").value;
    if (password.length < 12) throw new Error("رمز جدید باید حداقل ۱۲ نویسه باشد.");
    if (el("new-password-confirm").value !== password) throw new Error("تکرار رمز جدید با رمز یکسان نیست.");
    await api("customer/password", { current, password }, {}, { noReload: true });
    el("password-form").reset();
    if (state.club) {
      state.club.sessions = 1;
      renderSettings();
    }
    return "رمز عبور تغییر کرد و نشست‌های دیگر بسته شدند.";
  });
};

el("logout-others").onclick = () => run(async () => {
  const club = await api("customer/club", { action: "logoutOthers", value: "" });
  applyClub(club);
  const note = el("logout-others-note");
  note.textContent = "نشست‌های دیگر بسته شدند؛ فقط همین مرورگر فعال است.";
  note.hidden = false;
  return "از همهٔ نشست‌های دیگر خارج شدی.";
});

window.addEventListener("pageshow", event => {
  if (event.persisted) location.reload();
});

run(boot);
