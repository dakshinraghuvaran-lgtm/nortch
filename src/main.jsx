import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import App from "./App";
import "./index.css";
import { installErrorReporting } from "./lib/errors";

installErrorReporting();

// No browser context menu ("Back / Refresh / Inspect") on the island, dock or
// settings; text fields keep theirs for copy/paste.
window.addEventListener("contextmenu", (e) => {
  if (!e.target.closest?.("input, textarea")) e.preventDefault();
});

createRoot(document.getElementById("root")).render(
  <StrictMode>
    <App />
  </StrictMode>
);
