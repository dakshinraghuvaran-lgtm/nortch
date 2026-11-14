import { useEffect, useReducer } from "react";

// Mock playlist — swap for real media-session data later.
export const PLAYLIST = [
  { title: "Flute of Vrindavan", artist: "Yamuna Tide", duration: 214, hue: 275 },
  { title: "Radhe Radhe", artist: "Gopi Choir", duration: 187, hue: 300 },
  { title: "Moonlit Raas", artist: "Madhuvan Strings", duration: 243, hue: 255 },
  { title: "Govardhan Dawn", artist: "Kesariya Ensemble", duration: 198, hue: 35 },
  { title: "Peacock Feather", artist: "Shyam Sundar", duration: 226, hue: 190 },
];

const initial = { index: 0, position: 42, playing: false, liked: false };

function reducer(s, a) {
  const len = PLAYLIST.length;
  switch (a.type) {
    case "toggle":
      return { ...s, playing: !s.playing };
    case "next":
      return { ...s, index: (s.index + 1) % len, position: 0, liked: false };
    case "prev":
      return s.position > 3
        ? { ...s, position: 0 }
        : { ...s, index: (s.index - 1 + len) % len, position: 0, liked: false };
    case "tick": {
      const p = s.position + 1;
      return p >= PLAYLIST[s.index].duration
        ? { ...s, index: (s.index + 1) % len, position: 0, liked: false }
        : { ...s, position: p };
    }
    case "seek":
      return { ...s, position: Math.round(a.fraction * PLAYLIST[s.index].duration) };
    case "like":
      return { ...s, liked: !s.liked };
    default:
      return s;
  }
}

export function useMusicMock() {
  const [s, dispatch] = useReducer(reducer, initial);

  useEffect(() => {
    if (!s.playing) return;
    const id = setInterval(() => dispatch({ type: "tick" }), 1000);
    return () => clearInterval(id);
  }, [s.playing]);

  return {
    ...s,
    track: PLAYLIST[s.index],
    toggle: () => dispatch({ type: "toggle" }),
    next: () => dispatch({ type: "next" }),
    prev: () => dispatch({ type: "prev" }),
    seek: (fraction) => dispatch({ type: "seek", fraction }),
    toggleLike: () => dispatch({ type: "like" }),
  };
}

export function secs(n) {
  return `${Math.floor(n / 60)}:${String(Math.floor(n % 60)).padStart(2, "0")}`;
}
