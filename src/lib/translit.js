/*
 * Lyrics in English letters: Tamil → Tanglish (and Hindi, Telugu, Kannada,
 * Malayalam, Bengali, Punjabi, Gujarati → their usual English-letter spelling),
 * the way Spotify shows many Indian songs. Works offline, in the app.
 *
 * Tamil is learned from how native speakers actually type Tamil in English letters
 * (Google's Dakshina dataset, tanglishData.js): க is "k" at the start of a word but
 * "g" between vowels (மகன் → magan), த is "th" / "dh" (காதல் → kaadhal), ற்ற is "tr"
 * (காற்று → kaatru)… English words written in Tamil letters come out in English
 * (லவ் → love, ஃப்ரெண்ட்ஸ் → friends, ஐ லவ் யூ → I love you).
 * Text already in English letters is left exactly as it is.
 *
 * Also "Tamil with English words" (toMixed): the Tamil stays in Tamil letters and only
 * the English words are written in English, the way songs actually mix the two.
 */

import { LOANS, RULES } from "./tanglishData.js";

const INDIC = /[ऀ-෿]/;
const TAMIL = /[஀-௿]/;

/** True if the text has letters from an Indian script that can be converted. */
export function hasIndic(text) {
  return INDIC.test(text ?? "");
}

/** True if the text has Tamil letters. */
export function hasTamil(text) {
  return TAMIL.test(text ?? "");
}

const capitalise = (s) => s.replace(/^(\s*["'(¿¡]*)([a-z])/, (_, a, b) => a + b.toUpperCase());

/** Converts one lyric line (or any text) to English letters. */
export function toLatin(text) {
  if (!text || !hasIndic(text)) return text;
  const out = hasTamil(text) ? tamilLine(text, "latin") : text;
  // Other scripts: words are runs of one script; everything else passes through.
  const rest = out.replace(/[ऀ-෿‌‍]+/g, (word) => indicWord(word));
  return capitalise(rest);
}

/** Tamil in Tamil letters, with the English words in the line written in English. */
export function toMixed(text) {
  if (!text || !hasTamil(text)) return text;
  return capitalise(tamilLine(text, "mixed"));
}

/* ---------------- Tamil ---------------- */

const VOW_IND = { "அ": "a", "ஆ": "aa", "இ": "i", "ஈ": "ii", "உ": "u", "ஊ": "uu", "எ": "e", "ஏ": "ee", "ஐ": "ai", "ஒ": "o", "ஓ": "oo", "ஔ": "au" };
const VOW_SIGN = { "ா": "aa", "ி": "i", "ீ": "ii", "ு": "u", "ூ": "uu", "ெ": "e", "ே": "ee", "ை": "ai", "ொ": "o", "ோ": "oo", "ௌ": "au" };
const T_CONS = "கஙசஜஞடணதநனபமயரறலளழவஶஷஸஹ";
const PULLI = "்";
const T_DIGITS = "௦௧௨௩௪௫௬௭௮௯";
// The usual spelling of each letter, when no learned rule says otherwise.
const C_DEFAULT = { "க": "k", "ங": "ng", "ச": "s", "ஞ": "nj", "ட": "d", "ண": "n", "த": "th", "ந": "n", "ப": "p", "ம": "m", "ய": "y", "ர": "r", "ல": "l", "வ": "v", "ழ": "zh", "ள": "l", "ற": "r", "ன": "n", "ஜ": "j", "ஷ": "sh", "ஸ": "s", "ஹ": "h", "ஶ": "sh", "ஃ": "" };
const V_DEFAULT = { a: "a", aa: "aa", i: "i", ii: "ee", u: "u", uu: "oo", e: "e", ee: "ae", ai: "ai", o: "o", oo: "o", au: "au", "": "" };

function tamilUnits(word) {
  const out = [];
  const ch = [...word];
  for (let i = 0; i < ch.length; i++) {
    const c = ch[i];
    if (T_CONS.includes(c)) {
      const n = ch[i + 1];
      let v = "a";
      if (n === PULLI) {
        v = "";
        i++;
      } else if (VOW_SIGN[n]) {
        v = VOW_SIGN[n];
        i++;
        if (ch[i + 1] === "ௗ") i++; // length mark
      }
      out.push({ c, v, ind: false });
    } else if (VOW_IND[c]) out.push({ c: null, v: VOW_IND[c], ind: true });
    else if (c === "ஃ") out.push({ c: "ஃ", v: "", ind: false });
    else if (c === "‌" || c === "‍") continue; // zero-width joiners
    else if (T_DIGITS.includes(c)) out.push({ raw: String(T_DIGITS.indexOf(c)) });
    else out.push({ raw: c });
  }
  return out;
}

const STOP = "கசடதபற";
const NASAL = "ஙஞணநனம";
const cls = (c) => (STOP.includes(c) ? "S" : NASAL.includes(c) ? "N" : "O");

const SOFT_KA = new Set(["a", "aa", "ai", "i", "u", "ee"]);

function rule(keys, fallback) {
  for (const k of keys) if (k in RULES) return RULES[k];
  return fallback;
}

/** A Tamil word in English letters, the way most people would type it. */
export function tamilWord(word) {
  const U = tamilUnits(word);
  let out = "";
  for (let i = 0; i < U.length; i++) {
    const u = U[i];
    if (u.raw != null) {
      out += u.raw;
      continue;
    }
    const p = U[i - 1];
    const n = U[i + 1];
    const start = !p || p.raw != null;
    const end = !n || n.raw != null ? "$" : "";
    const nextIsLetter = n && n.c && n.raw == null;
    if (u.c) {
      const prevDead = p && p.c && p.v === "" ? p.c : null;
      const pos = start ? "^" : prevDead ? (prevDead === u.c ? "G" : "D" + prevDead) : "V";
      const posC = start ? "^" : prevDead ? (prevDead === u.c ? "G" : "D" + cls(prevDead)) : "V";
      const dead = u.v === "" ? (nextIsLetter ? (n.c === u.c ? "+G" : "+" + n.c) : "+$") : "";
      const deadC = u.v === "" ? (nextIsLetter ? (n.c === u.c ? "+G" : "+" + cls(n.c)) : "+$") : "";
      // Song style: க between vowels is sung "g" (pogaadhae, azhagi, mugam), ன்ற is "ndr" (nandri, endru),
      // ஞ்ச is "nj" (nenjam, konjam, manjal).
      const song =
        u.c === "க" && pos === "V" && SOFT_KA.has(u.v)
          ? "g"
          : u.c === "ற" && pos === "Dன"
            ? "dr"
            : u.c === "ஞ" && dead === "+ச"
              ? "n"
              : u.c === "ச" && pos === "Dஞ"
                ? "j"
                : null;
      out += song ?? rule(
        [
          `C|${u.c}|${pos}|${dead}|${u.v}${end}`,
          `C|${u.c}|${pos}|${dead}`,
          `C|${u.c}|${posC}|${deadC}`,
          `C|${u.c}|${posC === "^" ? "^" : "x"}|${u.v === "" ? "d" : ""}`,
          `C|${u.c}`,
        ],
        C_DEFAULT[u.c]
      );
    }
    // Vowels: ோ is "o" and ே is "e" (but "ae" at the end of a word: anbae, kannae), as in song lyrics.
    if (u.v === "oo") out += "o";
    else if (u.v === "ee") out += end ? "ae" : "e";
    else {
      const ctx = u.ind ? "I" + (start ? "^" : "") : u.c;
      const next = nextIsLetter ? (n.v === "" ? "d" : "c") : n && n.ind ? "v" : "";
      out += rule(
        [`V|${u.v}|${ctx}|${end}|${next}`, `V|${u.v}|${ctx}|${end}`, `V|${u.v}|${u.ind ? ctx : "s"}|${end}`, `V|${u.v}|${u.ind ? "I" : "s"}`, `V|${u.v}`],
        V_DEFAULT[u.v]
      );
    }
  }
  return out;
}

/*
 * English words in Tamil letters. SAFE ones are always English (no Tamil word is
 * spelled that way); AMBIGUOUS ones are also Tamil words (மை is "ink", போன் is "went"),
 * so they're only taken as English next to another English word: ஐ லவ் யூ → I love you,
 * ஓ மை காட் → oh my god.
 */
const SAFE_WORDS = `லவ்=love,லவ்வர்=lover,லவ்வர்ஸ்=lovers,லவ்லி=lovely,பேபி=baby,பேபீ=baby,டார்லிங்=darling,டியர்=dear,
ஹார்ட்=heart,ஹார்ட்ஸ்=hearts,கேர்ள்=girl,கேர்ல்=girl,கேர்ள்ஸ்=girls,கேர்ல்ஸ்=girls,பாய்ஸ்=boys,பியூட்டி=beauty,ப்யூட்டி=beauty,
பியூட்டிஃபுல்=beautiful,ப்யூட்டிஃபுல்=beautiful,பியூட்டிபுல்=beautiful,க்யூட்=cute,கியூட்=cute,ஸ்வீட்=sweet,ஸ்வீட்டி=sweety,ஹனி=honey,
கிஸ்=kiss,பார்ட்டி=party,டான்ஸ்=dance,டான்சர்=dancer,டான்சிங்=dancing,டான்ஸிங்=dancing,ஸ்டைல்=style,ஸ்டைலிஷ்=stylish,சூப்பர்=super,
சூப்பர்ஸ்டார்=superstar,ஸ்டார்=star,ஸ்டார்ஸ்=stars,ஹீரோ=hero,ஹீரோயின்=heroine,ராக்=rock,ராக்ஸ்=rocks,ரவுடி=rowdy,லோக்கல்=local,லோகல்=local,
மாஸ்=mass,க்ரேஸி=crazy,கிரேஸி=crazy,க்ரேசி=crazy,கிரேசி=crazy,மேஜிக்=magic,மியூசிக்=music,மியூஸிக்=music,பீட்=beat,பீட்ஸ்=beats,
ஃபீல்=feel,பீல்=feel,ஃபீலிங்=feeling,பீலிங்=feeling,ஃபீலிங்ஸ்=feelings,பீலிங்ஸ்=feelings,ட்ரீம்=dream,டிரீம்=dream,ட்ரீம்ஸ்=dreams,
டிரீம்ஸ்=dreams,க்வீன்=queen,குயின்=queen,கிங்=king,ஏஞ்சல்=angel,ஃப்ரெண்ட்=friend,ஃபிரண்ட்=friend,பிரண்ட்=friend,ப்ரெண்ட்=friend,
ஃப்ரெண்ட்ஸ்=friends,ஃபிரண்ட்ஸ்=friends,பிரண்ட்ஸ்=friends,ப்ரெண்ட்ஸ்=friends,ஃப்ரெண்ட்ஷிப்=friendship,பிரண்ட்ஷிப்=friendship,
ஹேப்பி=happy,ஹாப்பி=happy,ப்ளீஸ்=please,பிளீஸ்=please,தேங்க்ஸ்=thanks,தேங்க்=thank,ஹலோ=hello,ஹாய்=hi,ஹே=hey,ஹேய்=hey,யெஸ்=yes,
ஓகே=okay,ஓக்கே=okay,செல்ஃபி=selfie,செல்பி=selfie,ஃபோன்=phone,மொபைல்=mobile,லைஃப்=life,லைப்=life,லைட்=light,லைட்ஸ்=lights,
நைட்=night,டைம்=time,ஃபேஸ்=face,ஸ்மைல்=smile,லிப்ஸ்=lips,டச்=touch,மிஸ்=miss,மிஸ்ஸிங்=missing,ஸாரி=sorry,குட்=good,
மார்னிங்=morning,பேட்=bad,கூல்=cool,ஹாட்=hot,ஃபயர்=fire,ப்ரிட்டி=pretty,பிரிட்டி=pretty,லேடி=lady,வேர்ல்ட்=world,சிட்டி=city,
ஸ்ட்ரீட்=street,பைக்=bike,மைக்=mic,சாங்=song,சாங்ஸ்=songs,சிங்கர்=singer,ராப்=rap,ரிதம்=rhythm,ட்யூன்=tune,மெலடி=melody,
ஜாலி=jolly,பர்த்டே=birthday,ட்ரெண்ட்=trend,ட்ரெண்டிங்=trending,சிங்கிள்=single,டபுள்=double,கிளாஸ்=class,க்ளாஸ்=class,
காலேஜ்=college,ஸ்கூல்=school,எக்ஸாம்=exam,சான்ஸ்=chance,கிஃப்ட்=gift,கிப்ட்=gift,ரோஸ்=rose,ஃப்ளவர்=flower,கலர்=colour,
கலர்ஃபுல்=colourful,போட்டோ=photo,ஃபோட்டோ=photo,வீடியோ=video,ஃபேன்=fan,ஃபேன்ஸ்=fans,க்ரஷ்=crush,டேட்=date,டேட்டிங்=dating,
வைஃப்=wife,ஹஸ்பண்ட்=husband,ஃபேமிலி=family,பேமிலி=family,மம்மி=mummy,டாடி=daddy,அங்கிள்=uncle,ஆன்ட்டி=aunty,ஆண்ட்டி=aunty,
பிரதர்=brother,ப்ரதர்=brother,சிஸ்டர்=sister,ப்ரோ=bro,ஃபிகர்=figure,பிகர்=figure,டென்ஷன்=tension,என்ஜாய்=enjoy,எஞ்சாய்=enjoy,
ஃபன்=fun,ஃபுல்=full,ஃப்ரீ=free,ஃபைட்=fight,பவர்=power,டேஞ்சர்=danger,சிம்பிள்=simple,ஸ்மார்ட்=smart,ஹேண்ட்சம்=handsome,
வெல்கம்=welcome,கமான்=come on,காட்=god,வொய்=why,திஸ்=this,வாட்=what,யூ=you,அண்ட்=and,ஆஃப்=of,இஸ்=is,இட்=it,ஜஸ்ட்=just,
ஒன்லி=only,வாண்ட்=want,டோன்ட்=don't,டோண்ட்=don't,கான்ட்=can't,நெவர்=never,ஃபாரெவர்=forever,பாரெவர்=forever,டுகெதர்=together,
அலோன்=alone,லோன்லி=lonely,ப்ரோக்கன்=broken,ப்ரேக்=break,பிரேக்=break,ப்ரேக்கப்=breakup,பிரேக்கப்=breakup,மூட்=mood,டுநைட்=tonight,
ஷேக்=shake,மூவ்=move,ஷை=shy,லெட்ஸ்=let's,மேன்=man,யுவர்=your,யூர்=your,மைன்=mine,ஹர்=her,ஹிம்=him,ஷீ=she,கேன்=can,மேக்=make,
டேக்=take,கிவ்=give,டெல்=tell,லுக்=look,மெசேஜ்=message,சாட்=chat,ஸ்டேட்டஸ்=status,இன்ஸ்டா=insta,ரீல்ஸ்=reels,ஆன்லைன்=online,
ஆஃப்லைன்=offline,வைஃபை=wifi,லைக்=like,லைக்ஸ்=likes,ஷேர்=share,பிங்க்=pink,ப்ளூ=blue,ப்ளாக்=black,வைட்=white,ரெட்=red,
கோல்ட்=gold,சில்வர்=silver,டைமண்ட்=diamond,மூன்=moon,ஸ்கை=sky,ரெயின்=rain,ஸ்னோ=snow,பீச்=beach,டிராவல்=travel,ஜர்னி=journey,
ஹோம்=home,ரூம்=room,விண்டோ=window,ஷாப்பிங்=shopping,ட்ரெஸ்=dress,டிரஸ்=dress,ஷர்ட்=shirt,வாட்ச்=watch,மேக்கப்=makeup,
லிப்ஸ்டிக்=lipstick,சாக்லேட்=chocolate,ஐஸ்கிரீம்=ice cream,கேக்=cake,பீட்சா=pizza,பர்கர்=burger,காஃபி=coffee,ஜூஸ்=juice,
கிளப்=club,டிஜே=DJ,லேட்=late,வில்லன்=villain,ஆக்ஷன்=action,சீன்=scene,ஷூட்டிங்=shooting,கேமரா=camera,ஷோ=show,டிவி=TV,
வின்னர்=winner,ப்ராப்ளம்=problem,பிராப்ளம்=problem,பிளான்=plan,ப்ளான்=plan,ஐடியா=idea,சீக்ரெட்=secret,சர்ப்ரைஸ்=surprise,
ஷாக்=shock,ரியல்=real,ஃபேக்=fake,ட்ரூ=true,ட்ரஸ்ட்=trust,ப்ராமிஸ்=promise,பிராமிஸ்=promise,ஹக்=hug,சார்=sir,மேடம்=madam,
டாக்டர்=doctor,டீச்சர்=teacher,ஆபீஸ்=office,ஆஃபீஸ்=office,வொர்க்=work,ஜாப்=job,சேலரி=salary,மனி=money,கேஷ்=cash,ரிச்=rich,
வாவ்=wow,ஃபிளவர்=flower,ஃப்ளைட்=flight,ரிங்=ring,ரிங்டோன்=ringtone,ஹேர்=hair,ஐஸ்க்ரீம்=ice cream`;
const AMBIGUOUS_WORDS = `ஐ=I,மை=my,பை=bye,போன்=phone,கோ=go,பாய்=boy,சாரி=sorry,சில்=chill,மீ=me,ஆம்=am,இன்=in,ஆன்=on,தி=the,டு=to,
ஆல்=all,சோ=so,ஒன்=one,மோர்=more,நோ=no,எவர்=ever,வீ=we,ஆர்=are,வில்=will,கால்=call,கோல்=goal,வின்=win,பாடி=body,நீட்=need,
கார்=car,டே=day,ஓ=oh,ஐஸ்=eyes`;

const parse = (s) => new Map(s.split(",").map((e) => e.trim().split("=")).filter((p) => p.length === 2 && p[0]));
const SAFE = parse(SAFE_WORDS);
const AMBIGUOUS = parse(AMBIGUOUS_WORDS);
const DATA_LOANS = parse(LOANS);
// Letters only used for borrowed words (ஜ ஷ ஸ ஹ ஶ ஃ), and endings no Tamil word has
// (a hard consonant with no vowel: புக், லைட், டச்) — signs a data-learned loanword is English.
const LOAN_SIGNS = /[ஜஷஸஹஶஃ]|[கசடதபற]்$/;

const SUFFIX_VOWELS = { "": "a", "ா": "aa", "ி": "i", "ீ": "ee", "ு": "u", "ூ": "oo", "ெ": "e", "ே": "ae", "ை": "ai", "ொ": "o", "ோ": "o" };

/** The English spelling of a Tamil-letter word, if it's an English word ({ en, safe }). */
function englishFor(word, mode) {
  const direct = (w) => {
    if (SAFE.has(w)) return { en: SAFE.get(w), safe: true };
    if (AMBIGUOUS.has(w)) return { en: AMBIGUOUS.get(w), safe: false };
    if (DATA_LOANS.has(w) && (mode === "latin" || LOAN_SIGNS.test(w))) return { en: DATA_LOANS.get(w), safe: true };
    return null;
  };
  const hit = direct(word);
  if (hit) return hit;
  const chars = [...word];
  // Plural: ஃப்ரெண்ட்ஸ் → friends
  if (word.endsWith("ஸ்") && chars.length > 3) {
    const stem = direct(chars.slice(0, -2).join(""));
    if (stem?.safe) return { en: stem.en + "s", safe: true };
  }
  // A Tamil vowel added to the English word: லவ்வு → love-u, ஸ்டைலு → style-u, சூப்பரா → super-aa
  const last = chars.at(-1);
  const vowel = SUFFIX_VOWELS[last] != null && last !== "" ? last : T_CONS.includes(last) ? "" : null;
  if (vowel != null && chars.length > 2) {
    const body = vowel ? chars.slice(0, -1) : chars;
    const cons = body.at(-1);
    if (T_CONS.includes(cons)) {
      // Doubled: லவ் + வு; or the English word's last consonant takes the vowel: ஸ்டைல் → ஸ்டைலு
      const doubled = body.length > 2 && body.at(-2) === PULLI && body.at(-3) === cons ? body.slice(0, -1).join("") : null;
      const stems = [doubled, body.join("") + PULLI].filter(Boolean);
      for (const s of stems) {
        const stem = direct(s);
        if (stem?.safe && s.length >= 3) return { en: `${stem.en}-${SUFFIX_VOWELS[vowel]}`, safe: true };
      }
    }
  }
  return null;
}

/**
 * One line of Tamil: in English letters ("latin"), or in Tamil letters with the
 * English words in English ("mixed").
 */
function tamilLine(text, mode) {
  const tokens = [];
  const re = /([஀-௿‌‍]+)|([A-Za-z][A-Za-z']*)|([\s\S])/g;
  let m;
  while ((m = re.exec(text))) {
    if (m[1]) tokens.push({ kind: "ta", text: m[1], hit: englishFor(m[1], mode) });
    else if (m[2]) tokens.push({ kind: "en", text: m[2] });
    else tokens.push({ kind: "gap", text: m[3] });
  }
  const words = tokens.filter((t) => t.kind !== "gap");
  const english = words.map((t) => t.kind === "en" || !!t.hit?.safe);
  // Words that are English or Tamil depending on their neighbours (two passes, so
  // "ஐ ஆம் சாரி" next to an English word reads "I am sorry").
  for (let pass = 0; pass < 2; pass++) {
    words.forEach((t, i) => {
      if (english[i] || !t.hit) return;
      if (english[i - 1] || english[i + 1]) english[i] = true;
    });
  }
  words.forEach((t, i) => (t.english = english[i] && t.kind === "ta" && !!t.hit));
  return tokens
    .map((t) => {
      if (t.kind !== "ta") return t.text;
      if (t.english) return t.hit.en;
      return mode === "latin" ? tamilWord(t.text) : t.text;
    })
    .join("");
}

/* ---------------- other Indian scripts ---------------- */

// Unicode lays out the Indian scripts in parallel; offsets within each block.
const BLOCKS = [
  { base: 0x0900, north: true }, // Devanagari (Hindi, Marathi)
  { base: 0x0980, north: true }, // Bengali
  { base: 0x0a00, north: true }, // Gurmukhi (Punjabi)
  { base: 0x0a80, north: true }, // Gujarati
  { base: 0x0b00, north: true }, // Odia
  { base: 0x0c00, north: false }, // Telugu
  { base: 0x0c80, north: false }, // Kannada
  { base: 0x0d00, north: false }, // Malayalam
];

const V_IND = { 0x05: "a", 0x06: "aa", 0x07: "i", 0x08: "ee", 0x09: "u", 0x0a: "oo", 0x0b: "ri", 0x0c: "li", 0x0d: "e", 0x0e: "e", 0x0f: "e", 0x10: "ai", 0x11: "o", 0x12: "o", 0x13: "o", 0x14: "au" };
const V_SIGN = { 0x3e: "aa", 0x3f: "i", 0x40: "ee", 0x41: "u", 0x42: "oo", 0x43: "ri", 0x44: "ri", 0x45: "e", 0x46: "e", 0x47: "e", 0x48: "ai", 0x49: "o", 0x4a: "o", 0x4b: "o", 0x4c: "au", 0x57: "au" };
const CONS = {
  0x15: "k", 0x16: "kh", 0x17: "g", 0x18: "gh", 0x19: "n",
  0x1a: "ch", 0x1b: "chh", 0x1c: "j", 0x1d: "jh", 0x1e: "n",
  0x1f: "t", 0x20: "th", 0x21: "d", 0x22: "dh", 0x23: "n",
  0x24: "t", 0x25: "th", 0x26: "d", 0x27: "dh", 0x28: "n", 0x29: "n",
  0x2a: "p", 0x2b: "ph", 0x2c: "b", 0x2d: "bh", 0x2e: "m",
  0x2f: "y", 0x30: "r", 0x31: "r", 0x32: "l", 0x33: "l", 0x34: "zh", 0x35: "v",
  0x36: "sh", 0x37: "sh", 0x38: "s", 0x39: "h",
  0x58: "q", 0x59: "kh", 0x5a: "gh", 0x5b: "z", 0x5c: "r", 0x5d: "rh", 0x5e: "f", 0x5f: "y",
};
// Malayalam "chillu" letters: consonants with no vowel.
const CHILLU = { 0x0d7a: "n", 0x0d7b: "n", 0x0d7c: "r", 0x0d7d: "l", 0x0d7e: "l", 0x0d7f: "k", 0x0d54: "m", 0x0d55: "y", 0x0d56: "zh" };
const NUKTA = 0x3c;
const VIRAMA = 0x4d;

function indicWord(word) {
  const cps = [...word].map((c) => c.codePointAt(0));
  const block = BLOCKS.find((b) => cps[0] >= b.base && cps[0] < b.base + 0x80);
  if (!block) return word;
  const south = !block.north;
  const long = (v) => v;
  // North Indian spelling keeps long vowels inside a word (jaan, jeena) but not at the end (tera, teri).
  const shorten = (v) => v.replace(/aa$/, "a").replace(/ee$/, "i").replace(/oo$/, "u");

  const parts = []; // { text, inherent: bool }
  let double = false; // Gurmukhi addak: doubles the next consonant
  for (let i = 0; i < cps.length; i++) {
    const cp = cps[i];
    if (CHILLU[cp]) {
      parts.push({ text: CHILLU[cp] });
      continue;
    }
    const off = cp - block.base;
    if (off < 0 || off >= 0x80) {
      parts.push({ text: String.fromCodePoint(cp) });
      continue;
    }
    if (block.base === 0x0a00 && off === 0x71) {
      double = true;
      continue;
    }
    if (block.base === 0x0a00 && off === 0x70) {
      parts.push({ text: "n" }); // tippi
      continue;
    }
    if (off >= 0x66 && off <= 0x6f) {
      parts.push({ text: String(off - 0x66) });
      continue;
    }
    if (CONS[off]) {
      let c = CONS[off];
      let j = i + 1;
      if (cps[j] - block.base === NUKTA) {
        c = { j: "z", ph: "f", k: "q", kh: "kh", g: "gh", d: "r", dh: "rh" }[c] ?? c;
        j++;
      }
      if (south && off === 0x24) c = "th"; // Telugu/Kannada/Malayalam dental t
      if (double) {
        c = c[0] + c;
        double = false;
      }
      const nextOff = cps[j] - block.base;
      if (nextOff === VIRAMA) {
        parts.push({ text: c });
        i = j;
      } else if (V_SIGN[nextOff]) {
        parts.push({ text: c + long(V_SIGN[nextOff]) });
        i = j;
      } else {
        parts.push({ text: c, inherent: true });
        i = j - 1;
      }
      continue;
    }
    if (V_IND[off]) {
      parts.push({ text: long(V_IND[off]) });
      continue;
    }
    if (off === 0x02 || off === 0x01) {
      // anusvara / candrabindu: "n" ("m" before p, b, m)
      const nextOff = cps[i + 1] - block.base;
      parts.push({ text: [0x2a, 0x2b, 0x2c, 0x2d, 0x2e].includes(nextOff) ? "m" : "n" });
      continue;
    }
    if (off === 0x03) {
      parts.push({ text: "h" });
      continue;
    }
    // other marks (avagraha, length marks…): drop
  }
  // North Indian languages drop the final "a" of longer words: dil, ishq, pyaar.
  const syllables = parts.filter((p) => p.inherent || /[aeiou]/.test(p.text)).length;
  return parts
    .map((p, i) => {
      const last = i === parts.length - 1;
      if (!p.inherent) return last && !south ? shorten(p.text) : p.text;
      if (last && !south && syllables > 1) return p.text;
      return p.text + "a";
    })
    .join("");
}
