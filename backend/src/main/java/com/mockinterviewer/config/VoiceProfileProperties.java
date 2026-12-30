package com.mockinterviewer.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Voice profiles, bound from {@code app.speech.voice-profile.*}.
 *
 * @param threshold how alike a voice and the profile must be to count as the candidate's (0-1): higher drops more of
 *                  other people, and more of the candidate on a poor microphone
 */
@ConfigurationProperties(prefix = "app.speech.voice-profile")
public record VoiceProfileProperties(@DefaultValue("0.35") double threshold)
{
}
