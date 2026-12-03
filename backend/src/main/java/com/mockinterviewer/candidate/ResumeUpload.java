package com.mockinterviewer.candidate;

import com.mockinterviewer.common.PdfText;

/** A resume file as uploaded: its name, declared content type and bytes. */
public record ResumeUpload(String fileName, String contentType, byte[] data)
{

    public boolean isPdf()
    {
        return PdfText.isPdf(data);
    }
}
