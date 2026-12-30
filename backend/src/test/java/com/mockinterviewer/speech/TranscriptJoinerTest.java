package com.mockinterviewer.speech;

import static org.assertj.core.api.Assertions.assertThat;

import com.mockinterviewer.speech.SpeechChunk.End;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TranscriptJoinerTest
{

    private final TranscriptJoiner joiner = new TranscriptJoiner();
    /** The text box, joined as the browser does (frontend `joinDictation`). */
    private String box = "";
    private boolean overlap;

    @BeforeEach
    void empty()
    {
        box = "";
    }

    private void hear(String text, End end)
    {
        String add = joiner.next(text, new SpeechChunk(new float[0], 0, true, overlap, end));
        overlap = end == End.MID_SPEECH;
        box += box.isEmpty() || add.isEmpty() || ".,?!".indexOf(add.charAt(0)) >= 0 ? add : " " + add;
    }

    @Test
    void aFullStopBecauseTheChunkEndedIsNotKept()
    {
        hear("I would put a cache in front of.", End.SHORT_PAUSE);
        assertThat(box).isEqualTo("I would put a cache in front of");
        hear("the database, and then...", End.SHORT_PAUSE);
        hear("I'd add replicas.", End.SILENCE);
        assertThat(box).isEqualTo("I would put a cache in front of the database, and then I'd add replicas.");
    }

    @Test
    void aFullStopThatEndedASentenceComesBack()
    {
        hear("I would add a cache.", End.SHORT_PAUSE);
        hear("Then I would shard it.", End.SHORT_PAUSE);
        assertThat(box).isEqualTo("I would add a cache. Then I would shard it");
        hear("", End.SILENCE); // nothing follows
        assertThat(box).isEqualTo("I would add a cache. Then I would shard it.");
    }

    @Test
    void questionMarksAndCommasStay()
    {
        hear("Is it read heavy?", End.SHORT_PAUSE);
        hear("If so,", End.SHORT_PAUSE);
        hear("cache it.", End.SILENCE);
        assertThat(box).isEqualTo("Is it read heavy? If so, cache it.");
    }

    @Test
    void wordsInTheOverlapAreWrittenOnce()
    {
        hear("He eats and sleeps very st-", End.MID_SPEECH);
        hear("very steadily, replied the new king.", End.SILENCE);
        assertThat(box).isEqualTo("He eats and sleeps very steadily, replied the new king.");
    }

    @Test
    void aWordGarbledByTheCutIsTakenFromTheChunkThatHeardItWhole()
    {
        hear("we partition the topic by customer eye", End.MID_SPEECH);
        hear("Mer id so that events stay in order", End.MID_SPEECH);
        hear("stay in order for each one.", End.SILENCE);
        // "customer" ends one chunk and is cut at the start of the next: no match there, so nothing is thrown away.
        assertThat(box).endsWith("so that events stay in order for each one.").contains("by customer");
    }

    @Test
    void wordsTheCandidateRepeatsThemselvesStay()
    {
        hear("it is very very fast", End.SHORT_PAUSE);
        hear("fast enough for us.", End.SILENCE);
        assertThat(box).isEqualTo("it is very very fast fast enough for us.");
    }

    @Test
    void heldWordsAreWrittenWhenTheNextChunkHasNothing()
    {
        hear("so that is my answer.", End.MID_SPEECH);
        assertThat(box).isEmpty();
        hear("", End.MID_SPEECH); // someone else talking
        assertThat(box).isEqualTo("so that is my answer.");
        hear("One more thing.", End.SILENCE);
        assertThat(box).isEqualTo("so that is my answer. One more thing.");
    }

    @Test
    void theContextIsTheEndOfWhatWasSaid()
    {
        assertThat(joiner.context()).isEmpty();
        hear("I would add a cache.", End.SHORT_PAUSE);
        assertThat(joiner.context()).isEqualTo("I would add a cache");
        hear("word ".repeat(100), End.MID_SPEECH);
        assertThat(joiner.context().length()).isBetween(150, TranscriptJoiner.CONTEXT_CHARS);
        assertThat(joiner.context()).startsWith("word");
    }
}
