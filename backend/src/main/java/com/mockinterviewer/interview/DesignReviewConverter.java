package com.mockinterviewer.interview;

import jakarta.persistence.Converter;

@Converter
public class DesignReviewConverter extends JsonColumn<DesignReview>
{

    public DesignReviewConverter()
    {
        super(DesignReview.class);
    }
}
