/*
 * Corrections applied to each finished dictation phrase (Whisper and Azure alike) before it reaches the answer: plain
 * rules, no AI call, instant. Complexity said aloud ("Big O of n squared") is written as it would be typed (O(n²));
 * the rules fire only on "O of" / "Big O of" (or Whisper's "0 of" before an expression that is clearly complexity),
 * which ordinary speech doesn't say. Misheard technical words are not rewritten: the Whisper prompt does most of that
 * work, and the interviewer reads through the rest.
 */

// --- Complexity notation ---------------------------------------------------------------------------------------

const VARIABLE = /^[nmkvewhrcl]$/;
const NUMBER: Record<string, string> = { zero: '0', one: '1', two: '2', three: '3', four: '4' };
/** Words a complexity expression is made of; the first other word ends it. */
const TERM = String.raw`(?:[nmkvewhrcl]|\d+|[nmk][²³]|[nmk]\^\d|\d\^[nmk]|zero|one|two|three|four|log|of|squared|cubed|`
  + String.raw`plus|times|to|the|power|end|factorial)(?![\w²³^])`;
/** "Big O of …", "O of …", and Whisper's "0 of …" (taken only when what follows is clearly complexity). */
const COMPLEXITY = new RegExp(String.raw`\b(big\s+)?([o0])\s+of\s+(${TERM}(?:[\s,]+${TERM})*)`, 'gi');
const SUPERSCRIPT: Record<string, string> = { n: 'ⁿ', m: 'ᵐ', k: 'ᵏ', '2': '²', '3': '³' };

/**
 * Writes the leading words of a complexity expression as notation. `used` is how many words it took, up to its last
 * operand, so a dangling "plus" or the rest of the sentence is left as it was; null when they make no expression.
 */
function notation(words: string[]): { text: string; used: number } | null {
  let out = '';
  let used = 0;
  let i = 0;
  const at = (offset = 0) => words[i + offset];
  while (i < words.length) {
    const word = at();
    if (VARIABLE.test(word) || /^\d+$/.test(word) || word in NUMBER) {
      let term = NUMBER[word] ?? word;
      i++;
      // "2 to the n", "2 to the power of n", and Whisper's "2 to the end"
      if (at() === 'to' && at(1) === 'the') {
        let skip = 2;
        if (at(skip) === 'power' && at(skip + 1) === 'of') skip += 2;
        const power = at(skip) === 'end' ? 'n' : NUMBER[at(skip)] ?? at(skip);
        if (power && SUPERSCRIPT[power]) {
          term += SUPERSCRIPT[power];
          i += skip + 1;
        }
      }
      if (at() === 'squared') { term += '²'; i++; } else if (at() === 'cubed') { term += '³'; i++; }
      if (at() === 'factorial') { term += '!'; i++; }
      out += term;
      used = i;
    } else if (/^[nmk][²³]$/.test(word) || /^[nmk]\^\d$/.test(word) || /^\d\^[nmk]$/.test(word)) {
      const [base, power] = word.split('^');
      out += power ? base + (SUPERSCRIPT[power] ?? `^${power}`) : word;
      i++;
      used = i;
    } else if (word === 'log' && !/log $/.test(out)) {
      i++;
      if (at() === 'of') i++;
      out += out && !/[+·] $|\($/.test(out) ? ' log ' : 'log ';
    } else if ((word === 'plus' || word === 'times') && used === i && out) {
      out += word === 'plus' ? ' + ' : '·';
      i++;
    } else {
      break;
    }
  }
  if (!used) return null;
  if (used < i) return notation(words.slice(0, used)); // drop what followed the last operand ("O of n plus")
  return { text: out.trim(), used };
}

function fixComplexity(text: string, corrections: Correction[]): string {
  return text.replace(COMPLEXITY, (match: string, big: string | undefined, o: string, expression: string) => {
    const parts = expression.split(/([\s,]+)/); // words at even indices, separators between
    const written = notation(parts.filter((_, k) => k % 2 === 0).map((w) => w.toLowerCase()));
    if (!written) return match;
    // Whisper's "0 of …" is complexity only when it says so (a variable or a log), never "0 of 2 replicas".
    if (o === '0' && !big && !/[nmkvewhrclⁿᵐᵏ]|log/.test(written.text)) return match;
    const rest = parts.slice(written.used * 2 - 1).join('');
    const fixed = `O(${written.text})`;
    corrections.push({ heard: match.slice(0, match.length - rest.length), written: fixed });
    return fixed + rest;
  });
}

// --- Entry point --------------------------------------------------------------------------------------------------

/** One change made to a phrase: what dictation wrote and what it became. */
export interface Correction {
  heard: string;
  written: string;
}

/** Corrects one finished dictation phrase; `corrections` lists what was changed. */
export function correctDictation(text: string): { text: string; corrections: Correction[] } {
  const corrections: Correction[] = [];
  return { text: fixComplexity(text, corrections), corrections };
}

export const fixDictation = (text: string) => correctDictation(text).text;
