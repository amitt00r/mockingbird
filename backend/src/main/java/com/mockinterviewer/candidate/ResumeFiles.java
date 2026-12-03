package com.mockinterviewer.candidate;

import com.mockinterviewer.common.PdfText;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import lombok.experimental.UtilityClass;

/** Checks an uploaded resume file before the AI reads it, and reads one locally where no AI call is wanted. */
@UtilityClass
public class ResumeFiles
{

    public static final long MAX_RESUME_BYTES = 10L * 1024 * 1024;
    public static final int MIN_RESUME_TEXT_CHARS = 50;
    public static final String PDF = "application/pdf";
    public static final String TEXT = "text/plain";

    /**
     * Validates the resume into {@code errors} (under "resume"); returns the normalised content type, {@link #PDF} or
     * {@link #TEXT}, or null when it is invalid.
     */
    public static String check(ResumeUpload resume, Map<String, String> errors)
    {
        if (resume == null || resume.data() == null || resume.data().length == 0)
        {
            errors.put("resume", "Upload your resume.");
            return null;
        }
        if (resume.data().length > MAX_RESUME_BYTES)
        {
            errors.put("resume", "Resume must be 10 MB or smaller.");
            return null;
        }
        String name = resume.fileName() == null ? "" : resume.fileName().toLowerCase();
        String type = resume.contentType() == null ? "" : resume.contentType().toLowerCase();
        if (type.equals(PDF) || name.endsWith(".pdf"))
        {
            if (!resume.isPdf())
            {
                errors.put("resume", "That file isn't a valid PDF. Export your resume to PDF again, or upload text.");
                return null;
            }
            return PDF;
        }
        if (type.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".md"))
        {
            String text = utf8(resume.data());
            if (text == null)
            {
                errors.put("resume", "That text file isn't readable (it must be UTF-8 text).");
                return null;
            }
            if (text.replaceAll("\\s", "").length() < MIN_RESUME_TEXT_CHARS)
            {
                errors.put("resume", "That resume looks empty. Upload the full resume.");
                return null;
            }
            return TEXT;
        }
        errors.put("resume", "Resume must be a PDF or a plain-text (.txt/.md) file.");
        return null;
    }

    /**
     * The file's text without the AI: a PDF's via PDFBox, a text file as UTF-8; empty when there is none (a scanned
     * PDF). For moving resumes stored before candidates existed, where no AI call should run at startup.
     */
    public static String localText(ResumeUpload resume)
    {
        if (resume.data() == null)
        {
            return "";
        }
        if (!resume.isPdf())
        {
            String text = utf8(resume.data());
            return text == null ? "" : text.strip();
        }
        try
        {
            return PdfText.extract(resume.data());
        }
        catch (IOException e)
        {
            return "";
        }
    }

    private static String utf8(byte[] data)
    {
        try
        {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        }
        catch (CharacterCodingException e)
        {
            return null;
        }
    }
}
