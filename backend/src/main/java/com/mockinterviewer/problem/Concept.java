package com.mockinterviewer.problem;

import com.mockinterviewer.topic.TopicCatalog;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The fixed list of concepts catalog problems are tagged with (one or more each). Focus topics map onto them
 * ({@link #forTopic}), so a round on "Graphs" draws only graph problems.
 */
public enum Concept
{
    ARRAY("Arrays"),
    STRING("Strings"),
    HASHING("Hashing"),
    TWO_POINTERS("Two pointers"),
    SLIDING_WINDOW("Sliding window"),
    PREFIX_SUM("Prefix sums"),
    STACK("Stacks"),
    MONOTONIC_STACK("Monotonic stack"),
    QUEUE("Queues"),
    LINKED_LIST("Linked lists"),
    HEAP("Heaps"),
    BINARY_SEARCH("Binary search"),
    SORTING("Sorting"),
    INTERVALS("Intervals"),
    GREEDY("Greedy"),
    TREE("Trees"),
    BST("Binary search trees"),
    TRIE("Tries"),
    GRAPH("Graphs"),
    GRAPH_BFS("Graphs: BFS"),
    GRAPH_DFS("Graphs: DFS"),
    TOPOLOGICAL_SORT("Topological sort"),
    UNION_FIND("Union-find"),
    SHORTEST_PATH("Shortest paths"),
    BACKTRACKING("Backtracking"),
    DP_1D("Dynamic programming"),
    DP_2D("Dynamic programming: 2D"),
    BIT_MANIPULATION("Bit manipulation"),
    MATH("Math"),
    MATRIX("Matrices"),
    DESIGN("Design");

    private final String label;

    Concept(String label)
    {
        this.label = label;
    }

    /** How the concept is shown, e.g. as a question's topic. */
    public String label()
    {
        return label;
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
            Map.entry("Bit Manipulation", EnumSet.of(BIT_MANIPULATION)));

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
