package com.mockinterviewer.billing;

import com.mockinterviewer.billing.BillingDtos.InterviewUsageDetail;
import com.mockinterviewer.billing.BillingDtos.UsageDashboard;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/billing")
@RequiredArgsConstructor
public class BillingController
{

    private final BillingService service;

    /** Usage over the last {@code days} days (default 30), today included. */
    @GetMapping("/usage")
    public UsageDashboard usage(@RequestParam(defaultValue = "30") int days)
    {
        return service.dashboard(days);
    }

    /** One interview attempt's usage; still answers (with its records) after the interview was deleted. */
    @GetMapping("/interviews/{id}")
    public InterviewUsageDetail interview(@PathVariable Long id)
    {
        return service.forInterview(id);
    }
}
