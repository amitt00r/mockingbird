package com.mockinterviewer.problem;

import com.mockinterviewer.ai.AiOutputs.CodingProblem;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/problems")
@RequiredArgsConstructor
class ProblemController
{

    private final ProblemService problems;

    /** The coding catalog for the catalog browser and the Problems page; {@code candidateId} adds their last attempts and what they solved. */
    @GetMapping
    List<ProblemService.CatalogItem> list(@RequestParam(required = false) Long candidateId)
    {
        return problems.catalogItems(candidateId);
    }

    /** A problem's statement, examples and constraints as the candidate will see them; 204 when not written yet. */
    @GetMapping("/{id}/statement")
    ResponseEntity<CodingProblem> statement(@PathVariable Long id)
    {
        return problems.statement(id).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    /** Writes the problem up if it has no write-up yet (one AI call), and returns its statement. */
    @PostMapping("/{id}/statement")
    CodingProblem writeStatement(@PathVariable Long id)
    {
        return problems.writeStatement(id);
    }

    /** Drops a catalog problem's stored write-up (e.g. its tests are wrong); the next pick writes a new one. */
    @DeleteMapping("/{id}/definition")
    ResponseEntity<Void> resetDefinition(@PathVariable Long id)
    {
        problems.resetDefinition(id);
        return ResponseEntity.noContent().build();
    }
}
