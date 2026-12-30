package com.mockinterviewer.assistant;

import com.mockinterviewer.ai.chat.ChatTool;
import com.mockinterviewer.assistant.AssistantTools.ToolResult;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The app's reference pages (Problems, one per tab) as a tool only Nikolai has: it opens one in the user's browser, at
 * a section if asked. The sections are the ids in the frontend's {@code BigOReference} and {@code EstimationReference}.
 */
public final class ReferencePages
{

    /** The tool's name, as the model calls it. */
    public static final String NAME = "open_reference_page";

    /** A page, its address and the sections it can open at. */
    public enum Page
    {
        BIG_O("Big O cheat sheet", "/problems?view=reference",
                "how each notation grows, time and space costs of data structures, sorting and common algorithms, how "
                        + "to work a complexity out",
                List.of("growth", "structures", "sorting", "algorithms", "rules", "practice")),
        ESTIMATION("Back-of-the-envelope estimation", "/problems?tab=design&view=reference",
                "what it is, powers of two, latency numbers, availability and SLAs, shortcut formulas, capacity and "
                        + "sizes, worked examples (Twitter's QPS and storage, a social feed), interview tips",
                List.of("overview", "powers", "latency", "availability", "shortcuts", "capacity", "example", "tips",
                        "reading", "practice"));

        /** The page's title in the app, also the link under Nikolai's reply. */
        private final String label;
        /** Where the page is in the frontend, without a section. */
        private final String path;
        /** What is on it, for the model to choose by. */
        private final String contents;
        /** The ids it can open at; {@code practice} opens the questions popup instead of scrolling. */
        private final List<String> sections;

        Page(String label, String path, String contents, List<String> sections)
        {
            this.label = label;
            this.path = path;
            this.contents = contents;
            this.sections = sections;
        }
    }

    private ReferencePages()
    {
    }

    /** The tool as the model sees it: both pages with their contents and sections, built from {@link Page}. */
    public static ChatTool tool()
    {
        String pages = Arrays.stream(Page.values())
                .map(p -> p.name() + " is the " + p.label + " (" + p.contents + "; sections: "
                        + String.join(", ", p.sections) + ")")
                .collect(Collectors.joining(". "));
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("page", Map.of("type", "string",
                "enum", Arrays.stream(Page.values()).map(Page::name).toList()));
        // Both pages' sections in one enum: a schema can't tie them to the page, so open() checks the pair.
        properties.put("section", Map.of("type", "string",
                "enum", Arrays.stream(Page.values()).flatMap(p -> p.sections.stream()).distinct().toList(),
                "description", "Where on the page to open it; leave out for the top. practice opens its 10 questions in a popup."));
        return new ChatTool(NAME, "Open one of the app's reference pages in the user's browser. " + pages
                + ". Each has 10 practice questions the user answers before seeing the solution.",
                Map.of("type", "object", "properties", properties, "required", List.of("page"),
                        "additionalProperties", false));
    }

    /** The page to open, or what is wrong with the arguments, for the model to fix. */
    public static ToolResult open(Map<String, Object> arguments)
    {
        Object name = arguments.get("page");
        Page page = Arrays.stream(Page.values()).filter(p -> p.name().equals(name)).findFirst().orElse(null);
        if (page == null)
        {
            return new ToolResult("Unknown page. Use one of " + Arrays.toString(Page.values()) + ".", true, null, null);
        }
        // A section of the other page goes back to the model as an error, with the ones it can use.
        Object section = arguments.get("section");
        if (section != null && !page.sections.contains(section))
        {
            return new ToolResult("The " + page.label + " has no such section. Use one of " + page.sections + ".",
                    true, null, null);
        }
        // The section travels as the address's #id, which the page reads when it opens.
        return new ToolResult("The " + page.label + " opens with your reply. Say so in one short sentence.", false,
                section == null ? page.path : page.path + "#" + section, page.label);
    }
}
