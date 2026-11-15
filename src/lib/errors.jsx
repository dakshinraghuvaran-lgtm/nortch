import { Component } from "react";
import { invoke, isTauri } from "./tauri";

/** Sends page errors to Rust's nortch.log (so problems on a user's PC can be diagnosed). */
export function report(message) {
  const text = String(message ?? "unknown error").slice(0, 2000);
  console.error("[nortch]", text);
  if (isTauri) invoke("log_js", { message: text });
}

export function installErrorReporting() {
  window.addEventListener("error", (e) =>
    report(`${e.message} at ${e.filename?.split("/").pop()}:${e.lineno}:${e.colno}`)
  );
  window.addEventListener("unhandledrejection", (e) => report(`unhandled: ${e.reason?.stack ?? e.reason}`));
}

/**
 * Keeps one broken part from blanking a whole window: logs the error and
 * renders `fallback` (nothing, by default) for just that part.
 */
export class Guard extends Component {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  componentDidCatch(error, info) {
    report(`${this.props.name ?? "ui"}: ${error?.stack ?? error}\n${info?.componentStack ?? ""}`);
    // Try again shortly: many errors are one-off (e.g. data arriving mid-render).
    clearTimeout(this.retry);
    this.retry = setTimeout(() => this.setState({ failed: false }), 3000);
  }

  componentWillUnmount() {
    clearTimeout(this.retry);
  }

  render() {
    return this.state.failed ? this.props.fallback ?? null : this.props.children;
  }
}
