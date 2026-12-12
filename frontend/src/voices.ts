/**
 * The Azure voices an interviewer can have, by accent: English-speaking regions use that region's English voice,
 * other origins a native multilingual voice reading English (which gives the accent). Mirrors the backend's
 * `interviewer/VoiceCatalog`, from which Nikolai and MCP clients pick a voice matching the interviewer's gender and
 * origin; keep both in step.
 */
export const VOICES = [
  { id: 'en-US-AndrewNeural', accent: 'US English', label: 'Andrew · US English · male voice' },
  { id: 'en-US-BrianNeural', accent: 'US English', label: 'Brian · US English · male voice' },
  { id: 'en-US-GuyNeural', accent: 'US English', label: 'Guy · US English · male voice' },
  { id: 'en-US-DavisNeural', accent: 'US English', label: 'Davis · US English · male voice' },
  { id: 'en-US-AvaNeural', accent: 'US English', label: 'Ava · US English · female voice' },
  { id: 'en-US-EmmaNeural', accent: 'US English', label: 'Emma · US English · female voice' },
  { id: 'en-US-JennyNeural', accent: 'US English', label: 'Jenny · US English · female voice' },
  { id: 'en-US-AriaNeural', accent: 'US English', label: 'Aria · US English · female voice' },
  { id: 'en-GB-RyanNeural', accent: 'British English', label: 'Ryan · British English · male voice' },
  { id: 'en-GB-ThomasNeural', accent: 'British English', label: 'Thomas · British English · male voice' },
  { id: 'en-GB-SoniaNeural', accent: 'British English', label: 'Sonia · British English · female voice' },
  { id: 'en-GB-LibbyNeural', accent: 'British English', label: 'Libby · British English · female voice' },
  { id: 'en-AU-WilliamNeural', accent: 'Australian English', label: 'William · Australian English · male voice' },
  { id: 'en-AU-NatashaNeural', accent: 'Australian English', label: 'Natasha · Australian English · female voice' },
  { id: 'en-CA-LiamNeural', accent: 'Canadian English', label: 'Liam · Canadian English · male voice' },
  { id: 'en-CA-ClaraNeural', accent: 'Canadian English', label: 'Clara · Canadian English · female voice' },
  { id: 'en-IE-ConnorNeural', accent: 'Irish English', label: 'Connor · Irish English · male voice' },
  { id: 'en-IE-EmilyNeural', accent: 'Irish English', label: 'Emily · Irish English · female voice' },
  { id: 'en-NZ-MitchellNeural', accent: 'New Zealand English', label: 'Mitchell · New Zealand English · male voice' },
  { id: 'en-NZ-MollyNeural', accent: 'New Zealand English', label: 'Molly · New Zealand English · female voice' },
  { id: 'en-ZA-LukeNeural', accent: 'South African English', label: 'Luke · South African English · male voice' },
  { id: 'en-ZA-LeahNeural', accent: 'South African English', label: 'Leah · South African English · female voice' },
  { id: 'en-IN-Arjun:DragonHDLatestNeural', accent: 'Indian English', label: 'Arjun HD · Indian English · male voice' },
  { id: 'en-IN-Dhruv:MAI-Voice-2.1', accent: 'Indian English', label: 'Dhruv HD · Indian English · male voice' },
  { id: 'en-IN-ArjunIndicNeural', accent: 'Indian English', label: 'Arjun Indic · Indian English · male voice' },
  { id: 'en-IN-AaravNeural', accent: 'Indian English', label: 'Aarav · Indian English · male voice' },
  { id: 'en-IN-KunalNeural', accent: 'Indian English', label: 'Kunal · Indian English · male voice' },
  { id: 'en-IN-RehaanNeural', accent: 'Indian English', label: 'Rehaan · Indian English · male voice' },
  { id: 'en-IN-Neerja:DragonHDLatestNeural', accent: 'Indian English', label: 'Neerja HD · Indian English · female voice' },
  { id: 'en-IN-Meera:DragonHDLatestNeural', accent: 'Indian English', label: 'Meera HD · Indian English · female voice' },
  { id: 'en-IN-Lavanya:DragonHDLatestNeural', accent: 'Indian English', label: 'Lavanya HD · Indian English · female voice' },
  { id: 'en-IN-Diya:DragonHDLatestNeural', accent: 'Indian English', label: 'Diya HD · Indian English · female voice' },
  { id: 'en-IN-Priya:MAI-Voice-2.1', accent: 'Indian English', label: 'Priya HD · Indian English · female voice' },
  { id: 'en-IN-AartiIndicNeural', accent: 'Indian English', label: 'Aarti Indic · Indian English · female voice' },
  { id: 'en-IN-AnanyaNeural', accent: 'Indian English', label: 'Ananya · Indian English · female voice' },
  { id: 'en-IN-NeerjaNeural', accent: 'Indian English', label: 'Neerja · Indian English · female voice' },
  { id: 'en-NG-AbeoNeural', accent: 'Nigerian English', label: 'Abeo · Nigerian English · male voice' },
  { id: 'en-NG-EzinneNeural', accent: 'Nigerian English', label: 'Ezinne · Nigerian English · female voice' },
  { id: 'en-KE-ChilembaNeural', accent: 'Kenyan English', label: 'Chilemba · Kenyan English · male voice' },
  { id: 'en-KE-AsiliaNeural', accent: 'Kenyan English', label: 'Asilia · Kenyan English · female voice' },
  { id: 'en-TZ-ElimuNeural', accent: 'Tanzanian English', label: 'Elimu · Tanzanian English · male voice' },
  { id: 'en-TZ-ImaniNeural', accent: 'Tanzanian English', label: 'Imani · Tanzanian English · female voice' },
  { id: 'en-SG-WayneNeural', accent: 'Singaporean English', label: 'Wayne · Singaporean English · male voice' },
  { id: 'en-SG-LunaNeural', accent: 'Singaporean English', label: 'Luna · Singaporean English · female voice' },
  { id: 'en-PH-JamesNeural', accent: 'Filipino English', label: 'James · Filipino English · male voice' },
  { id: 'en-PH-RosaNeural', accent: 'Filipino English', label: 'Rosa · Filipino English · female voice' },
  { id: 'en-HK-SamNeural', accent: 'Hong Kong English', label: 'Sam · Hong Kong English · male voice' },
  { id: 'en-HK-YanNeural', accent: 'Hong Kong English', label: 'Yan · Hong Kong English · female voice' },
  { id: 'zh-CN-Wei:MAI-Voice-2.1', accent: 'Chinese-accented English', label: 'Wei HD · Chinese-accented English · male voice' },
  { id: 'zh-CN-Bo:MAI-Voice-2.1', accent: 'Chinese-accented English', label: 'Bo HD · Chinese-accented English · male voice' },
  { id: 'zh-CN-Mei:MAI-Voice-2.1', accent: 'Chinese-accented English', label: 'Mei HD · Chinese-accented English · female voice' },
  { id: 'zh-CN-Lan:MAI-Voice-2.1', accent: 'Chinese-accented English', label: 'Lan HD · Chinese-accented English · female voice' },
  { id: 'ko-KR-Junho:MAI-Voice-2.1', accent: 'Korean-accented English', label: 'Junho HD · Korean-accented English · male voice' },
  { id: 'ko-KR-Haena:MAI-Voice-2.1', accent: 'Korean-accented English', label: 'Haena HD · Korean-accented English · female voice' },
  { id: 'ja-JP-Masaru:DragonHDLatestNeural', accent: 'Japanese-accented English', label: 'Masaru HD · Japanese-accented English · male voice' },
  { id: 'ja-JP-Nanami:DragonHDLatestNeural', accent: 'Japanese-accented English', label: 'Nanami HD · Japanese-accented English · female voice' },
  { id: 'vi-VN-Grant:MAI-Voice-2.1', accent: 'Vietnamese-accented English', label: 'Grant HD · Vietnamese-accented English · male voice' },
  { id: 'vi-VN-Harper:MAI-Voice-2.1', accent: 'Vietnamese-accented English', label: 'Harper HD · Vietnamese-accented English · female voice' },
  { id: 'th-TH-Krit:MAI-Voice-2.1', accent: 'Thai-accented English', label: 'Krit HD · Thai-accented English · male voice' },
  { id: 'th-TH-Harper:MAI-Voice-2.1', accent: 'Thai-accented English', label: 'Harper HD · Thai-accented English · female voice' },
  { id: 'id-ID-Ardi:DragonHDLatestNeural', accent: 'Indonesian-accented English', label: 'Ardi HD · Indonesian-accented English · male voice' },
  { id: 'id-ID-Gadis:DragonHDLatestNeural', accent: 'Indonesian-accented English', label: 'Gadis HD · Indonesian-accented English · female voice' },
  { id: 'es-MX-Alejo:MAI-Voice-2.1', accent: 'Latin American Spanish-accented English', label: 'Alejo HD · Latin American Spanish-accented English · male voice' },
  { id: 'es-MX-Valeria:MAI-Voice-2.1', accent: 'Latin American Spanish-accented English', label: 'Valeria HD · Latin American Spanish-accented English · female voice' },
  { id: 'es-ES-Tristan:DragonHDLatestNeural', accent: 'Spanish-accented English (Spain)', label: 'Tristan HD · Spanish-accented English (Spain) · male voice' },
  { id: 'es-ES-Marta:MAI-Voice-2.1', accent: 'Spanish-accented English (Spain)', label: 'Marta HD · Spanish-accented English (Spain) · female voice' },
  { id: 'pt-BR-Pedro:MAI-Voice-2.1', accent: 'Brazilian Portuguese-accented English', label: 'Pedro HD · Brazilian Portuguese-accented English · male voice' },
  { id: 'pt-BR-Luana:MAI-Voice-2.1', accent: 'Brazilian Portuguese-accented English', label: 'Luana HD · Brazilian Portuguese-accented English · female voice' },
  { id: 'fr-FR-Marc:MAI-Voice-2.1', accent: 'French-accented English', label: 'Marc HD · French-accented English · male voice' },
  { id: 'fr-FR-Soleil:MAI-Voice-2.1', accent: 'French-accented English', label: 'Soleil HD · French-accented English · female voice' },
  { id: 'de-DE-Klaus:MAI-Voice-2.1', accent: 'German-accented English', label: 'Klaus HD · German-accented English · male voice' },
  { id: 'de-DE-Florian:DragonHDLatestNeural', accent: 'German-accented English', label: 'Florian HD · German-accented English · male voice' },
  { id: 'de-DE-Mia:MAI-Voice-2.1', accent: 'German-accented English', label: 'Mia HD · German-accented English · female voice' },
  { id: 'de-DE-Seraphina:DragonHDLatestNeural', accent: 'German-accented English', label: 'Seraphina HD · German-accented English · female voice' },
  { id: 'it-IT-Luca:MAI-Voice-2.1', accent: 'Italian-accented English', label: 'Luca HD · Italian-accented English · male voice' },
  { id: 'it-IT-Rosa:MAI-Voice-2.1', accent: 'Italian-accented English', label: 'Rosa HD · Italian-accented English · female voice' },
  { id: 'nl-NL-Sander:MAI-Voice-2.1', accent: 'Dutch-accented English', label: 'Sander HD · Dutch-accented English · male voice' },
  { id: 'nl-NL-Fleur:MAI-Voice-2', accent: 'Dutch-accented English', label: 'Fleur HD · Dutch-accented English · female voice' },
  { id: 'pl-PL-Grant:MAI-Voice-2.1', accent: 'Polish-accented English', label: 'Grant HD · Polish-accented English · male voice' },
  { id: 'pl-PL-Harper:MAI-Voice-2.1', accent: 'Polish-accented English', label: 'Harper HD · Polish-accented English · female voice' },
  { id: 'ru-RU-Grant:MAI-Voice-2.1', accent: 'Russian-accented English', label: 'Grant HD · Russian-accented English · male voice' },
  { id: 'ru-RU-Masha:MAI-Voice-2.1', accent: 'Russian-accented English', label: 'Masha HD · Russian-accented English · female voice' },
  { id: 'tr-TR-Aydin:MAI-Voice-2.1', accent: 'Turkish-accented English', label: 'Aydin HD · Turkish-accented English · male voice' },
  { id: 'tr-TR-Elif:MAI-Voice-2.1', accent: 'Turkish-accented English', label: 'Elif HD · Turkish-accented English · female voice' },
] as const;

/**
 * Speaking-rate change per voice, in percent (Azure prosody rate), for voices that sound too slow at their normal
 * pace; any voice not listed speaks at 0% (normal).
 */
export const VOICE_RATES: Record<string, number> = {
  'en-IN-AartiIndicNeural': 15,
  'en-IN-ArjunIndicNeural': 15,
  'en-IN-AaravNeural': 20,
  'en-IN-AnanyaNeural': 5,
  'en-IN-KunalNeural': 20,
  'en-IN-RehaanNeural': 20,
};

/** The prosody rate a voice speaks at, e.g. '+20%' or '0%'. */
export function voiceRate(id: string): string {
  const rate = VOICE_RATES[id] ?? 0;
  return `${rate > 0 ? '+' : ''}${rate}%`;
}

/** The voice picker's options, grouped by accent. */
export const VOICE_GROUPS = [...new Set(VOICES.map((v) => v.accent))].map((group) => ({
  group,
  items: VOICES.filter((v) => v.accent === group).map((v) => ({ value: v.id, label: v.label })),
}));

// --- Default voices, matched to the interviewer's name -----------------------------------------------------

export type VoiceGender = 'female' | 'male';

// Interviewers without a voice (made in the form with "Default") get a US or British English one: their origin is
// unknown, and a random accent would be wrong more often than not.
const FALLBACK_VOICES = VOICES.filter((v) => v.accent === 'US English' || v.accent === 'British English');
const FEMALE_VOICES = FALLBACK_VOICES.filter((v) => v.label.endsWith('female voice'));
const MALE_VOICES = FALLBACK_VOICES.filter((v) => !v.label.endsWith('female voice'));

/** Common female first names whose endings don't give them away (or that the ending rule would misread). */
const FEMALE_NAMES = new Set([
  'aisha', 'alice', 'alison', 'amy', 'ann', 'anne', 'beth', 'carmen', 'caroline', 'catherine', 'charlotte', 'chloe',
  'claire', 'deborah', 'diane', 'elizabeth', 'ellen', 'emily', 'emma', 'esther', 'grace', 'hannah', 'helen', 'hope',
  'ingrid', 'isabel', 'jane', 'janet', 'jasmine', 'jennifer', 'jessica', 'joan', 'joy', 'judith', 'karen', 'kate',
  'kathryn', 'kim', 'lauren', 'leah', 'lily', 'lucy', 'madison', 'margaret', 'mary', 'megan', 'mei', 'meiling',
  'michelle', 'miriam', 'nicole', 'olivia', 'rachel', 'rebecca', 'ruth', 'sarah', 'sharon', 'shirley', 'sophie',
  'stephanie', 'susan', 'tiffany', 'vivian', 'yasmin', 'zoe', 'aarti', 'anjali', 'gauri', 'jyoti', 'lakshmi',
  'parvati', 'preeti', 'swati', 'yun', 'xin', 'ying', 'ling', 'hui', 'jing', 'yan', 'min', 'naomi', 'yuki', 'akiko',
  'ingrid', 'astrid', 'sigrid', 'liv', 'beatrice', 'eve', 'faith', 'gwen', 'irene', 'iris', 'june', 'kay', 'lynn',
  'maureen', 'noor', 'pam', 'rose', 'sue', 'tess', 'zeynep',
]);

/** Common male first names the ending rule would misread as female (many end in -a or -i). */
const MALE_NAMES = new Set([
  'aditya', 'akira', 'ali', 'alexei', 'andrea', 'andrei', 'ashish', 'dmitri', 'elia', 'giovanni', 'hari', 'ilya',
  'joshua', 'krishna', 'luca', 'luigi', 'mani', 'misha', 'mustafa', 'nikita', 'nikolai', 'nicolai', 'nicola', 'ravi',
  'rishi', 'sasha', 'sergei', 'shiva', 'surya', 'toshi', 'vasily', 'wei', 'yuri', 'zhi', 'jun', 'hiroshi', 'kenji',
  'takashi', 'satoshi', 'moshe', 'ezra', 'jonah', 'noah', 'elijah', 'micah', 'isaiah', 'zachariah', 'dana', 'kai',
  'jamie', 'raghu', 'vishnu', 'sri', 'kofi', 'tomasz', 'mikhail', 'oleg', 'boris',
]);

/**
 * Best guess at the gender of a person's first name, to pick a matching default voice: the name lists above, then
 * the usual endings (-a, -i, -ee, -ine, -elle, -ette …). Only a heuristic; pick a voice on the interviewer to override.
 */
export function genderFromName(name: string): VoiceGender {
  const first = name.trim().split(/\s+/)[0]?.toLowerCase().replace(/[^\p{L}]/gu, '') ?? '';
  const joined = name.trim().split(/\s+/).slice(0, 2).join('').toLowerCase().replace(/[^\p{L}]/gu, '');
  if (FEMALE_NAMES.has(first) || FEMALE_NAMES.has(joined)) return 'female';
  if (MALE_NAMES.has(first)) return 'male';
  return /(a|i|ee|ie|ine|elle|ette|lyn|ah)$/.test(first) ? 'female' : 'male';
}

/**
 * The interviewer's chosen voice, or a stable default (by id) among the voices of the gender their name suggests.
 */
export const voiceFor = (i: { id: number; name: string; voice: string | null }) => {
  if (i.voice) return i.voice;
  const pool = genderFromName(i.name) === 'female' ? FEMALE_VOICES : MALE_VOICES;
  return pool[Math.abs(i.id) % pool.length].id;
};

export const voiceLabel = (id: string) => VOICES.find((v) => v.id === id)?.label ?? id;
