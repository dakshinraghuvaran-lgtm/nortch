/*
 * What a song is really called. Files from the web carry their site, their quality and the words of a
 * video in their names and tags: "y2mate.com - Maari 2 - Rowdy Baby Lyric Video_320kbps",
 * "Hukum(PagalWorld.com.sb)", "01 - Hukum - MassTamilan.dev". Here they get their own name back.
 * (Android: words/Name.kt. Both are checked with music/cloud/name-check.json.)
 */
import { plain } from "./words.js";
import { singers } from "./wrapped.js";

const TLD = `com|net|org|in|dev|io|co|info|biz|cc|fm|app|pro|xyz|site|online|club|mobi|pk|ws|link|sb|pw|guru|ru|vip|icu|asia|ph|lk|ai|gg|to|me|is|la|cx|ac|tv|nu|cam|fun|download|center|store|space|website|rocks|world|zone`;
/** An address, with what ends like one. (Not "feat.Me" or "Mr.In".) */
const ADDRESS = `(?:https?://)?(?:www\\.)?(?!(?:feat|ft|vol|mr|mrs|ms|dr|st|vs|pt|no)\\.)[a-z0-9]{2,}(?:\\.[a-z0-9]+)*\\.(?:${TLD})\\b(?:\\.[a-z]{2,3}\\b)?(?:/\\S*)?`;
const SITES = `mass\\s?tamil(?:an|a)|isai\\s?mini|star\\s?musiq|pagal+i?\\s?world|tamil\\s?(?:wire|tunes|anda|dada|joy|mp3\\s?world)|friends\\s?tamil|kutty\\s?(?:web|wap)|sen\\s?songs|naa\\s?songs|dj\\s?punjab|mr-?\\s?jatt|download\\s?ming|songs\\.?pk|pendu\\s?jatt|y2mate|y2meta|yt[1-9]s|yt\\s?mp3|savefrom|savetube|snap\\s?tube|snapsave|snapinsta|vidmate|tubidy|mp3\\s?juices?|mp3skull|mp3paw|mp3quack|savemp3|spotify\\s?down(?:loader)?|spoti\\s?down(?:loader)?|spot\\s?down(?:loader)?|spotdl|spowload|spotmate|onlymp3|tomp3|320ytmp3|myfreemp3|9xtunes|wapking|web\\s?music|teluguwap|atozmp3|keepvid|flvto|genyoutube|genyt|ssyoutube|clipconverter|tunefab|muzmo|hitmo|zaycev`;
const SITE = `(?:${ADDRESS}|\\b(?:${SITES})(?:\\s?mp3)?(?:\\.[a-z0-9]{2,8})*\\b)`;
const OPEN = `[(\\[{]`;
const SHUT = `[)\\]}]`;
const IN = `[^()\\[\\]{}]*`;
const SITE_IN = new RegExp(`\\s*${OPEN}${IN}${SITE}${IN}(?:${SHUT}|$)`, "gi");
const SITE_OUT = new RegExp(`(?:\\s*[-\u2013\u2014|~_:@\u2022]+\\s*|\\s+|^)(?:download(?:ed)?\\s+)?(?:(?:from|by|via|at)\\s+)?${SITE}`, "gi");
const TITLE_FIRST = new RegExp(`^\\W*spot`, "gi");

const RATE = `(?:320|256|192|160|128|112|96|64|48)`;
const QUALITY_IN = new RegExp(`\\s*${OPEN}${IN}(?<![a-z0-9])(?:${RATE}\\s*k(?:b[p/]?s)?|(?:mp3|m4a|aac|flac|opus|webm)(?:_\\w+)?|h[qd]|uhd|[48]k|1080p|720p|cd\\s?rip|web\\s?rip|lossless|vbr|cbr|hi-?res)(?![a-z0-9])${IN}${SHUT}`, "gi");
const QUALITY_OUT = new RegExp(`(?<=.)[\\s_\\-\u2013|]+(?:(?:mp3|m4a|aac|flac|opus|webm)[\\s_]+)?(?:${RATE}\\s*k(?:b[p/]?s)?|hq|hd|uhd|[48]k|1080p|720p)\\s*$`, "gi");
/** What a video's number looks like in a file's name: "[W2KQ9SQ-Pxw]". */
const VIDEO_ID = new RegExp(`\\s*[\\[(](?=[^\\])]*(?:\\d|[a-z][A-Z]|_))[A-Za-z0-9_-]{11}[\\])]\\s*$`, "g");
const VIDEO_IN = new RegExp(`\\s*${OPEN}(?!\\s*(?:from|feat|ft|with)\\b)${IN}\\b(?:official|lyrics?|lyrical|video|audio|visuali[sz]er|m/?v|full song)\\b${IN}${SHUT}`, "gi");
const CLIP = `(?:(?:official|full|music|lyrics?|lyrical|hd|4k|video|audio)\\s+)+(?:video|audio|song|lyrics?|visuali[sz]er|mv)(?:\\s+songs?)?|(?:video|audio|lyrical|full)\\s+songs?|(?:with\\s+|official\\s+)?lyrics|lyrical|visuali[sz]er`;
const CLIP_OUT = new RegExp(`(?<=[^\\s\\-\u2013|:])(?:\\s*[-\u2013|:]\\s*|\\s+)(?:${CLIP})\\s*$`, "gi");
const CLIP_LAST = new RegExp(`(?<=[^\\s\\-\u2013|:])(?:\\s*[-\u2013|:]\\s*|\\s+)(?:video|audio)\\s*$`, "gi");
const NUMBER = new RegExp(`^(?:\\d-)?\\d{1,3}\\s*[.)\\-\u2013_]+\\s+(?=\\D)|^0\\d\\s*[.)\\-\u2013_]*\\s*(?=\\p{L})|^\\d{2}[.)\\-\u2013_](?=\\p{L})`, "gu");
const EDGE = new RegExp(`^(?:[\\s\\-\u2013\u2014|~_:,\u2022]+|\\.(?!\\.)\\s*)(?=.)|[\\s\\-\u2013\u2014|~_:,\u2022]+$|${OPEN}\\s*${SHUT}`, "g");
const NOBODY = new RegExp(`^<?(?:unknown|unbekannt|various|untitled|undefined|null|none|n/a|artist|album|title)(?:\\s+(?:artists?|albums?|titles?))?>?$`, "gi");
const NOTHING = new RegExp(`^(?:track|audio|song|title|untitled|aud|rec|recording|videoplayback|music|unknown|<unknown>)[\\s_-]*[\\d\\s_-]*(?:wa\\d+)?$`, "gi");
/** Only names with one of these need a closer look. */
const ODD = new RegExp(`[._|~\\[({&@]|^\\W|^\\d|\\d\\s*k\\b|kb[p/]s|lyric|video|audio|unknown|various|official|visuali|song|mp3|tamil|musiq|pagal|\\b(?:h[dq]|4k)\\s*$|\\s{2}|[-\u2013|:]\\s*$`, "gi");
const SPACES = new RegExp(`\\s+`, "g");

const has = (r, s) => { r.lastIndex = 0; return r.test(s); };
const letters = (s) => (s.includes("&") ? s.replace(/&quot;/g, '"').replace(/&#0?39;|&apos;/g, "'").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&") : s);
/** Again and again, as long as something's left. */
function out(r, s, by = "") { let t = s; for (let i = 0; i < 4; i++) { const n = t.replace(r, by); if (n === t || !n.trim()) return t; t = n; } return t; }
const NAMES = new RegExp(SITES, "i");
function unsite(s) {
  const t = s.replace(SITE_IN, "");
  return t.includes(".") || NAMES.test(t) ? t.replace(SITE_OUT, " ") : t;
}
const tidy = (s) => out(EDGE, s.replace(SPACES, " ").trim()).trim();

/** A name from a file's tags, without what sites add: "Leo - MassTamilan.dev" -> "Leo". Empty when there's nothing else in it. */
export function cleanTag(s) {
  const t = letters((s || "").toString()).trim();
  if (!has(ODD, t)) return t;
  const n = tidy(out(QUALITY_OUT, out(QUALITY_IN, unsite(t))));
  return has(NOBODY, n) ? "" : n;
}
/** A song's own name: also without "(Official Video)", "Lyric Video", "01 - ". */
export function cleanTitle(s) {
  const t = cleanTag(s);
  if (!has(ODD, t)) return t;
  const n = out(VIDEO_IN, out(NUMBER, t));
  return tidy(out(CLIP_OUT, n.includes("|") ? n.split("|").map((x) => tidy(out(CLIP_OUT, x))).find(Boolean) ?? n : n)) || t;
}
/** A name that says nothing: "Track 01", "AUD-20240101-WA0003". */
export const nameless = (s) => !s?.trim() || has(NOTHING, s.trim());

/** Many people's favourites: who of "a - b" sings is known before the library is. */
const STARS = new Set("anirudh ravichander,anirudh,a r rahman,ar rahman,harris jayaraj,yuvan shankar raja,yuvan,ilaiyaraaja,ilayaraja,g v prakash,g v prakash kumar,gv prakash,santhosh narayanan,sid sriram,d imman,hiphop tamizha,vijay antony,devi sri prasad,dsp,thaman s,thaman,sai abhyankkar,sean roldan,shreya ghoshal,chinmayi,s p balasubrahmanyam,spb,k j yesudas,s janaki,k s chithra,hariharan,shankar mahadevan,karthik,benny dayal,dhanush,vijay,jonita gandhi,andrea jeremiah,shakthisree gopalan,pradeep kumar,haricharan,vidyasagar,deva,m s viswanathan,arijit singh,pritam,atif aslam,neha kakkar,anuv jain,ap dhillon,ed sheeran,taylor swift,the weeknd,justin bieber,billie eilish,ariana grande,bruno mars,dua lipa,drake,eminem,rihanna,adele,coldplay,maroon 5,imagine dragons,one direction,charlie puth,shawn mendes,selena gomez,olivia rodrigo,harry styles,post malone,sabrina carpenter,lady gaga,katy perry,sia,alan walker,marshmello,the chainsmokers,onerepublic,linkin park,bts,blackpink,twice,stray kids,newjeans,sza,doja cat,miley cyrus,sam smith,passenger,rema,lana del rey,michael jackson,queen,the beatles".split(","));
export const star = (name) => STARS.has(plain(name));

/** "03 - Anirudh - Hukum (Official Audio) [320kbps].mp3" -> { title, artist }, for files without tags. `known`: is that one a singer? */
export function fromFileName(name, known = star) {
  let s = letters(name.replace(/\.(?:mp3|m4a|mp4|aac|ogg|oga|opus|flac|wav|wma|webm|weba|mka)$/i, "")).replaceAll("%20", " ");
  const first = has(TITLE_FIRST, s);
  s = unsite(s.replace(VIDEO_ID, "").replace(/_(?=\s*-|-)|(?<=-)_/g, " ")).replaceAll("_", " ");
  s = out(QUALITY_OUT, out(QUALITY_IN, s.replace(SPACES, " ").trim()));
  // "Naa-Ready", "KannaanaKanney": the spaces got lost.
  if (!s.trim().includes(" ")) { s = s.replace(/(?<=\p{L})[-+.](?=\p{L}{2})|(?<=\d)[-+](?=\p{L})/gu, " "); if (!s.includes(" ") && s.length > 8) s = s.replace(/(?<=\p{Ll}{2})(?=\p{Lu}\p{Ll})/gu, " "); }
  s = out(CLIP_LAST, out(CLIP_OUT, out(VIDEO_IN, out(NUMBER, tidy(s)))));
  const all = s.split(/\s+[-\u2013\u2014]\s+/).map(tidy).filter(Boolean), parts = all.filter((p, i) => (i > 0 && i === all.length - 1) || /\p{L}/u.test(p));
  const sings = (p) => known(p) || singers(p.replaceAll(" & ", ", ")).some(known);
  const last = parts.at(-1);
  const [title, artist] = !parts.length ? [tidy(s) || name, ""] : parts.length === 1 ? [parts[0], ""]
    : (sings(last) && !sings(parts[0])) || (first && parts.length === 2 && !sings(parts[0])) ? [parts.slice(0, -1).join(" - "), last]
    : parts.length > 2 && sings(parts[0]) ? [last, parts[0]] : [parts.slice(1).join(" - "), parts[0]];
  return { title: cleanTitle(title) || title, artist: cleanTag(artist) };
}

/** A song's title and singer the way they're shown, from what its tags say. */
export function properly(title, artist, known = star) {
  const t = cleanTitle(title) || (title || "").trim(), a = cleanTag(artist);
  if (!t.includes(" - ")) return { title: t, artist: a };
  // "Ed Sheeran - Perfect": the singer got into the title. ("Hukum - Thalaivar Alappara" has its own dash.)
  if (!a) { const f = fromFileName(t, known); return known(f.artist) || singers(f.artist).some(known) ? f : { title: t, artist: a }; }
  const who = new Set([...singers(a).map(plain), plain(a)]), i = t.indexOf(" - "), x = t.slice(0, i), y = t.slice(i + 3);
  return { title: who.has(plain(x)) ? y : who.has(plain(y)) ? x : t, artist: a };
}
