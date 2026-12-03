package com.mockinterviewer.progress;

import com.mockinterviewer.progress.ProgressDtos.ProgressDashboard;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/progress")
@RequiredArgsConstructor
public class ProgressController
{

    private final ProgressService service;

    /** Scores by round type and topic over one candidate's completed interviews (everyone's without one). */
    @GetMapping
    public ProgressDashboard dashboard(@RequestParam(required = false) Long candidateId)
    {
        return service.dashboard(candidateId);
    }
}
