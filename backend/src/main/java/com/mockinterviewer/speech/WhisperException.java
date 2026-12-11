package com.mockinterviewer.speech;

/** The Whisper server could not be reached or did not return a transcript. */
public class WhisperException extends RuntimeException
{

    public WhisperException(String message, Throwable cause)
    {
        super(message, cause);
    }
}
