package com.mockinterviewer.ai;

import com.mockinterviewer.interview.Interview;
import com.mockinterviewer.interview.InterviewQuestion;
import com.mockinterviewer.interview.InterviewTurn;
import java.util.function.Supplier;
import lombok.experimental.UtilityClass;

/**
 * What the AI calls made on this thread are for, so {@link AiUsageListener} can attribute their tokens without the
 * providers knowing about interviews or Nikolai. Scopes nest (a Nikolai chat that starts an interview tags the
 * interview's calls as the interview's) and are restored when they end.
 */
@UtilityClass
public class AiUsageContext
{

    private static final ThreadLocal<Tag> CURRENT = new ThreadLocal<>();

    /**
     * Who a call is for. {@code interview}, {@code question} and {@code turn} are the entities (the interview may not
     * be saved yet when it is being started); {@code conversationId} is Nikolai's.
     */
    public record Tag(UsageSource source, Interview interview, InterviewQuestion question, InterviewTurn turn,
            String conversationId)
    {

        public static Tag interview(Interview interview, InterviewQuestion question, InterviewTurn turn)
        {
            return new Tag(UsageSource.INTERVIEW, interview, question, turn, null);
        }

        public static Tag nikolai(String conversationId)
        {
            return new Tag(UsageSource.NIKOLAI, null, null, null, conversationId);
        }

        public static Tag catalog()
        {
            return new Tag(UsageSource.PROBLEM_CATALOG, null, null, null, null);
        }

        public static Tag resume()
        {
            return new Tag(UsageSource.RESUME, null, null, null, null);
        }
    }

    /** The tag of the innermost scope, or null outside any. */
    public static Tag current()
    {
        return CURRENT.get();
    }

    public static <T> T with(Tag tag, Supplier<T> call)
    {
        Tag previous = CURRENT.get();
        CURRENT.set(tag);
        try
        {
            return call.get();
        }
        finally
        {
            if (previous == null)
            {
                CURRENT.remove();
            }
            else
            {
                CURRENT.set(previous);
            }
        }
    }
}
