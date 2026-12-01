package com.mockinterviewer.ai.openai;

import com.mockinterviewer.ai.AiContent;
import com.openai.models.chat.completions.ChatCompletionContentPart;
import com.openai.models.chat.completions.ChatCompletionContentPartImage;
import com.openai.models.chat.completions.ChatCompletionContentPartText;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import lombok.experimental.UtilityClass;

/**
 * Turns the vendor-neutral {@link AiContent} parts into Chat Completions content parts: PDFs as base64 file parts,
 * images as data URLs. OpenAI caches long prompt prefixes automatically, so cache breakpoints are ignored.
 */
@UtilityClass
class OpenAiContentParts
{

    static ChatCompletionContentPart of(AiContent content)
    {
        return switch (content)
        {
            case AiContent.Text(String text, boolean ignoredBreakpoint) -> text(text);
            case AiContent.Document(String title, byte[] data, boolean pdf) -> pdf
                    ? ChatCompletionContentPart.ofFile(ChatCompletionContentPart.File.builder()
                            .file(ChatCompletionContentPart.File.FileObject.builder()
                                    .filename(title.replaceAll("[^A-Za-z0-9._-]+", "-") + ".pdf")
                                    .fileData("data:application/pdf;base64," + Base64.getEncoder().encodeToString(data))
                                    .build())
                            .build())
                    : text("<document title=\"" + title + "\">\n"
                            + new String(data, StandardCharsets.UTF_8) + "\n</document>\n\n");
            case AiContent.Image(byte[] png) -> ChatCompletionContentPart.ofImageUrl(
                    ChatCompletionContentPartImage.builder()
                            .imageUrl(ChatCompletionContentPartImage.ImageUrl.builder()
                                    .url("data:image/png;base64," + Base64.getEncoder().encodeToString(png))
                                    .build())
                            .build());
        };
    }

    private static ChatCompletionContentPart text(String text)
    {
        return ChatCompletionContentPart.ofText(ChatCompletionContentPartText.builder().text(text).build());
    }
}
