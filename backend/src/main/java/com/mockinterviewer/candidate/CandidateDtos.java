package com.mockinterviewer.candidate;

import java.time.Instant;

public final class CandidateDtos
{

    private CandidateDtos()
    {
    }

    /** A candidate without their resume text (fetched on its own); {@code interviewCount} counts every attempt. */
    public record CandidateResponse(Long id, String name, String resumeFileName, String resumeContentType,
            int resumeTextChars, Instant createdAt, Instant resumeUpdatedAt, long interviewCount)
    {

        public static CandidateResponse from(Candidate c, long interviewCount)
        {
            return new CandidateResponse(c.getId(), c.getName(), c.getResumeFileName(), c.getResumeContentType(),
                    c.getResumeText().length(), c.getCreatedAt(), c.getResumeUpdatedAt(), interviewCount);
        }
    }

    /** The resume as the AI read it: what interviews are given. */
    public record ResumeTextResponse(String text)
    {
    }
}
