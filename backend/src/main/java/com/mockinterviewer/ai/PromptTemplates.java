package com.mockinterviewer.ai;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.experimental.UtilityClass;

/**
 * The prompt text, kept in {@code src/main/resources/prompts}: fixed text in {@code .txt} files, text with values in
 * {@code .mustache} templates (logic-less: {@code {{name}}}, {@code {{#flag}}...{{/flag}}},
 * {@code {{^flag}}...{{/flag}}}, lists). In both, a backslash at the end of a line joins it to the next, as in Java
 * text blocks, so long sentences can wrap; newlines at the end of a file are ignored. Values are inserted as they are
 * (no HTML escaping), empty strings count as false in sections, and a name a template uses that its model lacks is
 * an error.
 */
@UtilityClass
public class PromptTemplates
{

    public static final String ROOT = "prompts/";
    private static final Mustache.Compiler COMPILER = Mustache.compiler().escapeHTML(false).emptyStringIsFalse(true);
    private static final Map<String, Template> TEMPLATES = new ConcurrentHashMap<>();
    private static final Map<String, Optional<String>> TEXTS = new ConcurrentHashMap<>();

    /** The fixed text in {@code prompts/<name>.txt}. */
    public static String text(String name)
    {
        return optionalText(name)
                .orElseThrow(() -> new IllegalStateException("Missing prompt " + ROOT + name + ".txt"));
    }

    /** The fixed text in {@code prompts/<name>.txt}, or empty when there is no such file. */
    public static Optional<String> optionalText(String name)
    {
        return TEXTS.computeIfAbsent(name, n -> read(n + ".txt"));
    }

    /** {@code prompts/<name>.mustache} filled in from {@code model}. */
    public static String render(String name, Map<String, ?> model)
    {
        return TEMPLATES.computeIfAbsent(name, n -> COMPILER.compile(read(n + ".mustache")
                .orElseThrow(() -> new IllegalStateException("Missing prompt " + ROOT + n + ".mustache"))))
                .execute(model);
    }

    /** Whether {@code prompts/<name>.mustache} exists. */
    public static boolean hasTemplate(String name)
    {
        return PromptTemplates.class.getClassLoader().getResource(ROOT + name + ".mustache") != null;
    }

    /**
     * A template model from alternating names and values, in order. A null value becomes an empty string, which
     * sections treat as false.
     */
    public static Map<String, Object> model(Object... namesAndValues)
    {
        Map<String, Object> model = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2)
        {
            Object value = namesAndValues[i + 1];
            model.put((String) namesAndValues[i], value == null ? "" : value);
        }
        return model;
    }

    private static Optional<String> read(String file)
    {
        try (InputStream in = PromptTemplates.class.getClassLoader().getResourceAsStream(ROOT + file))
        {
            if (in == null)
            {
                return Optional.empty();
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n")
                    .replace("\\\n", "");
            int end = text.length();
            while (end > 0 && text.charAt(end - 1) == '\n')
            {
                end--;
            }
            return Optional.of(text.substring(0, end));
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }
}
