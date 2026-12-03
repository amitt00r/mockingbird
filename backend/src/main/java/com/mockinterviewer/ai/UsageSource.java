package com.mockinterviewer.ai;

/** What an AI call was made for, for the billing dashboard. */
public enum UsageSource
{
    /** Planning, scoring, final evaluation, study guides and problem write-ups for one interview. */
    INTERVIEW,
    /** Nikolai, the in-app assistant. */
    NIKOLAI,
    /** Catalog problems written up once and shared by every interview. */
    PROBLEM_CATALOG,
    /** A candidate's resume read once, when it is uploaded. */
    RESUME,
    /** A call made outside any of the above. */
    OTHER
}
