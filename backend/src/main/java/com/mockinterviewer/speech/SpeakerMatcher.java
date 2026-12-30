package com.mockinterviewer.speech;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.mockinterviewer.config.VoiceProfileProperties;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Tells whether speech is the enrolled candidate's, with a speaker model run here by ONNX Runtime
 * ({@code resources/voiceprint/}): the model turns audio into an embedding, and two embeddings of one voice point the
 * same way. A turn of speech is judged in overlapping windows, so someone who cuts in is dropped and the candidate's
 * own words around them stay. Two people talking at the same moment can't be pulled apart: such a moment is kept or
 * dropped whole, by whose voice dominates. The model is loaded on first use; where it can't run, everything is kept.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class SpeakerMatcher
{

    public static final String MODEL = "wespeaker_en_voxceleb_resnet34_LM";
    /** Long enough to tell voices apart (about 1% errors at 1.5 s on LibriSpeech, about 6% at 0.8 s). */
    public static final int WINDOW_CHUNKS = 1500 / VoiceActivityDetector.CHUNK_MILLIS;
    public static final int HOP_CHUNKS = 500 / VoiceActivityDetector.CHUNK_MILLIS;
    /** A shorter turn ("Yes.") says little about the voice, so it only has to pass {@link #SHORT_THRESHOLD_SHARE}. */
    public static final int SHORT_CHUNKS = 1000 / VoiceActivityDetector.CHUNK_MILLIS;
    public static final double SHORT_THRESHOLD_SHARE = 0.8;
    /**
     * In a turn the candidate is clearly speaking in, only sound this far from their voice is dropped: when someone talks
     * at the same moment the score sinks, and losing the candidate's words is worse than a stray one of theirs.
     */
    public static final double TALKED_OVER_SHARE = 0.7;
    /** Speech with a pause no longer than this is one turn. */
    public static final int TURN_GAP_CHUNKS = 300 / VoiceActivityDetector.CHUNK_MILLIS;
    /** Inside a turn, a change of voice shorter than this is a wobble in the scores, not another person. */
    public static final int MIN_CHANGE_CHUNKS = 400 / VoiceActivityDetector.CHUNK_MILLIS;

    private final VoiceProfileProperties props;
    private final OrtEnvironment environment = OrtEnvironment.getEnvironment();

    private OrtSession session;
    private boolean unavailable;

    /** @return the parts of {@code spans} (chunks of {@code pcm}, in order) spoken by the profile's owner */
    public List<SpeechSpan> matching(byte[] pcm, List<SpeechSpan> spans, VoiceProfile profile)
    {
        float[] samples = PhraseRecognition.toSamples(pcm);
        List<SpeechSpan> kept = new ArrayList<>();
        for (SpeechSpan turn : SpeechSpan.merged(spans, TURN_GAP_CHUNKS))
        {
            boolean[] mine = mine(samples, turn, profile);
            if (mine == null)
            {
                return spans;
            }
            for (SpeechSpan span : spans)
            {
                int start = -1;
                for (int c = Math.max(span.fromChunk(), turn.fromChunk()); c <= Math.min(span.toChunk(), turn.toChunk()); c++)
                {
                    boolean keep = c < Math.min(span.toChunk(), turn.toChunk()) && mine[c - turn.fromChunk()];
                    if (keep && start < 0)
                    {
                        start = c;
                    }
                    else if (!keep && start >= 0)
                    {
                        kept.add(new SpeechSpan(start, c));
                        start = -1;
                    }
                }
            }
        }
        return kept;
    }

    /** Which chunks of a turn are the profile's voice; null when the model can't run. */
    private boolean[] mine(float[] samples, SpeechSpan turn, VoiceProfile profile)
    {
        int length = turn.chunks();
        double[] sum = new double[length];
        int[] windows = new int[length];
        List<String> scores = new ArrayList<>();
        for (int at = 0; ; at += HOP_CHUNKS)
        {
            int from = Math.max(0, Math.min(at, length - WINDOW_CHUNKS));
            int to = Math.min(length, from + WINDOW_CHUNKS);
            float[] embedding = embedding(Arrays.copyOfRange(samples,
                    (turn.fromChunk() + from) * VoiceActivityDetector.CHUNK_SAMPLES,
                    Math.min(samples.length, (turn.fromChunk() + to) * VoiceActivityDetector.CHUNK_SAMPLES)));
            if (embedding == null)
            {
                return null;
            }
            double score = profile.similarity(embedding);
            scores.add(String.format("%.2f", score));
            for (int c = from; c < to; c++)
            {
                sum[c] += score;
                windows[c]++;
            }
            if (to == length)
            {
                break;
            }
        }
        double threshold = props.threshold() * (length < SHORT_CHUNKS ? SHORT_THRESHOLD_SHARE : 1);
        if (IntStream.range(0, length).anyMatch(c -> sum[c] / windows[c] >= props.threshold()))
        {
            threshold = props.threshold() * TALKED_OVER_SHARE;
        }
        boolean[] mine = new boolean[length];
        for (int c = 0; c < length; c++)
        {
            mine[c] = sum[c] / windows[c] >= threshold;
        }
        smooth(mine);
        log.debug("Voice match of {} ms: {} (needs {})", length * VoiceActivityDetector.CHUNK_MILLIS, scores,
                String.format("%.2f", threshold));
        return mine;
    }

    /** Runs shorter than {@link #MIN_CHANGE_CHUNKS} take the decision of what comes before them (or after, first). */
    static void smooth(boolean[] mine)
    {
        for (int from = 0; from < mine.length; )
        {
            int to = from;
            while (to < mine.length && mine[to] == mine[from])
            {
                to++;
            }
            if (to - from < MIN_CHANGE_CHUNKS && to - from < mine.length)
            {
                Arrays.fill(mine, from, to, from > 0 ? mine[from - 1] : mine[to]);
            }
            from = to;
        }
    }

    /** @return the voice in {@code samples} (16 kHz) as a unit vector; null when too short or the model can't run */
    public float[] embedding(float[] samples)
    {
        float[][] features = MelFilterbank.features(samples);
        OrtSession model = features.length == 0 ? null : session();
        if (model == null)
        {
            return null;
        }
        try (OnnxTensor input = OnnxTensor.createTensor(environment, new float[][][] {features});
             OrtSession.Result result = model.run(Map.of(model.getInputNames().iterator().next(), input)))
        {
            return VoiceProfile.unit(((float[][]) result.get(0).getValue())[0]);
        }
        catch (OrtException e)
        {
            log.warn("The speaker model failed; the voice isn't checked", e);
            return null;
        }
    }

    private synchronized OrtSession session()
    {
        if (session == null && !unavailable)
        {
            String file = "/voiceprint/" + MODEL + ".onnx";
            try (InputStream in = getClass().getResourceAsStream(file);
                 OrtSession.SessionOptions options = new OrtSession.SessionOptions())
            {
                if (in == null)
                {
                    throw new IOException(file + " is missing");
                }
                options.setIntraOpNumThreads(2);
                session = environment.createSession(in.readAllBytes(), options);
            }
            catch (IOException | OrtException | UnsatisfiedLinkError e)
            {
                unavailable = true;
                log.warn("The speaker model can't run here, so voices aren't matched: {}", e.toString());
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
