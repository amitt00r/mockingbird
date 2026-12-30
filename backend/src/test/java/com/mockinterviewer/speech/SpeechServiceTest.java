package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mockinterviewer.config.SpeechProperties;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import com.mockinterviewer.config.SpeechProperties.TextToSpeechProvider;
import com.mockinterviewer.speech.SpeechService.DictationContext;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Speaking and listening are independent: each has its own provider, so any voice provider works with any dictation
 * provider; dictation follows the browser's choice, else the default.
 */
class SpeechServiceTest
{

    private static final class FakeRecognizer implements SpeechToText
    {

        private final SpeechToTextProvider provider;
        private final Availability availability;

        FakeRecognizer(SpeechToTextProvider provider, Availability availability)
        {
            this.provider = provider;
            this.availability = availability;
        }

        @Override
        public SpeechToTextProvider provider()
        {
            return provider;
        }

        @Override
        public String label()
        {
            return provider.name();
        }

        @Override
        public boolean livePartials()
        {
            return provider == SpeechToTextProvider.AZURE;
        }

        @Override
        public Availability availability()
        {
            return availability;
        }

        @Override
        public Recognition start(Vocabulary vocabulary, VoiceProfile profile, Events events)
        {
            throw new AssertionError("not started in these tests");
        }
    }

    private static final class FakeVoices implements TextToSpeech
    {

        private final Availability availability;

        FakeVoices(Availability availability)
        {
            this.availability = availability;
        }

        @Override
        public TextToSpeechProvider provider()
        {
            return TextToSpeechProvider.AZURE;
        }

        @Override
        public Availability availability()
        {
            return availability;
        }

        @Override
        public InputStream speak(String text, String voice, int ratePercent)
        {
            return new ByteArrayInputStream(new byte[] {1, 2});
        }
    }

    private final List<SpeechToText> recognizers = List.of(
            new FakeRecognizer(SpeechToTextProvider.AZURE, Availability.READY),
            new FakeRecognizer(SpeechToTextProvider.WHISPER, Availability.off("No Whisper server")));

    @Test
    void reportsTheChosenProviderElseTheDefault()
    {
        SpeechService service = service(SpeechToTextProvider.AZURE, Availability.READY);

        List<SpeechService.DictationProvider> all = List.of(
                new SpeechService.DictationProvider(SpeechToTextProvider.AZURE, "AZURE", true),
                new SpeechService.DictationProvider(SpeechToTextProvider.WHISPER, "WHISPER", false));
        assertThat(service.status(null)).isEqualTo(new SpeechService.Status(TextToSpeechProvider.AZURE,
                Availability.READY, SpeechToTextProvider.AZURE, Availability.READY, all));
        assertThat(service.status(SpeechToTextProvider.WHISPER)).isEqualTo(new SpeechService.Status(
                TextToSpeechProvider.AZURE, Availability.READY, SpeechToTextProvider.WHISPER,
                Availability.off("No Whisper server"), all));
        assertThat(SpeechService.provider("parakeet")).isEqualTo(SpeechToTextProvider.PARAKEET);
        assertThat(SpeechService.provider("SIRI")).isNull();
    }

    @Test
    void refusesToListenOrSpeakWhenTheServiceIsUnavailable()
    {
        SpeechService service = service(SpeechToTextProvider.WHISPER, Availability.off("Voice is off"));

        assertThatThrownBy(() -> service.listen(null, new DictationContext(null, null, null), null))
                .isInstanceOf(SpeechException.class).hasMessage("No Whisper server");
        assertThatThrownBy(() -> service.speak("Hi", "en-US-AvaNeural", 0))
                .isInstanceOf(SpeechException.class).hasMessage("Voice is off");
    }

    @Test
    void speaksWhateverDictationUsesAndWhetherItWorks() throws Exception
    {
        SpeechService service = service(SpeechToTextProvider.WHISPER, Availability.READY);

        assertThat(service.status(null).dictation().enabled()).isFalse();
        try (InputStream audio = service.speak("Hi", "en-US-AvaNeural", 0))
        {
            assertThat(audio.readAllBytes()).containsExactly(1, 2);
        }
    }

    private SpeechService service(SpeechToTextProvider byDefault, Availability voices)
    {
        SpeechProperties props = new SpeechProperties("k", "eastus", byDefault, TextToSpeechProvider.AZURE,
                new SpeechProperties.Whisper(java.net.URI.create("tcp://localhost:1"), "en", 5, false, 0.5, 2.5),
                null);
        return new SpeechService(props, recognizers, List.of(new FakeVoices(voices)), null, null);
    }
}
