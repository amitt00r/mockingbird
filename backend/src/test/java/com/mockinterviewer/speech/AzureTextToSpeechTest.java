package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AzureTextToSpeechTest
{

    @Test
    void speaksInTheVoicesLanguageAtItsPace()
    {
        assertThat(AzureTextToSpeech.ssml("Hello.", "en-IN-AaravNeural", 20)).isEqualTo(
                "<speak version=\"1.0\" xmlns=\"http://www.w3.org/2001/10/synthesis\" xml:lang=\"en-IN\">"
                        + "<voice name=\"en-IN-AaravNeural\"><prosody rate=\"+20%\">Hello.</prosody></voice></speak>");
        assertThat(AzureTextToSpeech.ssml("Hi", "ru-RU-Lev:MAI-Voice-2.1-Flash", 0))
                .contains("xml:lang=\"ru-RU\"", "name=\"ru-RU-Lev:MAI-Voice-2.1-Flash\"", "rate=\"0%\"");
        assertThat(AzureTextToSpeech.ssml("Hi", "en-US-AvaNeural", -10)).contains("rate=\"-10%\"");
    }

    @Test
    void escapesTheText()
    {
        assertThat(AzureTextToSpeech.ssml("Is a < b && \"c\" > 'd'?", "en-US-AvaNeural", 0))
                .contains(">Is a &lt; b &amp;&amp; &quot;c&quot; &gt; &apos;d&apos;?<");
    }
}
