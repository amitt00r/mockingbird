package com.mockinterviewer.problem;

import com.mockinterviewer.topic.TopicCatalog;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The fixed list of concepts catalog problems are tagged with (one or more each). Focus topics map onto them
 * ({@link #forTopic}), so a round on "Graphs" draws only graph problems.
 */
public enum Concept
{
    ARRAY("Arrays", "Arrays & Strings"),
    STRING("Strings", "Arrays & Strings"),
    HASHING("Hashing", "Hashing"),
    TWO_POINTERS("Two pointers", "Two Pointers & Sliding Window"),
    SLIDING_WINDOW("Sliding window", "Two Pointers & Sliding Window"),
    PREFIX_SUM("Prefix sums", "Arrays & Strings"),
    STACK("Stacks", "Stacks & Queues"),
    MONOTONIC_STACK("Monotonic stack", "Stacks & Queues"),
    QUEUE("Queues", "Stacks & Queues"),
    LINKED_LIST("Linked lists", "Linked Lists"),
    HEAP("Heaps", "Heaps & Priority Queues"),
    BINARY_SEARCH("Binary search", "Binary Search"),
    SORTING("Sorting", "Sorting & Searching"),
    INTERVALS("Intervals", "Greedy Algorithms"),
    GREEDY("Greedy", "Greedy Algorithms"),
    TREE("Trees", "Trees & BSTs"),
    BST("Binary search trees", "Trees & BSTs"),
    TRIE("Tries", "Tries"),
    GRAPH("Graphs", "Graphs"),
    GRAPH_BFS("Graphs: BFS", "Graphs"),
    GRAPH_DFS("Graphs: DFS", "Graphs"),
    TOPOLOGICAL_SORT("Topological sort", "Graphs"),
    UNION_FIND("Union-find", "Graphs"),
    SHORTEST_PATH("Shortest paths", "Graphs"),
    BACKTRACKING("Backtracking", "Recursion & Backtracking"),
    DP_1D("Dynamic programming", "Dynamic Programming"),
    DP_2D("Dynamic programming: 2D", "Dynamic Programming"),
    BIT_MANIPULATION("Bit manipulation", "Bit Manipulation"),
    MATH("Math", "Math"),
    MATRIX("Matrices", "Arrays & Strings"),
    DESIGN("Design", "Data Structure Design");

    private final String label;
    private final String topic;

    Concept(String label, String topic)
    {
        this.label = label;
        this.topic = topic;
    }

    /** How the concept is shown, e.g. as a question's topic. */
    public String label()
    {
        return label;
    }

    /**
     * The {@link TopicCatalog} topic the concept belongs to: the category a problem whose main concept this is
     * counts under on the progress dashboard, whether or not the round had focus topics.
     */
    public String topic()
    {
        return topic;
    }

    /** The concept shown as {@code label} (as older coding questions stored their topic), if any. */
    public static Optional<Concept> byLabel(String label)
    {
        return label == null ? Optional.empty()
                : Arrays.stream(values()).filter(c -> c.label.equalsIgnoreCase(label.strip())).findFirst();
    }

    /** The Data Structures & Algorithms topics of {@link TopicCatalog} and the concepts each covers. */
    private static final Map<String, Set<Concept>> BY_TOPIC = Map.ofEntries(
            Map.entry("Arrays & Strings", EnumSet.of(ARRAY, STRING, MATRIX, PREFIX_SUM)),
            Map.entry("Hashing", EnumSet.of(HASHING)),
            Map.entry("Linked Lists", EnumSet.of(LINKED_LIST)),
            Map.entry("Stacks & Queues", EnumSet.of(STACK, MONOTONIC_STACK, QUEUE)),
            Map.entry("Trees & BSTs", EnumSet.of(TREE, BST)),
            Map.entry("Heaps & Priority Queues", EnumSet.of(HEAP)),
            Map.entry("Graphs", EnumSet.of(GRAPH, GRAPH_BFS, GRAPH_DFS, TOPOLOGICAL_SORT, UNION_FIND, SHORTEST_PATH)),
            Map.entry("Tries", EnumSet.of(TRIE)),
            Map.entry("Sorting & Searching", EnumSet.of(SORTING, BINARY_SEARCH)),
            Map.entry("Binary Search", EnumSet.of(BINARY_SEARCH)),
            Map.entry("Two Pointers & Sliding Window", EnumSet.of(TWO_POINTERS, SLIDING_WINDOW)),
            Map.entry("Recursion & Backtracking", EnumSet.of(BACKTRACKING)),
            Map.entry("Dynamic Programming", EnumSet.of(DP_1D, DP_2D)),
            Map.entry("Greedy Algorithms", EnumSet.of(GREEDY, INTERVALS)),
            Map.entry("Bit Manipulation", EnumSet.of(BIT_MANIPULATION)),
            Map.entry("Math", EnumSet.of(MATH)),
            Map.entry("Data Structure Design", EnumSet.of(DESIGN)));

    /**
     * The topics a coding round suggests as focus topics: the catalog's Data Structures & Algorithms topics that
     * narrow the problems, in catalog order (not the umbrella "Data Structures & Algorithms" itself, nor
     * "Complexity Analysis", which pick from any concept).
     */
    public static List<String> focusTopics()
    {
        return TopicCatalog.CATEGORIES.stream()
                .flatMap(c -> c.topics().stream())
                .filter(BY_TOPIC::containsKey)
                .distinct()
                .toList();
    }

    /**
     * The concepts a focus topic covers: a catalog topic's own set, else concepts whose name or label matches what
     * was typed (e.g. "Union Find", "DP"); empty means any concept (no topic, "Data Structures & Algorithms",
     * "Complexity Analysis", or a topic we can't place).
     */
    public static Set<Concept> forTopic(String topic)
    {
        if (topic == null || topic.isBlank())
        {
            return Set.of();
        }
        Set<Concept> known = BY_TOPIC.get(TopicCatalog.canonical(topic));
        if (known != null)
        {
            return known;
        }
        String key = key(topic);
        if (key.equals("dp"))
        {
            return EnumSet.of(DP_1D, DP_2D);
        }
        Set<Concept> matched = EnumSet.noneOf(Concept.class);
        for (Concept c : values())
        {
            String name = key(c.name());
            String label = key(c.label);
            if (key.equals(name) || key.equals(label) || (key.length() >= 4 && (name.startsWith(key)
                    || label.startsWith(key) || key.startsWith(label))))
            {
                matched.add(c);
            }
        }
        return matched;
    }

    private static String key(String s)
    {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
