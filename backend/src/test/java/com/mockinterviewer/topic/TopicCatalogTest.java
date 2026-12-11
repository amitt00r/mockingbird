package com.mockinterviewer.topic;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class TopicCatalogTest
{

    @Test
    void categoriesKeepCatalogTopicsOnlyWithTheFocusTopicFirst()
    {
        assertThat(TopicCatalog.categories(List.of("redis", "Made-up", "Caching", "REDIS", "k8s", "Docker"), null))
                .containsExactly("Redis", "Caching", "Kubernetes");
        assertThat(TopicCatalog.categories(List.of("Caching", "Apache Kafka"), "kafka"))
                .containsExactly("Apache Kafka", "Caching");
        // A focus topic the user typed stays as typed, even though it isn't a catalog name.
        assertThat(TopicCatalog.categories(List.of("Made-up"), "Our Billing Platform"))
                .containsExactly("Our Billing Platform");
        assertThat(TopicCatalog.categories(null, null)).isEmpty();
    }

    @Test
    void catalogTopicsAreRecognisedByNameOrAlias()
    {
        assertThat(TopicCatalog.isCatalogTopic("spring  boot")).isTrue();
        assertThat(TopicCatalog.isCatalogTopic("DSA")).isTrue();
        assertThat(TopicCatalog.isCatalogTopic("System design: rate limiter")).isFalse();
        assertThat(TopicCatalog.isCatalogTopic(" ")).isFalse();
        assertThat(TopicCatalog.canonical("RAG")).isEqualTo("RAG Architecture");
        assertThat(TopicCatalog.canonical("langgraph")).isEqualTo("AI Agent Frameworks (LangChain, LangGraph)");
        assertThat(TopicCatalog.isCatalogTopic("Agentic AI & Multi-Agent Systems")).isTrue();
    }
}
