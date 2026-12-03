package com.mockinterviewer.code;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.mockinterviewer.ai.AiOutputs.CompareMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Compares a returned value with the expected one, both JSON, as the problem's {@link CompareMode} says. */
final class OutputComparator
{

    public static final double EPSILON = 1e-5;

    private OutputComparator()
    {
    }

    /**
     * {@code nodeReturn}: the method returns a tree or list node, so an expected scalar (the node's value, as
     * people write "returns node 5") matches a returned subtree whose root is that value.
     */
    static boolean matches(JsonNode expected, JsonNode actual, CompareMode mode, boolean nodeReturn)
    {
        if (expected == null || actual == null)
        {
            return false;
        }
        if (nodeReturn && expected.isNumber() && actual.isArray() && !actual.isEmpty())
        {
            return equal(expected, actual.get(0), mode == CompareMode.FLOAT);
        }
        CompareMode m = mode == null ? CompareMode.EXACT : mode;
        return switch (m)
        {
            case EXACT, ROUND_TRIP, NEW_NODES -> equal(expected, actual, false);
            case FLOAT -> equal(expected, actual, true);
            case ANY_ORDER -> equal(sorted(expected, false), sorted(actual, false), false);
            case ANY_ORDER_DEEP -> equal(sorted(expected, true), sorted(actual, true), false);
        };
    }

    /** Design problems: one expected result per call, each compared on its own. */
    static boolean matchesCalls(JsonNode expected, JsonNode actual, CompareMode mode)
    {
        if (!expected.isArray() || !actual.isArray() || expected.size() != actual.size())
        {
            return false;
        }
        for (int i = 0; i < expected.size(); i++)
        {
            if (!matches(expected.get(i), actual.get(i), mode, false))
            {
                return false;
            }
        }
        return true;
    }

    private static boolean equal(JsonNode a, JsonNode b, boolean tolerant)
    {
        if (a.isNumber() && b.isNumber())
        {
            double x = a.asDouble();
            double y = b.asDouble();
            return tolerant ? Math.abs(x - y) <= EPSILON * Math.max(1, Math.max(Math.abs(x), Math.abs(y))) : x == y;
        }
        if (a.isArray() && b.isArray())
        {
            if (a.size() != b.size())
            {
                return false;
            }
            for (int i = 0; i < a.size(); i++)
            {
                if (!equal(a.get(i), b.get(i), tolerant))
                {
                    return false;
                }
            }
            return true;
        }
        if (a.isNull() || b.isNull())
        {
            return a.isNull() && b.isNull();
        }
        return a.equals(b);
    }

    private static JsonNode sorted(JsonNode node, boolean deep)
    {
        if (!node.isArray())
        {
            return node;
        }
        List<JsonNode> items = new ArrayList<>();
        node.forEach(x -> items.add(deep ? sorted(x, true) : x));
        items.sort(Comparator.comparing(OutputComparator::key));
        ArrayNode out = JsonNodeFactory.instance.arrayNode();
        items.forEach(out::add);
        return out;
    }

    /** Numbers in a canonical form, so 1 and 1.0 sort together. */
    private static String key(JsonNode n)
    {
        if (n.isNumber())
        {
            return String.format("%030.10f", n.asDouble() + 1e15);
        }
        if (n.isArray())
        {
            StringBuilder sb = new StringBuilder("[");
            n.forEach(x -> sb.append(key(x)).append(','));
            return sb.append(']').toString();
        }
        return n.toString();
    }
}
