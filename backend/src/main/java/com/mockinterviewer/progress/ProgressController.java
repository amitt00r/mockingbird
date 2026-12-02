package com.mockinterviewer.progress;

import com.mockinterviewer.progress.ProgressDtos.ProgressDashboard;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/progress")
@RequiredArgsConstructor
public class ProgressController
{

    private final ProgressService service;

    /** Scores by round type and topic over every completed interview. */
    @GetMapping
    public ProgressDashboard dashboard()
    {
        return service.dashboard();
    }
}
