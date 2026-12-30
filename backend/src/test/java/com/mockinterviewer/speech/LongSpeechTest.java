package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.config.DictationProperties;
import com.mockinterviewer.speech.PhraseRecognition.Transcriber;
import com.mockinterviewer.speech.PhraseRecognition.VoiceCheck;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A long answer, cut into chunks: their order, what each is told, the last one, and what is logged. Real voices. */
class LongSpeechTest
{

    private static final SpeakerMatcher SPEAKERS = Recordings.speakers();
    private static final String QUESTION = "How would you design a rate limiter for a public API?";

    @TempDir
    private Path logs;

    private final List<String> events = new CopyOnWriteArrayList<>();
    private final List<Vocabulary> told = new CopyOnWriteArrayList<>();

    /** About 17 s: four sentences with 0.3 s between them, and no silence after the last. */
    private static float[] answer()
    {
        float[] gap = Recordings.room(0.3);
        List<float[]> parts = new ArrayList<>(List.of(Recordings.room(0.5)));
        Recordings.enrolment().forEach(sentence -> parts.addAll(List.of(sentence, gap)));
        return Recordings.join(parts.toArray(float[][]::new));
    }

    @Test
    void chunksStayInOrderEvenWhenTheFirstIsTheSlowest()
    {
        dictate(answer(), (n, words) ->
        {
            sleep(Math.max(0, 400 - 150 * n));
            return "Part " + n + ".";
        });
        List<String> parts = events.stream().filter(e -> e.contains("art ")).toList();
        assertThat(parts).hasSizeGreaterThanOrEqualTo(3);
        for (int i = 0; i < parts.size(); i++)
        {
            assertThat(parts.get(i)).contains("Part " + (i + 1));
        }
    }

    @Test
    void stoppingTranscribesTheLastChunkBeforeItIsFinished()
    {
        int chunks = dictate(answer(), (n, words) ->
        {
            sleep(100);
            return "Part " + n + ".";
        });
        assertThat(events.getLast()).isEqualTo("finished");
        assertThat(events.get(events.size() - 2)).endsWith("Part " + chunks + ".");
    }

    @Test
    void eachChunkIsToldWhatWasSaidAndTheQuestionOnlyLeadsIn()
    {
        dictate(answer(), (n, words) -> "Part " + n + ".");
        assertThat(told.getFirst().whisperPrompt()).endsWith(QUESTION);
        assertThat(told.get(1).whisperPrompt()).endsWith("Part 1").doesNotContain(QUESTION).contains("Priya Sharma");
        assertThat(told.get(2).whisperPrompt()).contains("Part 1. Part 2");
    }

    @Test
    void wordsAreNotLostWhenThePromptLeadsWhisperAstray()
    {
        // Seen with the real Whisper: clear speech comes back as the prompt, but right without it.
        List<String> said = List.of("I'd start with a token bucket", "kept in Redis for every customer",
                "and refill it once a second", "so bursts are still allowed", "up to some limit", "we agree on");
        int chunks = dictate(answer(), (n, words) -> words == Vocabulary.NONE ? said.get(n - 1) : words.whisperPrompt());
        assertThat(events).noneMatch(e -> e.contains("rate limiter") || e.contains("Priya"));
        assertThat(events.subList(0, chunks)).containsExactlyElementsOf(said.subList(0, chunks));
    }

    @Test
    void logsEachChunksAudioDurationAndText() throws IOException
    {
        int chunks = dictate(answer(), (n, words) -> "Part " + n + ".");

        Path folder;
        try (Stream<Path> folders = Files.list(logs))
        {
            folder = folders.toList().getFirst();
        }
        List<String> lines = Files.readAllLines(folder.resolve(DictationLog.CHUNKS_FILE));
        assertThat(lines).hasSize(chunks);
        JsonNode second = new ObjectMapper().readTree(lines.get(1));
        assertThat(second.path("returned").asText()).isEqualTo("Part 2.");
        assertThat(second.path("written").asText()).isEqualTo(". Part 2");
        assertThat(second.path("context").asText()).isEqualTo("Part 1");
        long millis = second.path("millis").asLong();
        assertThat(millis).isBetween(3_000L, 8_000L);
        assertThat(Files.size(folder.resolve("0002.wav"))).isEqualTo(Recordings.WAV_HEADER_BYTES + millis * 32);
        assertThat(folder.resolve("0002-sent.wav")).exists();
    }

    @Test
    void keepsOnlyTheNewestLogsAndNothingWhenOff() throws IOException
    {
        Path other = Files.createDirectory(logs.resolve("not-ours"));
        for (int i = 10; i < 40; i++)
        {
            Files.writeString(Files.createDirectory(logs.resolve("202601" + i + "-120000-000")).resolve("0001.wav"), "x");
        }
        new DictationLog(new DictationProperties(5, 8, true, logs), new ObjectMapper()).start();
        try (Stream<Path> left = Files.list(logs))
        {
            assertThat(left.toList()).hasSize(DictationLog.MAX_DICTATIONS + 1).contains(other,
                    logs.resolve("20260139-120000-000")).doesNotContain(logs.resolve("20260110-120000-000"));
        }
        Path off = logs.resolve("off");
        new DictationLog(new DictationProperties(5, 8, false, off), new ObjectMapper()).start();
        assertThat(off).doesNotExist();
    }

    /** Streams the audio all at once and stops at once; {@code whisper} gets the chunk's number. */
    private int dictate(float[] audio, BiFunction<Integer, Vocabulary, String> whisper)
    {
        DictationProperties props = new DictationProperties(5, 8, true, logs);
        PhraseDictation dictation = new PhraseDictation(props, new VoiceActivityDetector(), SPEAKERS,
                new DictationLog(props, new ObjectMapper()));
        PhraseRecognition recognition = dictation.start(new Transcriber()
        {
            @Override
            public String transcribe(byte[] pcm, Vocabulary words)
            {
                if (words != Vocabulary.NONE)
                {
                    told.add(words);
                }
                return whisper.apply(told.size(), words);
            }

            @Override
            public String prompt(Vocabulary words)
            {
                return words.whisperPrompt();
            }
        }, new VoiceCheck(true, 0.65, 4), null, new Vocabulary(List.of(List.of("Priya Sharma")), QUESTION),
                new SpeechToText.Events()
                {
                    @Override
                    public void partial(String text)
                    {
                    }

                    @Override
                    public void phrase(String text)
                    {
                        events.add(text);
                    }

                    @Override
                    public void failed(String message)
                    {
                        events.add("failed: " + message);
                    }

                    @Override
                    public void finished()
                    {
                        events.add("finished");
                    }
                });
        recognition.audio(PhraseRecognition.toPcm(audio));
        recognition.finish();
        await().atMost(Duration.ofSeconds(20)).until(() -> events.contains("finished"));
        return told.size();
    }

    private static void sleep(long millis)
    {
        try
        {
            Thread.sleep(millis);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }
}
