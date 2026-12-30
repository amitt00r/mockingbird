package com.mockinterviewer.speech;

import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.candidate.CandidateRepository;
import com.mockinterviewer.common.NotFoundException;
import com.mockinterviewer.common.ValidationException;
import com.mockinterviewer.interview.InterviewRepository;
import com.mockinterviewer.speech.VoiceActivityDetector.Speech;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Candidates' voice profiles, which are optional: a candidate reads a few fixed sentences, each recording is checked
 * (enough clear speech, a quiet room), and their speech is averaged into one {@link VoiceProfile} kept with the
 * candidate. The recordings are not kept and nothing leaves the backend. Dictation then listens only to that voice
 * ({@link SpeakerMatcher}); for candidates without a profile it hears everyone, as before.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VoiceEnrolment
{

    /** The form asks for five sentences; fewer than this don't cover a voice. */
    public static final int MIN_RECORDINGS = 3;
    public static final int MAX_RECORDINGS = 10;
    /** One recording, in bytes: 30 seconds. */
    public static final int MAX_RECORDING_BYTES = 30 * SpeechToText.SAMPLE_RATE * SpeechToText.BYTES_PER_SAMPLE;
    public static final int MIN_SPEECH_MILLIS = 2_000;
    public static final double VOICE_THRESHOLD = 0.5;
    /** Quieter speech than this (RMS, 0-1) is too far from the microphone. */
    public static final double MIN_LEVEL = 0.008;
    /** In a quiet room speech is at least this many times louder than what is between the words. */
    public static final double QUIET_ROOM = 5;
    /** Each recording must sound at least this much like the others, or someone else read it. */
    public static final double SAME_VOICE = 0.5;

    private final VoiceActivityDetector voice;
    private final SpeakerMatcher speakers;
    private final CandidateRepository candidates;
    private final InterviewRepository interviews;

    /** @return why a recording can't be used, to show the candidate; null when it is good */
    public String problem(byte[] pcm)
    {
        if (pcm.length > MAX_RECORDING_BYTES)
        {
            return "That recording is too long. Read just the sentence.";
        }
        Speech any = voice.speechIn(pcm, VOICE_THRESHOLD, 0, 0);
        if (any == null)
        {
            return "Voice profiles aren't available: the voice detector can't run on this server.";
        }
        int millis = any.spans().stream().mapToInt(SpeechSpan::chunks).sum() * VoiceActivityDetector.CHUNK_MILLIS;
        if (millis < MIN_SPEECH_MILLIS)
        {
            return "Too little speech was heard. Read the whole sentence aloud.";
        }
        double level = UtteranceDetector.phraseLevel(
                PhraseRecognition.toSamples(VoiceActivityDetector.cut(pcm, any.spans())));
        if (level < MIN_LEVEL)
        {
            return "That was very quiet. Move closer to the microphone.";
        }
        if (level < any.background() * QUIET_ROOM)
        {
            return "There is too much background noise. Try again somewhere quieter.";
        }
        return null;
    }

    /** Makes the candidate's profile from their recordings, replacing any they had. */
    @Transactional
    public Candidate enrol(Long candidateId, List<byte[]> recordings)
    {
        Candidate candidate = candidate(candidateId);
        if (recordings.size() < MIN_RECORDINGS || recordings.size() > MAX_RECORDINGS)
        {
            throw invalid("Send " + MIN_RECORDINGS + " to " + MAX_RECORDINGS + " recordings.");
        }
        List<float[]> embeddings = new ArrayList<>();
        for (byte[] pcm : recordings)
        {
            String problem = problem(pcm);
            if (problem != null)
            {
                throw invalid("Sentence " + (embeddings.size() + 1) + ": " + problem);
            }
            float[] embedding = speakers.embedding(PhraseRecognition.toSamples(
                    VoiceActivityDetector.cut(pcm, voice.speechIn(pcm, VOICE_THRESHOLD, 0, 0).spans())));
            if (embedding == null)
            {
                throw new SpeechException("Voice profiles aren't available: the speaker model can't run on this server.");
            }
            embeddings.add(embedding);
        }
        for (int i = 0; i < embeddings.size(); i++)
        {
            List<float[]> others = new ArrayList<>(embeddings);
            float[] one = others.remove(i);
            double alike = VoiceProfile.average(others).similarity(one);
            log.debug("Candidate {}: sentence {} matches the others {}", candidateId, i + 1, String.format("%.2f", alike));
            if (alike < SAME_VOICE)
            {
                throw invalid("Sentence " + (i + 1) + " doesn't sound like the same person as the others. Record it again.");
            }
        }
        candidate.enrolVoice(VoiceProfile.average(embeddings).toBytes(), SpeakerMatcher.MODEL);
        log.info("Candidate {}: voice profile made from {} recordings", candidateId, recordings.size());
        return candidate;
    }

    @Transactional
    public void remove(Long candidateId)
    {
        candidate(candidateId).removeVoice();
        log.info("Candidate {}: voice profile deleted", candidateId);
    }

    /**
     * The voice to listen to in a dictation: the interview's candidate's, else the given candidate's.
     *
     * @return null when they have no profile (or it was made by another model): everyone is heard
     */
    @Transactional(readOnly = true)
    public VoiceProfile profileFor(Long interviewId, Long candidateId)
    {
        Candidate candidate = interviewId != null
                ? interviews.findById(interviewId).map(i -> i.getCandidate()).orElse(null)
                : candidateId == null ? null : candidates.findById(candidateId).orElse(null);
        return candidate == null || candidate.getVoiceProfile() == null
                || !SpeakerMatcher.MODEL.equals(candidate.getVoiceProfileModel())
                ? null : VoiceProfile.fromBytes(candidate.getVoiceProfile());
    }

    private Candidate candidate(Long id)
    {
        return candidates.findById(id).orElseThrow(() -> new NotFoundException("Candidate", id));
    }

    private static ValidationException invalid(String message)
    {
        return new ValidationException(Map.of("voice", message));
    }
}
