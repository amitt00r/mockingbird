package com.mockinterviewer.speech;

/** A speech service (Azure, the Whisper server) could not be reached or did not do what was asked. */
public class SpeechException extends RuntimeException
{

    public SpeechException(String message)
    {
        super(message);
    }

    public SpeechException(String message, Throwable cause)
    {
        super(message, cause);
    }
}
