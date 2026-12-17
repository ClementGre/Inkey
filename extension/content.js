// Tells the extension when a text field gets focus, so the keyboard learns the site just in time.
function isTextField(el) {
  if (!el) return false;
  if (el.isContentEditable || el.tagName === "TEXTAREA") return true;
  if (el.tagName !== "INPUT") return false;
  return !["button", "checkbox", "color", "file", "hidden", "image", "radio", "range", "reset", "submit"].includes(el.type);
}

document.addEventListener(
  "focusin",
  (event) => {
    if (isTextField(event.target)) browser.runtime.sendMessage({ type: "focus" }).catch(() => {});
  },
  true,
);
