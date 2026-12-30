package com.careerradar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

import com.careerradar.auth.AdminCli;

// Users live in the usuarios table: without this Spring would also invent a "user" with a random password.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class CareerRadarApplication {

    public static void main(String[] args) {
        // --crear-admin / --cambiar-clave: do that one thing and exit, without opening the web port.
        if (AdminCli.esComando(args)) {
            System.exit(AdminCli.ejecutar(args));
        }
        SpringApplication.run(CareerRadarApplication.class, args);
    }
}
