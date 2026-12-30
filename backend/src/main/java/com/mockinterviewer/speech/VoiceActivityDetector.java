package com.mockinterviewer.speech;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Finds the speech in a phrase with the Silero VAD model ({@code resources/vad/}, run by ONNX Runtime), so Whisper
 * only gets audio with someone talking in it: given silence, breathing, typing or hiss, Whisper invents words. The
 * model is loaded on first use; where it can't run, phrases pass through unchanged.
 */
@Component
@Slf4j
public class VoiceActivityDetector
{

    public static final String MODEL = "/vad/silero_vad.onnx";
    /** Samples the model judges at a time, at 16 kHz: 32 ms. */
    public static final int CHUNK_SAMPLES = 512;
    /** The end of the previous chunk, which the model reads along with each chunk. */
    public static final int CONTEXT_SAMPLES = 64;
    public static final int CHUNK_MILLIS = CHUNK_SAMPLES * 1000 / WhisperClient.SAMPLE_RATE;
    /** A stretch of speech shorter than this is not speech: a cough, a click, a word-like noise. */
    public static final int MIN_SPEECH_MILLIS = 250;
    /** Kept before and after the speech, so its first and last sounds aren't cut off. */
    public static final int PAD_MILLIS = 200;
    /** The model's recurrent state: [2, 1, 128]. */
    public static final int STATE_SIZE = 128;

    private final OrtEnvironment environment = OrtEnvironment.getEnvironment();

    private OrtSession session;
    private boolean unavailable;

    /**
     * What the detector found in a phrase.
     *
     * @param spans      the stretches of speech, in order; empty when there is none
     * @param chunks     how many chunks the phrase has
     * @param confidence the average speech probability in the stretches (0-1)
     * @param background how loud (RMS, 0-1) the rest of the phrase is; 0 when there is too little to tell
     */
    public record Speech(List<SpeechSpan> spans, int chunks, double confidence, double background)
    {
    }

    /**
     * @param pcm             16 kHz mono signed 16-bit little-endian samples
     * @param threshold       speech probability (0-1) from which speech starts
     * @param aboveBackground how many times louder than the phrase's background speech must be ({@link SpeechSpan})
     * @param minLevel        how loud (RMS, 0-1) speech must be whatever the background; 0 = any
     * @return the speech in {@code pcm}; null when the model can't run
     */
    public Speech speechIn(byte[] pcm, double threshold, double aboveBackground, double minLevel)
    {
        float[] probabilities = probabilities(pcm);
        if (probabilities == null)
        {
            return null;
        }
        float[] levels = levels(pcm, probabilities.length);
        List<SpeechSpan> spans = SpeechSpan.find(probabilities, levels,
                new SpeechSpan.Settings(threshold, MIN_SPEECH_MILLIS / CHUNK_MILLIS, aboveBackground, minLevel));
        double low = Math.max(0.01, threshold - SpeechSpan.THRESHOLD_GAP);
        log.debug("Voice check of {} ms: stretches {}, background level {}, least level {}, {} kept",
                probabilities.length * CHUNK_MILLIS,
                SpeechSpan.stretches(probabilities, threshold, low).stream()
                        .map(s -> s.chunks() * CHUNK_MILLIS + " ms at level "
                                + String.format("%.4f", SpeechSpan.rms(levels, s.fromChunk(), s.toChunk())))
                        .toList(),
                String.format("%.4f", SpeechSpan.background(probabilities, levels, low)),
                String.format("%.4f", minLevel), spans.size());
        double confidence = spans.stream().flatMapToInt(s -> IntStream.range(s.fromChunk(), s.toChunk()))
                .mapToDouble(c -> probabilities[c]).average().orElse(0);
        return new Speech(spans, probabilities.length, confidence, SpeechSpan.background(probabilities, levels, low));
    }

    /** Only the speech, a little padded; pauses and whatever else was between the stretches are cut out. */
    public static byte[] cut(byte[] pcm, List<SpeechSpan> spans)
    {
        int bytesPerChunk = CHUNK_SAMPLES * WhisperClient.BYTES_PER_SAMPLE;
        int chunks = (pcm.length + bytesPerChunk - 1) / bytesPerChunk;
        ByteArrayOutputStream speech = new ByteArrayOutputStream(pcm.length);
        for (SpeechSpan span : SpeechSpan.padded(spans, PAD_MILLIS / CHUNK_MILLIS, chunks))
        {
            int from = span.fromChunk() * bytesPerChunk;
            speech.write(pcm, from, Math.min(pcm.length, span.toChunk() * bytesPerChunk) - from);
        }
        return speech.toByteArray();
    }

    /** @return the speech probability of each 32 ms chunk (the last one padded with silence); null when the model can't run */
    public float[] probabilities(byte[] pcm)
    {
        OrtSession model = session();
        if (model == null)
        {
            return null;
        }
        float[] samples = samples(pcm);
        float[] probabilities = new float[(samples.length + CHUNK_SAMPLES - 1) / CHUNK_SAMPLES];
        float[][][] state = new float[2][1][STATE_SIZE];
        float[] input = new float[CONTEXT_SAMPLES + CHUNK_SAMPLES];
        try (OnnxTensor rate = OnnxTensor.createTensor(environment, (long) WhisperClient.SAMPLE_RATE))
        {
            for (int chunk = 0; chunk < probabilities.length; chunk++)
            {
                // The previous chunk's last samples, then this chunk.
                System.arraycopy(input, CHUNK_SAMPLES, input, 0, CONTEXT_SAMPLES);
                Arrays.fill(input, CONTEXT_SAMPLES, input.length, 0f);
                int from = chunk * CHUNK_SAMPLES;
                System.arraycopy(samples, from, input, CONTEXT_SAMPLES, Math.min(CHUNK_SAMPLES, samples.length - from));
                try (OnnxTensor audio = OnnxTensor.createTensor(environment, new float[][] {input});
                     OnnxTensor previous = OnnxTensor.createTensor(environment, state);
                     OrtSession.Result result = model.run(Map.of("input", audio, "state", previous, "sr", rate)))
                {
                    probabilities[chunk] = ((float[][]) result.get(0).getValue())[0][0];
                    state = (float[][][]) result.get(1).getValue();
                }
            }
            return probabilities;
        }
        catch (OrtException e)
        {
            log.warn("The voice detector failed; the phrase goes to Whisper unchecked", e);
            return null;
        }
    }

    /** The loudness (RMS, 0-1) of each chunk. */
    static float[] levels(byte[] pcm, int chunks)
    {
        float[] samples = samples(pcm);
        float[] levels = new float[chunks];
        for (int chunk = 0; chunk < chunks; chunk++)
        {
            int from = chunk * CHUNK_SAMPLES;
            int to = Math.min(samples.length, from + CHUNK_SAMPLES);
            double sum = 0;
            for (int i = from; i < to; i++)
            {
                sum += samples[i] * samples[i];
            }
            levels[chunk] = to > from ? (float) Math.sqrt(sum / (to - from)) : 0f;
        }
        return levels;
    }

    private static float[] samples(byte[] pcm)
    {
        ByteBuffer bytes = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN);
        float[] samples = new float[pcm.length / WhisperClient.BYTES_PER_SAMPLE];
        for (int i = 0; i < samples.length; i++)
        {
            samples[i] = bytes.getShort() / 32768f;
        }
        return samples;
    }

    private synchronized OrtSession session()
    {
        if (session == null && !unavailable)
        {
            try (InputStream in = getClass().getResourceAsStream(MODEL))
            {
                if (in == null)
                {
                    throw new IOException(MODEL + " is missing");
                }
                session = environment.createSession(in.readAllBytes(), new OrtSession.SessionOptions());
            }
            catch (IOException | OrtException | UnsatisfiedLinkError e)
            {
                unavailable = true;
                log.warn("The voice detector can't run here, so Whisper gets every phrase unchecked: {}", e.toString());
            }
        }
        return session;
    }

    @PreDestroy
    synchronized void close() throws OrtException
    {
        if (session != null)
        {
            session.close();
        }
    }
}
