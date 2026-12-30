package com.careerradar.auth;

import java.io.IOException;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/** Who can reach what. Not loaded by the one-off commands of {@link AdminCli}, which have no web server. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class SecurityConfig {

    static final String LOGIN = "/api/auth/login";
    private static final String PAGINA_LOGIN = "/login.html";

    @Bean
    SecurityFilterChain seguridad(HttpSecurity http, UsuarioRepositorio usuarios, ControlIntentosLogin intentos,
            CsrfTokenRepository csrfTokens, JsonMapper json) throws Exception {
        RespuestaProblema problema = new RespuestaProblema(json);
        return http
                .authorizeHttpRequests(r -> r
                        // Internal hops of a request already checked ("/" to index.html, or the error page).
                        .dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/health", PAGINA_LOGIN, "/css/app.css", "/js/login.js", "/favicon.ico").permitAll()
                        .requestMatchers(HttpMethod.POST, LOGIN).permitAll()
                        .requestMatchers("/api/usuarios/**").hasRole(AutenticacionFilter.ROL_ADMIN)
                        // The blocked-domain list is common to all users: everyone reads it, only an admin edits it.
                        .requestMatchers(HttpMethod.GET, "/api/dominios-bloqueados").authenticated()
                        .requestMatchers("/api/dominios-bloqueados/**").hasRole(AutenticacionFilter.ROL_ADMIN)
                        .anyRequest().authenticated())
                // Before the CSRF check, so an expired session is answered with 401 and not with a CSRF error.
                .addFilterBefore(new AutenticacionFilter(usuarios, intentos, problema), CsrfFilter.class)
                .csrf(c -> c.spa().csrfTokenRepository(csrfTokens)
                        // A browser never adds this header on its own, so another website cannot forge these requests.
                        .ignoringRequestMatchers(AutenticacionFilter::traeToken))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, error) -> sinSesion(request, response, error, problema))
                        .accessDeniedHandler((request, response, error) -> denegado(request, response, error, problema)))
                // Signing in and out is done by AuthControlador.
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .build();
    }

    private static void sinSesion(HttpServletRequest request, HttpServletResponse response, AuthenticationException error,
            RespuestaProblema problema) throws IOException {
        if (esPagina(request)) {
            response.sendRedirect(PAGINA_LOGIN);
        } else {
            problema.escribir(response, HttpStatus.UNAUTHORIZED, "Sesión requerida");
        }
    }

    /** Someone opening a page, not a fetch() to the API or a script file. */
    private static boolean esPagina(HttpServletRequest request) {
        String ruta = request.getRequestURI();
        String acepta = request.getHeader(HttpHeaders.ACCEPT);
        return request.getMethod().equals("GET") && !ruta.startsWith("/api/")
                && (ruta.equals("/") || ruta.endsWith(".html") || (acepta != null && acepta.contains(MediaType.TEXT_HTML_VALUE)));
    }

    private static void denegado(HttpServletRequest request, HttpServletResponse response, AccessDeniedException error,
            RespuestaProblema problema) throws IOException {
        if (!(error instanceof CsrfException)) {
            problema.escribir(response, HttpStatus.FORBIDDEN, "Solo un administrador puede hacer esto");
        } else if (SecurityContextHolder.getContext().getAuthentication() == null && !request.getRequestURI().equals(LOGIN)) {
            problema.escribir(response, HttpStatus.UNAUTHORIZED, "Sesión requerida");
        } else {
            problema.escribir(response, HttpStatus.FORBIDDEN,
                    "Falta el token de seguridad (CSRF) o ha caducado. Recarga la página e inténtalo de nuevo");
        }
    }
}
