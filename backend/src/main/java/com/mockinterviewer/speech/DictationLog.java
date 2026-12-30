package com.mockinterviewer.speech;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.DictationProperties;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Keeps what happened to every chunk of a dictation, to see where words get lost: one folder per dictation with
 * {@code chunks.jsonl} (a line per chunk, {@link Entry}) and, per chunk, the audio as cut ({@code 0001.wav}) and as sent
 * to the service ({@code 0001-sent.wav}). It holds people's voices and answers, so it stays in the data folder, only the
 * newest are kept, and {@code app.speech.dictation.log} turns it off. A log that can't be written never stops dictation.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DictationLog
{

    public static final int MAX_DICTATIONS = 20;
    public static final long MAX_BYTES = 200_000_000;
    public static final String CHUNKS_FILE = "chunks.jsonl";
    private static final DateTimeFormatter FOLDER = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final DictationProperties props;
    private final ObjectMapper json;

    /**
     * One chunk.
     *
     * @param startMillis  where it starts in the dictation
     * @param millis       how long it is
     * @param end          why it was cut there
     * @param repeats      it starts with the second the chunk before ended with
     * @param sentMillis   how much of it was the candidate speaking, and sent
     * @param tookMillis   how long the service took
     * @param context      what the service was told came before
     * @param returned     the service's text; "" for none
     * @param dropped      why nothing was sent or the service's text wasn't used; null when it was
     * @param again        its text for the same audio without a prompt, used instead when it holds up; null if not asked
     * @param written      what was added to the text box, after joining it to the chunk before
     */
    public record Entry(int chunk, long startMillis, long millis, SpeechChunk.End end, boolean repeats, long sentMillis,
                        long tookMillis, String context, String returned, String dropped, String again,
                        String written)
    {
    }

    /** One dictation's log. */
    public interface Session
    {
        /** @param sent the audio the service got; empty for none */
        void chunk(Entry entry, byte[] audio, byte[] sent);
    }

    /** Starts a dictation's log; one that does nothing when logging is off or the folder can't be made. */
    public Session start()
    {
        Session none = (entry, audio, sent) ->
        {
        };
        if (!props.log())
        {
            return none;
        }
        try
        {
            Files.createDirectories(props.logDir());
            prune();
            Path folder = Files.createDirectory(props.logDir().resolve(LocalDateTime.now().format(FOLDER)));
            return (entry, audio, sent) -> write(folder, entry, audio, sent);
        }
        catch (IOException e)
        {
            log.warn("Dictation isn't logged: {}", e.toString());
            return none;
        }
    }

    private void write(Path folder, Entry entry, byte[] audio, byte[] sent)
    {
        try
        {
            String name = String.format("%04d", entry.chunk());
            Files.write(folder.resolve(name + ".wav"), ParakeetClient.wav(audio));
            if (sent.length > 0)
            {
                Files.write(folder.resolve(name + "-sent.wav"), ParakeetClient.wav(sent));
            }
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            line.write(json.writeValueAsBytes(entry));
            line.write("\n".getBytes(StandardCharsets.UTF_8));
            Files.write(folder.resolve(CHUNKS_FILE), line.toByteArray(), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        }
        catch (IOException e)
        {
            log.warn("Dictation chunk {} isn't logged: {}", entry.chunk(), e.toString());
        }
    }

    /** Makes room for one more: only folders this class made are touched. */
    private void prune() throws IOException
    {
        List<Path> newestFirst;
        try (Stream<Path> all = Files.list(props.logDir()))
        {
            newestFirst = all.filter(p -> p.getFileName().toString().matches("\\d{8}-\\d{6}-\\d{3}"))
                    .sorted(Comparator.reverseOrder()).toList();
        }
        long bytes = 0;
        for (int i = 0; i < newestFirst.size(); i++)
        {
            List<Path> files;
            try (Stream<Path> inside = Files.list(newestFirst.get(i)))
            {
                files = inside.toList();
            }
            for (Path file : files)
            {
                bytes += Files.size(file);
            }
            if (i >= MAX_DICTATIONS - 1 || bytes > MAX_BYTES)
            {
                for (Path file : files)
                {
                    Files.delete(file);
                }
                Files.delete(newestFirst.get(i));
            }
        }
    }
}
