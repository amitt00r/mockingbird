package com.mockinterviewer.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Dictation with services that transcribe recordings (Whisper, Parakeet), bound from {@code app.speech.dictation.*}.
 *
 * @param chunkSeconds    while speech goes on, about how often what was said so far is checked and transcribed: at the
 *                        short pause nearest to this. A long pause ends a chunk sooner
 * @param maxChunkSeconds the longest to wait for such a pause before cutting mid-speech, with an overlap
 * @param log             whether each chunk's audio and text are kept in {@code logDir}, to see where words get lost
 * @param logDir          one folder per dictation, the oldest deleted
 */
@ConfigurationProperties(prefix = "app.speech.dictation")
public record DictationProperties(@DefaultValue("5") int chunkSeconds, @DefaultValue("8") int maxChunkSeconds,
                                  @DefaultValue("true") boolean log, @DefaultValue("./data/dictation-log") Path logDir)
{

    public static final int MIN_CHUNK_SECONDS = 3;
    /** Whisper works in 30 s windows. */
    public static final int MAX_CHUNK_SECONDS = 28;

    public DictationProperties
    {
        if (chunkSeconds < MIN_CHUNK_SECONDS || chunkSeconds > maxChunkSeconds || maxChunkSeconds > MAX_CHUNK_SECONDS)
        {
            throw new IllegalArgumentException("app.speech.dictation.chunk-seconds (DICTATION_CHUNK_SECONDS, "
                    + chunkSeconds + ") must be at least " + MIN_CHUNK_SECONDS + " and at most max-chunk-seconds "
                    + "(DICTATION_MAX_CHUNK_SECONDS, " + maxChunkSeconds + "), itself at most " + MAX_CHUNK_SECONDS);
        }
    }
}
