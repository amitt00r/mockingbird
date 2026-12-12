package com.mockinterviewer.interviewer;

import static com.mockinterviewer.interviewer.VoiceCatalog.Gender.FEMALE;
import static com.mockinterviewer.interviewer.VoiceCatalog.Gender.MALE;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The Azure voices an interviewer can have, by accent and gender. Whoever creates an interviewer (Nikolai, an MCP
 * client) infers the person's gender and origin from their name and background and picks a matching voice here.
 * English-speaking regions use that region's English voice; other origins use a native multilingual voice reading
 * English, which gives the accent (as Nikolai's Russian voice does). Mirrored by hand in the frontend's
 * {@code src/voices.ts}; every id was checked against Azure's voice list.
 */
public final class VoiceCatalog
{

    public static final List<Voice> VOICES = List.of(
            // US English
            v("en-US-AndrewNeural", "US English", MALE),
            v("en-US-BrianNeural", "US English", MALE),
            v("en-US-GuyNeural", "US English", MALE),
            v("en-US-DavisNeural", "US English", MALE),
            v("en-US-AvaNeural", "US English", FEMALE),
            v("en-US-EmmaNeural", "US English", FEMALE),
            v("en-US-JennyNeural", "US English", FEMALE),
            v("en-US-AriaNeural", "US English", FEMALE),
            // British English
            v("en-GB-RyanNeural", "British English", MALE),
            v("en-GB-ThomasNeural", "British English", MALE),
            v("en-GB-SoniaNeural", "British English", FEMALE),
            v("en-GB-LibbyNeural", "British English", FEMALE),
            // Australian English
            v("en-AU-WilliamNeural", "Australian English", MALE),
            v("en-AU-NatashaNeural", "Australian English", FEMALE),
            // Canadian English
            v("en-CA-LiamNeural", "Canadian English", MALE),
            v("en-CA-ClaraNeural", "Canadian English", FEMALE),
            // Irish English
            v("en-IE-ConnorNeural", "Irish English", MALE),
            v("en-IE-EmilyNeural", "Irish English", FEMALE),
            // New Zealand English
            v("en-NZ-MitchellNeural", "New Zealand English", MALE),
            v("en-NZ-MollyNeural", "New Zealand English", FEMALE),
            // South African English
            v("en-ZA-LukeNeural", "South African English", MALE),
            v("en-ZA-LeahNeural", "South African English", FEMALE),
            // Indian English
            v("en-IN-Arjun:DragonHDLatestNeural", "Indian English", MALE),
            v("en-IN-Dhruv:MAI-Voice-2.1", "Indian English", MALE),
            v("en-IN-ArjunIndicNeural", "Indian English", MALE),
            v("en-IN-AaravNeural", "Indian English", MALE),
            v("en-IN-KunalNeural", "Indian English", MALE),
            v("en-IN-RehaanNeural", "Indian English", MALE),
            v("en-IN-Neerja:DragonHDLatestNeural", "Indian English", FEMALE),
            v("en-IN-Meera:DragonHDLatestNeural", "Indian English", FEMALE),
            v("en-IN-Lavanya:DragonHDLatestNeural", "Indian English", FEMALE),
            v("en-IN-Diya:DragonHDLatestNeural", "Indian English", FEMALE),
            v("en-IN-Priya:MAI-Voice-2.1", "Indian English", FEMALE),
            v("en-IN-AartiIndicNeural", "Indian English", FEMALE),
            v("en-IN-AnanyaNeural", "Indian English", FEMALE),
            v("en-IN-NeerjaNeural", "Indian English", FEMALE),
            // Nigerian English
            v("en-NG-AbeoNeural", "Nigerian English", MALE),
            v("en-NG-EzinneNeural", "Nigerian English", FEMALE),
            // Kenyan English
            v("en-KE-ChilembaNeural", "Kenyan English", MALE),
            v("en-KE-AsiliaNeural", "Kenyan English", FEMALE),
            // Tanzanian English
            v("en-TZ-ElimuNeural", "Tanzanian English", MALE),
            v("en-TZ-ImaniNeural", "Tanzanian English", FEMALE),
            // Singaporean English
            v("en-SG-WayneNeural", "Singaporean English", MALE),
            v("en-SG-LunaNeural", "Singaporean English", FEMALE),
            // Filipino English
            v("en-PH-JamesNeural", "Filipino English", MALE),
            v("en-PH-RosaNeural", "Filipino English", FEMALE),
            // Hong Kong English
            v("en-HK-SamNeural", "Hong Kong English", MALE),
            v("en-HK-YanNeural", "Hong Kong English", FEMALE),
            // Chinese-accented English
            v("zh-CN-Wei:MAI-Voice-2.1", "Chinese-accented English", MALE),
            v("zh-CN-Bo:MAI-Voice-2.1", "Chinese-accented English", MALE),
            v("zh-CN-Mei:MAI-Voice-2.1", "Chinese-accented English", FEMALE),
            v("zh-CN-Lan:MAI-Voice-2.1", "Chinese-accented English", FEMALE),
            // Korean-accented English
            v("ko-KR-Junho:MAI-Voice-2.1", "Korean-accented English", MALE),
            v("ko-KR-Haena:MAI-Voice-2.1", "Korean-accented English", FEMALE),
            // Japanese-accented English
            v("ja-JP-Masaru:DragonHDLatestNeural", "Japanese-accented English", MALE),
            v("ja-JP-Nanami:DragonHDLatestNeural", "Japanese-accented English", FEMALE),
            // Vietnamese-accented English
            v("vi-VN-Grant:MAI-Voice-2.1", "Vietnamese-accented English", MALE),
            v("vi-VN-Harper:MAI-Voice-2.1", "Vietnamese-accented English", FEMALE),
            // Thai-accented English
            v("th-TH-Krit:MAI-Voice-2.1", "Thai-accented English", MALE),
            v("th-TH-Harper:MAI-Voice-2.1", "Thai-accented English", FEMALE),
            // Indonesian-accented English
            v("id-ID-Ardi:DragonHDLatestNeural", "Indonesian-accented English", MALE),
            v("id-ID-Gadis:DragonHDLatestNeural", "Indonesian-accented English", FEMALE),
            // Latin American Spanish-accented English
            v("es-MX-Alejo:MAI-Voice-2.1", "Latin American Spanish-accented English", MALE),
            v("es-MX-Valeria:MAI-Voice-2.1", "Latin American Spanish-accented English", FEMALE),
            // Spanish-accented English (Spain)
            v("es-ES-Tristan:DragonHDLatestNeural", "Spanish-accented English (Spain)", MALE),
            v("es-ES-Marta:MAI-Voice-2.1", "Spanish-accented English (Spain)", FEMALE),
            // Brazilian Portuguese-accented English
            v("pt-BR-Pedro:MAI-Voice-2.1", "Brazilian Portuguese-accented English", MALE),
            v("pt-BR-Luana:MAI-Voice-2.1", "Brazilian Portuguese-accented English", FEMALE),
            // French-accented English
            v("fr-FR-Marc:MAI-Voice-2.1", "French-accented English", MALE),
            v("fr-FR-Soleil:MAI-Voice-2.1", "French-accented English", FEMALE),
            // German-accented English
            v("de-DE-Klaus:MAI-Voice-2.1", "German-accented English", MALE),
            v("de-DE-Florian:DragonHDLatestNeural", "German-accented English", MALE),
            v("de-DE-Mia:MAI-Voice-2.1", "German-accented English", FEMALE),
            v("de-DE-Seraphina:DragonHDLatestNeural", "German-accented English", FEMALE),
            // Italian-accented English
            v("it-IT-Luca:MAI-Voice-2.1", "Italian-accented English", MALE),
            v("it-IT-Rosa:MAI-Voice-2.1", "Italian-accented English", FEMALE),
            // Dutch-accented English
            v("nl-NL-Sander:MAI-Voice-2.1", "Dutch-accented English", MALE),
            v("nl-NL-Fleur:MAI-Voice-2", "Dutch-accented English", FEMALE),
            // Polish-accented English
            v("pl-PL-Grant:MAI-Voice-2.1", "Polish-accented English", MALE),
            v("pl-PL-Harper:MAI-Voice-2.1", "Polish-accented English", FEMALE),
            // Russian-accented English
            v("ru-RU-Grant:MAI-Voice-2.1", "Russian-accented English", MALE),
            v("ru-RU-Masha:MAI-Voice-2.1", "Russian-accented English", FEMALE),
            // Turkish-accented English
            v("tr-TR-Aydin:MAI-Voice-2.1", "Turkish-accented English", MALE),
            v("tr-TR-Elif:MAI-Voice-2.1", "Turkish-accented English", FEMALE)
    );

    public enum Gender { MALE, FEMALE }

    public record Voice(String id, String accent, Gender gender)
    {
    }

    private VoiceCatalog()
    {
    }

    private static Voice v(String id, String accent, Gender gender)
    {
        return new Voice(id, accent, gender);
    }

    public static Optional<Voice> find(String id)
    {
        return VOICES.stream().filter(v -> v.id().equalsIgnoreCase(id)).findFirst();
    }

    /** The catalog as compact text for a tool description: one line per accent, male and female ids. */
    public static String describe()
    {
        Map<String, List<Voice>> byAccent = VOICES.stream()
                .collect(Collectors.groupingBy(Voice::accent, LinkedHashMap::new, Collectors.toList()));
        return byAccent.entrySet().stream().map(e -> e.getKey() + ": male " + ids(e.getValue(), MALE)
                + "; female " + ids(e.getValue(), FEMALE)).collect(Collectors.joining("\n"));
    }

    private static String ids(List<Voice> voices, Gender gender)
    {
        return voices.stream().filter(v -> v.gender() == gender).map(Voice::id).collect(Collectors.joining(", "));
    }
}
