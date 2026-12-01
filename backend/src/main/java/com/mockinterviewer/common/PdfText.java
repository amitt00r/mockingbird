package com.mockinterviewer.common;

import java.io.IOException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/** Text of a PDF via PDFBox. Extraction is deterministic, so the same file always gives the same text. */
public final class PdfText
{

    /** Less text than this means a scanned (image-only) PDF; the PDF itself is then the better input. */
    public static final int MIN_USABLE_CHARS = 200;

    private PdfText()
    {
    }

    public static boolean isPdf(byte[] data)
    {
        return data != null && data.length >= 5 && data[0] == '%' && data[1] == 'P' && data[2] == 'D'
                && data[3] == 'F' && data[4] == '-';
    }

    /** The PDF's text, stripped; empty when it has none. Throws when the bytes aren't a readable PDF. */
    public static String extract(byte[] pdf) throws IOException
    {
        try (PDDocument document = Loader.loadPDF(pdf))
        {
            return new PDFTextStripper().getText(document).strip();
        }
    }

    /** The PDF's text when there is enough of it to stand in for the PDF, else null (scanned or unreadable). */
    public static String usableText(byte[] pdf)
    {
        try
        {
            String text = extract(pdf);
            return text.length() >= MIN_USABLE_CHARS ? text : null;
        }
        catch (IOException e)
        {
            return null;
        }
    }
}
