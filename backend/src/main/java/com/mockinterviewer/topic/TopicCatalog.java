package com.mockinterviewer.topic;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The master list of interview topics offered as suggestions when setting up a round. It only suggests: candidates
 * can type any topic. Its other job is keeping names consistent, so "spring boot", "SpringBoot" and "Spring Boot"
 * all become the same topic and per-topic results line up across interviews ({@link #canonical}).
 */
public final class TopicCatalog
{

    /** Most focus topics a round can have; also capped by the number of main questions. */
    public static final int MAX_TOPICS = 8;
    public static final int MAX_TOPIC_CHARS = 60;
    public static final List<Category> CATEGORIES = List.of(
            new Category("Data Structures & Algorithms", List.of(
                    "Data Structures & Algorithms", "Arrays & Strings", "Hashing", "Linked Lists",
                    "Stacks & Queues", "Trees & BSTs", "Heaps & Priority Queues", "Graphs", "Tries",
                    "Sorting & Searching", "Binary Search", "Two Pointers & Sliding Window",
                    "Recursion & Backtracking", "Dynamic Programming", "Greedy Algorithms", "Bit Manipulation",
                    "Math", "Data Structure Design", "Complexity Analysis")),
            new Category("Java", List.of(
                    "Java Core", "OOP Principles", "Collections Framework", "Generics", "Exception Handling",
                    "Java Streams & Lambdas", "Concurrency & Multithreading", "Virtual Threads",
                    "JVM Internals & Memory Model", "Garbage Collection & Tuning", "Modern Java (17-21)",
                    "Java Performance")),
            new Category("Spring", List.of(
                    "Spring Core & Dependency Injection", "Spring Boot", "Spring MVC & REST APIs",
                    "Spring Data JPA & Hibernate", "Spring Transactions", "Spring Security", "Spring Cloud",
                    "Spring WebFlux & Reactive", "Spring AOP", "Testing Spring Applications")),
            new Category("System Design", List.of(
                    "High-Level System Design", "Low-Level Design", "Design Patterns", "SOLID & Clean Architecture",
                    "Microservices Architecture", "Distributed Systems", "Scalability & Performance", "Caching",
                    "API Design", "Event-Driven Architecture", "Consistency & CAP", "Resilience & Fault Tolerance",
                    "Rate Limiting & Load Balancing")),
            new Category("Messaging & Streaming", List.of(
                    "Messaging & Queues", "Apache Kafka", "RabbitMQ", "JMS & ActiveMQ", "AWS SQS & SNS",
                    "Stream Processing", "Delivery Guarantees & Idempotency", "Event Sourcing & CQRS")),
            new Category("Databases", List.of(
                    "SQL & Query Optimisation", "Database Design & Normalisation", "Indexing",
                    "Transactions & Isolation Levels", "PostgreSQL", "MySQL", "NoSQL Databases", "MongoDB",
                    "Redis", "Cassandra", "Elasticsearch", "Sharding & Replication")),
            new Category("Cloud & DevOps", List.of(
                    "AWS", "Azure", "Google Cloud", "Docker", "Kubernetes", "CI/CD", "Terraform & IaC",
                    "Observability (Logs, Metrics, Tracing)", "Linux & Shell", "Git")),
            new Category("CS Fundamentals", List.of(
                    "Operating Systems", "Computer Networks", "HTTP & Web Fundamentals", "DBMS Concepts",
                    "Compilers & Runtimes")),
            new Category("Testing & Quality", List.of(
                    "Unit Testing (JUnit & Mockito)", "Integration Testing", "Test-Driven Development",
                    "Clean Code & Refactoring", "Code Review")),
            new Category("Security", List.of(
                    "Application Security (OWASP)", "Authentication & Authorisation", "OAuth2 & JWT",
                    "Cryptography Basics")),
            new Category("Frontend", List.of(
                    "JavaScript", "TypeScript", "React", "HTML & CSS", "Browser Internals", "Web Performance",
                    "Frontend State Management")),
            new Category("Other Languages", List.of(
                    "Python", "Go", "Kotlin", "C++", "C# & .NET", "Node.js", "Rust")),
            new Category("Data & AI", List.of(
                    "Machine Learning Fundamentals", "LLMs & Generative AI", "Data Engineering & ETL",
                    "Apache Spark", "Data Modelling & Warehousing")),
            new Category("Generative & Agentic AI", List.of(
                    "Agentic AI & Multi-Agent Systems", "AI Agent Frameworks (LangChain, LangGraph)",
                    "Agent Memory & Context Management", "Tool Calling & MCP", "RAG Architecture",
                    "Vector Databases & Embeddings", "Prompt Engineering", "LLM Evaluation & Guardrails",
                    "LLM Observability & LLMOps", "Enterprise LLM Integration", "Spring AI",
                    "AI Security & Governance")),
            new Category("Behavioural & Leadership", List.of(
                    "Behavioural (STAR)", "Project Deep Dive", "Ownership & Impact", "Conflict Resolution",
                    "Leadership & Mentoring", "Stakeholder Management", "Product Sense", "Agile & Delivery")));

    /** Common shorthand for catalog topics, keyed by {@link #key}. */
    public static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("dsa", "Data Structures & Algorithms"),
            Map.entry("datastructures", "Data Structures & Algorithms"),
            Map.entry("algorithms", "Data Structures & Algorithms"),
            Map.entry("dp", "Dynamic Programming"),
            Map.entry("corejava", "Java Core"),
            Map.entry("java", "Java Core"),
            Map.entry("oop", "OOP Principles"),
            Map.entry("oops", "OOP Principles"),
            Map.entry("collections", "Collections Framework"),
            Map.entry("multithreading", "Concurrency & Multithreading"),
            Map.entry("concurrency", "Concurrency & Multithreading"),
            Map.entry("jvm", "JVM Internals & Memory Model"),
            Map.entry("gc", "Garbage Collection & Tuning"),
            Map.entry("streams", "Java Streams & Lambdas"),
            Map.entry("springcore", "Spring Core & Dependency Injection"),
            Map.entry("jpa", "Spring Data JPA & Hibernate"),
            Map.entry("hibernate", "Spring Data JPA & Hibernate"),
            Map.entry("springdata", "Spring Data JPA & Hibernate"),
            Map.entry("webflux", "Spring WebFlux & Reactive"),
            Map.entry("systemdesign", "High-Level System Design"),
            Map.entry("hld", "High-Level System Design"),
            Map.entry("lld", "Low-Level Design"),
            Map.entry("microservices", "Microservices Architecture"),
            Map.entry("messaging", "Messaging & Queues"),
            Map.entry("messagingservices", "Messaging & Queues"),
            Map.entry("messagequeues", "Messaging & Queues"),
            Map.entry("kafka", "Apache Kafka"),
            Map.entry("sql", "SQL & Query Optimisation"),
            Map.entry("nosql", "NoSQL Databases"),
            Map.entry("postgres", "PostgreSQL"),
            Map.entry("gcp", "Google Cloud"),
            Map.entry("k8s", "Kubernetes"),
            Map.entry("cicd", "CI/CD"),
            Map.entry("terraform", "Terraform & IaC"),
            Map.entry("observability", "Observability (Logs, Metrics, Tracing)"),
            Map.entry("os", "Operating Systems"),
            Map.entry("networking", "Computer Networks"),
            Map.entry("dbms", "DBMS Concepts"),
            Map.entry("junit", "Unit Testing (JUnit & Mockito)"),
            Map.entry("unittesting", "Unit Testing (JUnit & Mockito)"),
            Map.entry("tdd", "Test-Driven Development"),
            Map.entry("owasp", "Application Security (OWASP)"),
            Map.entry("oauth", "OAuth2 & JWT"),
            Map.entry("jwt", "OAuth2 & JWT"),
            Map.entry("js", "JavaScript"),
            Map.entry("ts", "TypeScript"),
            Map.entry("golang", "Go"),
            Map.entry("dotnet", "C# & .NET"),
            Map.entry("ml", "Machine Learning Fundamentals"),
            Map.entry("genai", "LLMs & Generative AI"),
            Map.entry("llm", "LLMs & Generative AI"),
            Map.entry("spark", "Apache Spark"),
            Map.entry("agenticai", "Agentic AI & Multi-Agent Systems"),
            Map.entry("agents", "Agentic AI & Multi-Agent Systems"),
            Map.entry("aiagents", "Agentic AI & Multi-Agent Systems"),
            Map.entry("multiagent", "Agentic AI & Multi-Agent Systems"),
            Map.entry("langchain", "AI Agent Frameworks (LangChain, LangGraph)"),
            Map.entry("langgraph", "AI Agent Frameworks (LangChain, LangGraph)"),
            Map.entry("crewai", "AI Agent Frameworks (LangChain, LangGraph)"),
            Map.entry("autogen", "AI Agent Frameworks (LangChain, LangGraph)"),
            Map.entry("toolcalling", "Tool Calling & MCP"),
            Map.entry("mcp", "Tool Calling & MCP"),
            Map.entry("rag", "RAG Architecture"),
            Map.entry("vectordb", "Vector Databases & Embeddings"),
            Map.entry("vectorsearch", "Vector Databases & Embeddings"),
            Map.entry("embeddings", "Vector Databases & Embeddings"),
            Map.entry("prompting", "Prompt Engineering"),
            Map.entry("evals", "LLM Evaluation & Guardrails"),
            Map.entry("guardrails", "LLM Evaluation & Guardrails"),
            Map.entry("llmops", "LLM Observability & LLMOps"),
            Map.entry("behavioural", "Behavioural (STAR)"),
            Map.entry("behavioral", "Behavioural (STAR)"));
    /** Most categories a question counts under on the progress dashboard. */
    public static final int MAX_CATEGORIES = 3;
    private static final Map<String, String> BY_KEY = new HashMap<>();
    private static final Set<String> CATALOG_KEYS = new HashSet<>();

    public record Category(String name, List<String> topics)
    {
    }

    static
    {
        CATEGORIES.forEach(c -> c.topics().forEach(t ->
        {
            BY_KEY.put(key(t), t);
            CATALOG_KEYS.add(key(t));
        }));
        ALIASES.forEach(BY_KEY::putIfAbsent);
    }

    private TopicCatalog()
    {
    }

    /**
     * The catalog name for {@code topic} when it matches one (ignoring case, spacing and punctuation, or via a
     * common alias such as "DSA" or "k8s"); otherwise the topic as typed, trimmed with whitespace collapsed.
     */
    public static String canonical(String topic)
    {
        String cleaned = topic.strip().replaceAll("\\s+", " ");
        return BY_KEY.getOrDefault(key(cleaned), cleaned);
    }

    /** True when {@code topic} is a catalog topic, as named or via an alias. */
    public static boolean isCatalogTopic(String topic)
    {
        return topic != null && !topic.isBlank() && CATALOG_KEYS.contains(key(canonical(topic)));
    }

    /**
     * The categories a planned question is stored with: catalog topics only (canonical names, each once, at most
     * {@link #MAX_CATEGORIES}), with the slot's focus topic first when there is one, kept as typed if it is not in
     * the catalog. Empty when none are left (the dashboard then falls back to the question's topic).
     */
    public static List<String> categories(List<String> proposed, String focusTopic)
    {
        Map<String, String> chosen = new LinkedHashMap<>();
        if (focusTopic != null && !focusTopic.isBlank())
        {
            String name = canonical(focusTopic);
            chosen.put(key(name), name);
        }
        for (String p : proposed == null ? List.<String>of() : proposed)
        {
            if (chosen.size() < MAX_CATEGORIES && isCatalogTopic(p))
            {
                String name = canonical(p);
                chosen.putIfAbsent(key(name), name);
            }
        }
        return List.copyOf(chosen.values());
    }

    /** Matching key: lower case, letters and digits only, except '+' and '#' so C++ and C# stay distinct. */
    public static String key(String topic)
    {
        return topic.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}+#]", "");
    }

    /** Topics a round may focus on: never more than one per main question. */
    public static int maxTopics(int mainQuestions)
    {
        return Math.max(1, Math.min(MAX_TOPICS, mainQuestions));
    }
}
