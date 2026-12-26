import { test } from "node:test";
import assert from "node:assert/strict";
import * as Q from "../src/lib/queue.js";
import { yearOf, compare, singers, packPlay, openPlay, mood } from "../src/lib/wrapped.js";
import { openLyrics, toLrc, lineAt } from "../src/lib/lrc.js";
import { clock, search, fromFileName, cleanTag, plain } from "../src/lib/words.js";
import { readFileSync } from "node:fs";

test("queue: in order, by hand first, back", () => {
  let q = Q.begin(Q.empty, ["a", "b", "c"], "b");
  assert.equal(q.now, "b");
  q = { ...q, extra: ["x"] };
  q = Q.next(q); assert.equal(q.now, "x");
  assert.equal(Q.back(q).now, "b");
  q = Q.next(q); assert.equal(q.now, "c");
  assert.equal(Q.peek(q), null);
  assert.equal(Q.next(q).now, null);
  assert.equal(Q.next({ ...q, repeat: "all" }).now, "a");
  assert.equal(Q.next({ ...q, repeat: "one" }, true).now, "c");
  assert.equal(Q.peek({ ...q, repeat: "one" }), "a");
});
test("queue: shuffle keeps the song, plays each once, and goes back to the order", () => {
  const ids = [..."abcdefgh"];
  let q = Q.setShuffle(Q.begin(Q.empty, ids, "c"), true);
  assert.equal(q.now, "c");
  const seen = [q.now];
  while (Q.peek(q)) { q = Q.next(q); seen.push(q.now); }
  assert.deepEqual([...seen].sort(), ids);
  q = Q.setShuffle(Q.setShuffle(Q.begin(Q.empty, ids, "c"), true), false);
  assert.equal(Q.next(q).now, "d");
  q = Q.without(Q.begin(Q.empty, ids, "d"), (x) => x !== "a" && x !== "e");
  assert.equal(q.order[q.i], "d"); assert.equal(Q.next(q).now, "f");
});
test("wrapped: the shared example", () => {
  const c = JSON.parse(readFileSync(new URL("../../cloud/wrapped-check.json", import.meta.url)));
  const y = yearOf(c.plays.map(openPlay), (id) => c.songs[id], c.year, () => c.offset);
  for (const [k, v] of Object.entries(c.expect)) assert.deepEqual(k === "topSongs" || k === "topArtists" ? y[k].map((x) => [x.key, x.plays, x.ms]) : y[k], v, k);
  assert.deepEqual(compare(y.share, c.friend), c.compare);
  assert.equal(mood(y.hours), c.mood);
});
test("wrapped: nothing played yet", () => {
  const y = yearOf([], () => null, 2026);
  assert.equal(y.ms, 0); assert.equal(y.first, null); assert.equal(y.bigDay, null); assert.deepEqual(compare(y.share, null), { match: 0, song: null });
});
test("plays keep their shape", () => {
  const p = { song: "s1", at: 1700000000000, ms: 1234, device: "My|PC" };
  assert.deepEqual(openPlay(packPlay(p)), { ...p, device: "My PC" });
  assert.equal(openPlay("junk"), null);
  assert.deepEqual(singers("Ani, Dha feat. Zed ; Q & R"), ["Ani", "Dha", "Zed", "Q & R"]);
});
test("lyrics: plain, timed, again", () => {
  const l = openLyrics("[ti:x]\n[00:10.50] one\n[00:05.00][00:20.00] two\n[00:12.5]<00:12.50> three <00:13.00> four");
  assert.equal(l.synced, true);
  assert.deepEqual(l.lines.map((x) => x.t), [5000, 10500, 12500, 20000]);
  assert.equal(l.lines[2].text, "three four");
  assert.deepEqual(openLyrics(toLrc(l.lines)).lines, l.lines);
  assert.equal(lineAt(l.lines, 4999), -1); assert.equal(lineAt(l.lines, 11000), 1); assert.equal(lineAt(l.lines, 99999), 3);
  assert.deepEqual(openLyrics("one\r\ntwo\n"), { synced: false, lines: [], plain: "one\ntwo" });
});
test("words", () => {
  assert.equal(clock(65000), "1:05"); assert.equal(clock(3661000), "1:01:01");
  assert.deepEqual(fromFileName("03 - Some One - A_Song (Official Audio) [320kbps].mp3"), { artist: "Some One", title: "A Song" });
  assert.deepEqual(fromFileName("Title-MassTamilan.dev.mp3"), { artist: "", title: "Title" });
  assert.deepEqual(fromFileName("99 Luft.mp3").title, "Luft");
  assert.equal(cleanTag("My Album - SomeSite.com"), "My Album");
  assert.equal(plain("Déjà Vu!"), "deja vu");
  const songs = [{ title: "Vaathi Coming", artist: "Ani" }, { title: "Coming Home", artist: "X" }, { title: "பாடல்", artist: "Ani" }];
  assert.deepEqual(search(songs, "coming").map((s) => s.title), ["Coming Home", "Vaathi Coming"]);
  assert.equal(search(songs, "பாடல்").length, 1); assert.equal(search(songs, "ani com").length, 1);
});
