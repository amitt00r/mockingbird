package com.mockinterviewer.interview;

import com.mockinterviewer.design.DesignProblem;
import jakarta.persistence.Converter;

/** Stores a system design question's problem and brief as JSON. */
@Converter
public class DesignProblemConverter extends JsonColumn<DesignProblem>
{

    public DesignProblemConverter()
    {
        super(DesignProblem.class);
    }
}
