package com.careerradar.analytics;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.auth.UsuarioActual;

/** Dashboard figures of the signed-in user (read only). */
@RestController
public class AnalyticsController {

    private final AnalyticsRepository analytics;
    private final UsuarioActual usuario;

    public AnalyticsController(AnalyticsRepository analytics, UsuarioActual usuario) {
        this.analytics = analytics;
        this.usuario = usuario;
    }

    @GetMapping("/api/analytics")
    public Analytics analytics() {
        return analytics.compute(usuario.id());
    }
}
