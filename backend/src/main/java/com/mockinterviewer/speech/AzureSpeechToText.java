package com.mockinterviewer.speech;

import com.microsoft.cognitiveservices.speech.CancellationReason;
import com.microsoft.cognitiveservices.speech.PhraseListGrammar;
import com.microsoft.cognitiveservices.speech.ResultReason;
import com.microsoft.cognitiveservices.speech.SpeechConfig;
import com.microsoft.cognitiveservices.speech.SpeechRecognizer;
import com.microsoft.cognitiveservices.speech.audio.AudioConfig;
import com.microsoft.cognitiveservices.speech.audio.AudioStreamFormat;
import com.microsoft.cognitiveservices.speech.audio.PushAudioInputStream;
import com.mockinterviewer.config.SpeechProperties.SpeechToTextProvider;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Dictation with Azure AI Speech's continuous recognition (the Speech SDK), fed from the streamed audio through a push
 * stream: the phrase in progress comes back as partial text, finished phrases as they end. The dictation's
 * {@link Vocabulary} becomes a phrase list, so its names are recognised.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AzureSpeechToText implements SpeechToText
{

    public static final String LANGUAGE = "en-US";
    /** Azure's limit for a phrase list. */
    public static final int MAX_PHRASES = 500;
    public static final long START_TIMEOUT_SECONDS = 15;
    /** How long the last phrase may take to come back after the audio ends. */
    public static final long FINISH_TIMEOUT_SECONDS = 10;
    /**
     * Azure sometimes refuses a recognition with "Quota exceeded" (websocket 1007) even well within the resource's
     * limits, at random, at the start or mid-session; a dropped connection (1006) is similar. Such a session is
     * reopened instead of failing the dictation.
     */
    public static final Pattern TRANSIENT_ERROR =
            Pattern.compile("1007|quota exceeded|1006|unable to contact server|connection", Pattern.CASE_INSENSITIVE);
    /** Reconnects in a row before giving up; the count resets whenever a phrase is recognised. */
    public static final int MAX_RECONNECTS = 5;

    private final AzureSpeechAccount account;

    @Override
    public SpeechToTextProvider provider()
    {
        return SpeechToTextProvider.AZURE;
    }

    @Override
    public String label()
    {
        return "Azure";
    }

    @Override
    public boolean livePartials()
    {
        return true;
    }

    @Override
    public Availability availability()
    {
        return account.availability("Dictation");
    }

    @Override
    public Recognition start(Vocabulary vocabulary, VoiceProfile profile, Events events)
    {
        AzureRecognition recognition = new AzureRecognition(vocabulary, events);
        recognition.connect();
        return recognition;
    }

    /** One connection to Azure; a dropped one is replaced by a new session. */
    private static final class Session
    {

        private final SpeechConfig config;
        private final PushAudioInputStream stream;
        private final AudioConfig audio;
        private final SpeechRecognizer recognizer;
        /** Completes when Azure has delivered everything (end of stream) or the session failed. */
        private final CompletableFuture<Void> stopped = new CompletableFuture<>();

        Session(SpeechConfig config, PushAudioInputStream stream, AudioConfig audio, SpeechRecognizer recognizer)
        {
            this.config = config;
            this.stream = stream;
            this.audio = audio;
            this.recognizer = recognizer;
        }

        void close()
        {
            stopped.complete(null);
            try
            {
                recognizer.stopContinuousRecognitionAsync().get(FINISH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            catch (ExecutionException | TimeoutException | RuntimeException e)
            {
                log.debug("Azure recognizer did not stop cleanly: {}", e.toString());
            }
            recognizer.close();
            audio.close();
            stream.close();
            config.close();
        }
    }

    private final class AzureRecognition implements Recognition
    {

        private final Events events;
        /** Closing and reconnecting: never on the SDK's own callback threads, which closing would deadlock. */
        private final ExecutorService lifecycle = Executors.newSingleThreadExecutor(Thread.ofVirtual()
                .name("azure-dictation").factory());

        private Vocabulary vocabulary;
        private Session current;
        private boolean finishing;
        private volatile boolean cancelled;
        private int failures;

        AzureRecognition(Vocabulary vocabulary, Events events)
        {
            this.vocabulary = vocabulary;
            this.events = events;
        }

        void connect()
        {
            Session session = open();
            synchronized (this)
            {
                current = session;
            }
        }

        @Override
        public synchronized void audio(byte[] pcm)
        {
            if (current != null && !finishing && !cancelled)
            {
                current.stream.write(pcm);
            }
        }

        /** Applies from Azure's next phrase on; a reconnect starts with it. */
        @Override
        public synchronized void vocabulary(Vocabulary vocabulary)
        {
            this.vocabulary = vocabulary;
            if (current != null && !cancelled)
            {
                try (PhraseListGrammar phrases = PhraseListGrammar.fromRecognizer(current.recognizer))
                {
                    phrases.clear();
                    vocabulary.phrases(MAX_PHRASES).forEach(phrases::addPhrase);
                }
            }
        }

        @Override
        public synchronized void finish()
        {
            if (finishing || cancelled)
            {
                return;
            }
            finishing = true;
            Session session = current;
            lifecycle.execute(() ->
            {
                if (session != null)
                {
                    session.stream.close(); // end of stream: Azure finishes the last phrase, then stops
                    try
                    {
                        session.stopped.get(FINISH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    }
                    catch (InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                    }
                    catch (ExecutionException | TimeoutException e)
                    {
                        log.debug("Azure did not finish the last phrase in time");
                    }
                    session.close();
                }
                synchronized (this)
                {
                    if (!cancelled)
                    {
                        events.partial("");
                        events.finished();
                    }
                }
            });
            lifecycle.shutdown();
        }

        @Override
        public void cancel()
        {
            Session session;
            synchronized (this)
            {
                cancelled = true;
                session = current;
                current = null;
            }
            if (session != null && !lifecycle.isShutdown())
            {
                lifecycle.execute(session::close);
            }
            lifecycle.shutdown();
        }

        private Session open()
        {
            SpeechConfig config = null;
            PushAudioInputStream stream = null;
            AudioConfig audio = null;
            SpeechRecognizer recognizer = null;
            try
            {
                config = SpeechConfig.fromSubscription(account.key(), account.region());
                config.setSpeechRecognitionLanguage(LANGUAGE);
                stream = PushAudioInputStream.create(
                        AudioStreamFormat.getWaveFormatPCM(SAMPLE_RATE, (short) (8 * BYTES_PER_SAMPLE), (short) 1));
                audio = AudioConfig.fromStreamInput(stream);
                recognizer = new SpeechRecognizer(config, audio);
                Vocabulary words;
                synchronized (this)
                {
                    words = vocabulary;
                }
                try (PhraseListGrammar phrases = PhraseListGrammar.fromRecognizer(recognizer))
                {
                    words.phrases(MAX_PHRASES).forEach(phrases::addPhrase);
                }
                Session session = new Session(config, stream, audio, recognizer);
                listen(session);
                recognizer.startContinuousRecognitionAsync().get(START_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return session;
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                close(config, stream, audio, recognizer);
                throw new SpeechException("Dictation was interrupted while connecting.", e);
            }
            catch (ExecutionException | TimeoutException | RuntimeException e)
            {
                close(config, stream, audio, recognizer);
                throw new SpeechException("Azure Speech did not start dictation: " + e.getMessage(), e);
            }
            catch (LinkageError e) // the SDK's native library can't load on this machine
            {
                close(config, stream, audio, recognizer);
                throw new SpeechException("Azure dictation can't run on this server: " + e.getMessage(), e);
            }
        }

        private void listen(Session session)
        {
            session.recognizer.recognizing.addEventListener((sender, e) ->
            {
                synchronized (this)
                {
                    if (session == current && !cancelled)
                    {
                        events.partial(e.getResult().getText());
                    }
                }
            });
            session.recognizer.recognized.addEventListener((sender, e) ->
            {
                synchronized (this)
                {
                    if (session != current || cancelled)
                    {
                        return;
                    }
                    failures = 0;
                    String text = e.getResult().getText();
                    events.partial("");
                    if (e.getResult().getReason() == ResultReason.RecognizedSpeech && text != null && !text.isBlank())
                    {
                        events.phrase(text);
                    }
                }
            });
            session.recognizer.canceled.addEventListener((sender, e) ->
            {
                session.stopped.complete(null);
                if (e.getReason() == CancellationReason.Error)
                {
                    String details = e.getErrorDetails();
                    if (!lifecycle.isShutdown())
                    {
                        lifecycle.execute(() -> recover(session, details));
                    }
                }
            });
            session.recognizer.sessionStopped.addEventListener((sender, e) -> session.stopped.complete(null));
        }

        /** After an error: reopens on a transient one, else fails the dictation. */
        private void recover(Session session, String details)
        {
            int attempt;
            synchronized (this)
            {
                if (session != current || cancelled || finishing)
                {
                    return;
                }
                current = null;
                attempt = ++failures;
            }
            session.close();
            if (!TRANSIENT_ERROR.matcher(details == null ? "" : details).find() || attempt > MAX_RECONNECTS)
            {
                fail("Azure dictation stopped: " + details);
                return;
            }
            log.info("Azure dictation dropped ({}); reconnecting, attempt {}", details, attempt);
            try
            {
                Thread.sleep(200L * attempt);
                Session reopened = open();
                synchronized (this)
                {
                    if (!cancelled && !finishing)
                    {
                        current = reopened;
                        events.partial("");
                        return;
                    }
                }
                reopened.close();
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            catch (SpeechException e)
            {
                fail(e.getMessage());
            }
        }

        private void fail(String message)
        {
            synchronized (this)
            {
                if (cancelled)
                {
                    return;
                }
                cancelled = true;
            }
            log.warn(message);
            events.failed(message);
            lifecycle.shutdown();
        }

        private static void close(SpeechConfig config, PushAudioInputStream stream, AudioConfig audio,
                SpeechRecognizer recognizer)
        {
            if (recognizer != null)
            {
                recognizer.close();
            }
            if (audio != null)
            {
                audio.close();
            }
            if (stream != null)
            {
                stream.close();
            }
            if (config != null)
            {
                config.close();
            }
        }
    }
}
