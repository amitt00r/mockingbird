package com.mockinterviewer.speech;

import com.mockinterviewer.config.SpeechProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * The Azure AI Speech resource both Azure providers use. The key never leaves the backend. Whether Azure accepts it
 * is checked by asking for a token (cheap, nothing is synthesised) and remembered for a while.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AzureSpeechAccount
{

    public static final Duration RECHECK_WORKING = Duration.ofMinutes(10);
    public static final Duration RECHECK_FAILING = Duration.ofSeconds(30);

    private final SpeechProperties props;
    private final RestClient.Builder http;
    private final Clock clock;

    private Status checked;
    private Instant checkedUntil = Instant.MIN;

    public enum Status
    {
        WORKING, NOT_SET_UP, REJECTED
    }

    public String key()
    {
        return props.key();
    }

    public String region()
    {
        return props.region();
    }

    public synchronized Status status()
    {
        if (!props.enabled())
        {
            return Status.NOT_SET_UP;
        }
        Instant now = clock.instant();
        if (checked == null || !now.isBefore(checkedUntil))
        {
            checked = check();
            checkedUntil = now.plus(checked == Status.WORKING ? RECHECK_WORKING : RECHECK_FAILING);
        }
        return checked;
    }

    /** @param service what is being asked about, for the reason: "Voice", "Dictation" */
    public Availability availability(String service)
    {
        return switch (status())
        {
            case WORKING -> Availability.READY;
            case NOT_SET_UP -> Availability.off(
                    service + " is off: set AZURE_SPEECH_KEY and AZURE_SPEECH_REGION for the backend.");
            case REJECTED -> Availability.off(
                    service + " is unavailable: Azure Speech rejected the key. Check the key and region.");
        };
    }

    private Status check()
    {
        try
        {
            http.build().post()
                    .uri("https://{region}.api.cognitive.microsoft.com/sts/v1.0/issueToken", props.region())
                    .header("Ocp-Apim-Subscription-Key", props.key())
                    .retrieve()
                    .toBodilessEntity();
            return Status.WORKING;
        }
        catch (RestClientException e)
        {
            log.warn("Azure Speech refused the key: {}", e.toString());
            return Status.REJECTED;
        }
    }
}
