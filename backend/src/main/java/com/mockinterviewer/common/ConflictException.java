package com.mockinterviewer.common;

/** The request no longer fits the resource's state (e.g. it answers a question already answered): HTTP 409. */
public class ConflictException extends RuntimeException
{

    public ConflictException(String message)
    {
        super(message);
    }
}
