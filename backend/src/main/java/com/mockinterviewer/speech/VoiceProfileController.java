package com.mockinterviewer.speech;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Optional voice profiles ({@link VoiceEnrolment}). Recordings are raw mono 16-bit little-endian samples at
 * {@link SpeechToText#SAMPLE_RATE}, as dictation sends them.
 */
@RestController
@RequiredArgsConstructor
public class VoiceProfileController
{

    private final VoiceEnrolment enrolment;

    /** @param problem what to tell the candidate, who then reads the sentence again; null when the recording is good */
    public record RecordingCheck(String problem)
    {
    }

    /** Checks one sentence as soon as it is read, before the candidate exists; nothing is kept. */
    @PostMapping(value = "/api/speech/voice-sample", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public RecordingCheck check(@RequestBody byte[] pcm)
    {
        return new RecordingCheck(enrolment.problem(pcm));
    }

    /** Multipart: one {@code recordings} part per sentence. Replaces the candidate's profile. */
    @PostMapping(value = "/api/candidates/{id}/voice-profile", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void enrol(@PathVariable Long id, @RequestPart List<MultipartFile> recordings) throws IOException
    {
        List<byte[]> audio = new ArrayList<>();
        for (MultipartFile recording : recordings)
        {
            audio.add(recording.getBytes());
        }
        enrolment.enrol(id, audio);
    }

    @DeleteMapping("/api/candidates/{id}/voice-profile")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long id)
    {
        enrolment.remove(id);
    }
}
