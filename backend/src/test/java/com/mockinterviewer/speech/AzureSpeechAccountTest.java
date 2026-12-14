package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AzureSpeechAccountTest
{

    private static final String ISSUE_URL = "https://eastus.api.cognitive.microsoft.com/sts/v1.0/issueToken";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer azure = MockRestServiceServer.bindTo(builder).build();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));

    @Test
    void saysWhatToSetWhenNotConfigured()
    {
        AzureSpeechAccount account = new AzureSpeechAccount(props("", ""), builder, clock);

        assertThat(account.status()).isEqualTo(AzureSpeechAccount.Status.NOT_SET_UP);
        assertThat(account.availability("Voice").reason()).startsWith("Voice is off").contains("AZURE_SPEECH_KEY");
        azure.verify(); // Azure was not asked
    }

    @Test
    void remembersAWorkingKeyForAWhile()
    {
        AzureSpeechAccount account = new AzureSpeechAccount(props("secret", "eastus"), builder, clock);
        azure.expect(requestTo(ISSUE_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(header("Ocp-Apim-Subscription-Key", "secret"))
                .andRespond(withSuccess("token", MediaType.TEXT_PLAIN));
        azure.expect(requestTo(ISSUE_URL)).andRespond(withSuccess("token", MediaType.TEXT_PLAIN));

        assertThat(account.availability("Dictation")).isEqualTo(Availability.READY);
        clock.advance(Duration.ofMinutes(9));
        assertThat(account.status()).isEqualTo(AzureSpeechAccount.Status.WORKING);
        clock.advance(Duration.ofMinutes(2));
        assertThat(account.status()).isEqualTo(AzureSpeechAccount.Status.WORKING);
        azure.verify();
    }

    @Test
    void aRejectedKeyTurnsSpeechOffAndIsCheckedAgainSoon()
    {
        AzureSpeechAccount account = new AzureSpeechAccount(props("bad", "eastus"), builder, clock);
        azure.expect(requestTo(ISSUE_URL)).andRespond(withUnauthorizedRequest());
        azure.expect(requestTo(ISSUE_URL)).andRespond(withSuccess("token", MediaType.TEXT_PLAIN));

        Availability voice = account.availability("Voice");
        assertThat(voice.enabled()).isFalse();
        assertThat(voice.reason()).contains("rejected");
        clock.advance(AzureSpeechAccount.RECHECK_FAILING);
        assertThat(account.status()).isEqualTo(AzureSpeechAccount.Status.WORKING);
        azure.verify();
    }

    private static SpeechProperties props(String key, String region)
    {
        return new SpeechProperties(key, region, SpeechToTextProvider.AZURE, TextToSpeechProvider.AZURE, null, null);
    }

    private static final class MutableClock extends Clock
    {

        private Instant now;

        MutableClock(Instant start)
        {
            this.now = start;
        }

        void advance(Duration d)
        {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone()
        {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone)
        {
            return this;
        }

        @Override
        public Instant instant()
        {
            return now;
        }
    }
}
