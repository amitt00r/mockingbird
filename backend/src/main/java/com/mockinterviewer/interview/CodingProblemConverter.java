package com.mockinterviewer.interview;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores a coding round's problem as one JSON text column: it is only ever read and written whole. */
@Converter
public class CodingProblemConverter implements AttributeConverter<CodingProblem, String>
{

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Override
    public String convertToDatabaseColumn(CodingProblem problem)
    {
        if (problem == null)
        {
            return null;
        }
        try
        {
            return JSON.writeValueAsString(problem);
        }
        catch (JsonProcessingException e)
        {
            throw new IllegalStateException("Could not store a coding problem", e);
        }
    }

    @Override
    public CodingProblem convertToEntityAttribute(String json)
    {
        if (json == null || json.isBlank())
        {
            return null;
        }
        try
        {
            return JSON.readValue(json, CodingProblem.class);
        }
        catch (JsonProcessingException e)
        {
            return null; // an unreadable problem falls back to the question text, as on rows from before problems
        }
    }
}
