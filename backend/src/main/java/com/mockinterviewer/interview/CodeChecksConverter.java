package com.mockinterviewer.interview;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.code.CodeResults.CaseResult;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.List;

/** Stores the interviewer's code checks on a turn as one JSON text column: only ever read and written whole. */
@Converter
class CodeChecksConverter implements AttributeConverter<List<CaseResult>, String>
{

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Override
    public String convertToDatabaseColumn(List<CaseResult> checks)
    {
        if (checks == null || checks.isEmpty())
        {
            return null;
        }
        try
        {
            return JSON.writeValueAsString(checks);
        }
        catch (JsonProcessingException e)
        {
            throw new IllegalStateException("Could not store code checks", e);
        }
    }

    @Override
    public List<CaseResult> convertToEntityAttribute(String json)
    {
        if (json == null || json.isBlank())
        {
            return null;
        }
        try
        {
            return JSON.readValue(json, new TypeReference<List<CaseResult>>() { });
        }
        catch (JsonProcessingException e)
        {
            return null;
        }
    }
}
