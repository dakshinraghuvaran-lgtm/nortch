import { createRoot } from "react-dom/client";
import "@fontsource-variable/bricolage-grotesque";
import "@fontsource-variable/figtree";
import "./styles.css";
import App from "./ui/App.jsx";

createRoot(document.getElementById("root")).render(<App />);
if (!import.meta.env.DEV) addEventListener("contextmenu", (e) => { if (!e.target.closest("input, textarea")) e.preventDefault(); });
