package com.mockinterviewer.speech;

import com.mockinterviewer.speech.SpeechToText.Events;
import com.mockinterviewer.speech.SpeechToText.Recognition;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;

/**
 * Dictation with a service that transcribes whole recordings rather than a stream (Whisper, Parakeet): the audio is
 * cut into phrases at pauses ({@link UtteranceDetector}), each phrase is checked by the voice detector
 * ({@link VoiceActivityDetector}) so only speech reaches the service, and the phrases are transcribed one at a time,
 * in order. Such services have no live transcript, so the partial text says what is going on ({@link #HEARING},
 * {@link #TRANSCRIBING}), repeated while it goes on. Everything but the service call runs under its lock, so events go
 * out one at a time.
 */
@Slf4j
public class PhraseRecognition implements Recognition
{

    public static final String HEARING = "Hearing you";
    public static final String TRANSCRIBING = "Transcribing";
    /** How often the status repeats while speaking or transcribing: each one restarts the hands-free silence clock. */
    public static final long STATUS_EVERY_NANOS = 250_000_000L;

    private final Transcriber transcriber;
    private final VoiceCheck check;
    private final VoiceActivityDetector voice;
    private final Events events;
    private final UtteranceDetector detector = new UtteranceDetector();
    /** Transcribes one phrase at a time, so the text arrives in the order it was said. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofVirtual()
            .name("phrase-dictation").factory());

    private volatile Vocabulary vocabulary;
    private int waiting;
    private boolean finishing;
    private volatile boolean cancelled;
    private String status = "";
    private long statusSentAt;

    /** Transcribes one phrase (16 kHz mono 16-bit little-endian, speech only); throws {@link SpeechException}. */
    @FunctionalInterface
    public interface Transcriber
    {
        String transcribe(byte[] pcm, Vocabulary vocabulary);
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

    public PhraseRecognition(Transcriber transcriber, VoiceCheck check, VoiceActivityDetector voice,
            Vocabulary vocabulary, Events events)
    {
        this.transcriber = transcriber;
        this.check = check;
        this.voice = voice;
        this.vocabulary = vocabulary;
        this.events = events;
    }

    @Override
    public synchronized void audio(byte[] pcm)
    {
        if (cancelled || finishing)
        {
            return;
        }
        detector.push(toSamples(pcm)).forEach(this::add);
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
        float[] last = detector.flush();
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

    private void add(float[] phrase)
    {
        waiting++;
        worker.execute(() -> transcribe(phrase));
    }

    private void transcribe(float[] phrase)
    {
        if (cancelled)
        {
            return;
        }
        try
        {
            byte[] pcm = toPcm(phrase);
            Optional<byte[]> speech = check.enabled()
                    ? voice.speechIn(pcm, check.threshold(), check.aboveBackground())
                    : Optional.of(pcm);
            if (speech.isEmpty())
            {
                log.debug("No speech in {} ms of audio; not transcribed", phrase.length * 1000L / SpeechToText.SAMPLE_RATE);
            }
            String text = speech.map(s -> transcriber.transcribe(s, vocabulary)).orElse("");
            synchronized (this)
            {
                if (cancelled)
                {
                    return;
                }
                // Learn how loud real speech and the room's noise are, so noise stops counting as speech here.
                if (speech.isPresent())
                {
                    detector.speech(phrase);
                }
                else
                {
                    detector.notSpeech(phrase);
                }
                waiting--;
                if (text != null && !text.isBlank())
                {
                    events.phrase(text.strip());
                }
                status(true);
            }
        }
        catch (RuntimeException e)
        {
            fail(e instanceof SpeechException ? e.getMessage() : "Dictation failed: " + e);
        }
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
        String now = detector.speaking() ? HEARING : waiting > 0 ? TRANSCRIBING : "";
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
