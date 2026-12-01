package com.mockinterviewer.code;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How candidates' code is run against a coding problem's tests, bound from {@code app.code-runner.*}.
 *
 * @param mode           AUTO (Docker when it is running, else local processes), DOCKER, LOCAL or OFF
 * @param docker         the docker command
 * @param javaImage      image with a JDK for Java runs
 * @param pythonImage    image with Python for Python runs
 * @param python         the local Python command (LOCAL mode, and the syntax check)
 * @param timeoutSeconds wall-clock limit for compiling and running all tests of one run
 * @param memoryMb       container memory limit
 * @param workDir        where each run's files are written (must be shared with Docker; relative to the backend)
 */
@ConfigurationProperties(prefix = "app.code-runner")
public record CodeRunnerProperties(Mode mode, String docker, String javaImage, String pythonImage, String python,
        Integer timeoutSeconds, Integer memoryMb, String workDir)
{

    public enum Mode
    {
        AUTO,
        DOCKER,
        LOCAL,
        OFF
    }

    public CodeRunnerProperties
    {
        mode = mode == null ? Mode.AUTO : mode;
        docker = blank(docker) ? "docker" : docker;
        javaImage = blank(javaImage) ? "eclipse-temurin:21-jdk" : javaImage;
        pythonImage = blank(pythonImage) ? "python:3.12-slim" : pythonImage;
        python = blank(python) ? "python3" : python;
        timeoutSeconds = timeoutSeconds == null || timeoutSeconds < 2 ? 15 : timeoutSeconds;
        memoryMb = memoryMb == null || memoryMb < 128 ? 512 : memoryMb;
        workDir = blank(workDir) ? "./data/code-runs" : workDir;
    }

    private static boolean blank(String s)
    {
        return s == null || s.isBlank();
    }
}
