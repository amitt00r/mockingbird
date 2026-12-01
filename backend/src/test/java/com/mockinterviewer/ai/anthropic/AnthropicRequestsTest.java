package com.mockinterviewer.ai.anthropic;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.models.messages.MessageCreateParams;
import org.junit.jupiter.api.Test;

class AnthropicRequestsTest
{

    private static MessageCreateParams params(String model)
    {
        MessageCreateParams.Builder builder = MessageCreateParams.builder().model(model).maxTokens(10)
                .addUserMessage("hi");
        AnthropicRequests.withRefusalFallback(builder, model);
        return builder.build();
    }

    @Test
    void refusalFallbackIsRequestedForModelsThatHaveOne()
    {
        MessageCreateParams sonnet = params("claude-sonnet-5-5");

        assertThat(sonnet._additionalHeaders().values("anthropic-beta")).contains("server-side-fallback-2026-07-01");
        assertThat(sonnet._additionalBodyProperties()).containsKey("fallbacks");
    }

    /** Claude Haiku has no server-side fallback: a list of fallback models would be rejected. */
    @Test
    void haikuRequestsCarryNoFallback()
    {
        MessageCreateParams haiku = params("claude-haiku-5-5");

        assertThat(haiku._additionalHeaders().values("anthropic-beta")).isEmpty();
        assertThat(haiku._additionalBodyProperties()).doesNotContainKey("fallbacks");
    }
}
