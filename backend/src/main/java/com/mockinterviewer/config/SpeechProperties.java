package com.mockinterviewer.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Speech settings, bound from {@code app.speech.*}. Speaking and listening are separate, so any voice provider can be
 * combined with any dictation provider: the voices come from {@code text-to-speech-provider} (Azure is the only one so
 * far); what turns the candidate's speech into text is chosen on the Preferences page, else by
 * {@code speech-to-text-provider}. Azure needs the key and region; without them its voices and dictation are off.
 *
 * @param key                  Azure Speech resource key; never sent to the browser
 * @param region               Azure Speech resource region, e.g. "eastus"
 * @param speechToTextProvider what transcribes the microphone in browsers that haven't chosen
 * @param textToSpeechProvider what speaks the interviewers' and Nikolai's lines
 * @param whisper              the Whisper server; a usable URL is only required when it is the provider here
 * @param parakeet             the NVIDIA Parakeet server; a usable URL is only required when it is the provider here
 */
@ConfigurationProperties(prefix = "app.speech")
public record SpeechProperties(String key, String region,
                               @DefaultValue("azure") SpeechToTextProvider speechToTextProvider,
                               @DefaultValue("azure") TextToSpeechProvider textToSpeechProvider,
                               @DefaultValue Whisper whisper,
                               @DefaultValue Parakeet parakeet)
{

    public enum SpeechToTextProvider
    {
        AZURE, WHISPER, PARAKEET
    }

    public enum TextToSpeechProvider
    {
        AZURE
    }

    /**
     * @param url            a Whisper server speaking the Wyoming protocol, as {@code tcp://host:port}
     * @param language       language spoken, e.g. "en"; blank leaves it to the server
     * @param timeoutSeconds how long to wait for one phrase's transcript
     * @param voiceDetection whether the Silero voice detector checks each phrase first, so only speech reaches
     *                       Whisper (which invents words for silence and noise)
     * @param voiceThreshold speech probability (0-1) from which the detector counts audio as speech; higher drops
     *                       more noise, and more quiet speech
     * @param voiceAboveBackground how many times louder (RMS) than the rest of the phrase speech must be to count:
     *                       the candidate is near the microphone, background voices and noise are not; higher drops
     *                       more background, and more quiet speech
     */
    public record Whisper(@DefaultValue("tcp://localhost:10300") URI url, @DefaultValue("en") String language,
                          @DefaultValue("60") int timeoutSeconds, @DefaultValue("true") boolean voiceDetection,
                          @DefaultValue("0.65") double voiceThreshold,
                          @DefaultValue("4.0") double voiceAboveBackground)
    {

        /** Whether the URL has the form {@code tcp://host:port}. */
        public boolean configured()
        {
            return url != null && "tcp".equalsIgnoreCase(url.getScheme()) && url.getHost() != null && url.getPort() > 0;
        }
    }

    /**
     * An NVIDIA Parakeet speech-to-text server in its own container, called over the OpenAI-style HTTP API
     * ({@code POST /v1/audio/transcriptions}) that NVIDIA's Speech NIM containers and the community CPU builds share;
     * which image runs is the deployment's choice (see {@code docker-compose.yml}).
     *
     * @param url            the server's base URL, such as http://localhost:9000 (NIM) or http://localhost:5092
     * @param language       sent as {@code language}: "en" or "en-US" for English, "multi" for a NIM's language
     *                       detection; blank sends none (servers that detect the language themselves)
     * @param model          sent as {@code model} when set: the model a server with several should use
     * @param apiKey         sent as a bearer token when set, for servers started with one
     * @param timeoutSeconds how long to wait for one phrase's transcript
     * @param voiceDetection whether the voice detector checks each phrase first, so only speech is sent
     * @param voiceThreshold as for Whisper
     * @param voiceAboveBackground as for Whisper
     */
    public record Parakeet(@DefaultValue("http://localhost:5092") URI url, @DefaultValue("en") String language,
                           String model, String apiKey, @DefaultValue("60") int timeoutSeconds,
                           @DefaultValue("true") boolean voiceDetection, @DefaultValue("0.65") double voiceThreshold,
                           @DefaultValue("4.0") double voiceAboveBackground)
    {

        /** Whether the URL is an http(s) address with a host. */
        public boolean configured()
        {
            return url != null && url.getHost() != null
                    && ("http".equalsIgnoreCase(url.getScheme()) || "https".equalsIgnoreCase(url.getScheme()));
        }
    }

    public SpeechProperties
    {
        if (speechToTextProvider == SpeechToTextProvider.PARAKEET)
        {
            if (!parakeet.configured())
            {
                throw new IllegalArgumentException("app.speech.parakeet.url (PARAKEET_URL) must be the address of a "
                        + "Parakeet server such as http://localhost:5092, not '" + parakeet.url() + "'");
            }
            if (parakeet.timeoutSeconds() < 1)
            {
                throw new IllegalArgumentException("app.speech.parakeet.timeout-seconds must be at least 1");
            }
        }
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
