package com.careerradar.analytics;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Dashboard figures (read only). */
@RestController
public class AnalyticsController {

    private final AnalyticsRepository analytics;

    public AnalyticsController(AnalyticsRepository analytics) {
        this.analytics = analytics;
    }

    @GetMapping("/api/analytics")
    public Analytics analytics() {
        return analytics.compute();
    }
}
