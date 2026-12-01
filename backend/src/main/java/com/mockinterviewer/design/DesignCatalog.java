package com.mockinterviewer.design;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The system design problems, read once from {@code designs/catalog.json} on the classpath. Unlike the coding
 * catalog there is nothing to seed or write up: every problem's brief is in the file.
 */
@Component
public class DesignCatalog
{

    public static final String RESOURCE = "designs/catalog.json";

    private final Map<String, DesignProblem> bySlug = new LinkedHashMap<>();

    public DesignCatalog()
    {
        this(load(RESOURCE));
    }

    DesignCatalog(List<DesignProblem> problems)
    {
        problems.forEach(p -> bySlug.put(p.slug(), p));
    }

    static List<DesignProblem> load(String resource)
    {
        try (InputStream in = new ClassPathResource(resource).getInputStream())
        {
            return new ObjectMapper().readValue(in, new TypeReference<>() { });
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Could not read the system design catalog " + resource, e);
        }
    }

    public List<DesignProblem> all()
    {
        return List.copyOf(bySlug.values());
    }

    public Optional<DesignProblem> find(String slug)
    {
        return Optional.ofNullable(bySlug.get(slug));
    }
}
