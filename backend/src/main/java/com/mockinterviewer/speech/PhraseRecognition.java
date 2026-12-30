package com.mockinterviewer.speech;

import com.mockinterviewer.speech.SpeechToText.Events;
import com.mockinterviewer.speech.SpeechToText.Recognition;
import com.mockinterviewer.speech.TranscriptGuard.Evidence;
import com.mockinterviewer.speech.VoiceActivityDetector.Speech;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;

/**
 * Dictation with a service that transcribes whole recordings rather than a stream (Whisper, Parakeet): the audio is
 * cut at pauses, about every few seconds while sound goes on ({@link UtteranceDetector}), each chunk is checked by the voice detector
 * ({@link VoiceActivityDetector}) and, for a candidate with a voice profile, the speaker model ({@link SpeakerMatcher}),
 * so only their speech reaches the service. The chunks are transcribed one at a time, in order, each told what was said
 * before it; text nobody can have said is dropped ({@link TranscriptGuard}) and the rest joined ({@link TranscriptJoiner}). Such services have no live transcript, so the partial text says what
 * is going on ({@link #HEARING}, {@link #TRANSCRIBING}), repeated while it goes on, but only while the sound is taken to
 * be the candidate: once a phrase turns out to be someone else or noise it is "" until they are heard again. Everything but the service call runs under its lock, so events go
 * out one at a time.
 */
@Slf4j
public class PhraseRecognition implements Recognition
{

    public static final String HEARING = "Hearing you";
    public static final String TRANSCRIBING = "Transcribing";
    /** How often the status repeats while speaking or transcribing: each one restarts the hands-free silence clock. */
    public static final long STATUS_EVERY_NANOS = 250_000_000L;
    /** While others talk, how often the sound is checked for the candidate joining in, and how much of it. */
    public static final int LOOK_EVERY_MILLIS = 1_000;
    public static final int LOOK_MILLIS = 2_000;

    private final Transcriber transcriber;
    private final VoiceCheck check;
    private final VoiceActivityDetector voice;
    private final SpeakerMatcher speakers;
    /** Whose speech to keep; null = anyone's. */
    private final VoiceProfile profile;
    private final DictationLog.Session chunkLog;
    private final Events events;
    private final UtteranceDetector detector;
    /** Transcribes one phrase at a time, so the text arrives in the order it was said. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofVirtual()
            .name("phrase-dictation").factory());

    /** Only used by the worker. */
    private final TranscriptJoiner joiner = new TranscriptJoiner();
    private int chunks;

    private volatile Vocabulary vocabulary;
    private int waiting;
    /** Whether sound is taken to be the candidate: true until a phrase says otherwise, and again once one is theirs. */
    private boolean candidate = true;
    /** Audio since the last look for the candidate, in samples; and whether one is under way. */
    private int sinceLook;
    private boolean looking;
    private boolean finishing;
    private volatile boolean cancelled;
    private String status = "";
    private long statusSentAt;

    /** The service. */
    @FunctionalInterface
    public interface Transcriber
    {
        /** Transcribes one phrase (16 kHz mono 16-bit little-endian, speech only); throws {@link SpeechException}. */
        String transcribe(byte[] pcm, Vocabulary vocabulary);

        /** What the service is told before a phrase, which it may write back for unclear audio; "" for nothing. */
        default String prompt(Vocabulary vocabulary)
        {
            return "";
        }
    }

    /**
     * The part of a phrase to transcribe.
     *
     * @param pcm      only the speech
     * @param noise    no speech at all in the phrase, so sound this loud isn't speech
     * @param evidence null when the voice detector is off or can't run
     */
    private record Heard(byte[] pcm, boolean noise, Evidence evidence)
    {
        boolean nothing()
        {
            return pcm.length == 0;
        }
    }

    /**
     * How each phrase is checked for speech before it is sent.
     *
     * @param enabled         false sends every phrase as cut
     * @param threshold       speech probability (0-1) from which audio counts as speech
     * @param aboveBackground how many times louder (RMS) than the rest of the phrase speech must be
     */
    public record VoiceCheck(boolean enabled, double threshold, double aboveBackground)
    {
    }

    public PhraseRecognition(Transcriber transcriber, UtteranceDetector detector, VoiceCheck check,
            VoiceActivityDetector voice, SpeakerMatcher speakers, VoiceProfile profile, Vocabulary vocabulary,
            DictationLog.Session chunkLog, Events events)
    {
        this.transcriber = transcriber;
        this.detector = detector;
        this.check = check;
        this.voice = voice;
        this.speakers = speakers;
        this.profile = profile;
        this.vocabulary = vocabulary;
        this.chunkLog = chunkLog;
        this.events = events;
    }

    @Override
    public synchronized void audio(byte[] pcm)
    {
        if (cancelled || finishing)
        {
            return;
        }
        float[] samples = toSamples(pcm);
        detector.push(samples).forEach(this::add);
        lookForCandidate(samples.length);
        status(false);
    }

    @Override
    public void vocabulary(Vocabulary vocabulary)
    {
        this.vocabulary = vocabulary;
    }

    @Override
    public synchronized void finish()
    {
        if (cancelled || finishing)
        {
            return;
        }
        finishing = true;
        SpeechChunk last = detector.flush();
        if (last != null)
        {
            add(last);
        }
        worker.execute(() ->
        {
            synchronized (this)
            {
                if (!cancelled)
                {
                    events.partial("");
                    events.finished();
                }
            }
        });
        worker.shutdown();
    }

    @Override
    public void cancel()
    {
        cancelled = true;
        worker.shutdownNow();
    }

    /** Whether every phrase cut so far has been dealt with. */
    synchronized boolean idle()
    {
        return waiting == 0 && !looking;
    }

    /** -1 to 1 from signed 16-bit little-endian samples. */
    public static float[] toSamples(byte[] pcm)
    {
        float[] samples = new float[pcm.length / SpeechToText.BYTES_PER_SAMPLE];
        for (int i = 0; i < samples.length; i++)
        {
            samples[i] = (short) ((pcm[2 * i] & 0xff) | (pcm[2 * i + 1] << 8)) / 32768f;
        }
        return samples;
    }

    public static byte[] toPcm(float[] samples)
    {
        byte[] pcm = new byte[samples.length * SpeechToText.BYTES_PER_SAMPLE];
        for (int i = 0; i < samples.length; i++)
        {
            int v = Math.round(Math.max(-1f, Math.min(1f, samples[i])) * 32767);
            pcm[2 * i] = (byte) v;
            pcm[2 * i + 1] = (byte) (v >> 8);
        }
        return pcm;
    }

    private void add(SpeechChunk chunk)
    {
        waiting++;
        worker.execute(() -> transcribe(chunk));
    }

    /**
     * While the sound is known to be someone else, checks its last moments for the candidate every so often, so that
     * they are shown as heard (and hands-free sending waits for them) without waiting for the phrase to end.
     */
    private void lookForCandidate(int newSamples)
    {
        sinceLook += newSamples;
        if (candidate || looking || waiting > 0 || sinceLook < LOOK_EVERY_MILLIS * SpeechToText.SAMPLE_RATE / 1000)
        {
            return;
        }
        float[] latest = detector.latest(LOOK_MILLIS);
        if (latest == null)
        {
            return;
        }
        sinceLook = 0;
        looking = true;
        worker.execute(() ->
        {
            boolean theirs = false;
            try
            {
                theirs = !listen(toPcm(latest)).nothing();
            }
            finally
            {
                synchronized (this)
                {
                    looking = false;
                    candidate |= theirs;
                }
            }
        });
    }

    private void transcribe(SpeechChunk chunk)
    {
        if (cancelled)
        {
            return;
        }
        try
        {
            byte[] pcm = toPcm(chunk.samples());
            Heard heard = chunk.sound() ? listen(pcm) : new Heard(new byte[0], false, null);
            synchronized (this)
            {
                // The quiet end of a phrase says nothing about who is speaking.
                candidate = chunk.sound() ? !heard.nothing() : candidate;
                status(false);
            }
            String context = joiner.context();
            long started = System.nanoTime();
            Said said = heard.nothing() ? new Said("", "", heard.noise() ? "no speech"
                    : chunk.sound() ? "someone else speaking" : "quiet", null) : said(heard, vocabulary.after(context));
            long took = (System.nanoTime() - started) / 1_000_000;
            String written = joiner.next(said.text(), chunk);
            synchronized (this)
            {
                if (cancelled)
                {
                    return;
                }
                // Learn how loud the candidate and the room's noise are, so noise stops counting as speech here. Audio
                // that only produced invented text teaches nothing: it isn't known to be either.
                if (!said.text().isEmpty())
                {
                    detector.speech(toSamples(heard.pcm()));
                }
                else if (heard.noise())
                {
                    detector.notSpeech(chunk.samples());
                }
                candidate = chunk.sound() ? !said.text().isEmpty() : candidate;
                waiting--;
                if (!written.isEmpty())
                {
                    events.phrase(written);
                }
                status(true);
            }
            log.info("Dictation chunk {}: {} ms from {} ms, cut at {}{}; {} ms sent, {} characters back in {} ms{}", ++chunks,
                    chunk.millis(), chunk.startMillis(), chunk.end(), chunk.repeats() ? ", overlaps" : "",
                    millis(heard.pcm()), said.returned().length(), took,
                    said.dropped() == null ? "" : " (" + (said.text().isEmpty() ? "dropped" : "asked again")
                            + ": " + said.dropped() + ")");
            chunkLog.chunk(new DictationLog.Entry(chunks, chunk.startMillis(), chunk.millis(), chunk.end(),
                    chunk.repeats(), millis(heard.pcm()), took, context, said.returned(), said.dropped(), said.again(),
                    written), pcm,
                    heard.pcm());
        }
        catch (RuntimeException e)
        {
            fail(e instanceof SpeechException ? e.getMessage() : "Dictation failed: " + e);
        }
    }

    /** Finds the candidate's speech in a phrase. */
    private Heard listen(byte[] pcm)
    {
        List<SpeechSpan> spans = List.of(new SpeechSpan(0, (int) Math.ceil((double) pcm.length
                / (VoiceActivityDetector.CHUNK_SAMPLES * SpeechToText.BYTES_PER_SAMPLE))));
        double confidence = 0;
        boolean checked = false;
        if (check.enabled())
        {
            // Whose voice it is says more than how loud it is, so with a profile a quiet candidate is still heard.
            Speech speech = voice.speechIn(pcm, check.threshold(), check.aboveBackground(),
                    profile == null ? leastSpeechLevel() : 0);
            if (speech != null)
            {
                checked = true;
                spans = speech.spans();
                confidence = speech.confidence();
            }
        }
        if (spans.isEmpty())
        {
            log.debug("No speech in {} ms of audio; not transcribed", millis(pcm));
            return new Heard(new byte[0], true, null);
        }
        if (profile != null)
        {
            spans = speakers.matching(pcm, spans, profile);
            if (spans.isEmpty())
            {
                log.debug("{} ms of audio is someone else speaking; not transcribed", millis(pcm));
                return new Heard(new byte[0], false, null);
            }
        }
        int speechMillis = spans.stream().mapToInt(SpeechSpan::chunks).sum() * VoiceActivityDetector.CHUNK_MILLIS;
        return new Heard(checked || profile != null ? VoiceActivityDetector.cut(pcm, spans) : pcm, false,
                checked ? new Evidence(speechMillis, confidence) : null);
    }

    /**
     * What the service made of a chunk.
     *
     * @param text     what was said; "" for nothing
     * @param returned what the service wrote
     * @param dropped  why that isn't what was said; null when it is
     * @param again    what it wrote when asked again without the prompt; null when it wasn't
     */
    private record Said(String text, String returned, String dropped, String again)
    {
    }

    private Said said(Heard heard, Vocabulary words)
    {
        String text = transcriber.transcribe(heard.pcm(), words);
        text = text == null ? "" : text.strip();
        if (text.isEmpty())
        {
            return new Said("", "", "the service heard nothing", null);
        }
        // The same audio without the prompt, which is what leads the service astray.
        String[] again = new String[1];
        Supplier<String> withoutPrompt = () ->
        {
            again[0] = again[0] == null ? transcriber.transcribe(heard.pcm(), Vocabulary.NONE) : again[0];
            return again[0];
        };
        String problem = TranscriptGuard.problem(text, transcriber.prompt(words), heard.evidence(), withoutPrompt);
        if (problem == null)
        {
            return new Said(text, text, null, again[0]);
        }
        // Someone did speak, so their words aren't thrown away with the invented ones.
        boolean rescued = heard.evidence() != null && heard.evidence().clear()
                && TranscriptGuard.problem(withoutPrompt.get(), "", heard.evidence(), withoutPrompt) == null;
        return new Said(rescued ? again[0].strip() : "", text, problem, again[0]);
    }

    private synchronized double leastSpeechLevel()
    {
        return detector.leastSpeechLevel();
    }

    private static long millis(byte[] pcm)
    {
        return pcm.length * 1000L / (SpeechToText.SAMPLE_RATE * SpeechToText.BYTES_PER_SAMPLE);
    }

    private synchronized void fail(String message)
    {
        if (cancelled)
        {
            return;
        }
        cancelled = true;
        log.warn(message);
        events.failed(message);
        worker.shutdownNow();
    }

    /** Says what is going on when it changes, and repeats it every so often while it lasts. */
    private void status(boolean changed)
    {
        String now = !candidate ? "" : detector.speaking() ? HEARING : waiting > 0 ? TRANSCRIBING : "";
        long at = System.nanoTime();
        if (now.equals(status) && !changed && (now.isEmpty() || at - statusSentAt < STATUS_EVERY_NANOS))
        {
            return;
        }
        if (now.isEmpty() && status.isEmpty())
        {
            return;
        }
        status = now;
        statusSentAt = at;
        events.partial(now);
    }
}
