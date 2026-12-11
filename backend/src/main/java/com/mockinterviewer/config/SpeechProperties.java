package com.mockinterviewer.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Speech settings, bound from {@code app.speech.*}. Azure AI Speech always provides the voices; what turns the
 * candidate's speech into text is chosen on the Preferences page, else by {@code speech-to-text-provider}. Without a key or region the voices are
 * off, and so is dictation unless it uses Whisper.
 *
 * @param key                  Azure Speech resource key; never sent to the browser
 * @param region               Azure Speech resource region, e.g. "eastus"
 * @param speechToTextProvider what transcribes the microphone in browsers that haven't chosen
 * @param whisper              the Whisper server; a usable URL is only required when it is the provider here
 */
@ConfigurationProperties(prefix = "app.speech")
public record SpeechProperties(String key, String region,
                               @DefaultValue("azure") SpeechToTextProvider speechToTextProvider,
                               @DefaultValue Whisper whisper)
{

    public enum SpeechToTextProvider
    {
        AZURE, WHISPER
    }

    /**
     * @param url            a Whisper server speaking the Wyoming protocol, as {@code tcp://host:port}
     * @param language       language spoken, e.g. "en"; blank leaves it to the server
     * @param timeoutSeconds how long to wait for one phrase's transcript
     */
    public record Whisper(@DefaultValue("tcp://localhost:10300") URI url, @DefaultValue("en") String language,
                          @DefaultValue("60") int timeoutSeconds)
    {

        /** Whether the URL has the form {@code tcp://host:port}. */
        public boolean configured()
        {
            return url != null && "tcp".equalsIgnoreCase(url.getScheme()) && url.getHost() != null && url.getPort() > 0;
        }
    }

    public SpeechProperties
    {
        if (speechToTextProvider == SpeechToTextProvider.WHISPER)
        {
            if (!whisper.configured())
            {
                throw new IllegalArgumentException("app.speech.whisper.url (WHISPER_URL) must be the address of a "
                        + "Wyoming Whisper server such as tcp://localhost:10300, not '" + whisper.url() + "'");
            }
            if (whisper.timeoutSeconds() < 1)
            {
                throw new IllegalArgumentException("app.speech.whisper.timeout-seconds must be at least 1");
            }
        }
    }

    /** Whether Azure Speech is configured. */
    public boolean enabled()
    {
        return key != null && !key.isBlank() && region != null && !region.isBlank();
    }
}
