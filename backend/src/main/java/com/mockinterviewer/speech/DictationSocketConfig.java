package com.mockinterviewer.speech;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Registers the dictation WebSocket. Only the app's own pages may open it: the same origin (the Vite dev server and
 * the Docker nginx both keep the Host header) and those {@code app.cors.allowed-origins} lets call the API.
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class DictationSocketConfig implements WebSocketConfigurer
{

    private final DictationSocketHandler dictation;
    @Value("${app.cors.allowed-origins}")
    private final String[] allowedOrigins;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry)
    {
        registry.addHandler(dictation, DictationSocketHandler.PATH).setAllowedOrigins(allowedOrigins);
    }
}
