package com.mockinterviewer.design;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Against the real catalog, as people will name its problems. */
class DesignMatcherTest
{

    private final List<DesignProblem> catalog = DesignCatalog.load(DesignCatalog.RESOURCE);
    private final DesignMatcher matcher = new DesignMatcher(catalog);

    private String resolve(String name)
    {
        return matcher.resolve(name).map(DesignProblem::slug).orElse(null);
    }

    @Test
    void resolvesTitlesAliasesAndTypos()
    {
        assertThat(resolve("URL Shortener")).isEqualTo("url-shortener");
        assertThat(resolve("Url Shorter")).isEqualTo("url-shortener");
        assertThat(resolve("design a tinyurl clone")).isEqualTo("url-shortener");
        assertThat(resolve("Design WhatsApp")).isEqualTo("chat-system");
        assertThat(resolve("netflix")).isEqualTo("video-streaming");
        assertThat(resolve("rate limitter")).isEqualTo("rate-limiter");
        assertThat(resolve("Google Docs")).isEqualTo("collaborative-editor");
        assertThat(resolve("notification system")).isEqualTo("notification-system");
        assertThat(resolve("a quantum teleporter")).isNull();
        assertThat(resolve("   ")).isNull();
    }

    @Test
    void suggestsTheClosestTitlesForAnUnknownName()
    {
        assertThat(matcher.suggestions("hotel booking engine", 3)).contains("Hotel Reservation System");
    }

    @Test
    void everyNameBelongsToOneProblem()
    {
        Map<String, String> owner = new HashMap<>();
        for (DesignProblem p : catalog)
        {
            for (String n : p.aliases())
            {
                String key = DesignMatcher.normalise(n);
                assertThat(owner.put(key, p.slug())).as("alias " + n).isNull();
                assertThat(resolve(n)).as("alias " + n).isEqualTo(p.slug());
            }
            assertThat(resolve(p.title())).as(p.title()).isEqualTo(p.slug());
        }
    }
}
