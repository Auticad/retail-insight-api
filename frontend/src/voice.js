// Assistente vocale con la Web Speech API del browser: nessuna chiave, nessun costo, nessuna libreria.
// Attenzione alla privacy: in Chrome la dettatura invia l'audio ai server del produttore del browser.

const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;

export const canListen = Boolean(Recognition);
export const canSpeak = 'speechSynthesis' in window;

export function startListening({ onText, onEnd, onError }) {
  if (!Recognition) return null;
  const rec = new Recognition();
  rec.lang = 'it-IT';
  rec.interimResults = true;
  rec.continuous = false;
  rec.maxAlternatives = 1;
  rec.onresult = (e) => {
    let text = '';
    for (const r of e.results) text += r[0].transcript;
    onText(text, e.results[e.results.length - 1].isFinal);
  };
  rec.onerror = (e) => onError?.(e.error);
  rec.onend = () => onEnd?.();
  rec.start();
  return rec;
}

function italianVoice() {
  const voices = window.speechSynthesis.getVoices();
  return voices.find((v) => v.lang === 'it-IT') || voices.find((v) => v.lang?.startsWith('it')) || null;
}

export function speak(text, { onEnd } = {}) {
  if (!canSpeak || !text) return;
  window.speechSynthesis.cancel();
  const u = new SpeechSynthesisUtterance(text.slice(0, 4000));
  u.lang = 'it-IT';
  const v = italianVoice();
  if (v) u.voice = v;
  u.rate = 1;
  u.onend = () => onEnd?.();
  u.onerror = () => onEnd?.();
  window.speechSynthesis.speak(u);
}

export function stopSpeaking() {
  if (canSpeak) window.speechSynthesis.cancel();
}
