// Read Telescope's shared preference before loading CSS to avoid a flash on navigation.
(() => {
  const key = "site-theme";
  const root = document.documentElement;

  try {
    const stored = localStorage.getItem(key);
    if (stored === "light" || stored === "dark") {
      root.dataset.theme = stored;
    }
  } catch { /* Storage may be blocked. Follow the device until the reader chooses. */ }

  document.addEventListener("DOMContentLoaded", () => {
    const picker = document.getElementById("theme");
    const theme = root.dataset.theme || "system";
    picker.querySelector('input[value="' + theme + '"]').checked = true;
    picker.addEventListener("change", event => {
      const choice = event.target.value;
      if (choice === "system") delete root.dataset.theme;
      else root.dataset.theme = choice;
      try {
        localStorage.setItem(key, choice);
      } catch { /* Keep the choice for this page. */ }
    });
    picker.hidden = false;
  });
})();
