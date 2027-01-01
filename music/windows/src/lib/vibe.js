/*
 * What kind of song it is, for the figure that dances to it: love | fire | party | sad | calm, or ""
 * when nothing says so (then the beat does). From its genre, its names and its words, in English, Tamil
 * and Hindi. (Android: words/Vibe.kt; both are checked with music/cloud/vibe-check.json.)
 */
const FIRE = /phonk|\bfunk\b|montagem|automotivo|mandel[aã]o|mtg\b|brazil(ian)? (funk|phonk)|\b(drift|drill|trap|rap|hip[ -]?hop|metal|hardcore|dubstep|hard ?style|rage|beast|villain|gangsta|war|fire song|mass|theri|veriya|sambavam|thara local|maari|rowdy|sigma)\b|\b(bgm|theme)\b.*\b(mass|rage|villain|hero|war)\b|தெறி|மாஸ்|சம்பவம்/i;
const LOVE = /\b(love|romance|romantic|kaa?dha?l\w*|kaa?thal\w*|ishq\w*|pyaa?r\w*|mohabbat\w*|aashiqu?i\w*|valentine|kanmani|anbe|anbae|uyire|uyirae|nenj\w+|idhayam|dil|sanam|jaana?|heart|hearts|kiss|crush|darling|sweetheart|perfect|my girl|sollitalea)\b|காதல்|அன்பே|உயிரே|நெஞ்ச|இதய|கண்மணி|प्यार|इश्क|मोहब्बत|दिल/i;
const PARTY = /\b(party|dance|disco|edm|house|club|kuthu\w*|koothu\w*|gaana|gana|folk|item|remix|dj|bhangra|garba|dandiya|festival|celebration|dappankuthu|jolly|galatta|kacheri|kalakki)\b|குத்து|கானா|ஆட்டம்/i;
const CALM = /\b(lo-?fi|chill\w*|acoustic|ambient|piano|instrumental|sleep|rain|slowed|melody|carnatic|classical|lullaby|soft|thaalaattu|thalattu|devotional|bhajan)\b|தாலாட்டு/i;
const SAD = /\b(sad|lonely|alone|cry|crying|tears?|broken|goodbye|breakup|heartbreak|judaa?i|bewafa|soga\w*|kanneer|pirivu|valiye|missing you|without you)\b|கண்ணீர்|பிரிவு|வலியே|சோக/i;
/** Words that make a song a love song when they come often. */
const FOND = /\b(love|loves|loving|lover|baby|heart|kiss|darling|forever|beautiful|hold me|my dear|kaa?dha?l\w*|kaa?thal\w*|anb(u|e|ae|il)\b|uyir\w*|nenj\w*|idhaya\w*|kanm\w+|kannae|azhag\w*|ishq\w*|pyaa?r\w*|dil|jaana?|sanam|mohabbat\w*|saath)\b|காதல|அன்ப|உயிர|நெஞ்ச|இதய|கண்மண|அழக|முத்த|प्यार|इश्क|दिल|जान/gi;
const HURT = /\b(cry|crying|tears?|goodbye|lonely|alone|broken|hurts?|miss you|lost you|without you|kanneer|pirivu|vali|tanha\w*|judaa?i)\b|கண்ணீர|பிரிவ|வலி|தனிமை|तन्हा|आँसू|जुदा/gi;

/** `words`: its lyrics, when they're known. */
export function vibeOf({ title = "", artist = "", album = "", genre = "" }, words = "") {
  // (What it's called counts more than what it's filed under.)
  if (FIRE.test(`${title} ${album} ${genre} ${artist}`)) return "fire";
  const t = `${title} ${genre}`;
  if (SAD.test(t)) return "sad";
  if (LOVE.test(t)) return "love";
  if (PARTY.test(t)) return "party";
  const n = words.split(/\s+/).length;
  if (n > 30) {
    const dear = ((words.match(FOND) || []).length * 100) / n, hurt = ((words.match(HURT) || []).length * 100) / n;
    if (hurt > 1.6 && hurt > dear) return "sad";
    if (dear > 1.5) return "love";
  }
  return CALM.test(t) ? "calm" : "";
}
