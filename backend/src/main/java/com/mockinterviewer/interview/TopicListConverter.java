package com.mockinterviewer.interview;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Stores a short list of topic names as one column, one per line (names never contain a line break). */
@Converter
public class TopicListConverter implements AttributeConverter<List<String>, String>
{

    @Override
    public String convertToDatabaseColumn(List<String> topics)
    {
        return topics == null || topics.isEmpty() ? null : String.join("\n", topics);
    }

    @Override
    public List<String> convertToEntityAttribute(String column)
    {
        return column == null || column.isBlank() ? new ArrayList<>()
                : new ArrayList<>(Arrays.stream(column.split("\n")).map(String::strip).filter(t -> !t.isEmpty()).toList());
    }
}
