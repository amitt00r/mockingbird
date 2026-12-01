package com.mockinterviewer.code;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mockinterviewer.code.CodeResults.Diagnostic;
import com.mockinterviewer.interview.CodeLanguage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.Diagnostic.Kind;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Compile and syntax errors while the candidate types, without running anything: Java through the JDK's compiler
 * in memory (annotation processing off, class files discarded), Python through {@code ast.parse} in the local
 * Python. Each call is independent; nothing is kept.
 */
@Component
@RequiredArgsConstructor
public class CodeChecker
{

    public static final int MAX_DIAGNOSTICS = 50;
    public static final Pattern DECLARES = Pattern.compile("^\\s*(?:(?:public|private|protected|static|final|abstract)\\s+)*(?:class|record|interface)\\s+(\\w+)",
            Pattern.MULTILINE);
    public static final String PYTHON_CHECK = """
            import ast, json, sys
            src = sys.stdin.read()
            try:
                ast.parse(src, "solution.py")
            except SyntaxError as e:
                print(json.dumps({"line": e.lineno or 1, "col": e.offset or 1, "endLine": getattr(e, "end_lineno", None),
                                  "endCol": getattr(e, "end_offset", None), "message": e.msg}))
            """;

    private final JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    private final CodeSandbox sandbox;
    private final ObjectMapper json = new ObjectMapper();

    /** Whether {@link #check} can say anything for this language here. */
    public boolean canCheck(CodeLanguage language)
    {
        return switch (language)
        {
            case JAVA -> compiler != null;
            case PYTHON -> sandbox.localPythonAvailable();
            case SQL -> false;
        };
    }

    /** The errors in {@code source}; empty when it compiles, or when it can't be checked here. */
    public List<Diagnostic> check(CodeLanguage language, String source)
    {
        if (source == null || source.isBlank() || !canCheck(language))
        {
            return List.of();
        }
        return language == CodeLanguage.JAVA ? java(source) : python(source);
    }

    /** The top-level class names the source declares (skipping commented-out lines). */
    static List<String> declaredClasses(String source)
    {
        List<String> names = new ArrayList<>();
        Matcher m = DECLARES.matcher(stripComments(source));
        while (m.find())
        {
            names.add(m.group(1));
        }
        return names;
    }

    /** Blanks out comments (keeping offsets), so commented-out node classes don't count as declared. */
    static String stripComments(String s)
    {
        StringBuilder sb = new StringBuilder(s);
        int i = 0;
        while (i < s.length())
        {
            char c = s.charAt(i);
            if (c == '"')
            {
                i++;
                while (i < s.length() && s.charAt(i) != '"' && s.charAt(i) != '\n')
                {
                    i += s.charAt(i) == '\\' ? 2 : 1;
                }
                i++;
            }
            else if (s.startsWith("//", i))
            {
                while (i < s.length() && s.charAt(i) != '\n')
                {
                    sb.setCharAt(i++, ' ');
                }
            }
            else if (s.startsWith("/*", i))
            {
                int end = s.indexOf("*/", i + 2);
                end = end < 0 ? s.length() : end + 2;
                for (; i < end; i++)
                {
                    if (s.charAt(i) != '\n')
                    {
                        sb.setCharAt(i, ' ');
                    }
                }
            }
            else
            {
                i++;
            }
        }
        return sb.toString();
    }

    /** The file name javac wants for the candidate's code: a public class must live in a file of its name. */
    static String javaFileName(String source)
    {
        Matcher m = Pattern.compile("^\\s*(?:(?:final|abstract)\\s+)*public\\s+(?:(?:final|abstract)\\s+)*(?:class|record|interface)\\s+(\\w+)",
                Pattern.MULTILINE).matcher(stripComments(source));
        return (m.find() ? m.group(1) : "Solution") + ".java";
    }

    /** The node classes to add beside the candidate's code: the ones it uses without declaring. */
    static List<String> missingNodeClasses(String source)
    {
        List<String> declared = declaredClasses(source);
        String code = stripComments(source);
        List<String> missing = new ArrayList<>();
        for (String node : List.of("TreeNode", "ListNode", "Node"))
        {
            if (!declared.contains(node) && Pattern.compile("\\b" + node + "\\b").matcher(code).find())
            {
                missing.add(node);
            }
        }
        return missing;
    }

    static String nodeSource(String node)
    {
        try (var in = CodeChecker.class.getResourceAsStream("/coderunner/" + node + ".java"))
        {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private List<Diagnostic> java(String source)
    {
        String fileName = javaFileName(source);
        List<JavaFileObject> units = new ArrayList<>();
        units.add(new Source(fileName, source));
        for (String node : missingNodeClasses(source))
        {
            units.add(new Source(node + ".java", nodeSource(node)));
        }
        DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
        StandardJavaFileManager standard = compiler.getStandardFileManager(collector, Locale.ENGLISH, StandardCharsets.UTF_8);
        try (JavaFileManager files = new Discarding(standard))
        {
            compiler.getTask(null, files, collector, List.of("-proc:none", "-Xlint:none", "-nowarn"), null, units).call();
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
        List<Diagnostic> out = new ArrayList<>();
        for (javax.tools.Diagnostic<? extends JavaFileObject> d : collector.getDiagnostics())
        {
            if (d.getKind() != Kind.ERROR || out.size() >= MAX_DIAGNOSTICS)
            {
                continue;
            }
            String message = d.getMessage(Locale.ENGLISH);
            if (d.getSource() == null || !fileName.equals(((Source) d.getSource()).name))
            {
                // An error in an added node class means the candidate's code clashes with it.
                out.add(new Diagnostic(1, 1, -1, -1, message));
                continue;
            }
            int from = (int) Math.max(-1, d.getStartPosition());
            int to = (int) Math.max(from, d.getEndPosition());
            out.add(new Diagnostic((int) Math.max(1, d.getLineNumber()), (int) Math.max(1, d.getColumnNumber()),
                    from, to, firstLine(message)));
        }
        return out;
    }

    private static String firstLine(String message)
    {
        // javac repeats the source line and a caret after the message; the editor shows the place itself.
        int nl = message.indexOf('\n');
        return nl < 0 ? message : message.substring(0, nl) + (message.contains("symbol:")
                ? " (" + message.substring(message.indexOf("symbol:")).lines().findFirst().orElse("").strip() + ")" : "");
    }

    private List<Diagnostic> python(String source)
    {
        CodeSandbox.Execution result = sandbox.command(List.of(sandbox.python(), "-I", "-c", PYTHON_CHECK), 10, null,
                source);
        if (result.exitCode() != 0 || result.stdout().isBlank())
        {
            return List.of();
        }
        try
        {
            JsonNode e = json.readTree(result.stdout());
            int line = e.path("line").asInt(1);
            int col = e.path("col").asInt(1);
            return List.of(new Diagnostic(line, col, -1, -1, e.path("message").asText("invalid syntax")));
        }
        catch (IOException e)
        {
            return List.of();
        }
    }

    private static final class Source extends SimpleJavaFileObject
    {
        private final String name;
        private final String code;

        Source(String name, String code)
        {
            super(URI.create("string:///" + name), JavaFileObject.Kind.SOURCE);
            this.name = name;
            this.code = code;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors)
        {
            return code;
        }
    }

    /** Throws the class files away: checking only needs the diagnostics. */
    private static final class Discarding extends ForwardingJavaFileManager<StandardJavaFileManager>
    {
        Discarding(StandardJavaFileManager files)
        {
            super(files);
        }

        @Override
        public JavaFileObject getJavaFileForOutput(Location location, String className, JavaFileObject.Kind kind,
                FileObject sibling)
        {
            return new SimpleJavaFileObject(URI.create("mem:///" + className.replace('.', '/') + kind.extension), kind)
            {
                @Override
                public OutputStream openOutputStream()
                {
                    return new ByteArrayOutputStream();
                }
            };
        }
    }
}
