package com.mockinterviewer.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mockinterviewer.topic.TopicCatalog;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class RoundTypeTest
{

    @ParameterizedTest
    @EnumSource(RoundType.class)
    void everyFormatIsUsable(RoundType type)
    {
        RoundType.RoundFormat f = type.format();
        assertThat(f.label()).isNotBlank();
        assertThat(f.summary()).isNotBlank();
        assertThat(f.unit()).isNotBlank();
        assertThat(f.minQuestions()).isBetween(1, f.maxQuestions());
        assertThat(f.defaultQuestions(5)).isBetween(f.minQuestions(), f.maxQuestions());
        assertThat(f.defaultQuestions(99)).isBetween(f.minQuestions(), f.maxQuestions());
        assertThat(f.maxFollowUps(2)).isGreaterThanOrEqualTo(2);
        assertThat(f.minutesPerQuestion()).isPositive();
        assertThat(f.questionsFor(1)).isEqualTo(f.minQuestions());
        assertThat(f.questionsFor(10_000)).isEqualTo(f.maxQuestions());
        // The start form filters the topic catalog by these names.
        assertThat(f.topicCategories()).allSatisfy(c -> assertThat(TopicCatalog.CATEGORIES)
                .anySatisfy(cat -> assertThat(cat.name()).isEqualTo(c)));
    }

    @Test
    void labelsAreDistinct()
    {
        assertThat(Arrays.stream(RoundType.values()).map(t -> t.format().label())).doesNotHaveDuplicates();
    }

    @Test
    void parsesNamesIgnoringCase()
    {
        assertThat(RoundType.parse(null)).isEqualTo(RoundType.STANDARD);
        assertThat(RoundType.parse(" coding ")).isEqualTo(RoundType.CODING);
        assertThatThrownBy(() -> RoundType.parse("nope")).isInstanceOf(IllegalArgumentException.class);
        assertThat(RoundType.names()).startsWith("STANDARD").contains(" or ").endsWith(RoundType.values()[RoundType.values().length - 1].name());
    }

    @Test
    void openEndedFollowUpsUseTheCapOnlyAsALimit()
    {
        assertThat(RoundType.STANDARD.format().maxFollowUps(2)).isEqualTo(2);
        assertThat(RoundType.CODING.format().maxFollowUps(2)).isEqualTo(Interview.CODING_FOLLOW_UP_LIMIT);
    }

    @Test
    void anHourIsFiveStandardQuestionsTwoCodingProblemsOrOneDesign()
    {
        assertThat(RoundType.STANDARD.format().minutes(5)).isEqualTo(60);
        assertThat(RoundType.CODING.format().minutes(2)).isEqualTo(60);
        assertThat(RoundType.SYSTEM_DESIGN.format().minutes(1)).isEqualTo(60);
        // A shorter limit asks fewer questions; system design can't be shortened.
        assertThat(RoundType.STANDARD.format().questionsFor(30)).isEqualTo(2);
        assertThat(RoundType.CODING.format().questionsFor(45)).isEqualTo(1);
        assertThat(RoundType.SYSTEM_DESIGN.format().questionsFor(30)).isEqualTo(1);
    }
}
