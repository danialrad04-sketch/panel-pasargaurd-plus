"use strict";

const themePreference = window.matchMedia("(prefers-color-scheme: dark)");
let savedTheme;
try { savedTheme = localStorage.getItem("billing-theme"); } catch {}
function updateTheme() {
  document.documentElement.dataset.theme = savedTheme || (themePreference.matches ? "dark" : "light");
}
updateTheme();
themePreference.addEventListener("change", updateTheme);

const password = document.getElementById("login-password");
const reveal = document.getElementById("reveal-password");
reveal.hidden = false;
reveal.addEventListener("click", () => {
  const visible = password.type === "password";
  password.type = visible ? "text" : "password";
  reveal.setAttribute("aria-pressed", String(visible));
  reveal.setAttribute("aria-label", visible ? "پنهان کردن رمز عبور" : "نمایش رمز عبور");
  reveal.textContent = visible ? "پنهان کردن رمز" : "نمایش رمز";
});
