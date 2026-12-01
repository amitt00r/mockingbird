package com.mockinterviewer.ai.anthropic;

import com.anthropic.models.messages.Base64ImageSource;
import com.anthropic.models.messages.Base64PdfSource;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.DocumentBlockParam;
import com.anthropic.models.messages.ImageBlockParam;
import com.anthropic.models.messages.PlainTextSource;
import com.anthropic.models.messages.TextBlockParam;
import com.mockinterviewer.ai.AiContent;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import lombok.experimental.UtilityClass;

/** Turns the vendor-neutral {@link AiContent} parts into Messages API content blocks. */
@UtilityClass
class AnthropicContentBlocks
{

    static ContentBlockParam of(AiContent part)
    {
        return switch (part)
        {
            case AiContent.Text(String text, boolean cacheBreakpoint) ->
            {
                TextBlockParam.Builder b = TextBlockParam.builder().text(text);
                if (cacheBreakpoint)
                {
                    // One hour: coding and design turns are often more than 5 minutes apart, and a cache read
                    // refreshes the entry, so the 2x write is paid once per prefix instead of 1.25x per long gap.
                    b.cacheControl(CacheControlEphemeral.builder().ttl(CacheControlEphemeral.Ttl.TTL_1H).build());
                }
                yield ContentBlockParam.ofText(b.build());
            }
            case AiContent.Document(String title, byte[] data, boolean pdf) ->
            {
                DocumentBlockParam.Builder doc = DocumentBlockParam.builder().title(title);
                if (pdf)
                {
                    doc.source(Base64PdfSource.builder().data(Base64.getEncoder().encodeToString(data)).build());
                }
                else
                {
                    doc.source(PlainTextSource.builder().data(new String(data, StandardCharsets.UTF_8)).build());
                }
                yield ContentBlockParam.ofDocument(doc.build());
            }
            case AiContent.Image(byte[] png) -> ContentBlockParam.ofImage(ImageBlockParam.builder()
                    .source(Base64ImageSource.builder()
                            .mediaType(Base64ImageSource.MediaType.IMAGE_PNG)
                            .data(Base64.getEncoder().encodeToString(png))
                            .build())
                    .build());
        };
    }
}
