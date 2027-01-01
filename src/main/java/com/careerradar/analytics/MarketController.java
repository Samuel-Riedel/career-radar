package com.careerradar.analytics;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.careerradar.auth.UsuarioActual;
import com.careerradar.dominio.Perfil;

/** Which jobs and skills are in demand, from the offers of the signed-in user (read only). */
@RestController
public class MarketController {

    private final MarketRepository market;
    private final UsuarioActual usuario;

    public MarketController(MarketRepository market, UsuarioActual usuario) {
        this.market = market;
        this.usuario = usuario;
    }

    @GetMapping("/api/market")
    public Market market(@RequestParam(defaultValue = "LAST_30_DAYS") Market.Period period,
            @RequestParam(required = false) Perfil category) {
        return market.compute(usuario.id(), period, category);
    }
}
