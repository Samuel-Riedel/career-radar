package com.careerradar.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.sql.DataSource;

import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

/**
 * PostgreSQL 16 TEMPORAL para los tests con Spring (proceso local, se borra al terminar).
 * No usa homelab-postgres ni ningún contenedor.
 */
@TestConfiguration(proxyBeanMethods = false)
public class BaseDatosDePrueba {

    private static EmbeddedPostgres pg;

    static synchronized EmbeddedPostgres pg() {
        if (pg == null) {
            try {
                pg = EmbeddedPostgres.builder().start();
                Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                    try {
                        pg.close();
                    } catch (IOException ignorada) {
                        // Se está apagando la JVM.
                    }
                }));
            } catch (IOException e) {
                throw new IllegalStateException("No arranca el PostgreSQL de prueba", e);
            }
        }
        return pg;
    }

    @Bean
    DataSource dataSource() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setServerNames(new String[] {"localhost"});
        ds.setPortNumbers(new int[] {pg().getPort()});
        ds.setDatabaseName("postgres");
        ds.setUser("postgres");
        ds.setCurrentSchema("career_radar");
        recrearEsquema(ds);
        return ds;
    }

    /** Borra el esquema de prueba y lo vuelve a crear con db/schema.sql (los triggers impiden vaciarlo de otra forma). */
    public static void recrearEsquema(DataSource ds) {
        try {
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            jdbc.execute("DROP SCHEMA IF EXISTS career_radar CASCADE");
            jdbc.execute(Files.readString(Path.of("db/schema.sql")));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
