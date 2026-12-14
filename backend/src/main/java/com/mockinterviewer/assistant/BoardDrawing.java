package com.mockinterviewer.assistant;

import java.util.ArrayList;
import java.util.List;

/**
 * Something Nikolai draws on the whiteboard page while he narrates it, step by step: an architecture diagram
 * ({@link WhiteboardDrawing.Drawing}), a sequence diagram ({@link SequenceDiagramDrawing.SequenceDiagram}) or a
 * flowchart ({@link FlowchartDrawing.Flowchart}). Each serialises a {@code type} ("architecture", "sequence",
 * "flowchart") so the browser knows how to lay it out.
 */
public sealed interface BoardDrawing permits WhiteboardDrawing.Drawing, SequenceDiagramDrawing.SequenceDiagram,
        FlowchartDrawing.Flowchart
{

    String title();

    /** Whether it first erases his earlier drawings (never the user's own shapes). */
    boolean clears();

    int stepCount();

    /**
     * The drawings of one reply, in the order they play, after {@code next}: a drawing that clears the board replaces
     * the ones before it (they would be erased at once), and two architecture drawings in a row play as one.
     */
    static List<BoardDrawing> append(List<BoardDrawing> drawn, BoardDrawing next)
    {
        if (next.clears() || drawn.isEmpty())
        {
            return List.of(next);
        }
        List<BoardDrawing> all = new ArrayList<>(drawn);
        if (all.getLast() instanceof WhiteboardDrawing.Drawing first && next instanceof WhiteboardDrawing.Drawing second)
        {
            all.set(all.size() - 1, WhiteboardDrawing.append(first, second));
        }
        else
        {
            all.add(next);
        }
        return List.copyOf(all);
    }
}
