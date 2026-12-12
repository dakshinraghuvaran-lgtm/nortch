/*
 * Nortch Search's quick answers: sums ("12*(3+4)", "sqrt 2", "18% of 2500"),
 * units ("10 km to miles", "100 f to c") and currencies ("100 usd to inr",
 * rates fetched by Rust). A small parser — nothing is ever run as code.
 */

const FUNCS = {
  sqrt: Math.sqrt,
  cbrt: Math.cbrt,
  abs: Math.abs,
  round: Math.round,
  floor: Math.floor,
  ceil: Math.ceil,
  ln: Math.log,
  log: Math.log10,
  sin: (x) => Math.sin((x * Math.PI) / 180),
  cos: (x) => Math.cos((x * Math.PI) / 180),
  tan: (x) => Math.tan((x * Math.PI) / 180),
};
const CONSTS = { pi: Math.PI, e: Math.E };

function tokenize(src) {
  const s = src.toLowerCase().replace(/,/g, "").replace(/×/g, "*").replace(/÷/g, "/").replace(/\*\*/g, "^");
  const out = [];
  let i = 0;
  while (i < s.length) {
    const c = s[i];
    if (c === " ") {
      i++;
    } else if (/[0-9.]/.test(c)) {
      let j = i;
      while (j < s.length && /[0-9.]/.test(s[j])) j++;
      if (j < s.length && s[j] === "e" && /[0-9+-]/.test(s[j + 1] ?? "")) {
        j++;
        if (/[+-]/.test(s[j])) j++;
        while (j < s.length && /[0-9]/.test(s[j])) j++;
      }
      const n = Number(s.slice(i, j));
      if (!Number.isFinite(n)) return null;
      out.push({ t: "n", v: n });
      i = j;
    } else if (/[a-z]/.test(c)) {
      let j = i;
      while (j < s.length && /[a-z]/.test(s[j])) j++;
      const w = s.slice(i, j);
      if (w === "x") out.push({ t: "op", v: "*" });
      else if (w === "mod") out.push({ t: "op", v: "%" });
      else out.push({ t: "id", v: w });
      i = j;
    } else if ("+-*/%^()".includes(c)) {
      out.push({ t: c === "(" || c === ")" ? c : "op", v: c });
      i++;
    } else return null;
  }
  return out;
}

function parse(tokens) {
  let p = 0;
  const peek = () => tokens[p];
  const eat = () => tokens[p++];
  const expr = () => {
    let v = term();
    while (peek()?.t === "op" && (peek().v === "+" || peek().v === "-")) {
      const op = eat().v;
      const r = term();
      v = op === "+" ? v + r : v - r;
    }
    return v;
  };
  const term = () => {
    let v = power();
    for (;;) {
      const t = peek();
      if (t?.t === "op" && "*/%".includes(t.v)) {
        eat();
        const r = power();
        v = t.v === "*" ? v * r : t.v === "/" ? v / r : v % r;
      } else if (t && (t.t === "(" || t.t === "id" || t.t === "n")) {
        v *= power(); // 2(3+4), 2pi
      } else return v;
    }
  };
  const power = () => {
    const b = unary();
    if (peek()?.t === "op" && peek().v === "^") {
      eat();
      return b ** power();
    }
    return b;
  };
  const unary = () => {
    const t = peek();
    if (t?.t === "op" && (t.v === "-" || t.v === "+")) {
      eat();
      const v = unary();
      return t.v === "-" ? -v : v;
    }
    return primary();
  };
  const primary = () => {
    const t = eat();
    if (!t) throw new Error("end");
    if (t.t === "n") return t.v;
    if (t.t === "(") {
      const v = expr();
      if (eat()?.t !== ")") throw new Error(")");
      return v;
    }
    if (t.t === "id") {
      if (t.v in CONSTS) return CONSTS[t.v];
      if (t.v in FUNCS) return FUNCS[t.v](power());
    }
    throw new Error("bad");
  };
  const v = expr();
  if (p !== tokens.length) throw new Error("left");
  return v;
}

const fmt = (n) => {
  if (!Number.isFinite(n)) return null;
  const a = Math.abs(n);
  if (a !== 0 && (a >= 1e15 || a < 1e-6)) return n.toExponential(6).replace(/\.?0+e/, "e");
  const [int, dec] = String(Math.round(n * 1e10) / 1e10).split(".");
  const grouped = int.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  return dec ? `${grouped}.${dec}` : grouped;
};

/** "12*(3+4)" → { value: 84, text: "84" }; null if it isn't a sum. */
export function calculate(q) {
  const s = q.trim().replace(/^=/, "");
  const pct = /^([\d.,]+)\s*%\s*of\s*([\d.,]+)$/i.exec(s);
  if (pct) {
    const v = (Number(pct[1].replace(/,/g, "")) / 100) * Number(pct[2].replace(/,/g, ""));
    return Number.isFinite(v) ? { value: v, text: fmt(v) } : null;
  }
  // Something to work out: an operator, or a function / constant.
  if (!/[+\-*/^%×÷(]|\d\s*x\s*[\d(]|\bmod\b|\b(sqrt|cbrt|abs|ln|log|sin|cos|tan|pi|round|floor|ceil)\b|\dpi\b/i.test(s) || /^[\d.,\s]+$/.test(s)) return null;
  const tokens = tokenize(s);
  if (!tokens?.length) return null;
  try {
    const v = parse(tokens);
    const text = fmt(v);
    return text == null ? null : { value: v, text };
  } catch {
    return null;
  }
}

const UNITS = {
  // length → metres
  mm: ["length", 0.001], cm: ["length", 0.01], m: ["length", 1], km: ["length", 1000],
  in: ["length", 0.0254], inch: ["length", 0.0254], inches: ["length", 0.0254], ft: ["length", 0.3048], feet: ["length", 0.3048], foot: ["length", 0.3048],
  yd: ["length", 0.9144], yard: ["length", 0.9144], yards: ["length", 0.9144], mi: ["length", 1609.344], mile: ["length", 1609.344], miles: ["length", 1609.344],
  meter: ["length", 1], meters: ["length", 1], metre: ["length", 1], kilometer: ["length", 1000], kilometers: ["length", 1000],
  // weight → grams
  mg: ["mass", 0.001], g: ["mass", 1], gram: ["mass", 1], grams: ["mass", 1], kg: ["mass", 1000], kgs: ["mass", 1000], kilo: ["mass", 1000], kilos: ["mass", 1000],
  oz: ["mass", 28.349523], lb: ["mass", 453.59237], lbs: ["mass", 453.59237], pound: ["mass", 453.59237], pounds: ["mass", 453.59237], ton: ["mass", 1e6], tonne: ["mass", 1e6],
  // volume → litres
  ml: ["volume", 0.001], l: ["volume", 1], litre: ["volume", 1], liter: ["volume", 1], litres: ["volume", 1], liters: ["volume", 1],
  cup: ["volume", 0.24], cups: ["volume", 0.24], floz: ["volume", 0.0295735], gal: ["volume", 3.78541], gallon: ["volume", 3.78541], gallons: ["volume", 3.78541], tbsp: ["volume", 0.0147868], tsp: ["volume", 0.00492892],
  // speed → m/s
  kmh: ["speed", 1 / 3.6], kph: ["speed", 1 / 3.6], mph: ["speed", 0.44704], mps: ["speed", 1], knots: ["speed", 0.514444],
  // data → bytes
  b: ["data", 1], kb: ["data", 1e3], mb: ["data", 1e6], gb: ["data", 1e9], tb: ["data", 1e12],
  // time → seconds
  s: ["time", 1], sec: ["time", 1], secs: ["time", 1], seconds: ["time", 1], min: ["time", 60], mins: ["time", 60], minutes: ["time", 60],
  h: ["time", 3600], hr: ["time", 3600], hrs: ["time", 3600], hour: ["time", 3600], hours: ["time", 3600], day: ["time", 86400], days: ["time", 86400], week: ["time", 604800], weeks: ["time", 604800],
  // area → m²
  sqft: ["area", 0.092903], sqm: ["area", 1], acre: ["area", 4046.86], acres: ["area", 4046.86], hectare: ["area", 10000], hectares: ["area", 10000],
};
const TEMPS = { c: "C", celsius: "C", "°c": "C", f: "F", fahrenheit: "F", "°f": "F", k: "K", kelvin: "K" };
const toC = { C: (v) => v, F: (v) => ((v - 32) * 5) / 9, K: (v) => v - 273.15 };
const fromC = { C: (v) => v, F: (v) => (v * 9) / 5 + 32, K: (v) => v + 273.15 };

const CURRENCY = new Set(["usd", "inr", "eur", "gbp", "jpy", "aud", "cad", "sgd", "aed", "chf", "cny", "hkd", "nzd", "sek", "nok", "dkk", "krw", "myr", "thb", "zar", "brl", "mxn", "idr", "php", "try", "pln", "czk", "huf", "ils", "ron", "isk", "bgn"]);
const SYMBOLS = { $: "usd", "₹": "inr", "€": "eur", "£": "gbp", "¥": "jpy", rs: "inr", rupees: "inr", rupee: "inr", dollars: "usd", dollar: "usd", euros: "eur", euro: "eur" };

const RE = /^\s*([$₹€£¥])?\s*([\d.,]+)\s*([a-z°$₹€£¥/]+)?\s+(?:to|in|into|=|as)\s+([a-z°$₹€£¥/]+)\s*$/i;

/**
 * "10 km to miles" → { kind: "unit", text: "6.2137 mi" }
 * "100 usd to inr" → { kind: "currency", amount, from: "USD", to: "INR" } (rate fetched elsewhere)
 */
export function convert(q) {
  const m = RE.exec(q.trim());
  if (!m) return null;
  const amount = Number(m[2].replace(/,/g, ""));
  if (!Number.isFinite(amount)) return null;
  const norm = (u) => (u ?? "").toLowerCase().replace(/[/]/g, "");
  let from = norm(m[3] || m[1]);
  let to = norm(m[4]);
  from = SYMBOLS[from] ?? from;
  to = SYMBOLS[to] ?? to;
  if (CURRENCY.has(from) && CURRENCY.has(to)) return { kind: "currency", amount, from: from.toUpperCase(), to: to.toUpperCase() };
  if (TEMPS[from] && TEMPS[to]) {
    const v = fromC[TEMPS[to]](toC[TEMPS[from]](amount));
    return { kind: "unit", value: v, text: `${fmt(Math.round(v * 100) / 100)} °${TEMPS[to]}`.replace("°K", "K") };
  }
  const a = UNITS[from];
  const b = UNITS[to];
  if (!a || !b || a[0] !== b[0]) return null;
  const v = (amount * a[1]) / b[1];
  const digits = Math.abs(v) >= 100 ? 2 : 4;
  return { kind: "unit", value: v, text: `${fmt(Number(v.toFixed(digits)))} ${m[4]}` };
}

export const money = (n, code) => {
  try {
    return new Intl.NumberFormat(undefined, { style: "currency", currency: code, maximumFractionDigits: 2 }).format(n);
  } catch {
    return `${fmt(Math.round(n * 100) / 100)} ${code}`;
  }
};
