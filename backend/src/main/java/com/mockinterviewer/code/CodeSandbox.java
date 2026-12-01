package com.mockinterviewer.code;

import com.mockinterviewer.code.CodeRunnerProperties.Mode;
import com.mockinterviewer.interview.CodeLanguage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Where candidates' code runs. With Docker (the default when it is running) each run is a throwaway container
 * from the official JDK or Python image: no network, read-only file system, a memory, process and time limit, an
 * unprivileged user and the run's files mounted read-only. Without Docker it falls back to local processes (the
 * backend's own JDK, the local {@code python3}), with the same time limit but no isolation: fine for a single user
 * running their own code on their own machine. The images are pulled in the background at startup.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CodeSandbox
{

    public static final int MAX_OUTPUT_BYTES = 2_000_000;

    /** Printed by the container's script when javac fails, so a compile error is told apart from a crash. */
    public static final String COMPILE_FAILED = "@@COMPILE_FAILED@@";
    public static final List<String> JVM_FLAGS = List.of("-Xmx256m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1",
            "-XX:-UsePerfData", "-Dfile.encoding=UTF-8");

    private final CodeRunnerProperties props;

    private volatile Backend backend;
    private volatile boolean preparing;
    private volatile String unavailable;
    private volatile Boolean localPython;

    /** What a run printed; {@code timedOut} when it was killed at the time limit. */
    public record Execution(int exitCode, String stdout, String stderr, boolean timedOut)
    {
    }

    public enum Backend
    {
        DOCKER,
        LOCAL,
        NONE
    }

    /** Detects Docker and pulls the images off the request path, so the first run doesn't wait for a download. */
    @EventListener(ApplicationReadyEvent.class)
    public void prepareInBackground()
    {
        if (props.mode() == Mode.OFF || props.mode() == Mode.LOCAL)
        {
            return;
        }
        preparing = true;
        Thread.ofVirtual().name("code-sandbox-prepare").start(() ->
        {
            try
            {
                detect();
            }
            finally
            {
                preparing = false;
            }
        });
    }

    private synchronized void detect()
    {
        if (backend != null)
        {
            return;
        }
        if (props.mode() == Mode.OFF)
        {
            unavailable = "Running code is turned off (app.code-runner.mode: off).";
            backend = Backend.NONE;
            return;
        }
        if (props.mode() == Mode.LOCAL)
        {
            backend = Backend.LOCAL;
            return;
        }
        if (!dockerRunning())
        {
            if (props.mode() == Mode.DOCKER)
            {
                unavailable = "Docker isn't running, so code can't be run. Start Docker and restart the backend.";
                backend = Backend.NONE;
            }
            else
            {
                log.info("Code runner: Docker isn't running; running code as local processes (no isolation)");
                backend = Backend.LOCAL;
            }
            return;
        }
        for (String image : List.of(props.javaImage(), props.pythonImage()))
        {
            if (command(List.of(props.docker(), "image", "inspect", image), 30).exitCode() != 0)
            {
                log.info("Code runner: pulling {}", image);
                Execution pull = command(List.of(props.docker(), "pull", image), 900);
                if (pull.exitCode() != 0)
                {
                    log.warn("Code runner: could not pull {}: {}", image, pull.stderr().strip());
                }
            }
        }
        log.info("Code runner: Docker ({} and {})", props.javaImage(), props.pythonImage());
        backend = Backend.DOCKER;
    }

    private boolean dockerRunning()
    {
        try
        {
            return command(List.of(props.docker(), "info", "--format", "{{.ServerVersion}}"), 10).exitCode() == 0;
        }
        catch (RuntimeException e)
        {
            return false;
        }
    }

    /** Null when code can be run; otherwise why not, for the candidate. */
    public String unavailableReason()
    {
        if (backend == null && preparing)
        {
            return "The code runner is still getting ready (downloading its Docker images). Try again in a minute.";
        }
        if (backend == null)
        {
            detect();
        }
        return backend == Backend.NONE ? unavailable : null;
    }

    public Backend backend()
    {
        return backend;
    }

    /** A fresh directory for one run's files, removed by {@link #delete}. */
    public Path newRunDirectory() throws IOException
    {
        Path base = Path.of(props.workDir()).toAbsolutePath().normalize();
        Files.createDirectories(base);
        Path dir = base.resolve("run-" + UUID.randomUUID());
        Files.createDirectory(dir);
        return dir;
    }

    public void delete(Path dir)
    {
        try (var walk = Files.walk(dir))
        {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
        catch (IOException e)
        {
            log.debug("Could not delete {}", dir, e);
        }
    }

    /**
     * Compiles (Java) and runs the harness in {@code dir}: {@code HarnessMain} for Java, {@code harness_main.py} for
     * Python. Call {@link #unavailableReason()} first.
     */
    public Execution run(Path dir, CodeLanguage language)
    {
        if (backend == Backend.DOCKER)
        {
            return docker(dir, language);
        }
        return language == CodeLanguage.JAVA ? localJava(dir) : command(
                List.of(props.python(), "-I", "-B", "-X", "utf8", dir.resolve("harness_main.py").toString()),
                props.timeoutSeconds(), dir);
    }

    private Execution docker(Path dir, CodeLanguage language)
    {
        String name = "mi-run-" + UUID.randomUUID();
        List<String> cmd = new ArrayList<>(List.of(props.docker(), "run", "--rm", "--name", name,
                "--network", "none", "--read-only", "--tmpfs", "/tmp:rw,exec,size=128m",
                "--memory", props.memoryMb() + "m", "--memory-swap", props.memoryMb() + "m", "--cpus", "1",
                "--pids-limit", "256", "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
                "--user", "65534:65534", "-e", "HOME=/tmp", "-v", dir + ":/code:ro", "-w", "/code"));
        if (language == CodeLanguage.JAVA)
        {
            cmd.addAll(List.of(props.javaImage(), "sh", "-c",
                    "javac -proc:none -nowarn -encoding UTF-8 -d /tmp/out *.java || { echo " + COMPILE_FAILED
                            + "; exit 3; }; exec java " + String.join(" ", JVM_FLAGS) + " -cp /tmp/out HarnessMain"));
        }
        else
        {
            cmd.addAll(List.of(props.pythonImage(), "python3", "-I", "-B", "-X", "utf8", "/code/harness_main.py"));
        }
        Execution result = command(cmd, props.timeoutSeconds(), dir);
        if (result.timedOut())
        {
            command(List.of(props.docker(), "kill", name), 10);
        }
        return result;
    }

    private Execution localJava(Path dir)
    {
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        Path out = dir.resolve("out");
        List<String> sources = new ArrayList<>();
        try (var files = Files.list(dir))
        {
            files.filter(p -> p.toString().endsWith(".java")).forEach(p -> sources.add(p.toString()));
        }
        catch (IOException e)
        {
            throw new IllegalStateException(e);
        }
        List<String> javac = new ArrayList<>(List.of(bin.resolve("javac").toString(), "-proc:none", "-nowarn",
                "-encoding", "UTF-8", "-d", out.toString()));
        javac.addAll(sources);
        long start = System.nanoTime();
        Execution compiled = command(javac, props.timeoutSeconds(), dir);
        if (compiled.exitCode() != 0 || compiled.timedOut())
        {
            return new Execution(3, COMPILE_FAILED + "\n", compiled.stdout() + compiled.stderr(), compiled.timedOut());
        }
        long left = Math.max(1, props.timeoutSeconds() - (System.nanoTime() - start) / 1_000_000_000L);
        List<String> java = new ArrayList<>(List.of(bin.resolve("java").toString()));
        java.addAll(JVM_FLAGS);
        java.addAll(List.of("-cp", out.toString(), "HarnessMain"));
        return command(java, left, dir);
    }

    /** Whether the local Python can be started (for the syntax check). */
    public boolean localPythonAvailable()
    {
        if (localPython == null)
        {
            try
            {
                localPython = command(List.of(props.python(), "--version"), 10).exitCode() == 0;
            }
            catch (RuntimeException e)
            {
                localPython = false;
            }
        }
        return localPython;
    }

    public String python()
    {
        return props.python();
    }

    Execution command(List<String> cmd, long timeoutSeconds)
    {
        return command(cmd, timeoutSeconds, null);
    }

    /** Runs a command with its output in files (no pipes to drain), killed at the time limit. */
    Execution command(List<String> cmd, long timeoutSeconds, Path dir)
    {
        return command(cmd, timeoutSeconds, dir, null);
    }

    Execution command(List<String> cmd, long timeoutSeconds, Path dir, String stdin)
    {
        Path out = null;
        Path err = null;
        try
        {
            out = Files.createTempFile("mi-out", ".txt");
            err = Files.createTempFile("mi-err", ".txt");
            ProcessBuilder pb = new ProcessBuilder(cmd).redirectOutput(out.toFile()).redirectError(err.toFile());
            if (dir != null)
            {
                pb.directory(dir.toFile());
            }
            Process process = pb.start();
            if (stdin != null)
            {
                try (var in = process.getOutputStream())
                {
                    in.write(stdin.getBytes(StandardCharsets.UTF_8));
                }
            }
            else
            {
                process.getOutputStream().close();
            }
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished)
            {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
            return new Execution(finished ? process.exitValue() : -1, read(out), read(err), !finished);
        }
        catch (IOException e)
        {
            return new Execution(-1, "", e.getMessage() == null ? e.toString() : e.getMessage(), false);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            return new Execution(-1, "", "Interrupted", false);
        }
        finally
        {
            for (Path p : new Path[] {out, err})
            {
                if (p != null)
                {
                    p.toFile().delete();
                }
            }
        }
    }

    private static String read(Path file) throws IOException
    {
        long size = Files.size(file);
        try (var in = Files.newInputStream(file))
        {
            byte[] bytes = in.readNBytes((int) Math.min(size, MAX_OUTPUT_BYTES));
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
}
