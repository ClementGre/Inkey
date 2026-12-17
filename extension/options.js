const input = document.getElementById("token");
const status = document.getElementById("status");
const messages = {
  ok: "Connected to Inkey.",
  "wrong-code": "Inkey answered, but the code is wrong. Copy it again from Inkey's settings.",
  unreachable: "Inkey isn't listening. Turn on the Firefox extension option in Inkey's settings, then open the keyboard once.",
};

browser.storage.local.get("token").then(({ token }) => {
  if (token) input.value = token;
});

document.getElementById("save").addEventListener("click", async () => {
  const token = input.value.trim();
  await browser.storage.local.set({ token });
  status.textContent = "Testing…";
  const result = await browser.runtime.sendMessage({ type: "ping", token });
  status.textContent = messages[result] || `Unexpected answer (${result}).`;
});
