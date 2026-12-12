package com.mockinterviewer.speech;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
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
     * @param pcm             16 kHz mono signed 16-bit little-endian samples
     * @param threshold       speech probability (0-1) from which speech starts
     * @param aboveBackground how many times louder than the phrase's background speech must be ({@link SpeechSpan})
     * @return the part of {@code pcm} with speech in it (all of it when the model can't run); empty when there is none
     */
    public Optional<byte[]> speechIn(byte[] pcm, double threshold, double aboveBackground)
    {
        float[] probabilities = probabilities(pcm);
        if (probabilities == null)
        {
            return Optional.of(pcm);
        }
        float[] levels = levels(pcm, probabilities.length);
        SpeechSpan span = SpeechSpan.find(probabilities, levels, new SpeechSpan.Settings(threshold,
                MIN_SPEECH_MILLIS / CHUNK_MILLIS, PAD_MILLIS / CHUNK_MILLIS, aboveBackground));
        if (log.isDebugEnabled())
        {
            double low = Math.max(0.01, threshold - SpeechSpan.THRESHOLD_GAP);
            log.debug("Voice check of {} ms: {} stretch(es) of speech {}, background level {}, {}",
                    probabilities.length * CHUNK_MILLIS,
                    SpeechSpan.stretches(probabilities, threshold, low).size(),
                    SpeechSpan.stretches(probabilities, threshold, low).stream()
                            .map(s -> (s[1] - s[0]) * CHUNK_MILLIS + " ms at level " + String.format("%.4f",
                                    rms(levels, s[0], s[1])))
                            .toList(),
                    String.format("%.4f", SpeechSpan.background(probabilities, levels, low)),
                    span == null ? "no speech: not sent to Whisper" : span.speechChunks() * CHUNK_MILLIS + " ms kept");
        }
        if (span == null)
        {
            return Optional.empty();
        }
        int bytesPerChunk = CHUNK_SAMPLES * WhisperClient.BYTES_PER_SAMPLE;
        return Optional.of(Arrays.copyOfRange(pcm, span.fromChunk() * bytesPerChunk,
                Math.min(pcm.length, span.toChunk() * bytesPerChunk)));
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

    private static double rms(float[] levels, int from, int to)
    {
        double sum = 0;
        for (int i = from; i < to; i++)
        {
            sum += (double) levels[i] * levels[i];
        }
        return Math.sqrt(sum / Math.max(1, to - from));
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
