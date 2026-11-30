package com.mockinterviewer.code;

import com.mockinterviewer.code.CodeResults.Diagnostic;
import com.mockinterviewer.interview.CodeLanguage;
import com.mockinterviewer.interview.TurnCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Compile and syntax errors for the code editor, checked as the candidate types. Nothing is run. */
@RestController
@RequestMapping("/api/code")
public class CodeController {

    private final CodeChecker checker;

    public CodeController(CodeChecker checker) {
        this.checker = checker;
    }

    public record CheckRequest(@NotNull CodeLanguage language, @Size(max = TurnCode.MAX_SOURCE_CHARS) String source) {
    }

    @PostMapping("/check")
    public List<Diagnostic> check(@Valid @RequestBody CheckRequest request) {
        return checker.check(request.language(), request.source());
    }
}
