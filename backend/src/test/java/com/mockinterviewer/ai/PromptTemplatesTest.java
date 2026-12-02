package com.mockinterviewer.ai;

import static com.mockinterviewer.ai.PromptTemplates.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mockinterviewer.interview.RoundType;
import org.junit.jupiter.api.Test;

class PromptTemplatesTest
{

    @Test
    void aBackslashAtTheEndOfALineJoinsItAndTrailingNewlinesAreDropped()
    {
        assertThat(PromptTemplates.text("test/fixed")).isEqualTo("One long line.\nSecond line.");
    }

    @Test
    void valuesAreInsertedAsTheyAreAndEmptyOnesCountAsFalse()
    {
        assertThat(PromptTemplates.render("test/greeting", model("name", "<Alex & co>", "extra", "")))
                .isEqualTo("Hello <Alex & co>, welcome.");
        assertThat(PromptTemplates.render("test/greeting", model("name", "Alex", "extra", "remote")))
                .isEqualTo("Hello Alex, welcome (remote).");
        assertThat(PromptTemplates.render("test/greeting", model("name", "Alex", "extra", null)))
                .as("null is empty").isEqualTo("Hello Alex, welcome.");
    }

    @Test
    void aMissingValueOrFileIsAnError()
    {
        assertThatThrownBy(() -> PromptTemplates.render("test/greeting", model("extra", "")))
                .hasMessageContaining("name");
        assertThatThrownBy(() -> PromptTemplates.text("test/nope")).hasMessageContaining("prompts/test/nope.txt");
        assertThat(PromptTemplates.optionalText("test/nope")).isEmpty();
    }

    @Test
    void everyRoundTypeHasItsPrompts()
    {
        for (RoundType type : RoundType.values())
        {
            assertThat(RoundPrompts.of(type).unit()).as(type.name()).isNotBlank();
        }
        assertThat(RoundPrompts.of(RoundType.SYSTEM_DESIGN).guidance()).contains("1. Scope (about 7 minutes)")
                .doesNotEndWith("\n");
    }

    @Test
    void aFailingHiddenTestIsRevealedInSteps()
    {
        RoundPrompts coding = RoundPrompts.of(RoundType.CODING);
        assertThat(coding.guidance())
                .contains("A failing example (a visible test): say which one fails and what their code returned")
                .contains("A failing hidden test, the first time it comes up: do not give its input")
                .contains("give the exact input and what their code returned for it, but never the fix");
        assertThat(coding.finalGuidance()).contains("needing the exact input of a hidden test to find their bug "
                + "costs a bit more");
    }
}
