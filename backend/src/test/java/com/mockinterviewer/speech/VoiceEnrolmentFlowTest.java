package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mockinterviewer.candidate.Candidate;
import com.mockinterviewer.candidate.CandidateRepository;
import com.mockinterviewer.candidate.ResumeUpload;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/** Optional voice profiles: enrolling from recordings, whose voice dictation then matches, and deleting them. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:voicetest;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@RequiredArgsConstructor
class VoiceEnrolmentFlowTest
{

    private final MockMvc mvc;
    private final CandidateRepository candidates;
    private final VoiceEnrolment enrolment;
    private final SpeakerMatcher speakers;

    private Long alex;
    private Long sam;

    @BeforeEach
    void setUp()
    {
        candidates.deleteAll();
        alex = candidate("Alex");
        sam = candidate("Sam");
    }

    @Test
    void onlyTheCandidateWhoEnrolledIsMatched() throws Exception
    {
        mvc.perform(get("/api/candidates")).andExpect(jsonPath("$[0].voiceEnrolledAt").value(nullValue()));
        assertThat(enrolment.profileFor(null, alex)).isNull();

        enrol(alex, Recordings.enrolment()).andExpect(status().isNoContent());

        mvc.perform(get("/api/candidates"))
                .andExpect(jsonPath("$[0].voiceEnrolledAt").value(notNullValue()))
                .andExpect(jsonPath("$[1].voiceEnrolledAt").value(nullValue()));
        VoiceProfile profile = enrolment.profileFor(null, alex);
        assertThat(profile.similarity(speakers.embedding(Recordings.candidate()))).isGreaterThan(0.6);
        assertThat(profile.similarity(speakers.embedding(Recordings.someoneElse()))).isLessThan(0.25);
        assertThat(enrolment.profileFor(null, sam)).isNull();
        assertThat(enrolment.profileFor(null, null)).isNull();

        mvc.perform(delete("/api/candidates/" + alex + "/voice-profile")).andExpect(status().isNoContent());
        assertThat(enrolment.profileFor(null, alex)).isNull();
        assertThat(candidates.findById(alex).orElseThrow().getVoiceProfile()).isNull();
    }

    @Test
    void refusesRecordingsThatWouldMakeABadProfile() throws Exception
    {
        enrol(alex, Recordings.enrolment().subList(0, 2)).andExpect(status().isBadRequest());

        List<float[]> twoPeople = new ArrayList<>(Recordings.enrolment());
        twoPeople.set(2, Recordings.someoneElse());
        enrol(alex, twoPeople).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.voice").value(containsString("Sentence 3")));
        assertThat(enrolment.profileFor(null, alex)).isNull();

        enrol(-1L, Recordings.enrolment()).andExpect(status().isNotFound());
    }

    @Test
    void saysWhatIsWrongWithARecordingAsSoonAsItIsMade() throws Exception
    {
        float[] sentence = Recordings.join(Recordings.room(0.5), Recordings.candidate(), Recordings.room(0.5));
        check(sentence).andExpect(jsonPath("$.problem").value(nullValue()));
        check(Recordings.room(4)).andExpect(jsonPath("$.problem").value(containsString("Too little speech")));
        check(Recordings.louder(sentence, 0.03)).andExpect(jsonPath("$.problem").value(containsString("quiet")));
        check(Recordings.mix(sentence, Recordings.hiss(5, 0.04)))
                .andExpect(jsonPath("$.problem").value(containsString("background noise")));
    }

    private Long candidate(String name)
    {
        return candidates.save(new Candidate(name, new ResumeUpload("cv.txt", "text/plain", new byte[] {1}), "Engineer"))
                .getId();
    }

    private ResultActions check(float[] recording) throws Exception
    {
        return mvc.perform(post("/api/speech/voice-sample").contentType(MediaType.APPLICATION_OCTET_STREAM)
                .content(PhraseRecognition.toPcm(recording))).andExpect(status().isOk());
    }

    private ResultActions enrol(Long id, List<float[]> recordings) throws Exception
    {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/candidates/" + id + "/voice-profile");
        recordings.forEach(r -> request.file(new MockMultipartFile("recordings", "sentence.pcm",
                MediaType.APPLICATION_OCTET_STREAM_VALUE, PhraseRecognition.toPcm(r))));
        return mvc.perform(request);
    }
}
