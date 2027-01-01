import { test } from "node:test";
import assert from "node:assert/strict";
import * as Q from "../src/lib/queue.js";
import { yearOf, compare, singers, packPlay, openPlay, mood } from "../src/lib/wrapped.js";
import { openLyrics, toLrc, lineAt, singable } from "../src/lib/lrc.js";
import { clock, search, plain } from "../src/lib/words.js";
import { wantedOf } from "../src/lib/bring.js";
import { first, shade } from "../src/lib/letters.js";
import { cleanTag, cleanTitle, fromFileName, properly } from "../src/lib/names.js";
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
test("queue: another order, and songs taken out", () => {
  const q = { ...Q.begin(Q.empty, [..."abcde"], "b"), extra: ["x", "y"] };
  const see = (v) => [v.extra.join(""), v.order.join(""), v.source.join("")];
  assert.deepEqual(Q.upcoming(q), ["x", "y", "c", "d", "e"]);
  assert.deepEqual(see(Q.move(q, 4, 2)), ["xy", "abecd", "abecd"]); // in the list
  assert.deepEqual(see(Q.move(q, 0, 1)), ["yx", "abcde", "abcde"]); // among the ones put in by hand
  assert.deepEqual(see(Q.move(q, 3, 0)), ["dxy", "abce", "abce"]); // from the list to the front
  assert.deepEqual(see(Q.move(q, 0, 3)), ["y", "abcdxe", "abcdxe"]); // and from there into the list
  assert.deepEqual(see(Q.move(q, 2, 1)), ["xcy", "abde", "abde"]);
  assert.equal(Q.move(q, 2, 2), q); assert.equal(Q.move(q, 2, 9), q); assert.equal(Q.move(q, -1, 0), q);
  assert.deepEqual(see(Q.drop(q, 1)), ["x", "abcde", "abcde"]); assert.deepEqual(see(Q.drop(q, 2)), ["xy", "abde", "abde"]);
  assert.equal(Q.drop(q, 9), q);
  // Shuffled: the list itself keeps its order, without what was taken out, and with what was put in.
  const m = { ...q, shuffle: true, order: [..."bdaec"], i: 0, now: "b" };
  assert.deepEqual(see(Q.move(m, 5, 2)), ["xy", "bcdae", "abcde"]);
  assert.deepEqual(see(Q.move(m, 0, 2)), ["y", "bdxaec", "abcdex"]);
  assert.deepEqual(see(Q.drop(m, 2)), ["xy", "baec", "abce"]);
  assert.equal(Q.setShuffle(Q.drop(m, 2), false).order.join(""), "abce");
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
test("lyrics on the screen: words with an end, and breaks", () => {
  const all = singable([{ t: 8000, text: "one two", ws: [8000, 8500] }, { t: 10000, text: "three", en: "3" }, { t: 11000, text: "" }, { t: 15000, text: "four" }, { t: 16000, text: "" }, { t: 17000, text: "five" }], 30000);
  assert.deepEqual(all.map((l) => [l.t, l.end, l.text]), [[0, 8000, ""], [8000, 10000, "one two"], [10000, 11000, "three"], [11000, 15000, ""], [15000, 16000, "four"], [17000, 30000, "five"]]);
  assert.deepEqual(all[1].words, [{ text: "one", t: 8000, end: 8500 }, { text: "two", t: 8500, end: 9400 }]);
  assert.equal(all[2].words, null);
  assert.equal(all[2].en, "3");
  assert.deepEqual(singable([]), []);
});

test("words", () => {
  assert.equal(clock(65000), "1:05"); assert.equal(clock(3661000), "1:01:01");
  assert.deepEqual(fromFileName("03 - Some One - A_Song (Official Audio) [320kbps].mp3"), { artist: "Some One", title: "A Song" });
  assert.deepEqual(fromFileName("Title-MassTamilan.dev.mp3"), { artist: "", title: "Title" });
  assert.equal(cleanTag("My Album - SomeSite.com"), "My Album");
  assert.equal(plain("Déjà Vu!"), "deja vu");
  const songs = [{ title: "Vaathi Coming", artist: "Ani" }, { title: "Coming Home", artist: "X" }, { title: "பாடல்", artist: "Ani" }];
  assert.deepEqual(search(songs, "coming").map((s) => s.title), ["Coming Home", "Vaathi Coming"]);
  assert.equal(search(songs, "பாடல்").length, 1); assert.equal(search(songs, "ani com").length, 1);
});
test("bringing playlists: the shared example", async () => {
  const { finder, readLists, readFile, wish, unwish } = await import("../src/lib/bring.js");
  const c = JSON.parse(readFileSync(new URL("../../cloud/bring-check.json", import.meta.url)));
  const find = finder(c.songs);
  for (const [title, artist, id] of c.find) assert.equal(find({ title, artist })?.id ?? null, id, title);
  for (const f of c.files) assert.deepEqual(readLists(f.name, f.text).map((l) => [l.name, l.tracks.map(wish)]), f.lists, f.name);
  assert.deepEqual(unwish("a|b|c"), { title: "a|b", artist: "c" });
  // The ZIP Spotify sends (made here: one file packed, one as it is).
  const { deflateRawSync } = await import("node:zlib");
  const heads = [], parts = [];
  let at = 0;
  c.files.slice(0, 2).forEach((f, i) => {
    const raw = Buffer.from(f.text), data = i ? raw : deflateRawSync(raw), name = Buffer.from("Spotify Account Data/" + f.name);
    const h = (sig, skip, n) => { const x = Buffer.alloc(n); x.writeUInt32LE(sig, 0); x.writeUInt16LE(i ? 0 : 8, skip + 4); x.writeUInt32LE(data.length, skip + 14); x.writeUInt32LE(raw.length, skip + 18); x.writeUInt16LE(name.length, skip + 22); return x; };
    const head = h(0x02014b50, 6, 46);
    head.writeUInt32LE(at, 42);
    heads.push(head, name);
    parts.push(h(0x04034b50, 4, 30), name, data);
    at += 30 + name.length + data.length;
  });
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0); end.writeUInt16LE(2, 8); end.writeUInt16LE(2, 10); end.writeUInt32LE(heads.reduce((n, x) => n + x.length, 0), 12); end.writeUInt32LE(at, 16);
  assert.deepEqual((await readFile(new File([Buffer.concat([...parts, ...heads, end])], "my_spotify_data.zip"))).map((l) => l.name), ["Trip", "Liked on Spotify"]);
  const { spread } = await import("../src/lib/lrc.js");
  assert.deepEqual(spread(c.spread.text, c.spread.length).map((l) => [l.t, l.text]), c.spread.lines);
});
test("names: the shared example", () => {
  const c = JSON.parse(readFileSync(new URL("../../cloud/name-check.json", import.meta.url)));
  for (const [file, title, artist] of c.files) assert.deepEqual(fromFileName(file), { title, artist }, file);
  for (const [a, b] of c.titles) assert.equal(cleanTitle(a), b, a);
  for (const [a, b] of c.tags) assert.equal(cleanTag(a), b, a);
  assert.deepEqual(properly("Ed Sheeran - Perfect", ""), { title: "Perfect", artist: "Ed Sheeran" });
  assert.deepEqual(properly("Hukum - Thalaivar Alappara", "Anirudh Ravichander"), { title: "Hukum - Thalaivar Alappara", artist: "Anirudh Ravichander" });
});
test("the same song isn't added twice", async () => {
  const { already, doubles } = await import("../src/lib/next.js");
  const s = (title, artist, ms) => ({ id: "x" + title + ms, title, artist, ms, bytes: 1 });
  const there = [s("Hukum - Thalaivar Alappara", "Anirudh Ravichander", 207000), s("Kaavaalaa", "Shilpa Rao, Anirudh Ravichander", 190000), s("Blinding Lights", "The Weeknd", 200040), s("Ordinary Person", "", 180000), s("Rowdy Baby", "Dhanush, Dhee", 283000)];
  const twin = (...x) => already(s(...x), there)?.title;
  assert.equal(twin("Hukum", "Anirudh Ravichander", 207400), "Hukum - Thalaivar Alappara");
  assert.equal(twin("Hukkum (From \"Jailer\")", "Anirudh Ravichander", 204000), "Hukum - Thalaivar Alappara");
  assert.equal(twin("Kavaala", "Shilpa Rao", 189000), "Kaavaalaa");
  assert.equal(twin("Ordinary Person", "", 181000), "Ordinary Person");
  for (const [t, a, ms] of [["Blinding Lights (Slowed + Reverb)", "The Weeknd", 201000], ["Blinding Lights", "Somebody Else", 230000], ["Rowdy Baby", "Dhanush, Dhee", 210000], ["Rowdy Baby (Hindi)", "Dhanush", 283000]]) assert.equal(twin(t, a, ms), undefined, t);
  assert.equal(doubles([...there, s("Blinding Lights (Official Audio)", "The Weeknd", 199000), s("Blinding Lights (Slowed + Reverb)", "The Weeknd", 201000)]).length, 1);
});
test("links from Spotify", async () => {
  const { isLink, links, readPage } = await import("../src/lib/link.js"), { finder } = await import("../src/lib/bring.js");
  const id = "0123456789abcdefghijAB", two = "ZZ23456789abcdefghijAB", l = { kind: "playlist", id };
  for (const t of [`https://open.spotify.com/playlist/${id}?si=secret&pt=more`, `Listen to this: https://open.spotify.com/intl-de/playlist/${id}`, `spotify:playlist:${id}`, `http://open.spotify.com/user/somebody/playlist/${id}`, `x https://open.spotify.com/playlist/${id}\nhttps://open.spotify.com/playlist/${id} y`]) assert.deepEqual(links(t), [l], t);
  assert.deepEqual(links(`https://open.spotify.com/track/${id}\nhttps://open.spotify.com/track/${two}`).map((x) => x.id), [id, two]);
  for (const t of ["", "road trip", "https://open.spotify.com/", `https://open.spotify.com/artist/${id}`, `https://example.com/playlist/${id}`]) assert.equal(isLink(t), false, t);
  assert.equal(isLink("https://spotify.link/aBcD12"), true);
  const page = (p) => `<html><script id="__NEXT_DATA__" type="application/json">${JSON.stringify({ props: { pageProps: p } })}</script></html>`;
  const b = readPage(l, page({ state: { data: { entity: { name: "Rainy", trackList: [{ title: "Home", subtitle: "Late Trams,\u00a0Ravi", duration: 181000 }, { title: "", subtitle: "gone" }] } } } }));
  assert.deepEqual([b.name, b.tracks, b.from], ["Rainy", [{ title: "Home", artist: "Late Trams, Ravi", ms: 181000 }], "playlist:" + id]);
  assert.deepEqual(readPage({ kind: "track", id }, page({ state: { data: { entity: { name: "Home", artists: [{ name: "Late Trams" }, { name: "Ravi" }], duration: 181000 } } } })).tracks, [{ title: "Home", artist: "Late Trams, Ravi", ms: 181000 }]);
  assert.equal(readPage(l, page({ status: 404 })).tracks.length, 0);
  assert.equal(readPage(l, "<html>something else</html>"), null);
  const s = (i, artist, ms) => ({ id: i, title: "Home", artist, album: "", ms }), find = finder([s("2", "Late Trams", 181000), s("3", "The Paper Cups", 230000)]);
  assert.deepEqual([229000, 300000].map((ms) => find({ title: "Home", artist: "Somebody Else", ms })?.id), ["3", undefined]);
  assert.equal(find({ title: "Home", artist: "Late Trams", ms: 300000 })?.id, "2");
});
test("mixes and blend", async () => {
  const { blend, mixes, tasteOf, daysOf, lastDays, dayName } = await import("../src/lib/mix.js");
  const songs = Array.from({ length: 60 }, (_, i) => ({ id: "s" + i, title: "T" + i, artist: "A" + (i % 6), album: "", ms: 200000 }));
  const song = Object.fromEntries(songs.map((s) => [s.id, s])), now = Date.now();
  const p = (id, ms = 100000, at = now - 5000) => ({ song: id, at, ms });
  const me = tasteOf([p("s0"), p("s6"), p("s1", 50000)], song), you = tasteOf([p("s2", 90000), p("s1", 90000)], song);
  assert.deepEqual(me.artists, { A0: 200000, A1: 50000 });
  const b = blend([me, you], songs, "x");
  assert.equal(b[0].song.id, "s1"); assert.equal(b[0].who, -1);
  assert.ok(b.some((x) => x.who === 0) && b.some((x) => x.who === 1) && b.every((x) => ["A0", "A1", "A2"].includes(x.song.artist)));
  assert.deepEqual(b, blend([me, you], songs, "x"));
  const m = mixes({ songs, song, plays: [p("s0"), p("s6"), p("s1")], liked: { s9: 1, s10: 1, s11: 1, s12: 1, s13: 1, s14: 1 } }, now);
  assert.deepEqual(m.map((x) => x.id), ["daily", "again", "fresh", "by:A0", "by:A1"]);
  assert.ok(m[2].songs.every((s) => !["s0", "s6", "s1"].includes(s.id)));
  assert.deepEqual(mixes({ songs: [], song: {}, plays: [], liked: {} }), []);
  const d = daysOf([p("s0"), p("s1", 1000, now - 864e5)]);
  assert.equal(d[dayName(now - 5000)], 100000);
  assert.equal(lastDays(d, 7, now).list.length, 7); assert.equal(lastDays(d, 7, now).ms, 101000);
});
test("greetings", async () => {
  const { greeting, FACES } = await import("../src/lib/faces.js");
  const g = (o) => { const x = greeting({ name: "Asha", hour: 14, ...o }); assert.ok(FACES[x.face]); return [x.text, x.name, x.face]; };
  assert.deepEqual(g({}), ["Hi", "Asha", "hi"]);
  assert.deepEqual(g({ online: false }), ["No internet,", "Asha", "offline"]);
  assert.deepEqual(g({ hour: 2 }), ["Still awake,", "Asha", "late"]);
  assert.deepEqual(g({ hour: 8 }), ["Good morning", "Asha", "morning"]);
  assert.deepEqual(g({ away: 5 }), ["I missed you", "Asha", "missed"]);
  const gift = { nick: "Star", hellos: ["Hi {name} ♡", ""], days: [{ d: "02-14", t: "Today is ours, {name}" }] };
  assert.deepEqual(g({ gift }), ["Hi Star ♡", "", "hug"]);
  assert.deepEqual(g({ gift, n: 1 }), ["Hi Star ♡", "", "shy"]);
  assert.deepEqual(g({ gift, today: "02-14" }), ["Today is ours, Star", "", "hearts"]);
  assert.deepEqual(g({ gift, n: 3 }), ["Hi", "Star", "hi"]);
});
test("3.0: the shared example", async () => {
  process.env.TZ = "UTC";
  const N = await import("../src/lib/next.js");
  const c = JSON.parse(readFileSync(new URL("../../cloud/next-check.json", import.meta.url))), ids = (l) => l.map((s) => s.id);
  const song = Object.fromEntries(c.songs.map((s) => [s.id, s])), plays = c.plays.map(([s, at, ms]) => ({ song: s, at, ms })), v = { songs: c.songs, song, plays, liked: c.liked };
  assert.deepEqual(ids(N.radio(c.radio.seeds.map((x) => song[x]), v, c.radio.key, c.radio.n, new Set(c.radio.skip))), c.radio.expect);
  const { picks } = await import("../src/lib/mix.js");
  assert.deepEqual(ids(picks(v, c.now, c.picks.n)), c.picks.expect);
  assert.deepEqual(picks({ ...v, songs: c.songs.slice(0, 7) }, c.now), []);
  for (const { rule, expect } of c.smart) assert.deepEqual(ids(N.smart(rule, v, c.now)), expect, JSON.stringify(rule));
  const s = N.spanOf(plays, song, c.span.from, c.span.to), top = (l) => l.map((x) => [x.id, x.plays, x.ms]);
  assert.deepEqual([s.ms, s.plays, top(s.songs), top(s.artists), s.hours], [c.span.ms, c.span.plays, c.span.songs, c.span.artists, c.span.hours]);
  assert.deepEqual(N.streak(c.streak.days, c.now), { now: c.streak.now, best: c.streak.best });
  assert.deepEqual(N.streak({}, c.now), { now: 0, best: 0 });
  assert.deepEqual(N.badges(plays, song).map((b) => [b.id, b.have, b.goal]), c.badges);
  assert.deepEqual(N.doubles(c.songs).map(ids), c.doubles);
  const q = N.quiz(c.songs, c.songs, "q7", 5);
  assert.deepEqual(q.map((x) => [x.song.id, x.start, ids(x.choices)]), c.quiz);
  assert.ok(q.every((x) => x.choices.length === 4 && x.choices.includes(x.song) && new Set(x.choices.map((y) => y.title)).size === 4));
  const keys = N.keysOf(c.lines);
  for (const [t, i] of c.find) assert.equal(N.findLine(keys, t), i, t);
  for (const [now, days, d, left, since] of c.two.expect) { const x = N.nextDay(c.two.gift, now); assert.deepEqual([N.daysSince(c.two.gift.since, now), x.d, x.left, !!x.since], [days, d, left, since]); }
  for (const [ms, p] of c.points) assert.equal(N.points(ms), p);
});

import { addedDays, dayTitle, hearty, playedDays, sings, spellings, who } from "../src/lib/recent.js";
test("recents, day by day", () => {
  const noon = new Date(2026, 11, 31, 12).getTime(), h = 36e5;
  assert.equal(dayTitle(noon - 3 * h, noon), "Today");
  assert.equal(dayTitle(noon - 24 * h, noon), "Yesterday");
  assert.equal(dayTitle(noon - 72 * h, noon), "Monday");
  assert.equal(dayTitle(noon - 14 * 24 * h, noon), "17 December");
  // Midnight on New Year's Eve: a minute ago is yesterday, and last year's days say their year.
  const late = noon + 12 * h + 30000;
  assert.equal(dayTitle(late - 60000, late), "Yesterday");
  assert.equal(dayTitle(noon - 14 * 24 * h, late), "17 December 2026");
  const d = playedDays([["a", 0], ["b", 1], ["a", 2], ["gone", 3], ["a", 26]].map(([song, n]) => ({ song, at: noon - n * h })), (id) => id !== "gone", noon);
  assert.deepEqual(d.map((x) => x[0]), ["Today", "Yesterday"]);
  assert.deepEqual(d[0][1], [{ song: "a", at: noon, times: 2 }, { song: "b", at: noon - h, times: 1 }]);
  assert.deepEqual(addedDays([{ id: 1, at: noon - 24 * h }, { id: 2, at: noon }], noon).map(([n, l]) => [n, l[0].id]), [["Today", 2], ["Yesterday", 1]]);
});
test("one singer, however it's written", () => {
  assert.equal(new Set(["A.R. Rahman", "A. R. Rahman", "AR Rahman", "a.r.rahman"].map(who)).size, 1);
  assert.equal(spellings(["A.R. Rahman", "A.R. Rahman, Chinmayi", "AR Rahman"]).get("arrahman"), "A.R. Rahman");
  assert.ok(sings("Chinmayi, AR Rahman", "A.R. Rahman"));
  assert.notEqual(who("\u0b87\u0bb3\u0bc8\u0baf\u0bb0\u0bbe\u0b9c\u0bbe"), who("\u0b87\u0bb3\u0bc8"));
  assert.equal(who("!!!"), "!!!");
  assert.ok(hearty("\u2665\u2665") && !hearty("") && !hearty("\u2665 hi"));
});

test("songs somebody asked for", () => {
  const songs = [{ id: "1", title: "Paper Boats", artist: "Lina Rao" }, { id: "2", title: "Night by Night", artist: "Kavi" }], note = (id, text) => ({ id, text });
  const w = wantedOf([note("a", "Lina Rao - Paper Boats"), note("b", "Paper Boats by Lina Rao"), note("c", "paper boats"), note("d", "Nila - Glass Rivers")], songs);
  assert.deepEqual(w.here.map(([n, s]) => n.id + s.id), ["a1", "b1", "c1"]);
  assert.deepEqual(w.open.map((n) => n.id), ["d"]);
  assert.deepEqual(wantedOf([], songs), { open: [], here: [] });
});

test("the letters on a cover without a picture", () => {
  assert.equal(first("Red Bicycle"), "RB");
  assert.equal(first("(Slowed) paper-boats"), "SP");
  assert.equal(first("மழை நேரம்"), "மநே");
  assert.deepEqual(["Morning Lamp (live)", "(Home)", "- -", "\u0bae\u0bb4\u0bc8 \u0baa\u0bbe\u0b9f\u0bb2\u0bcd"].map(first), ["ML", "H", "\u266a", "\u0bae\u0baa\u0bbe"]); // (as on the phone)
  assert.match(shade("Red Bicycle"), /^#[0-9a-f]{6}$/);
  assert.equal(shade(" red bicycle "), shade("Red Bicycle"));
});
test("links from YouTube Music", async () => {
  const { isLink, linkOf, links, readTube, readTubeSong } = await import("../src/lib/link.js");
  const id = "PLabcdefghij_-0123456789";
  for (const t of [`https://music.youtube.com/playlist?list=${id}&si=secret`, `Look https://www.youtube.com/playlist?si=x&list=${id}`, `https://music.youtube.com/playlist?list=VL${id}`]) assert.deepEqual(links(t), [{ kind: "yt", id }], t);
  for (const t of ["https://music.youtube.com/watch?v=aB3-_6789xY&si=secret", "https://youtu.be/aB3-_6789xY?t=3", `https://www.youtube.com/watch?list=${id}&v=aB3-_6789xY`]) assert.deepEqual(links(t), [{ kind: "ytsong", id: "aB3-_6789xY" }], t);
  for (const t of ["https://music.youtube.com/", "https://music.youtube.com/channel/UCabcdefghij", `https://example.com/playlist?list=${id}`, "https://youtu.be/short"]) assert.equal(isLink(t), false, t);
  assert.deepEqual([linkOf("yt:" + id), linkOf("playlist:abc"), linkOf("ytsong:x"), linkOf("")], [`https://music.youtube.com/playlist?list=${id}`, "https://open.spotify.com/playlist/abc", null, null]);
  const text = (...t) => ({ text: { runs: t.map((x) => ({ text: x })) } });
  const row = (t, a, d) => ({ musicResponsiveListItemRenderer: { flexColumns: [{ musicResponsiveListItemFlexColumnRenderer: text(t) }, { musicResponsiveListItemFlexColumnRenderer: text(a, " & ", "Ravi") }], fixedColumns: [{ musicResponsiveListItemFixedColumnRenderer: text(d) }] } });
  const more = { continuationItemRenderer: { continuationEndpoint: { continuationCommand: { token: "NEXT" } } } };
  // (What YouTube would add to it isn't part of it.)
  const a = readTube({ contents: { a: [{ musicPlaylistShelfRenderer: { contents: [row("Home", "Late Trams", "3:01"), row("மழை", "Kaviya", "1:00:05"), more] } }, { musicShelfRenderer: { contents: [row("Not in it", "Nobody", "2:00")] } }] } });
  assert.deepEqual(a, { tracks: [{ title: "Home", artist: "Late Trams, Ravi", ms: 181000 }, { title: "மழை", artist: "Kaviya, Ravi", ms: 3605000 }], next: "NEXT" });
  const b = readTube({ onResponseReceivedActions: [{ appendContinuationItemsAction: { continuationItems: [row("Slow River", "DJ Olive", "0:59")] } }] });
  assert.deepEqual([b.tracks.map((t) => t.title + "|" + t.artist), b.next], [["Slow River|DJ Olive, Ravi"], null]);
  assert.deepEqual(readTube({ contents: {} }), { tracks: [], next: null });
  const one = readTubeSong({ kind: "ytsong", id: "aB3-_6789xY" }, '{"title":"Home (Official Video)","author_name":"Late Trams - Topic"}');
  assert.deepEqual([one.name, one.tracks[0].artist, one.from], ["Home", "Late Trams", "ytsong:aB3-_6789xY"]);
});
test("how a song feels: the shared example", async () => {
  const { vibeOf } = await import("../src/lib/vibe.js");
  for (const [title, artist, album, genre, words, feel] of JSON.parse(readFileSync(new URL("../../cloud/vibe-check.json", import.meta.url)))) assert.equal(vibeOf({ title, artist, album, genre }, words) || "", feel, title);
});
test("the beats of a song", async () => {
  const { beats, ear } = await import("../src/lib/beat.js");
  // Twelve seconds: a drum twice a second, with a tune over it and some noise.
  const rate = 8000, x = Float32Array.from({ length: rate * 12 }, (_, i) => { const t = i / rate, b = t % 0.5; return 0.6 * Math.exp(-b * 14) * Math.sin(2 * Math.PI * 60 * b) + 0.12 * Math.sin(2 * Math.PI * 440 * t) + 0.02 * Math.sin(i * 12.9898) * Math.cos(i * 78.233); });
  const b = beats(x, rate), at = [...b.hit].flatMap((h, i) => (h ? [i * b.ms] : []));
  assert.ok(at.length >= 21 && at.length <= 25, `${at.length} beats`);
  assert.ok(at.slice(2).every((t) => { const d = t % 500; return d < 60 || d > 470; }), at.join(" "));
  assert.equal([...beats(new Float32Array(rate * 3), rate).hit].some(Boolean), false);
  // What's heard: no beat twice, none missed between two looks, none of what was jumped over.
  const e = ear();
  let n = 0;
  for (let t = 0; t < 12000; t += 16) if (e(b, t).hit) n++;
  assert.equal(n, at.length);
  e(b, 1000); assert.ok(e(b, 9100).hit <= 1); assert.equal(e(null, 9200).there, false);
});

/* ---------- lyrics on the voice ---------- */
const same = JSON.parse(readFileSync(new URL("../../cloud/ears-check.json", import.meta.url)));
const bytes = (t) => { const b = Buffer.from(t, "base64"); return new Int8Array(b.buffer, b.byteOffset, b.length); };
test("lyrics on the voice: the shared example", async () => {
  const { fit, ready, sounds } = await import("../src/lib/hear.js");
  for (const [w, want] of same.words) assert.equal(sounds(w).join(""), want, w);
  const h = ready(bytes(same.heard));
  for (const a of same.asks) {
    const r = fit(h, a.lines, a.how, a.longer, a.late);
    assert.deepEqual({ by: r.by, sure: Math.round(r.sure * 1e6) / 1e6, how: r.how, t: r.lines.map((l) => l.t), ws: r.lines.map((l) => l.ws || []) }, a.want);
  }
});
test("lyrics on the voice: right where they're sung, or left alone", async () => {
  const { fit, ready } = await import("../src/lib/hear.js"), h = ready(bytes(same.heard)), [first] = same.asks, off = (r) => Math.max(...r.lines.map((l, i) => Math.abs(l.t - same.sung[i][0])));
  // A little off, or the file begins 4 seconds later: all on the voice, and every word, too.
  assert.ok(off(fit(h, first.lines)) <= 20);
  assert.ok(off(fit(h, first.lines.map((l) => ({ ...l, t: l.t - 3000 })), "timed", 3200)) <= 20);
  assert.ok(Math.max(...fit(h, first.lines).lines.flatMap((l, i) => l.ws.map((t, k) => Math.abs(t - same.sung[i][k])))) <= 60);
  // Moved by hand: every line by that much.
  const on = fit(h, first.lines), set = fit(h, first.lines, "set", 0, on.by + 200);
  assert.deepEqual(set.lines.map((l) => [l.t, ...l.ws]), on.lines.map((l) => [l.t + 200, ...l.ws.map((t) => t + 200)]));
  assert.equal(set.by, on.by + 200);
  // Another song's words, or hardly any: not sure, or nothing.
  assert.ok(fit(h, first.lines.map((l, i) => ({ t: 0, text: ["zu", "you", "mmm la", "to do", "fa", "hi ho"][i % 6] })), "free").sure < 0.25);
  assert.equal(fit(h, first.lines.slice(0, 3)), null);
});
test("the listener itself: the shared sound", async () => {
  const { even, features, learned, listen } = await import("../src/lib/hear.js"), net = learned(readFileSync(new URL("../src/lib/hear.bin", import.meta.url)));
  for (const { rate, want } of same.ears) {
    const n = rate * 3, l = new Float32Array(n), r = new Float32Array(n), w = 2 * Math.PI;
    for (let i = 0; i < n; i++) { const s = i / rate, a = (0.3 * Math.sin(w * 220 * s) * (1 + Math.sin(w * 3 * s))) / 2; l[i] = a + 0.1 * Math.sin(w * 1310 * s); r[i] = a + 0.05 * Math.sin(w * 523 * s * (1 + s / 9)); }
    const got = listen(even(features(l, r, rate)), net), is = bytes(want);
    assert.equal(got.length, is.length);
    assert.ok(got.every((v, i) => Math.abs(v - is[i]) <= 1));
  }
});
