package com.mockinterviewer.interview;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;

/**
 * A value stored as one JSON text column, read and written whole. An unreadable value reads as null (as on rows
 * from before the column existed), so a changed record never breaks loading an interview.
 */
abstract class JsonColumn<T> implements AttributeConverter<T, String>
{

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final Class<T> type;

    JsonColumn(Class<T> type)
    {
        this.type = type;
    }

    @Override
    public String convertToDatabaseColumn(T value)
    {
        if (value == null)
        {
            return null;
        }
        try
        {
            return JSON.writeValueAsString(value);
        }
        catch (JsonProcessingException e)
        {
            throw new IllegalStateException("Could not store a " + type.getSimpleName(), e);
        }
    }

    @Override
    public T convertToEntityAttribute(String json)
    {
        if (json == null || json.isBlank())
        {
            return null;
        }
        try
        {
            return JSON.readValue(json, type);
        }
        catch (JsonProcessingException e)
        {
            return null;
        }
    }
}
