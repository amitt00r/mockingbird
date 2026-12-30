package com.mockinterviewer.speech;

import java.nio.ByteBuffer;

/**
 * What a candidate's voice sounds like to the speaker model ({@link SpeakerMatcher}): a unit vector, averaged over
 * the sentences they read when enrolling ({@link VoiceEnrolment}). It can't be turned back into speech.
 */
public record VoiceProfile(float[] embedding)
{

    public byte[] toBytes()
    {
        ByteBuffer bytes = ByteBuffer.allocate(embedding.length * Float.BYTES);
        bytes.asFloatBuffer().put(embedding);
        return bytes.array();
    }

    public static VoiceProfile fromBytes(byte[] bytes)
    {
        float[] embedding = new float[bytes.length / Float.BYTES];
        ByteBuffer.wrap(bytes).asFloatBuffer().get(embedding);
        return new VoiceProfile(embedding);
    }

    /** @return -1 to 1: how alike the voices are (the cosine similarity of two unit vectors) */
    public double similarity(float[] other)
    {
        double sum = 0;
        for (int i = 0; i < embedding.length; i++)
        {
            sum += embedding[i] * other[i];
        }
        return sum;
    }

    /** The average of several embeddings, as a unit vector. */
    public static VoiceProfile average(Iterable<float[]> embeddings)
    {
        float[] sum = null;
        for (float[] e : embeddings)
        {
            sum = sum == null ? new float[e.length] : sum;
            for (int i = 0; i < e.length; i++)
            {
                sum[i] += e[i];
            }
        }
        if (sum == null)
        {
            throw new IllegalArgumentException("No embeddings to average");
        }
        return new VoiceProfile(unit(sum));
    }

    static float[] unit(float[] vector)
    {
        double squares = 0;
        for (float v : vector)
        {
            squares += v * v;
        }
        float length = (float) Math.max(Math.sqrt(squares), 1e-9);
        float[] unit = new float[vector.length];
        for (int i = 0; i < vector.length; i++)
        {
            unit[i] = vector[i] / length;
        }
        return unit;
    }
}
