package com.mockinterviewer.ai.chat;

import java.util.List;

/** A tool-using conversation that keeps its history in the vendor's own format. Not thread-safe: callers synchronise. */
public interface Chat {

    void addUserMessage(String text);

    void addToolResults(List<ToolOutcome> results);

    /** Sends the history so far and appends the model's response to it. */
    ChatStep send();

    /** The current history length, for {@link #rollback}. */
    int checkpoint();

    /** Drops everything added after {@code checkpoint}, keeping the history valid after a failed turn. */
    void rollback(int checkpoint);
}
